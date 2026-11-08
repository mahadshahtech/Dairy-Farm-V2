# Phase 7 — Production Hardening Report

**Status:** Complete — stop here; do **not** deploy to production automatically.  
**Date:** 2026-10-29  
**Device:** Vivo V2109 (`15570475860001C`), `com.dairyfarm.app.debug`  
**Backend:** live `dairyfarm_dev` (PostgreSQL 17) + API v0.13.0  

Phase 6 device acceptance remains **PASS**. This phase hardens encryption, backup evidence, release gates, and security review. No farm data wipe / destructive DB reset was performed.

---

## Final recommendation

### **NO-GO for production deploy**

### **Conditional GO for continued pilot** (encrypted debug builds on controlled devices)

| Gate | Result |
|------|--------|
| Room SQLCipher + Keystore passphrase + in-place migration | **PASS** (device-proven) |
| PostgreSQL dump of existing DB | **PASS** |
| Isolated restore into separate test DB | **BLOCKED** (app role lacks `CREATEDB`; no postgres superuser password in this environment) |
| Release HTTPS enforcement | **PASS** |
| Signed release APK | **BLOCKED** (no operator keystore / `DAIRYFARM_STORE_*`) |
| Unsigned release assemble (R8) | **PASS** |
| Backend regression | **PASS** 63/63 |
| Android unit tests | **PASS** |
| Real-device release testing | **BLOCKED** (unsigned; no production HTTPS endpoint configured) |

---

## 1. Android database encryption

### Implemented

| Component | Path / behavior |
|-----------|-----------------|
| Dependency | `net.zetetic:sqlcipher-android:4.9.0` + `androidx.sqlite:sqlite:2.5.0` |
| Passphrase store | `FarmDbPassphraseStore` — per-farm URL-safe Base64 secret in Keystore-backed `EncryptedSharedPreferences` (`dairyfarm_secure_db_keys`) |
| Migrator | `PlaintextToSqlCipherMigrator` — detect `SQLite format 3` header → `sqlcipher_export` → smoke-open → atomic rename; **original retained until success** |
| Room wiring | `FarmDatabaseManager` — migrate then `SupportOpenHelperFactory(passphraseUtf8)` |
| Wipe hygiene | `wipeFarm` clears passphrase + `.pre_sqlcipher` / `.enc.tmp` leftovers |
| ProGuard | `-keep net.zetetic.**` |

### Migration evidence (device)

| Check | Result |
|-------|--------|
| Pre-migration header | `SQLite format 3` (**plaintext**) — `docs/visual-approval/phase7/before_migrate.db` |
| Post-migration header | Non-SQLite ciphertext bytes (`plaintext=False`) — `after_migrate.db` |
| App usable after migrate | **PASS** — home shows farm `MAHAD'S FARM` / `akora`, **1** active cattle, outstanding **PKR 1625**, open alerts (`p7_migrated_home.png`) |
| Restart after encryption | **PASS** — same metrics after force-stop (`p7_restart.png`) |
| Original deleted to “enable” encryption | **Not done** — migrator forbids destructive recreate; failed first attempt left plaintext intact |
| Offline UI after encrypt | App still opens cattle hub offline (`p7_offline.png`) |

### Unit tests

| Test | Result |
|------|--------|
| `PlaintextToSqlCipherMigratorTest` (header detection) | **PASS** |
| `RoomMigrationTest` (schema 1→5 non-destructive) | **PASS** |

Native `sqlcipher_export` is **not** claimed PASS under Robolectric (native lib); device evidence is required and was obtained.

---

## 2. PostgreSQL backup & restore

### Backup (existing development DB)

| Step | Result |
|------|--------|
| `node backend/scripts/phase7-dump-counts.mjs` | **PASS** |
| Dump artifact | `backups/dairyfarm_phase7_202610291738409.sql` (**9 899 342** bytes) |
| Live source counts | farms=1354, users=1465, farm_memberships=1465, customers=280, milk_sales=356, customer_payments=125, expenses=154, cattle=103, milk_productions=106, health_events=22 |
| Dump COPY row counts | **Match** source counts for all listed tables |

### Isolated restore

| Step | Result |
|------|--------|
| `node backend/scripts/try-create-restore-db.mjs` | **FAIL** — `permission denied to create database` as role `dairyfarm` |
| `dairyfarm_restore_test` exists | **no** |
| Restore into isolated DB | **BLOCKED** |
| Restore over original `dairyfarm_dev` | **Not attempted** (forbidden) |

**Operator unblock (once):** as PostgreSQL superuser:

```sql
CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;
```

Then:

```powershell
$env:Path = "C:\Program Files\PostgreSQL\17\bin;" + $env:Path
cd "D:\Projects\DairyFarm V2\backend"
$env:TARGET_DATABASE_URL = "postgresql://dairyfarm:<pass>@127.0.0.1:5432/dairyfarm_restore_test"
node scripts/rc1-restore-verify.mjs
```

Procedures remain documented in `docs/BACKUP_RECOVERY.md` and `scripts/verify-restore.ps1`.

---

## 3. Secure Android release

| Item | Result |
|------|--------|
| Signing config (env `DAIRYFARM_STORE_*` or gitignored `keystore.properties`) | **Ready** (docs in `ANDROID_RELEASE.md`) |
| Credentials present this session | **BLOCKED** — `DAIRYFARM_STORE_FILE` unset; `keystore.properties` absent |
| Signed APK/AAB produced | **BLOCKED** |
| `assembleRelease -PapiBaseUrl=http://…` | **PASS** (Gradle **fails** as required: “must use HTTPS”) |
| `assembleRelease -PapiBaseUrl=https://api.example.com/` | **PASS** → `app-release-unsigned.apk` (~24.3 MB, R8 + SQLCipher native) |
| Release `network_security_config` cleartext | **PASS** — `cleartextTrafficPermitted="false"` |
| Tokens / secrets committed | **PASS** — none committed |

---

## 4. Security & reliability review

| Area | Finding | Status |
|------|---------|--------|
| Auth tokens | `SecureTokenStore` EncryptedSharedPreferences + MasterKey AES256_GCM | **PASS** |
| DB passphrase | Separate Keystore-backed prefs; not derived from JWT | **PASS** |
| Farm isolation | JWT `farmId` + `requireActiveMembership` + query scoping (existing Phase 12) | **PASS** (backend tests) |
| RBAC | Owner/Manager/Employee + permission flags; phase9/11/12 tests | **PASS** |
| Sync reliability | Outbox + `IN_FLIGHT` reclaim (Phase 6); encryption does not wipe outbox | **PASS** (device restart + sync UI) |
| Production logs | OkHttp logging **NONE** on release; Pino redacts Authorization / passwords / refreshToken | **PASS** (code review) |
| `allowBackup` | `false` in manifest | **PASS** |
| Backup protection | Dump created under gitignored `backups/`; encrypt volume still operator duty | **PARTIAL** (L-06) |

---

## 5. Verification matrix

| Check | Result |
|-------|--------|
| Backend `npm test` | **PASS** — 17 files, **63/63** |
| Android `:app:testDebugUnitTest` (incl. migrator + RoomMigration) | **PASS** |
| `:app:assembleDebug` | **PASS** |
| `:app:assembleRelease` (HTTPS, unsigned) | **PASS** |
| Release HTTP URL rejected | **PASS** |
| Device plaintext→SQLCipher migration | **PASS** |
| Device restart after encryption | **PASS** |
| Isolated Postgres restore | **BLOCKED** |
| Signed release install / auth / workflows | **BLOCKED** |
| Destructive farm / DB reset | **Not performed** |

---

## 6. Remaining blockers

| ID | Severity | Blocker |
|----|----------|---------|
| P7-A | **High** | Isolated Postgres restore not executed (needs superuser `CREATE DATABASE dairyfarm_restore_test`) |
| P7-B | **High** | No release signing keystore in environment — cannot produce Play/sideload-signed artifact |
| P7-C | **High** | Release APK not installed against a real **HTTPS** production/staging API |
| P7-D | Medium | Backup volume encryption / offsite retention not verified in this session |
| P7-E | Low | Cattle directory UI automation flaky post-migrate (hub still shows **1 active cattle**; full tag list tap not re-captured) |

---

## 7. Completed security improvements (this phase)

1. SQLCipher at-rest encryption for farm-scoped Room DBs.  
2. Keystore-backed per-farm DB passphrases.  
3. Non-destructive plaintext→encrypted migration with rollback on failure.  
4. Fresh logical dump of `dairyfarm_dev` with count reconciliation.  
5. Confirmed release build refuses `http://` API bases.  
6. Updated `ANDROID_RELEASE.md` privacy disclosure + `KNOWN_LIMITATIONS` L-01.

---

## 8. Exact next actions (operator)

1. As Postgres superuser: create empty `dairyfarm_restore_test` → run `rc1-restore-verify.mjs` → attach PASS evidence.  
2. Create release keystore offline → set `DAIRYFARM_STORE_*` → `assembleRelease` / `bundleRelease` with real `https://` API.  
3. Sideload **signed** release APK; verify login, sync, cattle/milk/expense writes.  
4. Encrypt and retain `backups/dairyfarm_phase7_*.sql` off developer disk.  
5. Only then reconsider production GO.

---

**Phase 7 stopped for approval. No production deployment performed.**
