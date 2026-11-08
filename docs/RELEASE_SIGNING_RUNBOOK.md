# Release Signing Runbook — DairyFarm V2

**Never commit** keystores, `keystore.properties` with real passwords, or env files containing signing secrets.

---

## Preferred: environment variables (CI / vault)

```powershell
# Create once, offline, outside the repo:
keytool -genkeypair -v `
  -keystore D:\secure\dairyfarm-release.keystore `
  -alias dairyfarm `
  -keyalg RSA -keysize 2048 -validity 10000 `
  -storetype PKCS12

# Back up the keystore + passwords to an encrypted vault / offline media.
# Losing this keystore permanently blocks Play Store updates for this app id.

$env:DAIRYFARM_STORE_FILE = "D:\secure\dairyfarm-release.keystore"
$env:DAIRYFARM_STORE_PASSWORD = "<store-password>"
$env:DAIRYFARM_KEY_ALIAS = "dairyfarm"
$env:DAIRYFARM_KEY_PASSWORD = "<key-password>"

cd "D:\Projects\DairyFarm V2\android"
.\gradlew.bat :app:assembleRelease -PapiBaseUrl=https://your.api.host/
.\gradlew.bat :app:bundleRelease -PapiBaseUrl=https://your.api.host/
```

Verify signature:

```powershell
$apk = ".\app\build\outputs\apk\release\app-release.apk"
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0\apksigner.bat" verify --print-certs $apk
# or:
jarsigner -verify -verbose -certs $apk
```

---

## Alternative: gitignored `android/keystore.properties`

```powershell
Copy-Item .\keystore.properties.example .\keystore.properties
# Edit storeFile (absolute path outside repo), storePassword, keyAlias, keyPassword
# Confirm android/keystore.properties is gitignored before saving secrets.
```

---

## Explicit approval required

Do **not** auto-generate a “temporary” production keystore in CI or agent sessions and treat it as the long-term Play identity. Creating the production keystore is an operator decision; back it up before first Play upload.

Debug builds (`com.dairyfarm.app.debug`) use the Android debug keystore and must not be confused with release identity (`com.dairyfarm.app`).

---

## Install signed release without wiping debug farm data

Release and debug use **different application IDs** (`.debug` suffix). Installing release does **not** replace the debug app or its SQLCipher database.

```powershell
adb install -r .\app\build\outputs\apk\release\app-release.apk
```

To preserve debug pilot data, leave `com.dairyfarm.app.debug` installed alongside release.
