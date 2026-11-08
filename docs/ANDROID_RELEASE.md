# Android Release — DairyFarm V2

**Application ID:** `com.dairyfarm.app`  
**Version:** `0.13.0` (versionCode `13`)  
**Debug ID suffix:** `.debug`

---

## Build variants

| Variant | Minify | Signing | API base default |
|---------|--------|---------|------------------|
| `debug` | No | Debug keystore | Emulator `http://10.0.2.2:3010/` or LAN via `-PapiBaseUrl` / `DAIRYFARM_API_BASE_URL` / `local.properties` |
| `release` | R8 + shrink | Env vars **or** `keystore.properties` | Must be `https://…` (Gradle refuses `http://`) |

```powershell
cd android
.\gradlew.bat :app:assembleRelease -PapiBaseUrl=https://your.api.host/
```

Cleartext HTTP is allowed only in **debug** (`src/debug/.../network_security_config.xml`). Release is HTTPS-only.

---

## Signing (do not commit secrets)

### Create keystore (once, offline)

```powershell
keytool -genkeypair -v -keystore D:\secure\dairyfarm-release.keystore -alias dairyfarm `
  -keyalg RSA -keysize 2048 -validity 10000
```

Store the keystore and passwords in a vault — never in Git.

### Option A — environment variables (preferred)

```powershell
$env:DAIRYFARM_STORE_FILE = "D:\secure\dairyfarm-release.keystore"
$env:DAIRYFARM_STORE_PASSWORD = "…"
$env:DAIRYFARM_KEY_ALIAS = "dairyfarm"
$env:DAIRYFARM_KEY_PASSWORD = "…"
.\gradlew.bat :app:assembleRelease -PapiBaseUrl=https://your.api.host/
.\gradlew.bat :app:bundleRelease -PapiBaseUrl=https://your.api.host/
```

### Option B — `android/keystore.properties` (gitignored)

Copy from `keystore.properties.example`. Point `storeFile` at a path outside the repo.

Without signing config, Gradle produces **`app-release-unsigned.apk`**. A debug APK is **not** a production release. Do not claim a signed release unless signing actually ran.

---

## Phase 12 / 13E build evidence

| Artifact | Status |
|----------|--------|
| `app/build/outputs/apk/debug/app-debug.apk` | **PASS** (debug) |
| `app/build/outputs/apk/release/app-release.apk` | **PASS** Phase 13E — **signed** with existing `dairyfarm` keystore (~24.7 MB); see `PHASE_13E_ANDROID_RELEASE_REPORT.md` |
| `app/build/outputs/bundle/release/app-release.aab` | **PASS** Phase 13E — signed AAB (~18.8 MB) |
| HTTPS hardware E2E | **NOT TESTED** (needs staging HTTPS + device) |

---

## Checklist before store / sideload production

- [ ] Production HTTPS `apiBaseUrl`
- [ ] Signed with release keystore; backup keystore offline
- [ ] App icon + splash verified on device
- [ ] Permissions: INTERNET, NETWORK_STATE, POST_NOTIFICATIONS only as needed
- [ ] FileProvider paths limited to exports / cattle photos
- [ ] Network security: no cleartext to production hosts
- [ ] Privacy disclosure reviewed with farm operator
- [ ] Release notes prepared
- [ ] ProGuard/R8 smoke: login, sync, PDF share

### Privacy disclosure draft (operator-facing)

DairyFarm stores farm operational data (customers, milk sales/payments, expenses, cattle, care records) on the device for offline use and syncs to your farm’s server. Session tokens and the farm Room database passphrase are stored using Android Keystore-backed encryption (`EncryptedSharedPreferences`). Farm-scoped Room database files are encrypted at rest with SQLCipher (plaintext installs are migrated in place via `sqlcipher_export` without deleting farm data). Cattle photos and receipts are stored privately on device and on the server upload volume. Cloud backups of the app are disabled (`allowBackup=false`). Protect devices with a screen lock.

### Release notes draft (0.13.0)

Phase 12 production hardening: stricter API security, health/readiness probes, backup scripts, R8 release builds, CI workflow, financial/E2E API lifecycle tests. No new business modules.

---

## Device install (debug APK) — Windows

```powershell
# Emulator API 10.0.2.2 → host :3010
adb install -r "D:\Projects\DairyFarm V2\android\app\build\outputs\apk\debug\app-debug.apk"

# Physical device: use LAN IP
.\gradlew.bat :app:assembleDebug -PapiBaseUrl=http://192.168.x.x:3010/
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Ensure phone and PC share a network; Windows Firewall must allow inbound TCP 3010.

**Device testing status for Phase 12:** **BLOCKED** (no emulator/physical run executed in this session — do not treat as PASS).
