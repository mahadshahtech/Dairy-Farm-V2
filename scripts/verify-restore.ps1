# Isolated backup → restore verification for DairyFarm.
#
# SAFETY:
# - Never restores into the source DATABASE_URL.
# - Target must be explicitly provided (TARGET_DATABASE_URL) OR created with -AllowCreateDb.
# - Target database name must contain "restore" (e.g. dairyfarm_restore_test).
# - Target must be empty (no public tables) unless -AllowNonEmptyTarget is passed after confirmation string.
#
# Preferred (no CREATEDB needed):
#   1) As a superuser, once: CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;
#   2) $env:DATABASE_URL = "<dev or prod source>"
#   3) $env:TARGET_DATABASE_URL = "postgresql://dairyfarm:...@127.0.0.1:5432/dairyfarm_restore_test"
#   4) .\scripts\verify-restore.ps1
#
# Or dump an existing file:
#   .\scripts\verify-restore.ps1 -DumpFile .\backups\dairyfarm_YYYYMMDD_HHMMSS.sql

param(
    [string]$DatabaseUrl = $env:DATABASE_URL,
    [string]$TargetDatabaseUrl = $env:TARGET_DATABASE_URL,
    [string]$DumpFile = "",
    [string]$BackupDir = $(if ($env:BACKUP_DIR) { $env:BACKUP_DIR } else { Join-Path (Get-Location) "backups" }),
    [switch]$AllowCreateDb,
    [switch]$AllowNonEmptyTarget,
    [string]$IUnderstandDestructive = ""
)

$ErrorActionPreference = "Stop"

function Require-Cmd($name) {
    if (-not (Get-Command $name -ErrorAction SilentlyContinue)) {
        throw "$name not found on PATH"
    }
}

function Get-DbName([string]$Url) {
    if ($Url -notmatch '/([^/?]+)(\?|$)') {
        throw "Could not parse database name from URL"
    }
    return $Matches[1]
}

function Normalize-Url([string]$Url) {
    # Strip trailing slash for comparison; keep credentials opaque in logs.
    return $Url.TrimEnd('/')
}

Require-Cmd pg_dump
Require-Cmd psql

if (-not $TargetDatabaseUrl -and -not $AllowCreateDb) {
    Write-Host "RESTORE VERIFICATION: BLOCKED -- set TARGET_DATABASE_URL to an isolated DB whose name contains 'restore'."
    Write-Host "Example once (as postgres superuser): CREATE DATABASE dairyfarm_restore_test OWNER dairyfarm;"
    exit 2
}

if (-not $DumpFile) {
    if (-not $DatabaseUrl) {
        throw "DATABASE_URL is required when -DumpFile is not provided (source for fresh dump)"
    }
} else {
    if (-not (Test-Path $DumpFile)) {
        throw "Dump file not found: $DumpFile"
    }
}

New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
$createdDbName = $null
$dbHost = $null
$port = $null
$user = $null
$pass = $null
$ownDump = $false

if (-not $DumpFile) {
    $DumpFile = Join-Path $BackupDir "verify_$stamp.sql"
    $ownDump = $true
    Write-Host "1) Dumping source database..."
    & pg_dump --dbname=$DatabaseUrl --no-owner --format=plain --file=$DumpFile
    if ($LASTEXITCODE -ne 0) { throw "pg_dump failed" }
    Write-Host "   Dump written (size $((Get-Item $DumpFile).Length) bytes)"
} else {
    Write-Host "1) Using existing dump: $DumpFile"
}

if (-not $TargetDatabaseUrl) {
    Require-Cmd createdb
    Require-Cmd dropdb
    if ($DatabaseUrl -notmatch '^(postgres(?:ql)?://)([^:/]+):([^@]+)@([^:/]+):(\d+)/([^?]+)') {
        throw "Could not parse DATABASE_URL for createdb"
    }
    $scheme = $Matches[1]
    $user = $Matches[2]
    $pass = $Matches[3]
    $dbHost = $Matches[4]
    $port = $Matches[5]
    $createdDbName = "dairyfarm_restore_verify_$stamp"
    $TargetDatabaseUrl = "${scheme}${user}:${pass}@${dbHost}:${port}/$createdDbName"
    Write-Host "2) Creating isolated database $createdDbName..."
    $env:PGPASSWORD = $pass
    & createdb -h $dbHost -p $port -U $user $createdDbName
    if ($LASTEXITCODE -ne 0) { throw "createdb failed -- grant CREATEDB or set TARGET_DATABASE_URL" }
} else {
    Write-Host "2) Using pre-created TARGET_DATABASE_URL"
}

$sourceNorm = if ($DatabaseUrl) { Normalize-Url $DatabaseUrl } else { "" }
$targetNorm = Normalize-Url $TargetDatabaseUrl
if ($sourceNorm -and ($sourceNorm -eq $targetNorm)) {
    throw "REFUSED: TARGET_DATABASE_URL must not equal DATABASE_URL (would overwrite source)."
}

$targetName = Get-DbName $TargetDatabaseUrl
if ($targetName -notmatch 'restore') {
    throw "REFUSED: target database name '$targetName' must contain 'restore' (e.g. dairyfarm_restore_test)."
}

Write-Host "3) Validating target is empty..."
$tableCount = & psql --dbname=$TargetDatabaseUrl -t -A -c "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public';"
if ($LASTEXITCODE -ne 0) { throw "Could not query target database -- check TARGET_DATABASE_URL credentials" }
$tableCount = $tableCount.Trim()
$drizzleExists = (& psql --dbname=$TargetDatabaseUrl -t -A -c "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'drizzle';").Trim()
Write-Host "   public tables = $tableCount ; drizzle schema present = $drizzleExists"
$needsWipe = ([int]$tableCount -gt 0) -or ([int]$drizzleExists -gt 0)
if ($needsWipe) {
    if (-not $AllowNonEmptyTarget -or $IUnderstandDestructive -ne "YES_WIPE_TARGET") {
        throw "REFUSED: target has $tableCount public tables and drizzle=$drizzleExists. Drop/recreate empty dairyfarm_restore_test, or pass -AllowNonEmptyTarget -IUnderstandDestructive YES_WIPE_TARGET (drops public + drizzle schemas)."
    }
    Write-Host "   Wiping public + drizzle schemas on target (explicit confirmation received)..."
    # Drop drizzle too: pg_dump recreates it, and leaving it behind breaks ON_ERROR_STOP restores.
    $wipeSql = @"
DROP SCHEMA IF EXISTS public CASCADE;
DROP SCHEMA IF EXISTS drizzle CASCADE;
CREATE SCHEMA public;
GRANT ALL ON SCHEMA public TO CURRENT_USER;
GRANT ALL ON SCHEMA public TO public;
"@
    & psql --dbname=$TargetDatabaseUrl -v ON_ERROR_STOP=1 -c $wipeSql
    if ($LASTEXITCODE -ne 0) { throw "Failed to wipe target schema" }
}

try {
    Write-Host "4) Restoring into target..."
    & psql --dbname=$TargetDatabaseUrl -v ON_ERROR_STOP=1 -f $DumpFile
    if ($LASTEXITCODE -ne 0) { throw "psql restore failed" }

    Write-Host "5) Verification queries..."
    $farms = (& psql --dbname=$TargetDatabaseUrl -t -A -c "SELECT count(*) FROM farms;").Trim()
    $users = (& psql --dbname=$TargetDatabaseUrl -t -A -c "SELECT count(*) FROM users;").Trim()
    $sales = (& psql --dbname=$TargetDatabaseUrl -t -A -c "SELECT count(*) FROM milk_sales;").Trim()
    Write-Host "   farms=$farms users=$users milk_sales=$sales"
    if ($LASTEXITCODE -ne 0) { throw "verification query failed" }
    Write-Host "RESTORE VERIFICATION: PASS"
    Write-Host "Remember: encrypt backup volumes (BitLocker/KMS); retain >= 14 daily dumps; separate prod/dev."
}
finally {
    if ($createdDbName -and $dbHost -and $user) {
        Write-Host "6) Dropping disposable $createdDbName..."
        $env:PGPASSWORD = $pass
        & dropdb -h $dbHost -p $port -U $user --if-exists $createdDbName
    }
    if ($ownDump -and (Test-Path $DumpFile)) {
        Remove-Item $DumpFile -Force -ErrorAction SilentlyContinue
    }
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}
