# My Menu backup server

A small .NET 10 minimal API that keeps snapshots of the app's data in PostgreSQL. Each snapshot
is the whole app state (profiles, products, diary entries, body measurements, settings) as one
JSON document, stored as `jsonb` so it can also be queried with SQL. Meal photos and API keys are
never sent.

- An upload identical to the device's latest snapshot isn't stored again; only its
  `last_seen_at` moves.
- The newest `Backup:Keep` snapshots (default 60) are kept per device.
- Access is a single bearer token.

## API

All `/api` calls need `Authorization: Bearer <token>`.

| Method | Path | |
|---|---|---|
| `POST` | `/api/backups` | Body: snapshot JSON (gzip allowed). Header `X-Device` names the phone. Returns `{id, createdAt, unchanged}`. |
| `GET` | `/api/backups?limit=30` | Newest first, with counts of products, entries and measurements. |
| `GET` | `/api/backups/latest` | Payload of the newest snapshot from any device. |
| `GET` | `/api/backups/{id}` | Payload of one snapshot. |
| `GET` | `/healthz` | Database check, no auth. |

## Configuration

| Setting | Environment variable | |
|---|---|---|
| `ConnectionStrings:Postgres` | `ConnectionStrings__Postgres` | Npgsql connection string. The database must exist; the table is created on start. |
| `Backup:Token` | `Backup__Token` | At least 16 characters, e.g. `openssl rand -hex 24`. |
| `Backup:Keep` | `Backup__Keep` | Snapshots kept per device (default 60). |

## Running

```sh
docker compose up -d                       # local Postgres on port 5434
dotnet run --project src/MyMenu.Backup     # uses appsettings.Development.json
dotnet test                                # integration tests (Testcontainers; needs Docker)
```

The `Dockerfile` builds a container listening on port 8080. Put it behind HTTPS: the app only
accepts `https://` addresses (and `http://localhost` for testing through `adb reverse`).

Creating the database on an existing Postgres:

```sql
CREATE ROLE mymenu LOGIN PASSWORD '<password>';
CREATE DATABASE mymenu OWNER mymenu;
```
