# Backup & Disaster Recovery — DairyFarm V2

**Date:** 2026-11-07 (Phase 13A refresh)  
**Phase:** 13A

---

## Objectives

| Metric | Target | Notes |
|--------|--------|-------|
| **RPO** | ≤ 24 hours (daily dumps); ≤ 1 hour if hourly schedule adopted | Logical `pg_dump` |
| **RTO** | ≤ 4 hours for DB restore to standby host | Assumes dumps + ops access; media restore separate |

Isolated restore was **PASS** in Phase 13A (see evidence below). Dump probe remains **PASS**. Upload restore and encrypted backup volume remain **NOT TESTED**.

---

## What to back up

1. **PostgreSQL** — all farms, memberships, financials, sync log, snapshots.
2. **`UPLOAD_ROOT`** — cattle photos + expense receipts (filesystem).
3. **Secrets** — JWT secrets, DB credentials, Android keystore (offline vault; never in Git).

Separate **production** and **development** databases and upload volumes. Never restore over `dairyfarm_dev`, `dairyfarm_demo`, or live production DBs during drills.

---

## Scripts (Windows / PowerShell)

| Script | Purpose |
|--------|---------|
| `scripts/backup-postgres.ps1` | `pg_dump` → `backups/dairyfarm_*.sql` (+ gzip if available); retention days |
| `scripts/restore-postgres.ps1` | Restore dump into `TARGET_DATABASE_URL` only |
| `scripts/backup-uploads.ps1` | Archive upload root |
| `scripts/verify-restore.ps1` | Dump + restore into isolated target; smoke counts |
| `backend/scripts/dump-probe.mjs` | Non-destructive dump size/smoke check |

### Privileges

| Role | Required for |
|------|----------------|
| App role (`dairyfarm`) | `pg_dump` source; `CONNECT` + restore into **pre-created** `dairyfarm_restore_test` (OWNER preferably `dairyfarm`) |
| Superuser (`postgres`) | **Once:** `CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;` — do **not** grant lasting `CREATEDB` to the app role for production posture |

### Daily backup (Task Scheduler example)

```powershell
$env:DATABASE_URL = "<production connection string>"
$env:BACKUP_DIR = "D:\secure\dairyfarm-backups"
$env:Path = "C:\Program Files\PostgreSQL\17\bin;" + $env:Path
Set-Location "D:\Projects\DairyFarm V2"
.\scripts\backup-postgres.ps1 -RetainDays 14
.\scripts\backup-uploads.ps1
```

Encrypt the backup volume (BitLocker / cloud KMS). Do not leave plaintext dumps on developer laptops.

### Restore (isolated drill)

```powershell
# Once as superuser (if DB missing):
#   CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;

$env:DATABASE_URL = "postgresql://dairyfarm:***@127.0.0.1:5432/dairyfarm_dev"   # SOURCE only
$env:TARGET_DATABASE_URL = "postgresql://dairyfarm:***@127.0.0.1:5432/dairyfarm_restore_test"
$env:BACKUP_DIR = "D:\Projects\DairyFarm V2\backups"
Set-Location "D:\Projects\DairyFarm V2"

# First run on a non-empty restore DB (or leftover drizzle schema):
.\scripts\verify-restore.ps1 -AllowNonEmptyTarget -IUnderstandDestructive YES_WIPE_TARGET

# Empty restore DB:
.\scripts\verify-restore.ps1
```

**Safety enforced by script:**

- Refuses target == source.
- Target name must contain `restore`.
- Non-empty target / leftover `drizzle` schema requires explicit wipe confirmation.
- Wipe drops `public` **and** `drizzle` (pg_dump recreates `drizzle`; leaving it breaks `ON_ERROR_STOP`).

---

## Migration compatibility

1. Restore dump into empty (or explicitly wiped) restore DB.
2. Prefer dumps taken **after** migrations match the release you are recovering to.
3. If recovering an older dump onto a newer app: restore, then `npm run db:migrate` from `backend` only on the **restore** database URL.
4. Never restore a prod dump into a shared demo/dev database.

---

## Phase 13A verification evidence (2026-11-07)

| Check | Result | Evidence |
|-------|--------|----------|
| `pg_dump` / `psql` on PATH | PASS | PostgreSQL client tools |
| Source | `dairyfarm_dev` via app role `dairyfarm` (`CREATEDB=false`) | Fingerprint farms MD5 `d7c582cd3c7046b9eccb25e636884ae7`, farms=1804 |
| Target | Pre-existing `dairyfarm_restore_test` | Wiped public+drizzle with confirmation |
| Dump size | ~16.1 MB | `backups/verify_*.sql` (ephemeral; script may delete own dump) |
| Restore | **PASS** | `RESTORE VERIFICATION: PASS` |
| Counts match source | **PASS** | farms=1804 users=1938 milk_sales=438 cattle=252 expenses=220 mig=12 fks=104 |
| Source unchanged after | **PASS** | Same farms MD5 + count |
| Demo unchanged | **PASS** | `dairyfarm_demo` farms=1 users=1 cattle=5 before and after |
| Encrypted backup storage | **NOT TESTED** | Operator (BitLocker/KMS) |
| Upload restore drill | **NOT TESTED** | Script present |

**Cleanup:** `verify-restore.ps1` only `dropdb`s databases **it** created via `-AllowCreateDb`. Pre-created `dairyfarm_restore_test` was left populated with the restored copy for inspection (disposable; safe to wipe on next drill).

---

## Alerting

Wire Task Scheduler / cron failure exit codes to email/SMS. Backup failure with silent success is unacceptable for production farms.
