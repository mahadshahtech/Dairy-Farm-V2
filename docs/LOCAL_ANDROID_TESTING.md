# Local Android Device Testing (RC1)

Prepare DairyFarm for a **physical Android phone** on the same Wi-Fi as the Windows development PC.  
This does **not** authorize production deployment.

---

## Architecture

```
[Phone on Wi-Fi] --HTTP--> [Windows LAN IP :3010] --> [Node API] --> [PostgreSQL on localhost]
```

- Backend listens on `0.0.0.0:3010` in development (`HOST=0.0.0.0`).
- PostgreSQL stays on `127.0.0.1` — only the API process connects to it.
- Debug APK uses a **LAN** `apiBaseUrl`. Release builds **reject** `http://` API bases.

---

## 1. Find the Windows LAN IP

```powershell
Get-NetIPAddress -AddressFamily IPv4 |
  Where-Object { $_.IPAddress -notlike '127.*' -and $_.InterfaceAlias -match 'Wi-Fi|Ethernet' } |
  Select-Object IPAddress, InterfaceAlias
```

Use the Wi-Fi address (example only): `192.168.100.108`.  
Do **not** use the WSL `vEthernet` address for phone traffic.

---

## 2. Start the backend (Windows)

```powershell
cd "D:\Projects\DairyFarm V2\backend"
# Ensure .env has:
#   NODE_ENV=development
#   HOST=0.0.0.0
#   PORT=3010
#   DATABASE_URL=postgresql://...@127.0.0.1:5432/dairyfarm_dev
npm run db:migrate
npm run dev
```

Smoke from the PC:

```powershell
Invoke-WebRequest http://127.0.0.1:3010/live
Invoke-WebRequest http://192.168.x.x:3010/live   # replace with your LAN IP
```

Confirm `.env` uses **development** secrets only. Never point a phone debug build at production credentials.

---

## 3. Windows Firewall

Allow inbound TCP **3010** on Private networks:

```powershell
# Run elevated PowerShell once
New-NetFirewallRule -DisplayName "DairyFarm API Dev 3010" `
  -Direction Inbound -Protocol TCP -LocalPort 3010 `
  -Action Allow -Profile Private
```

If the phone still cannot connect: temporarily disable third-party antivirus firewall for the test, or create an equivalent allow rule.

---

## 4. Configure the Android debug API base

**Do not hardcode a LAN IP into release.** Options (debug only):

### A. One-off Gradle property (recommended)

```powershell
cd "D:\Projects\DairyFarm V2\android"
.\gradlew.bat :app:assembleDebug -PapiBaseUrl=http://192.168.x.x:3010/
```

### B. Environment variable

```powershell
$env:DAIRYFARM_API_BASE_URL = "http://192.168.x.x:3010/"
.\gradlew.bat :app:assembleDebug
```

### C. `android/local.properties` (gitignored)

```properties
dairyfarm.apiBaseUrl=http://192.168.x.x:3010/
```

See `android/local.properties.example`.

Emulator default (if none of the above): `http://10.0.2.2:3010/`.

---

## 5. Cleartext HTTP (debug only)

| Build | Network security |
|-------|------------------|
| **debug** | `src/debug/res/xml/network_security_config.xml` — cleartext allowed |
| **release** | `src/release/res/xml/network_security_config.xml` — HTTPS only |

Release `apiBaseUrl` must start with `https://` or the Gradle build fails.

---

## 6. Install the debug APK

```powershell
cd "D:\Projects\DairyFarm V2\android"
.\gradlew.bat :app:assembleDebug -PapiBaseUrl=http://192.168.x.x:3010/

# Add platform-tools to PATH, or use full path:
#   $env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe
adb devices
adb install -r ".\app\build\outputs\apk\debug\app-debug.apk"
```

Package id: `com.dairyfarm.app.debug`.

Enable **USB debugging** on the phone. Prefer USB install; Wi-Fi ADB is optional.

---

## 7. Secrets check

| Item | Rule |
|------|------|
| `backend/.env` | Local / gitignored — never commit |
| JWT secrets | Dev placeholders OK only when `NODE_ENV=development` |
| Production DB URL | Do not use for phone RC testing |
| Keystore passwords | Not required for debug APK |
| LAN IP in release | Forbidden (Gradle HTTPS check) |

---

## 8. Acceptance checklist

Use `docs/RC1_ANDROID_ACCEPTANCE_CHECKLIST.md`. Mark each row only after observing it on the device. If no device is connected, status is **BLOCKED**.
