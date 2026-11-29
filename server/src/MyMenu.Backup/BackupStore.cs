using System.Security.Cryptography;
using System.Text;
using Npgsql;
using NpgsqlTypes;

namespace MyMenu.Backup;

public record BackupInfo(
    long Id,
    string Device,
    DateTimeOffset CreatedAt,
    DateTimeOffset LastSeenAt,
    string? AppVersion,
    int Format,
    int SizeBytes,
    int Products,
    int LogEntries,
    int BodyMeasurements);

public record SaveResult(long Id, DateTimeOffset CreatedAt, bool Unchanged);

/** One row per snapshot; the whole app state is kept as jsonb so it can be queried in SQL too. */
public class BackupStore(NpgsqlDataSource db, int keep)
{
    private const string Columns = """
        id, device, created_at, last_seen_at, app_version, format, size_bytes,
        coalesce(jsonb_array_length(payload->'products'), 0),
        coalesce(jsonb_array_length(payload->'logEntries'), 0),
        coalesce(jsonb_array_length(payload->'bodyMeasurements'), 0)
        """;

    public async Task MigrateAsync(CancellationToken ct = default)
    {
        await using var cmd = db.CreateCommand("""
            create table if not exists backups (
                id bigserial primary key,
                device text not null,
                created_at timestamptz not null default now(),
                last_seen_at timestamptz not null default now(),
                app_version text,
                format int not null,
                sha256 text not null,
                size_bytes int not null,
                payload jsonb not null
            );
            create index if not exists backups_device_created on backups (device, created_at desc);
            create index if not exists backups_created on backups (created_at desc);
            """);
        await cmd.ExecuteNonQueryAsync(ct);
    }

    /**
     * Stores a snapshot unless it's identical to the device's latest one, in which case only
     * last_seen_at moves (so you can still tell the daily backup is running). Old ones are pruned.
     */
    public async Task<SaveResult> SaveAsync(string device, string json, int format, string? appVersion, CancellationToken ct = default)
    {
        var bytes = Encoding.UTF8.GetBytes(json);
        var sha = Convert.ToHexStringLower(SHA256.HashData(bytes));

        await using var conn = await db.OpenConnectionAsync(ct);
        await using var tx = await conn.BeginTransactionAsync(ct);

        await using (var same = new NpgsqlCommand("""
            update backups set last_seen_at = now()
            where id = (select id from backups where device = @device order by created_at desc, id desc limit 1)
              and sha256 = @sha
            returning id, created_at
            """, conn, tx))
        {
            same.Parameters.AddWithValue("device", device);
            same.Parameters.AddWithValue("sha", sha);
            await using var r = await same.ExecuteReaderAsync(ct);
            if (await r.ReadAsync(ct))
            {
                var result = new SaveResult(r.GetInt64(0), r.GetFieldValue<DateTimeOffset>(1), Unchanged: true);
                await r.CloseAsync();
                await tx.CommitAsync(ct);
                return result;
            }
        }

        SaveResult saved;
        await using (var insert = new NpgsqlCommand("""
            insert into backups (device, app_version, format, sha256, size_bytes, payload)
            values (@device, @appVersion, @format, @sha, @size, @payload)
            returning id, created_at
            """, conn, tx))
        {
            insert.Parameters.AddWithValue("device", device);
            insert.Parameters.AddWithValue("appVersion", (object?)appVersion ?? DBNull.Value);
            insert.Parameters.AddWithValue("format", format);
            insert.Parameters.AddWithValue("sha", sha);
            insert.Parameters.AddWithValue("size", bytes.Length);
            insert.Parameters.Add(new NpgsqlParameter("payload", NpgsqlDbType.Jsonb) { Value = json });
            await using var r = await insert.ExecuteReaderAsync(ct);
            await r.ReadAsync(ct);
            saved = new SaveResult(r.GetInt64(0), r.GetFieldValue<DateTimeOffset>(1), Unchanged: false);
        }

        await using (var prune = new NpgsqlCommand("""
            delete from backups where device = @device and id not in (
                select id from backups where device = @device order by created_at desc, id desc limit @keep)
            """, conn, tx))
        {
            prune.Parameters.AddWithValue("device", device);
            prune.Parameters.AddWithValue("keep", keep);
            await prune.ExecuteNonQueryAsync(ct);
        }

        await tx.CommitAsync(ct);
        return saved;
    }

    public async Task<List<BackupInfo>> ListAsync(int limit, CancellationToken ct = default)
    {
        await using var cmd = db.CreateCommand($"select {Columns} from backups order by created_at desc, id desc limit @limit");
        cmd.Parameters.AddWithValue("limit", limit);
        var list = new List<BackupInfo>();
        await using var r = await cmd.ExecuteReaderAsync(ct);
        while (await r.ReadAsync(ct)) list.Add(ReadInfo(r));
        return list;
    }

    /** The payload of one backup, or of the newest one from any device when [id] is null. */
    public async Task<(BackupInfo Info, string Json)?> GetAsync(long? id, CancellationToken ct = default)
    {
        await using var cmd = db.CreateCommand(id is null
            ? $"select {Columns}, payload::text from backups order by created_at desc, id desc limit 1"
            : $"select {Columns}, payload::text from backups where id = @id");
        if (id is not null) cmd.Parameters.AddWithValue("id", id.Value);
        await using var r = await cmd.ExecuteReaderAsync(ct);
        if (!await r.ReadAsync(ct)) return null;
        return (ReadInfo(r), r.GetString(10));
    }

    public async Task PingAsync(CancellationToken ct)
    {
        await using var cmd = db.CreateCommand("select 1");
        await cmd.ExecuteScalarAsync(ct);
    }

    private static BackupInfo ReadInfo(NpgsqlDataReader r) => new(
        r.GetInt64(0), r.GetString(1), r.GetFieldValue<DateTimeOffset>(2), r.GetFieldValue<DateTimeOffset>(3),
        r.IsDBNull(4) ? null : r.GetString(4), r.GetInt32(5), r.GetInt32(6), r.GetInt32(7), r.GetInt32(8), r.GetInt32(9));
}
