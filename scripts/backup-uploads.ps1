# Copy cattle photos + expense receipts to a dated backup folder.
param(
    [string]$UploadRoot = $(Join-Path (Get-Location) "backend\uploads"),
    [string]$BackupDir = $(if ($env:BACKUP_DIR) { $env:BACKUP_DIR } else { Join-Path (Get-Location) "backups" })
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path $UploadRoot)) {
    Write-Host "No uploads directory at $UploadRoot -- nothing to copy."
    exit 0
}

$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
$dest = Join-Path $BackupDir "uploads_$stamp"
New-Item -ItemType Directory -Force -Path $dest | Out-Null
Copy-Item -Path (Join-Path $UploadRoot "*") -Destination $dest -Recurse -Force
Write-Host "Uploads copied to $dest"
Write-Host "Encrypt this folder at rest. Do not sync unencrypted attachments to public cloud shares."
