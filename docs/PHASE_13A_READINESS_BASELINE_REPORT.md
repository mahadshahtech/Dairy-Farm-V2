# Phase 13A — Production Truth & Readiness Baseline Report

**Date:** 2026-11-07  
**Authorization:** Phase 13A approved  
**Verdict:** **PASS**

Phase 13A clears documentation drift on SQLCipher, proves isolated PostgreSQL restore (L-05), and records honest local vs remote CI evidence. Demo tunnel was **not** rotated; production keystore was **not** touched; no web/PWA work; no hosting purchase.

---

## PASS gate checklist

| # | Criterion | Result |
|---|-----------|--------|
| 1 | Encryption documentation matches verified implementation | **PASS** |
| 2 | Isolated PostgreSQL restore successfully demonstrated | **PASS** |
| 3 | Backend and Android local checks pass | **PASS** |
| 4 | CI status reported accurately with evidence | **PASS** (local PASS; remote **NOT TESTED**) |
| 5 | Demo + production signing assets preserved | **PASS** |

---

## Task 1 — SQLCipher / security docs

### Code verification

| Item | Finding |
|------|---------|
| Integration | `FarmDatabaseManager` opens Room with `net.zetetic.database.sqlcipher.SupportOpenHelperFactory` |
| Key management | `FarmDbPassphraseStore`: 32 random bytes → URL-safe Base64 in `EncryptedSharedPreferences` + AndroidX `MasterKey` |
| Migration | `PlaintextToSqlCipherMigrator` uses `sqlcipher_export`; failure restores plaintext; success removes plaintext after smoke check |
| Debug/release | Same manager path; **no** debug plaintext bypass found |
| Tests | `PlaintextToSqlCipherMigratorTest` covers header inspect only; native export proven historically on device (Phase 7) |
| Residual risks | Rooted/unlocked device + Keystore access; brief `.pre_sqlcipher` backup during migration; no external crypto audit |

### Docs updated

- `docs/SECURITY_AUDIT.md` — Room encryption **PASS** with residual risks; removed stale “plaintext / deferred” claim  
- `docs/RELEASE_READINESS.md` — encryption + restore refreshed  
- `docs/KNOWN_LIMITATIONS.md` — L-01 / L-05 cleared notes  
- `docs/ARCHITECTURE_DECISIONS.md` — Phase 13 web/PWA scope addendum  
- `docs/BACKUP_RECOVERY.md` — restore procedure + 13A evidence  
- `docs/DAIRYFARM_PRODUCTION_READINESS_CHECKLIST.md` — blocker register  

**Honest statement:** At-rest encryption for farm Room DBs **is shipped**. This is **not** a claim of complete encryption security against a compromised device profile.

---

## Task 2 — Isolated PostgreSQL restore (L-05)

### Approach

1. Source: `dairyfarm_dev` as role `dairyfarm` (`CREATEDB=false`).  
2. Target: pre-existing disposable `dairyfarm_restore_test` (name contains `restore`).  
3. Tooling: `scripts/verify-restore.ps1` (fixed for PowerShell-safe ASCII dashes; wipe now drops **public + drizzle** schemas).  
4. Never restored into `dairyfarm_dev` or `dairyfarm_demo`.

### Privileges

| Action | Role |
|--------|------|
| `CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm` | Superuser — **once** (already existed) |
| Dump + restore into target | App role `dairyfarm` |

Do **not** grant lasting `CREATEDB` to the app role for production posture.

### Evidence (2026-11-07)

| Check | Result |
|-------|--------|
| Script output | `RESTORE VERIFICATION: PASS` |
| Dump | ~16,059,953 bytes |
| Target counts | farms=1804 users=1938 milk_sales=438 cattle=252 expenses=220 mig=12 fks=104 |
| Source fingerprint | MD5 `d7c582cd3c7046b9eccb25e636884ae7` farms=1804 **unchanged** after |
| Demo fingerprint | `dairyfarm_demo` farms=1 users=1 cattle=5 **unchanged** before/after |
| Cleanup | Own dump removed by script; pre-created `dairyfarm_restore_test` left populated for inspection (safe to wipe next drill) |

### Recovery commands (operator)

See `docs/BACKUP_RECOVERY.md`. Short form:

```powershell
$env:DATABASE_URL = "<source>"
$env:TARGET_DATABASE_URL = "postgresql://dairyfarm:***@127.0.0.1:5432/dairyfarm_restore_test"
.\scripts\verify-restore.ps1 -AllowNonEmptyTarget -IUnderstandDestructive YES_WIPE_TARGET
```

---

## Task 3 — CI verification

### Workflow inspection

`.github/workflows/ci.yml` defines:

- **backend:** Postgres 16 service, migrate, `npm test -- --run`  
- **android:** JDK 17, `:app:testDebugUnitTest`, `:app:assembleDebug`  
- **secret-scan:** blocks tracked keystores/`.env`/private keys  

### Local evidence (this machine)

| Suite | Result | Evidence |
|-------|--------|----------|
| Backend Vitest | **PASS** | 22 files, **98** tests, exit 0 (~109s); log `backups/phase13a-backend-test.log` |
| Android unit tests | **PASS** | `:app:testDebugUnitTest --rerun-tasks` BUILD SUCCESSFUL (~6m); **71** tests, 0 failures/errors |
| Android `assembleDebug` | **PASS** | BUILD SUCCESSFUL (~10m) after Gradle home moved out of sandbox cache; log `backups/phase13a-android-build2.log` |

First Android attempt failed when the Gradle daemon disappeared under a sandbox `GRADLE_USER_HOME`; retry with `$env:USERPROFILE\.gradle` succeeded. **No checks were weakened.**

### Remote GitHub Actions

| Item | Result |
|------|--------|
| Query Actions via `gh` | **NOT TESTED** |
| Reason | Workspace path `D:\Projects\DairyFarm V2` is **not a git repository** (no `.git`) — `gh run list` cannot resolve a remote |

**Do not claim remote CI PASS.** Workflow definition exists; remote green run requires a git-hosted clone.

---

## Task 4 — Production blocker register

Authoritative table lives in `docs/DAIRYFARM_PRODUCTION_READINESS_CHECKLIST.md` § Blocker register.

**Cleared in 13A:** encryption doc truth (B-ENC), isolated restore (B-RESTORE/L-05), local CI (B-CI-LOCAL).

**Still open (not marked complete):** signed release E2E (B-SIGN), stable hosting (B-HOST), web (B-WEB), PWA (B-PWA), remote Actions (B-CI-REMOTE), email, privacy/deletion, offline stress, upload DR.

---

## Task 5 — Regression & preservation

| Asset | Status |
|-------|--------|
| Demo API `:3010` | **Already down** at 13A start (`LOCAL_API_FAIL`); **not** started/stopped by 13A |
| `cloudflared` | **Not running** at start/end; **not** rotated |
| `CURRENT_TUNNEL_URL.txt` | Still `https://burn-labeled-pregnant-send.trycloudflare.com` (file unchanged by 13A) |
| `dairyfarm_demo` | farms=1 users=1 cattle=5 unchanged |
| `dairyfarm_dev` | Fingerprint unchanged across restore drill |
| Historical import | **Not performed** |
| `D:\secure\dairyfarm-release.keystore` | Present; mtime **2026-10-29 23:40:33**; length 2702 — **untouched** |
| `android/keystore.properties` | Still absent (expected) |
| Android app source features | No product code changes; scripts/docs only (+ restore wipe fix) |

**Note:** Owner remote demo is **offline** until someone explicitly restarts Fastify + cloudflared (out of 13A scope; prior approval required to change tunnel).

---

## Files changed (13A)

| Path | Change |
|------|--------|
| `scripts/verify-restore.ps1` | ASCII-safe messages; wipe `public`+`drizzle`; treat leftover drizzle as non-empty |
| `scripts/backup-uploads.ps1` | ASCII-safe message |
| `docs/SECURITY_AUDIT.md` | Reconcile SQLCipher |
| `docs/BACKUP_RECOVERY.md` | 13A PASS evidence + privileges |
| `docs/RELEASE_READINESS.md` | Refresh gates |
| `docs/KNOWN_LIMITATIONS.md` | L-01/L-05 |
| `docs/ARCHITECTURE_DECISIONS.md` | Web/PWA addendum |
| `docs/DAIRYFARM_PRODUCTION_READINESS_CHECKLIST.md` | Blocker register |
| `docs/PHASE_13A_READINESS_BASELINE_REPORT.md` | This report |

---

## Recommended next phase

**Phase 13B — Backend web-readiness** (JWT audience/CORS/session + thin REST writes), after explicit approval.

Optional ops (not 13A): restart owner demo API/tunnel if the owner needs remote access again — **separate approval**.
