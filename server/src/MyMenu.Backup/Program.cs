using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using MyMenu.Backup;
using Npgsql;

var builder = WebApplication.CreateBuilder(args);

var connectionString = builder.Configuration.GetConnectionString("Postgres");
if (string.IsNullOrWhiteSpace(connectionString)) throw new InvalidOperationException("ConnectionStrings:Postgres is not set");
var token = builder.Configuration["Backup:Token"];
if (string.IsNullOrWhiteSpace(token) || (token.Length < 16 && !builder.Environment.IsDevelopment()))
    throw new InvalidOperationException("Backup:Token must be set (at least 16 characters)");
var keep = builder.Configuration.GetValue("Backup:Keep", 60);

builder.Services.AddSingleton(NpgsqlDataSource.Create(connectionString));
builder.Services.AddSingleton(sp => new BackupStore(sp.GetRequiredService<NpgsqlDataSource>(), keep));
builder.Services.AddRequestDecompression(); // the app gzips snapshots
builder.Services.ConfigureHttpJsonOptions(o => o.SerializerOptions.PropertyNamingPolicy = JsonNamingPolicy.CamelCase);

var app = builder.Build();
await app.Services.GetRequiredService<BackupStore>().MigrateAsync();

app.UseRequestDecompression();

app.MapGet("/healthz", async (BackupStore store, CancellationToken ct) =>
{
    await store.PingAsync(ct);
    return Results.Text("ok");
});

var api = app.MapGroup("/api/backups").AddEndpointFilter(async (ctx, next) =>
{
    var header = ctx.HttpContext.Request.Headers.Authorization.ToString();
    var given = header.StartsWith("Bearer ", StringComparison.Ordinal) ? header["Bearer ".Length..] : "";
    var ok = CryptographicOperations.FixedTimeEquals(Encoding.UTF8.GetBytes(given), Encoding.UTF8.GetBytes(token!));
    return ok ? await next(ctx) : Results.Unauthorized();
});

// Body: the snapshot JSON object (optionally gzip). Header X-Device names the phone.
api.MapPost("", async (HttpRequest request, BackupStore store, CancellationToken ct) =>
{
    var device = request.Headers["X-Device"].ToString().Trim();
    if (device.Length is 0 or > 100) return Results.BadRequest(new { error = "X-Device header is required" });

    using var reader = new StreamReader(request.Body, Encoding.UTF8);
    var json = await reader.ReadToEndAsync(ct);
    JsonObject snapshot;
    try
    {
        snapshot = JsonNode.Parse(json) as JsonObject ?? throw new JsonException("not an object");
    }
    catch (JsonException e)
    {
        return Results.BadRequest(new { error = "invalid JSON: " + e.Message });
    }
    if (snapshot["format"] is not JsonValue f || !f.TryGetValue<int>(out var format))
        return Results.BadRequest(new { error = "snapshot must have an integer \"format\"" });
    var appVersion = snapshot["appVersion"] is JsonValue v && v.TryGetValue<string>(out var s) ? s : null;

    var saved = await store.SaveAsync(device, json, format, appVersion, ct);
    return Results.Ok(saved);
});

api.MapGet("", async (BackupStore store, CancellationToken ct, int limit = 30) =>
    Results.Ok(await store.ListAsync(Math.Clamp(limit, 1, 500), ct)));

api.MapGet("/latest", (BackupStore store, HttpResponse response, CancellationToken ct) => Payload(store, null, response, ct));
api.MapGet("/{id:long}", (long id, BackupStore store, HttpResponse response, CancellationToken ct) => Payload(store, id, response, ct));

app.Run();

static async Task<IResult> Payload(BackupStore store, long? id, HttpResponse response, CancellationToken ct)
{
    if (await store.GetAsync(id, ct) is not { } found) return Results.NotFound();
    response.Headers["X-Backup-Id"] = found.Info.Id.ToString();
    response.Headers["X-Backup-Created"] = found.Info.CreatedAt.ToString("O");
    return Results.Text(found.Json, "application/json", Encoding.UTF8);
}

public partial class Program;
