# DairyFarm release keystore — storage & backup procedure

**Do not commit** the keystore or password file to Git.

## Primary storage (laptop)

| Item | Path |
|------|------|
| Folder | `D:\secure\` |
| ACL | `MAHAD\shahm` + `SYSTEM` only (Full control) |
| Keystore (after generation) | `D:\secure\dairyfarm-release.keystore` |
| Secrets file (after generation) | `D:\secure\dairyfarm-keystore-secrets.txt` |

## Emergency backup (USB — after you approve encryption)

1. Plug in the empty USB; note its drive letter (e.g. `E:`).
2. Prefer **BitLocker To Go** (Windows 11 Pro): unlock with a strong password; store the BitLocker recovery key in your password manager (separate from the keystore passwords).
3. Create folder on the unlocked USB, e.g. `E:\DairyFarm-keystore-vault\`.
4. Copy **both** files:
   - `dairyfarm-release.keystore`
   - `dairyfarm-keystore-secrets.txt`
5. Eject the USB safely; store it offline.

## Verify backup

On another session or after re-plug:

```powershell
# USB unlocked and letter known (example E:)
Get-FileHash D:\secure\dairyfarm-release.keystore -Algorithm SHA256
Get-FileHash E:\DairyFarm-keystore-vault\dairyfarm-release.keystore -Algorithm SHA256
# Hashes must match. Do not print secrets file contents.
```

## Recover if the laptop fails

1. Unlock the BitLocker USB with its password / recovery key.  
2. Copy both files to a new secure folder on the replacement PC.  
3. Set env vars from the secrets file (never commit them):

```powershell
$env:DAIRYFARM_STORE_FILE = "D:\secure\dairyfarm-release.keystore"
$env:DAIRYFARM_STORE_PASSWORD = "<from secrets file>"
$env:DAIRYFARM_KEY_ALIAS = "dairyfarm"
$env:DAIRYFARM_KEY_PASSWORD = "<from secrets file>"
```

4. Rebuild/sign release APKs with the **same** keystore (required for Play updates).

## What this does not do

- Does not generate the keystore until you explicitly approve.  
- Does not format or encrypt USB without your approval.  
- Does not touch `com.dairyfarm.app.debug` or farm databases.
