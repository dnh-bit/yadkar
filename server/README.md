# Yadkar Server

Lightweight sync + agent API for Yadkar. Node.js/Fastify + SQLite (WAL). Designed for small VPS (t3.micro, ~1GB RAM).

## Run

```bash
cd server
npm ci
YADKAR_DB=./data/yadkar.db PORT=8787 HOST=127.0.0.1 node src/index.js
```

Env:
- `PORT` default 8787
- `HOST` default 127.0.0.1
- `YADKAR_DB` sqlite path
- Registration (`/v1/bootstrap`) is open (public app) with a per-IP rate limit
  (`YADKAR_BOOTSTRAP_MAX` per `YADKAR_BOOTSTRAP_WINDOW_MS`, default 10/hour).

## API (v1)

Auth: `Authorization: Bearer <api_key>`

- `POST /v1/bootstrap` — public registration: create user/device/api key (per-IP rate-limited)
- `GET /v1/me`
- `GET /v1/tasks?since=<ms>&include_deleted=true`
- `POST /v1/sync/push` body `{ tasks: [...] }`
- `POST /v1/sync/pull` body `{ since, limit }`
- `PUT /v1/tasks/:id`
- `DELETE /v1/tasks/:id` (tombstone)
- `POST /v1/api-keys` / `GET /v1/api-keys` / `DELETE /v1/api-keys/:id`
- `GET /v1/sync/status`

Sync model: offline-first, last-write-wins by `updatedAt`, tombstones via `deletedAt`. Server stores canonical per-user task rows; clients push local changes and pull since last cursor.

Task ids are scoped per user: the primary key of `tasks` is `(user_id, id)`, so two accounts can each hold a task with the same id and neither sees the other's copy. `GET`/`PUT`/`DELETE /v1/tasks/:id` return 404 for an id owned by another user. Existing databases keyed by `id` alone are rebuilt in place on startup with all rows preserved.

## Security notes

- Keep behind Caddy/TLS.
- Registration is open by design; per-user API keys isolate data, and bootstrap is rate-limited per IP.
- API keys are stored as SHA-256 hashes; raw key shown once.
- SQLite WAL; backup the db file regularly.
