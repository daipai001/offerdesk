param(
    [string]$Mysql = 'mysql',
    [string]$HostName = '127.0.0.1',
    [int]$Port = 3306,
    [string]$User = 'root',
    [string]$Password = '',
    [string]$Database = 'offerdesk',
    [switch]$Baseline,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$migrationsDir = Join-Path $repoRoot 'docs/migrations'
if (-not (Test-Path $migrationsDir)) {
    throw "Migration directory not found: $migrationsDir"
}

$mysqlArgs = @(
    "--host=$HostName",
    "--port=$Port",
    "--user=$User",
    "--password=$Password",
    '--default-character-set=utf8mb4'
)

function Invoke-Mysql([string]$sql) {
    if ($DryRun) {
        Write-Host "[dry-run] $sql"
        return
    }
    $sql | & $Mysql @mysqlArgs
    if ($LASTEXITCODE -ne 0) {
        throw "mysql exited with code $LASTEXITCODE"
    }
}

function Invoke-MysqlFile([string]$path) {
    if ($DryRun) {
        Write-Host "[dry-run] apply $path"
        return
    }
    Get-Content -Raw -Encoding UTF8 $path | & $Mysql @mysqlArgs $Database
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to apply $path"
    }
}

Invoke-Mysql "CREATE DATABASE IF NOT EXISTS ``$Database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
Invoke-Mysql "USE ``$Database``; CREATE TABLE IF NOT EXISTS schema_migrations (filename VARCHAR(255) PRIMARY KEY, applied_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;"

$applied = @{}
$existing = @()
if (-not $DryRun) {
    $existing = & $Mysql @mysqlArgs $Database --batch --skip-column-names -e "SELECT filename FROM schema_migrations"
    if ($LASTEXITCODE -ne 0) {
        throw "Unable to read schema_migrations"
    }
}
foreach ($name in $existing) {
    if (-not [string]::IsNullOrWhiteSpace($name)) {
        $applied[$name.Trim()] = $true
    }
}

$files = Get-ChildItem $migrationsDir -Filter '*.sql' -File | Sort-Object Name
foreach ($file in $files) {
    if ($applied.ContainsKey($file.Name)) {
        Write-Host "skip  $($file.Name)"
        continue
    }
    if ($Baseline) {
        Write-Host "mark  $($file.Name)"
        Invoke-Mysql "INSERT INTO ``$Database``.schema_migrations (filename) VALUES ('$($file.Name)')"
        continue
    }
    Write-Host "apply $($file.Name)"
    Invoke-MysqlFile $file.FullName
    Invoke-Mysql "INSERT INTO ``$Database``.schema_migrations (filename) VALUES ('$($file.Name)')"
}

Write-Host 'Done.'
