# PostgreSQL logical backup for DairyFarm.
# Usage (PowerShell):
#   $env:DATABASE_URL = "postgresql://user:pass@host:5432/dairyfarm"
#   .\scripts\backup-postgres.ps1
# Optional: $env:BACKUP_DIR = "D:\backups\dairyfarm"

param(
    [string]$DatabaseUrl = $env:DATABASE_URL,
    [string]$BackupDir = $(if ($env:BACKUP_DIR) { $env:BACKUP_DIR } else { Join-Path (Get-Location) "backups" }),
    [int]$RetainDays = 14
)

$ErrorActionPreference = "Stop"

if (-not $DatabaseUrl) {
    throw "DATABASE_URL is required"
}

if (-not (Get-Command pg_dump -ErrorAction SilentlyContinue)) {
    throw "pg_dump not found on PATH. Install PostgreSQL client tools."
}

New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
$outFile = Join-Path $BackupDir "dairyfarm_$stamp.sql"

Write-Host "Writing backup to $outFile"
& pg_dump --dbname=$DatabaseUrl --no-owner --format=plain --file=$outFile
if ($LASTEXITCODE -ne 0) { throw "pg_dump failed with exit $LASTEXITCODE" }

# Optional gzip if available
if (Get-Command gzip -ErrorAction SilentlyContinue) {
    & gzip -f $outFile
    $outFile = "$outFile.gz"
}

# Retention
Get-ChildItem $BackupDir -Filter "dairyfarm_*" |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-1 * $RetainDays) } |
    Remove-Item -Force

Write-Host "Backup complete: $outFile"
Write-Host "RetainDays=$RetainDays. Encrypt at rest on the backup volume (BitLocker/cloud KMS)."
