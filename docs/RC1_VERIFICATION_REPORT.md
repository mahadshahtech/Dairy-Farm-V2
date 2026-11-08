# RC1 Verification Report — DairyFarm V2

**Date:** 2026-10-24  
**Scope:** Release Candidate 1 — device-test preparation + critical blocker work  
**Not:** Phase 13, production deploy, or production-ready declaration  

---

## 1. Changes made

| Area | Change |
|------|--------|
| Debug networking | `src/debug/res/xml/network_security_config.xml` — cleartext allowed for LAN/emulator |
| Release networking | `src/release/res/xml/network_security_config.xml` — HTTPS only; removed shared main cleartext config |
| Debug API URL | Resolves from `-PapiBaseUrl` → `DAIRYFARM_API_BASE_URL` → `local.properties` → emulator default |
| Release API URL | Must be `https://`; Gradle fails on `http://` |
| Signing | Env vars `DAIRYFARM_STORE_*` **or** gitignored `keystore.properties` |
| Restore scripts | Safer `scripts/verify-restore.ps1` + `backend/scripts/rc1-restore-verify.mjs` (refuse source==target; name must contain `restore`; empty-target check) |
| Docs | `LOCAL_ANDROID_TESTING.md`, `RC1_ANDROID_ACCEPTANCE_CHECKLIST.md`, this report; `ANDROID_RELEASE.md` / `.env.example` updated |
| Room encryption | Investigated; **not implemented** (see §6) |

No unrelated business features. No farm data reset.

---

## 2. Exact Windows commands

### Backend (LAN)

```powershell
cd "D:\Projects\DairyFarm V2\backend"
# .env: NODE_ENV=development, HOST=0.0.0.0, PORT=3010, local DATABASE_URL
npm run db:migrate
npm run dev
```

### LAN IP

```powershell
Get-NetIPAddress -AddressFamily IPv4 |
  Where-Object { $_.IPAddress -notlike '127.*' -and $_.InterfaceAlias -match 'Wi-Fi|Ethernet' } |
  Select-Object IPAddress, InterfaceAlias
```

(This PC’s Wi-Fi was observed as `192.168.100.108` during RC1 — verify each session.)

### Firewall

```powershell
New-NetFirewallRule -DisplayName "DairyFarm API Dev 3010" `
  -Direction Inbound -Protocol TCP -LocalPort 3010 -Action Allow -Profile Private
```

### Debug APK for phone

```powershell
cd "D:\Projects\DairyFarm V2\android"
.\gradlew.bat :app:assembleDebug -PapiBaseUrl=http://192.168.x.x:3010/
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r ".\app\build\outputs\apk\debug\app-debug.apk"
```

### Isolated restore (after superuser creates empty DB)

```powershell
# Once, as postgres superuser:
#   CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;
$env:Path = "C:\Program Files\PostgreSQL\17\bin;" + $env:Path
cd "D:\Projects\DairyFarm V2\backend"
# TARGET must differ from DATABASE_URL and name must contain "restore"
$env:TARGET_DATABASE_URL = "postgresql://dairyfarm:<pass>@127.0.0.1:5432/dairyfarm_restore_test"
node scripts/rc1-restore-verify.mjs
```

Full guide: `docs/LOCAL_ANDROID_TESTING.md`.

---

## 3. Android connection configuration

| Setting | Value |
|---------|--------|
| Backend bind | `HOST=0.0.0.0` (`.env.example`) |
| Postgres | Remains `127.0.0.1` for the API process |
| Debug API | Configurable; **not** baked into release |
| Debug cleartext | Allowed (debug source set only) |
| Release cleartext | Denied |
| Production secrets | Not used; debug path uses local `.env` |

---

## 4. Device testing status

**BLOCKED**

```
adb devices
List of devices attached
(empty)
```

Acceptance checklist prepared: `docs/RC1_ANDROID_ACCEPTANCE_CHECKLIST.md`.  
**Manual testing was not claimed PASS.**

---

## 5. Restore test result

| Step | Result |
|------|--------|
| App role can connect | PASS |
| `CREATE DATABASE dairyfarm_restore_test` as app role | **FAIL** — `permission denied to create database` |
| `dairyfarm_restore_test` exists | **no** |
| Isolated restore executed | **BLOCKED** / **NOT PASS** |

Scripts refuse overwriting source and require a `*restore*` target name.  
**Restore is not marked PASS.**

Operator next step: create empty `dairyfarm_restore_test` as Postgres superuser, set `TARGET_DATABASE_URL`, re-run `node scripts/rc1-restore-verify.mjs`.

Backup encryption/retention: encrypt backup volumes (BitLocker/KMS); retain ≥14 daily dumps; keep prod/dev separate (`BACKUP_RECOVERY.md`).

---

## 6. Room encryption result

### Investigation

| Option | Notes |
|--------|--------|
| **Preferred** | `net.zetetic:sqlcipher-android` (Community, e.g. 4.19.x) + Room 2.7 `SupportOpenHelperFactory` |
| Deprecated | `android-database-sqlcipher` — avoid (16KB page / maintenance) |
| Key storage | Android Keystore / EncryptedSharedPreferences-derived passphrase per farm DB |
| Migration path | Standard approach: detect plaintext → `sqlcipher_export` / ATTACH copy → atomic file swap; preserve outbox |

### Decision

**Not implemented in RC1.**

Reasons:

1. Non-destructive plaintext→SQLCipher migration must be verified on device/emulator with pending outbox rows; no device available this session.
2. Shipping encryption without a proven migration risks silent data loss (forbidden).
3. Robolectric unit tests do not adequately validate native SQLCipher.

### Residual risk (unchanged High)

Lost/stolen unlocked or rooted devices can read Room files in app-private storage. Mitigations remain: screen lock, wipe-on-logout, `allowBackup=false`, Keystore tokens.

See also `docs/SECURITY_AUDIT.md` / `KNOWN_LIMITATIONS.md` L-01.

---

## 7. Release signing readiness

| Item | Status |
|------|--------|
| Keystore creation docs | Ready (`ANDROID_RELEASE.md`) |
| Env-based credentials | Ready (`DAIRYFARM_STORE_*`) |
| File-based credentials | Ready (gitignored `keystore.properties`) |
| Debug vs release separation | Ready |
| R8 / ProGuard | Enabled on release; build PASS |
| Release HTTPS enforcement | Ready (Gradle `require`) |
| Signed APK/AAB produced this session | **No** — no operator keystore loaded |

Unsigned R8 APK still builds for pipeline smoke tests only.

---

## 8. Regression results

| Check | Result |
|-------|--------|
| Backend `npm run typecheck` | **PASS** |
| Backend `npm test` (63) | **PASS** |
| Sync / financial / E2E suites (included) | **PASS** |
| Android `:app:testDebugUnitTest` | **PASS** |
| `:app:assembleDebug` | **PASS** |
| `:app:assembleRelease` (R8, unsigned) | **PASS** |
| Farm data reset | Not performed |

---

## 9. Remaining blockers

| ID | Severity | Blocker |
|----|----------|---------|
| RC1-A | High | Physical/emulator acceptance checklist not executed |
| RC1-B | High | Isolated Postgres restore not executed (needs superuser-created target DB) |
| RC1-C | High | Room at-rest encryption still absent |
| RC1-D | Medium | Signed release artifact not produced (await keystore) |

---

## 10. Exact next actions for the developer

1. **Phone setup:** Note Wi-Fi IP → firewall rule → `npm run dev` with `HOST=0.0.0.0` → build debug APK with `-PapiBaseUrl=http://<LAN-IP>:3010/` → `adb install` → walk `RC1_ANDROID_ACCEPTANCE_CHECKLIST.md`.
2. **Restore:** As Postgres superuser: `CREATE DATABASE dairyfarm_restore_test OWNER <app_role>;` → set `TARGET_DATABASE_URL` → `node backend/scripts/rc1-restore-verify.mjs` → expect `RESTORE VERIFICATION: PASS`.
3. **Signing:** Create keystore offline → set `DAIRYFARM_STORE_*` → `assembleRelease` / `bundleRelease` with HTTPS API URL.
4. **Encryption (later cycle):** Implement sqlcipher-android + tested export migration on a throwaway device build; do not enable until migration tests PASS.
5. **Do not** declare production-ready or deploy without explicit approval after RC1-A/B (and preferably C/D) are cleared.

---

**RC1 preparation complete. Stopped for developer device testing and explicit further approval.**
