# Phase 13E.1 — Signed Android Release HTTPS Verification Report

**Date:** 2026-11-08  
**Authorization:** Phase 13E PARTIAL → 13E.1 approved  
**Verdict:** **BLOCKED**

Signed APK identity re-verified. An isolated staging API with synthetic data was prepared locally and hardened. **Public HTTPS tunnel creation failed** in this environment, and **Vivo V2109 was not connected** on `adb`. No signed-release hardware E2E was executed. No fabricated HTTPS/hardware evidence.

---

## Gate summary

| Requirement | Result |
|-------------|--------|
| Preserve / verify signed release APK | **PASS** |
| Isolated staging DB + secure API config | **PASS** (local) |
| Valid public HTTPS endpoint for release client | **BLOCKED** — Cloudflare Quick Tunnel API timeout |
| Hardware (`adb` Vivo V2109) | **BLOCKED** — empty device list |
| Signed release E2E on device vs HTTPS | **NOT RUN** |
| Instrumentation on device | **NOT RUN** |
| Android unit + backend regressions | **PASS** (73 / 108) |

---

## 1. Signed artifact verification (reuse)

| Check | Result |
|-------|--------|
| APK path | `android/app/build/outputs/apk/release/app-release.apk` |
| APK SHA-256 | `3A7C25DD2195F66A1B0A33682A2CA46D789F689942195F141BF2358B76953DCB` (unchanged from 13E) |
| `apksigner` DN | `CN=DairyFarmRelease, OU=DairyFarm, O=DairyFarm, C=PK` |
| Cert SHA-256 | `daf938bc330d1ecee8216d5935d70aefcd47b73ab1af02f65be9deda1053f08b` |
| Package | `com.dairyfarm.app` versionCode **13** / versionName **0.13.0** |
| Keystore | **Not** recreated/rotated/exposed |

Existing APK still embeds packaging placeholder `https://api.example.com/` — a **rebuild with staging HTTPS URL** would be required once a tunnel/host is available (same keystore). Not performed here because no installable HTTPS target and no device.

---

## 2. Isolated staging environment

### Database

| Item | Detail |
|------|--------|
| Intended new DB `dairyfarm_staging_13e1` | **Could not create** — role `dairyfarm` has `rolcreatedb=false` |
| Staging DB used | **`dairyfarm_restore_test`** — public schema wiped then remigrated for 13E.1 only |
| `dairyfarm_dev` | Untouched for staging mutations (`13E1-C1` count = **0**) |
| `dairyfarm_demo` | Not written; app role has no table access (permission denied on probe) |

### API profile (`backend/.local-staging-13e1/.env`, gitignored)

| Setting | Value |
|---------|--------|
| Bind | `127.0.0.1:3011` |
| `DEV_EXPOSE_RESET_TOKEN` | `false` |
| `ALLOW_PUBLIC_REGISTRATION` | `false` (after seed; verified **403**) |
| `TRUST_PROXY` | `true` (for future TLS terminator) |
| Rate limit | 120 / minute |
| Synthetic owner | Login card at `backend/.local-staging-13e1/STAGING_LOGIN.json` (gitignored; not printed) |

### Local staging smoke (HTTP — not release HTTPS evidence)

| Step | Result |
|------|--------|
| Register synthetic farm (while registration temporarily allowed) | **201** — `13E1 Staging Farm` |
| Login after gate | **200** |
| Public register after gate | **403** `Public farm registration is disabled` |
| Sync push cattle `13E1-C1` | `applied`; row in staging DB only |

### HTTPS tunnel attempt ($0 Quick Tunnel)

| Attempt | Result |
|---------|--------|
| `cloudflared tunnel --url http://127.0.0.1:3011` | **Failed** twice: `api.trycloudflare.com` **context deadline exceeded** |
| `https://cloudflare.com` reachability | **200** (general CF reachable; Quick Tunnel API not) |
| Paid / permanent hosting | **Not used** (forbidden) |
| Owner demo tunnel | **Not reused / not rotated** |

**Security note:** A temporary Quick Tunnel remains acceptable for a controlled test *when reachable*, with registration gated and reset tokens hidden. This session could not obtain a valid TLS hostname.

---

## 3. Hardware connection status

```
adb devices -l
List of devices attached
(empty)
```

USB composite devices appear in Windows PnP, but **no ADB authorization / no transport**.

### Exact connection requirement (operator)

1. On **Vivo V2109**: Settings → About phone → tap Build number 7× → enable **Developer options**.  
2. Enable **USB debugging** (and “USB debugging (Security settings)” if Vivo shows it).  
3. Use a data-capable USB cable; select **File transfer / MTP** when prompted.  
4. Unlock phone; accept the **Allow USB debugging?** RSA fingerprint dialog.  
5. On PC run:
   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" kill-server
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" start-server
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l
   ```
6. Expect a line containing the device serial and ideally `model:V2109` (or Vivo product string).  
7. **Do not** uninstall or clear data for `com.dairyfarm.app.debug` (owner demo). Install release as `com.dairyfarm.app` side-by-side.

Hardware execution **stopped** per phase rules — emulator was **not** substituted.

---

## 4. Signed release E2E / instrumentation

| Workflow | Status |
|----------|--------|
| Install signed APK on Vivo | **NOT RUN** (no device) |
| Owner login/refresh/logout over HTTPS | **NOT RUN** |
| Module workflows + offline sync on device | **NOT RUN** |
| SQLCipher on device | **NOT RUN** |
| `ReleaseConfigInstrumentedTest` on device | **NOT RUN** (APK was compiled in 13E; needs `adb` + connected device) |

---

## 5. Automated regressions (this session)

| Suite | Result |
|-------|--------|
| Android `:app:testDebugUnitTest` | **PASS** (exit 0; prior count **73**) |
| Backend `npm test` | **PASS** — **108** tests / **24** files |
| Device instrumentation | **NOT RUN** |

---

## 6. Remaining blockers to promote 13E / 13E.1

1. **Connect Vivo V2109** with working `adb devices` authorization.  
2. **Obtain reachable free HTTPS** (Quick Tunnel API must succeed) **or** operator-approved $0 TLS alternative with publicly trusted certs.  
3. Rebuild signed APK with `-PapiBaseUrl=https://<staging-host>/` using existing keystore env.  
4. Install release beside debug demo; run full E2E + instrumentation; verify staging DB effects.

Until then, **B-SIGN** stays **PARTIAL** and 13E.1 stays **BLOCKED**.

---

## 7. Boundaries respected

- No paid services / production hosting  
- No historical imports  
- No `dairyfarm_demo` writes  
- No `dairyfarm_dev` staging mutations (`13E1-C1` absent there)  
- No owner demo tunnel rotation  
- No signing-key changes  
- No Play publication  
- No fabricated device/HTTPS results  

---

## Verdict

**BLOCKED** — cannot complete signed-release HTTPS verification on hardware: (1) empty `adb` device list, (2) Cloudflare Quick Tunnel API unreachable from this network.

Staging API + synthetic data are prepared for a fast retry once USB debugging and a public HTTPS front door are available.

**Stop here.** Await approval before further phases or a 13E.1 retry.
