# Phase 13E — Android Production Release Hardening Report

**Date:** 2026-11-08  
**Authorization:** Phase 13E approved (13D PARTIAL only for missing physical iPhone Safari)  
**Verdict:** **PARTIAL**

Signed release APK and AAB were built with the **existing** permanent keystore; certificate identity matches. Production-like **HTTPS E2E on hardware** was **not** completed — no Vivo/device attached and no approved isolated HTTPS staging endpoint (localhost/LAN HTTP and demo-tunnel rotation are forbidden).

Keystore was **not** recreated, rotated, or exposed. Demo databases and the owner demo tunnel were not modified. No hosting purchase or production deploy. Phase 13F not started.

---

## Completion gate

| Requirement | Result |
|-------------|--------|
| Signed release built | **PASS** — `app-release.apk` + `app-release.aab` |
| Signing identity verified | **PASS** — APK signer SHA-256 matches keystore `dairyfarm` alias |
| Critical production-like HTTPS workflows on hardware | **BLOCKED / NOT TESTED** — no device; no staging HTTPS |

→ Overall **PARTIAL** (mandatory hardware HTTPS evidence missing).

---

## 1. Release configuration audit

| Item | Finding |
|------|---------|
| Application ID | `com.dairyfarm.app` (debug suffix `.debug`) |
| Version | `versionName` **0.13.0**, `versionCode` **13** |
| compileSdk / targetSdk / minSdk | **36 / 36 / 26** |
| Release minify | R8 + resource shrink enabled |
| ProGuard | `app/proguard-rules.pro` keeps Moshi/Retrofit/Hilt/Room/SQLCipher |
| Signing | Env vars from operator vault **or** gitignored `keystore.properties` |
| Keystore | `D:\secure\dairyfarm-release.keystore` (PKCS12; mtime 2026-10-29; **untouched**) |
| Keystore backup procedure | Documented in `KEYSTORE_BACKUP_PROCEDURE.md` (USB BitLocker guidance) |
| Release network | `src/release/.../network_security_config.xml` — `cleartextTrafficPermitted="false"` |
| Debug network | Cleartext allowed for emulator/LAN only |
| Release API URL rule | Gradle `require(https://…)` — refuses LAN `http://` |
| Logging | `HttpLoggingInterceptor` → **NONE** when `!BuildConfig.DEBUG` |
| Backup | `android:allowBackup="false"` |
| SQLCipher | `net.zetetic:sqlcipher-android:4.9.0` + `FarmDatabaseManager` / migrator |
| Embedded secrets in APK | No emulator `10.0.2.2` URL in release DEX; release BuildConfig uses HTTPS placeholder for this packaging run |

This packaging used `-PapiBaseUrl=https://api.example.com/` **for artifact verification only** — not a live farm API.

---

## 2. Signed artifacts

| Artifact | Path | Size | SHA-256 |
|----------|------|------|---------|
| APK | `android/app/build/outputs/apk/release/app-release.apk` | 24,669,157 | `3A7C25DD2195F66A1B0A33682A2CA46D789F689942195F141BF2358B76953DCB` |
| AAB | `android/app/build/outputs/bundle/release/app-release.aab` | 18,790,246 | `872120EDD205F62977B842FEB10B3E384F9AE4A7A31E7EE80D42F1E00E9339D5` |

### Signing identity

| Source | SHA-256 (cert) | DN |
|--------|----------------|-----|
| Keystore alias `dairyfarm` | `DA:F9:38:BC:33:0D:1E:CE:E8:21:6D:59:35:D7:0A:EF:CD:47:B7:3A:B1:AF:02:F6:5B:E9:DE:DA:10:53:F0:8B` | `CN=DairyFarmRelease, OU=DairyFarm, O=DairyFarm, C=PK` |
| `apksigner verify --print-certs` on APK | `daf938bc330d1ecee8216d5935d70aefcd47b73ab1af02f65be9deda1053f08b` | Same DN |

**Match:** yes.  
Keystore file SHA-256 (integrity): `F1DCAC9F00A9199F0D42EE593FC114A629970F431945EEA40E1726FEA939927A`  
Passwords were loaded from the operator vault file into process env for the build and **are not recorded here**.

### Package metadata (`aapt dump badging`)

- `package: name='com.dairyfarm.app' versionCode='13' versionName='0.13.0'`
- Permissions: INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS (+ WorkManager-related WAKE_LOCK / RECEIVE_BOOT_COMPLETED / FOREGROUND_SERVICE)
- No `debuggable` flag in badging output

---

## 3. Production-like HTTPS verification

| Check | Status |
|-------|--------|
| Isolated HTTPS staging / production API | **BLOCKED** — hosting not purchased (Phase 13F); no approved staging URL |
| Point release build at localhost / LAN HTTP | **Forbidden** by phase rules + Gradle HTTPS require |
| Use / rotate owner demo tunnel | **Forbidden** — not restarted or rotated |
| Login / refresh / sync / offline E2E on signed APK | **NOT TESTED** |

Local API `http://127.0.0.1:3010/health` was up for **backend regression only**, not for release client E2E.

---

## 4. Android hardware testing (Vivo V2109)

| Check | Status |
|-------|--------|
| `adb devices` | Empty — **no device connected** |
| Fresh install / upgrade / SQLCipher on device | **NOT TESTED** |
| Offline/online, process death, exports, permissions, rotation | **NOT TESTED** |
| Demo app data cleared/uninstalled | **Not done** (forbidden) |

---

## 5. Tests & instrumentation

| Suite | Result | Coverage note |
|-------|--------|---------------|
| Android `:app:testDebugUnitTest` | **73 tests, 0 failures** (23 suites) | Domain/money/finance, Room/outbox, SQLCipher migrator, sync rebase, **new** release cleartext policy tests |
| Android instrumentation | **Added** `ReleaseConfigInstrumentedTest` (package family + HTTPS `API_BASE_URL`); APK assembled | **NOT RUN** on device/emulator (none available) |
| Backend Vitest | **108 tests / 24 files PASS** | Auth, sync, finance integrity, REST façades, RBAC, month close |
| Lint vital (release) | Executed as part of `assembleRelease` | Build SUCCESSFUL |

### New test files

- `android/app/src/test/.../ReleaseNetworkPolicyUnitTest.kt`
- `android/app/src/androidTest/.../ReleaseConfigInstrumentedTest.kt`
- `androidTestImplementation` junit/runner/rules wired in `app/build.gradle.kts`

---

## 6. Google Play readiness (audit only — nothing published)

| Topic | Status / gap |
|-------|----------------|
| Target SDK 36 | Met |
| AAB produced | Yes (`app-release.aab`) |
| Play Console / paid developer account | **Not created** (forbidden this phase) |
| Store listing assets (feature graphic, screenshots) | **Gap** — not packaged for Play |
| Privacy policy URL | **Gap** — draft text in `ANDROID_RELEASE.md` only |
| Data safety form | **Gap** — not filed |
| Account / data deletion | **Gap** — still B-PRIV FAIL |
| Crash reporting (Play Vitals / Firebase) | **Gap** — strategy not selected |
| Closed testing track | **Gap** — needs Console + HTTPS backend |

---

## 7. Remaining blockers

1. **B-HOST** — stable HTTPS API for release `apiBaseUrl`  
2. **Signed release HTTPS E2E on hardware** (Vivo or equivalent)  
3. **B-PRIV** — published privacy + deletion procedure  
4. Play Console account + listing assets (only if store distribution is required)  
5. Optional: USB BitLocker keystore backup verification by operator  

---

## 8. Boundaries respected

- Production signing key **not** rotated/replaced/recreated  
- `dairyfarm_demo` / `dairyfarm_dev` data **not** modified  
- Owner demo tunnel **not** restarted/rotated  
- No historical imports · no hosting purchase · no production deploy · no Phase 13F  

---

## Verdict

**PARTIAL** — Release signing pipeline and R8 artifacts are proven; identity matches the permanent keystore. Phase 13E **PASS** remains blocked on production-like HTTPS + hardware E2E evidence.

**Stop here.** Await approval before Phase 13F.
