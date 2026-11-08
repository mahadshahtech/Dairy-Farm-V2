# Deployment Guide — DairyFarm API (Phase 12)

**Version:** backend `0.13.0`  
**Runtime:** Node.js ≥ 20, PostgreSQL ≥ 14 (tested with 16/17)

---

## Architecture (production)

```
[Android apps] --HTTPS--> [Reverse proxy / TLS] --HTTP--> [Node Fastify :3010]
                                                      |
                                                      +--> [PostgreSQL]
                                                      +--> [UPLOAD_ROOT volume]
```

Terminate TLS at the proxy. Set `TRUST_PROXY=true` only when the proxy is trusted.

---

## Environment

Copy `backend/.env.example` → server `.env` (never commit).

| Variable | Production rule |
|----------|-----------------|
| `NODE_ENV` | `production` |
| `DATABASE_URL` | Remote Postgres (not localhost) |
| `JWT_ACCESS_SECRET` / `JWT_REFRESH_SECRET` | Distinct, ≥32 chars, not placeholders |
| `DEV_EXPOSE_RESET_TOKEN` | `false` (enforced) |
| `CORS_ORIGINS` | Empty or explicit origins (not `*`) |
| `UPLOAD_ROOT` | Persistent volume path |
| `TRUST_PROXY` | `true` behind TLS proxy |
| `CRON_SECRET` | Required for auto-close endpoint |
| `DB_POOL_MAX` | Tune per host (default 10) |
| `GLOBAL_RATE_LIMIT_*` | Defaults usually fine |

Generate secrets: `openssl rand -hex 32`

---

## Windows development commands

```powershell
cd "D:\Projects\DairyFarm V2\backend"
copy .env.example .env   # then edit
npm ci
npm run db:migrate
npm run typecheck
npm test -- --run
npm run dev              # http://127.0.0.1:3010
```

Android emulator API base defaults to `http://10.0.2.2:3010/`.

---

## Production deploy sequence

1. Provision Postgres + empty database; create role with DML (and migrate) rights.
2. Provision persistent disk for `UPLOAD_ROOT`.
3. Set production `.env`; confirm `node -e` / start fails closed if misconfigured.
4. `npm ci --omit=dev` && `npm run build` && `npm run db:migrate`
5. `npm start` (or systemd / PM2 / container) with SIGTERM graceful shutdown.
6. Proxy: HTTPS only; forward to `HOST:PORT`; health checks → `/live` (liveness), `/ready` (readiness).
7. Schedule `scripts/backup-postgres.ps1` + `backup-uploads.ps1`.
8. Create `dairyfarm_restore_test` and run restore verification once.
9. Point Android release `apiBaseUrl` at the HTTPS API.

### systemd sketch

```ini
[Service]
WorkingDirectory=/opt/dairyfarm/backend
EnvironmentFile=/opt/dairyfarm/backend/.env
ExecStart=/usr/bin/node dist/index.js
Restart=on-failure
```

---

## Health endpoints

| Path | Use |
|------|-----|
| `GET /live` | Process up |
| `GET /ready` | DB reachable |
| `GET /health` | Combined status + phase |
| `GET /` | Metadata (`phase: 12`, `version: 0.13.0`) |

---

## Migrations

Always migrate **before** or atomically with traffic cutover matching the release. Keep dump/restore drill aligned with migration version.

```powershell
cd backend
npm run db:migrate
```

---

## Cron / auto-close

`POST /v1/month-closing/process-auto-close`  
Headers: `Authorization: Bearer <Owner access token>` + `X-DairyFarm-Cron-Secret: <CRON_SECRET>`  
In production without `CRON_SECRET`, the route returns 503.

---

## Observability

- Pino JSON logs with redacted auth fields and request IDs.
- Do not log customer PII in custom log lines.
- Alert on `/ready` failures and backup job failures.
- Sync diagnostics: Android Sync Status screen + server rejection codes (`period_closed`, conflicts).

---

## Rollback

1. Stop API.
2. Restore previous DB dump to standby if schema incompatible (prefer forward-fix).
3. Redeploy previous `dist` artifact.
4. Restore `UPLOAD_ROOT` from matching backup if media diverged.
