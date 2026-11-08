# Android signed staging build (Phase 13F.2)

Use **after** the Render HTTPS hostname is live. Do not run until the staging URL is known.

## Preserve existing release artifacts

Before rebuilding, copy verified release outputs to a dated folder (example):

```powershell
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$dest = "D:\secure\dairyfarm-release-archive\$stamp"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
Copy-Item "android\app\build\outputs\apk\release\*" $dest -ErrorAction SilentlyContinue
Copy-Item "android\app\build\outputs\bundle\release\*" $dest -ErrorAction SilentlyContinue
```

Do **not** modify the permanent keystore under `D:\secure\`.

## Rebuild signed APK for staging

From `android/` (same applicationId + signing config):

```powershell
.\gradlew.bat :app:assembleRelease "-PapiBaseUrl=https://YOUR-SERVICE.onrender.com/"
```

Optional AAB:

```powershell
.\gradlew.bat :app:bundleRelease "-PapiBaseUrl=https://YOUR-SERVICE.onrender.com/"
```

Output remains under `android/app/build/outputs/…`. Archive the new staging candidate separately from production archives.

## Hardware E2E

Requires authorized Vivo V2109 on `adb`. If no device: mark **NOT TESTED** and keep Phase **13E.1 BLOCKED**.
