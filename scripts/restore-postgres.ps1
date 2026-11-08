# Restore a DairyFarm pg_dump into a TARGET database (never overwrite prod blindly).
# Usage:
#   $env:TARGET_DATABASE_URL = "postgresql://user:pass@host:5432/dairyfarm_restore_test"
#   .\scripts\restore-postgres.ps1 -DumpFile .\backups\dairyfarm_YYYYMMDD_HHMMSS.sql

param(
    [Parameter(Mandatory = $true)][string]$DumpFile,
    [string]$TargetDatabaseUrl = $env:TARGET_DATABASE_URL
)

$ErrorActionPreference = "Stop"

if (-not $TargetDatabaseUrl) {
    throw "TARGET_DATABASE_URL is required (isolated restore database)"
}
if (-not (Test-Path $DumpFile)) {
    throw "Dump file not found: $DumpFile"
}
if (-not (Get-Command psql -ErrorAction SilentlyContinue)) {
    throw "psql not found on PATH"
}

Write-Host "Restoring $DumpFile into TARGET database..."
if ($DumpFile -like "*.gz") {
    if (-not (Get-Command gzip -ErrorAction SilentlyContinue)) {
        throw "gzip required to restore .gz dumps"
    }
    $tmp = [System.IO.Path]::GetTempFileName() + ".sql"
    & gzip -dc $DumpFile | Set-Content -Path $tmp -Encoding utf8
    & psql --dbname=$TargetDatabaseUrl -v ON_ERROR_STOP=1 -f $tmp
    Remove-Item $tmp -Force
} else {
    & psql --dbname=$TargetDatabaseUrl -v ON_ERROR_STOP=1 -f $DumpFile
}

if ($LASTEXITCODE -ne 0) { throw "Restore failed with exit $LASTEXITCODE" }
Write-Host "Restore finished. Verify with: SELECT count(*) FROM farms;"
