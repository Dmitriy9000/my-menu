using System.IO.Compression;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text;
using System.Text.Json;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Testcontainers.PostgreSql;
using Xunit;

namespace MyMenu.Backup.Tests;

/** Runs the real API against a throwaway Postgres in Docker. */
public class BackupApiTests : IAsyncLifetime
{
    private const string Token = "test-token-0123456789";
    private readonly PostgreSqlContainer _pg = new PostgreSqlBuilder("postgres:17").Build();
    private WebApplicationFactory<Program> _factory = null!;
    private HttpClient _client = null!;

    public async Task InitializeAsync()
    {
        await _pg.StartAsync();
        _factory = new WebApplicationFactory<Program>().WithWebHostBuilder(b =>
        {
            b.UseEnvironment("Testing");
            b.UseSetting("ConnectionStrings:Postgres", _pg.GetConnectionString());
            b.UseSetting("Backup:Token", Token);
            b.UseSetting("Backup:Keep", "3");
        });
        _client = _factory.CreateClient();
        _client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", Token);
    }

    public async Task DisposeAsync()
    {
        await _factory.DisposeAsync();
        await _pg.DisposeAsync();
    }

    private static string Snapshot(int entries) => JsonSerializer.Serialize(new
    {
        format = 1,
        appVersion = "1.0",
        products = new[] { new { id = 1, name = "Eggs" } },
        logEntries = Enumerable.Range(1, entries).Select(i => new { id = i, name = "Eggs", grams = 50.0 * i }),
        bodyMeasurements = Array.Empty<object>(),
    });

    private async Task<JsonElement> Post(string json, string device = "phone", bool gzip = false)
    {
        var req = new HttpRequestMessage(HttpMethod.Post, "/api/backups");
        req.Headers.Add("X-Device", device);
        if (gzip)
        {
            using var ms = new MemoryStream();
            await using (var z = new GZipStream(ms, CompressionLevel.Fastest, leaveOpen: true))
                await z.WriteAsync(Encoding.UTF8.GetBytes(json));
            req.Content = new ByteArrayContent(ms.ToArray());
            req.Content.Headers.ContentEncoding.Add("gzip");
            req.Content.Headers.ContentType = new MediaTypeHeaderValue("application/json");
        }
        else
        {
            req.Content = new StringContent(json, Encoding.UTF8, "application/json");
        }
        var res = await _client.SendAsync(req);
        Assert.Equal(HttpStatusCode.OK, res.StatusCode);
        return await res.Content.ReadFromJsonAsync<JsonElement>();
    }

    [Fact]
    public async Task Rejects_missing_or_wrong_token()
    {
        using var anon = _factory.CreateClient();
        Assert.Equal(HttpStatusCode.Unauthorized, (await anon.GetAsync("/api/backups")).StatusCode);
        anon.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", "wrong");
        Assert.Equal(HttpStatusCode.Unauthorized, (await anon.GetAsync("/api/backups/latest")).StatusCode);
        Assert.Equal(HttpStatusCode.OK, (await anon.GetAsync("/healthz")).StatusCode);
    }

    [Fact]
    public async Task Saves_gzip_snapshot_and_restores_latest()
    {
        var saved = await Post(Snapshot(2), gzip: true);
        Assert.False(saved.GetProperty("unchanged").GetBoolean());

        var res = await _client.GetAsync("/api/backups/latest");
        Assert.Equal(HttpStatusCode.OK, res.StatusCode);
        Assert.Equal(saved.GetProperty("id").GetInt64().ToString(), res.Headers.GetValues("X-Backup-Id").Single());
        var body = await res.Content.ReadFromJsonAsync<JsonElement>();
        Assert.Equal(2, body.GetProperty("logEntries").GetArrayLength());

        var list = await _client.GetFromJsonAsync<JsonElement>("/api/backups");
        var info = list.EnumerateArray().Single();
        Assert.Equal("phone", info.GetProperty("device").GetString());
        Assert.Equal(2, info.GetProperty("logEntries").GetInt32());
        Assert.Equal(1, info.GetProperty("products").GetInt32());
        Assert.Equal("1.0", info.GetProperty("appVersion").GetString());
    }

    [Fact]
    public async Task Identical_snapshot_is_not_stored_twice()
    {
        var first = await Post(Snapshot(1));
        var again = await Post(Snapshot(1));
        Assert.True(again.GetProperty("unchanged").GetBoolean());
        Assert.Equal(first.GetProperty("id").GetInt64(), again.GetProperty("id").GetInt64());

        var changed = await Post(Snapshot(2));
        Assert.False(changed.GetProperty("unchanged").GetBoolean());
        var list = await _client.GetFromJsonAsync<JsonElement>("/api/backups");
        Assert.Equal(2, list.GetArrayLength());
    }

    [Fact]
    public async Task Keeps_only_the_newest_per_device()
    {
        for (var i = 1; i <= 5; i++) await Post(Snapshot(i));
        await Post(Snapshot(1), device: "old-phone");

        var list = (await _client.GetFromJsonAsync<JsonElement>("/api/backups")).EnumerateArray().ToList();
        Assert.Equal(3, list.Count(b => b.GetProperty("device").GetString() == "phone"));
        Assert.Single(list, b => b.GetProperty("device").GetString() == "old-phone");
        // The newest "phone" backups survive.
        Assert.Equal([5, 4, 3], list.Where(b => b.GetProperty("device").GetString() == "phone")
            .Select(b => b.GetProperty("logEntries").GetInt32()));
    }

    [Fact]
    public async Task Rejects_bad_payloads()
    {
        var req = new HttpRequestMessage(HttpMethod.Post, "/api/backups") { Content = new StringContent("{\"format\":1}") };
        Assert.Equal(HttpStatusCode.BadRequest, (await _client.SendAsync(req)).StatusCode); // no X-Device

        foreach (var body in new[] { "not json", "[1,2]", "{\"products\":[]}" })
        {
            var r = new HttpRequestMessage(HttpMethod.Post, "/api/backups") { Content = new StringContent(body) };
            r.Headers.Add("X-Device", "phone");
            Assert.Equal(HttpStatusCode.BadRequest, (await _client.SendAsync(r)).StatusCode);
        }
        Assert.Equal(HttpStatusCode.NotFound, (await _client.GetAsync("/api/backups/latest")).StatusCode);
        Assert.Equal(HttpStatusCode.NotFound, (await _client.GetAsync("/api/backups/12345")).StatusCode);
    }
}
