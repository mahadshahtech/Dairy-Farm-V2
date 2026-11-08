# Phase 8 — Final Release Blockers & Production Verification

**Status:** Complete — stop here; **do not deploy** automatically.  
**Date:** 2026-10-29  
**Prior:** Phase 7 Conditional GO for internal pilot; production remained NO-GO.

---

## Production recommendation

### **NO-GO for production deployment**

Two Phase 7 blockers remain open with evidence:

| Blocker | Status |
|---------|--------|
| Isolated Postgres restore verification | **BLOCKED** |
| Signed release APK + device verification | **BLOCKED** |

Internal pilot on **debug** (`com.dairyfarm.app.debug`) with SQLCipher may continue.

---

## Task 1 — PostgreSQL restore verification

### Role investigation

| Check | Result |
|-------|--------|
| Current app role | `dairyfarm` on `dairyfarm_dev` |
| `rolsuper` | **false** |
| `rolcreatedb` | **false** |
| Cluster CREATE privilege | **false** |
| Login roles visible | `dairyfarm` (app), `postgres` (superuser, `createdb=true`) |
| `pg_hba.conf` | `scram-sha-256` for local + `127.0.0.1` / `::1` |
| Connect as `postgres` without password | **FAIL** (`fe_sendauth: no password supplied`) |
| Privilege elevation of `dairyfarm` | **Not performed** (forbidden) |

Probe script: `backend/scripts/phase8-role-probe.mjs`.

### Existing databases (read-only inventory)

| Database | Owner | Notes |
|----------|-------|-------|
| `dairyfarm_dev` | `dairyfarm` | **Source — never restored into** |
| `dairyfarm_test` | `postgres` | Empty; `dairyfarm` can **CONNECT** |
| `dairyfarm`, others | `postgres` | Unrelated projects |

### Attempt: restore into empty `dairyfarm_test`

| Step | Result |
|------|--------|
| Connect as `dairyfarm` | **PASS** (`dairyfarm\|dairyfarm_test`) |
| Public tables before restore | **0** |
| Apply Phase 7 dump (`dairyfarm_phase7_202610291738409.sql`, 9 899 342 bytes) | **FAIL** — `permission denied for database dairyfarm_test` at `CREATE SCHEMA drizzle` |
| Conclusion | CONNECT without CREATE is insufficient; granting CREATE would elevate the app role on that DB — **not done** |

Script prepared for a successful run once a proper target exists: `backend/scripts/phase8-restore-verify.mjs` (refuses source==target; verifies counts, required tables, orphan FKs, financial sums).

### Isolated restore result

**BLOCKED** — administrator (`postgres`) password not available in this environment; app role cannot create or populate an isolated DB without new grants.

### Minimum manual steps (operator)

```powershell
# 1) As PostgreSQL superuser (once):
$env:Path = "C:\Program Files\PostgreSQL\17\bin;" + $env:Path
psql -U postgres -h 127.0.0.1 -p 5432 -d postgres -c "CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;"

# 2) Verify (never points TARGET at dairyfarm_dev):
cd "D:\Projects\DairyFarm V2\backend"
# DATABASE_URL already loads from .env as SOURCE
$env:TARGET_DATABASE_URL = "postgresql://dairyfarm:<app-password>@127.0.0.1:5432/dairyfarm_restore_test"
$env:DUMP_FILE = "D:\Projects\DairyFarm V2\backups\dairyfarm_phase7_202610291738409.sql"
# Clear scratch allow-list if set:
Remove-Item Env:ALLOW_SCRATCH_TARGET -ErrorAction SilentlyContinue
node scripts/phase8-restore-verify.mjs
# Expect: RESTORE VERIFICATION: PASS
```

Alternate: `.\scripts\verify-restore.ps1` with the same `TARGET_DATABASE_URL` (name must contain `restore`).

**Do not** `GRANT CREATEDB TO dairyfarm` for production posture. Prefer a dedicated empty DB owned by `dairyfarm`.

---

## Task 2 — Secure Android release signing

### Configuration audit

| Item | Status |
|------|--------|
| Gradle env signing (`DAIRYFARM_STORE_*`) | Wired in `android/app/build.gradle.kts` |
| File signing (`android/keystore.properties`) | Supported; **gitignored** (`**/*.keystore`, `**/*.jks`, `**/keystore.properties`) |
| Template | `android/keystore.properties.example` (placeholders only) |
| Credentials present this session | **None** — env unset; `keystore.properties` absent; no `.keystore`/`.jks` under scanned secure paths |
| Fabricated / auto-generated production keystore | **Not created** (requires explicit operator approval) |

### Signed APK build

**BLOCKED** — no valid signing credentials. Unsigned artifact from Phase 7 remains:

`android/app/build/outputs/apk/release/app-release-unsigned.apk` (~24.3 MB)

### Workflow documentation

Exact create / vault / build / verify / install steps: **`docs/RELEASE_SIGNING_RUNBOOK.md`**.

Note: release `applicationId` is `com.dairyfarm.app` (no `.debug` suffix). Installing a future signed release **does not** wipe the debug pilot DB under `com.dairyfarm.app.debug`.

### Device install of signed release

**BLOCKED** — no signed APK to install. Debug app left intact; farm data not deleted.

---

## Task 3 — Final security verification

### SQLCipher / encryption

| Check | Result | Evidence |
|-------|--------|----------|
| Three force-stop + relaunch cycles | **PASS** — home metrics stable (1 cattle, outstanding PKR 1625, alerts) | `docs/visual-approval/phase8/p8_relaunch.png` |
| DB header still non-plaintext | **PASS** (`header_plaintext False`, size 356352) | `phase8/db_after_relaunch.db` |
| Passphrase / Bearer / `db_pass_` in logcat | **PASS** — 0 hits | logcat scan |
| FATAL / encryption migration crash | **PASS** — 0 hits | logcat scan |
| Core navigation (Milk/Expenses/Home/Cattle/More) | **PASS** | `p8_nav.png` / More hub texts |

### HTTPS / release gates

| Check | Result |
|-------|--------|
| `assembleRelease -PapiBaseUrl=http://127.0.0.1:3010/` | **PASS** (Gradle fails: must use HTTPS) |
| Release cleartext XML | Unchanged — denied (Phase 7) |

### Auth / farm isolation

| Check | Result |
|-------|--------|
| Backend suite including isolation / RBAC / sync revocation | **PASS** — full `npm test` **63/63** (one Phase 10 test timed out once under load; **passed** on isolated re-run and on full re-run) |
| Android unit tests | **PASS** (`:app:testDebugUnitTest`) |

### Regression summary

| Suite | Result |
|-------|--------|
| Backend `npm test` | **PASS** 63/63 |
| Android unit tests | **PASS** |
| Release HTTP rejection | **PASS** |
| Signed release device E2E | **BLOCKED** |
| Isolated DB restore | **BLOCKED** |

---

## Remaining release risks

1. **No proven restore drill** — RPO/RTO claims cannot be signed off.  
2. **No production signing identity** — cannot ship Play/sideload release or verify release-channel SQLCipher + HTTPS login.  
3. **Pilot data lives only on debug package** — migrate operators carefully when release ships.  
4. **`dairyfarm_test` CONNECT-only** — misleading empty DB; do not assume restore works without CREATE.  
5. **Backup volume encryption / offsite** — still operator duty (Phase 7 L-06).  
6. **Occasional slow CI under load** — Phase 10 isolation test showed a 5s timeout once; treat as flake monitor, not a product defect.

---

## Deliverables created/updated this phase

| Path | Purpose |
|------|---------|
| `docs/PHASE_8_RELEASE_BLOCKERS_REPORT.md` | This report |
| `docs/RELEASE_SIGNING_RUNBOOK.md` | Operator signing steps |
| `backend/scripts/phase8-role-probe.mjs` | Role/capability probe |
| `backend/scripts/phase8-scratch-probe.mjs` | Scratch DB connectivity probe |
| `backend/scripts/phase8-restore-verify.mjs` | Isolated restore + count/FK/finance checks |

---

## Exact next actions for GO

1. Superuser: `CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;` → run `phase8-restore-verify.mjs` → attach **PASS**.  
2. Create and vault release keystore → set `DAIRYFARM_STORE_*` → `assembleRelease` with real `https://` API → `apksigner verify`.  
3. Install **signed** `com.dairyfarm.app` on device; verify login, sync, encrypted DB open, core writes.  
4. Re-evaluate production GO only after 1–3 are evidenced.

---

**Phase 8 stopped for approval. No production deployment performed.**
