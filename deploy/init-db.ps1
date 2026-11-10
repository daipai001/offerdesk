param(
    [string]$Mysql = 'mysql',
    [string]$HostName = '127.0.0.1',
    [int]$Port = 3306,
    [string]$User = 'root',
    [string]$Password = '',
    [string]$Database = 'offerdesk',
    [string]$SchemaDir = (Join-Path $PSScriptRoot '..\docs'),
    [switch]$Baseline,
    [switch]$SkipCareerSeed
)

$ErrorActionPreference = 'Stop'

if ($Database -notmatch '^[A-Za-z0-9_]+$') {
    throw 'Database 名称只能包含字母、数字和下划线'
}
if (-not (Test-Path $SchemaDir)) {
    throw "Schema directory not found: $SchemaDir"
}

$baseSchema = Join-Path $SchemaDir 'schema-v1.8(1).sql'
$adminSchema = Join-Path $SchemaDir 'schema-v1.9-admin.sql'
$migrationScript = Join-Path $PSScriptRoot '..\backend\scripts\migrate.ps1'
foreach ($path in @($baseSchema, $adminSchema, $migrationScript)) {
    if (-not (Test-Path $path)) {
        throw "Required file not found: $path"
    }
}

$mysqlArgs = @(
    "--host=$HostName",
    "--port=$Port",
    "--user=$User",
    "--password=$Password",
    '--default-character-set=utf8mb4'
)

function Invoke-MysqlFile([string]$path) {
    if (-not (Test-Path $path)) {
        throw "SQL file not found: $path"
    }
    # 用文件重定向而不是 PowerShell 管道，避免 Windows 把 UTF-8 中文转成 ?。
    $env:MYSQL_PWD = $Password
    try {
        $process = Start-Process -FilePath $Mysql -ArgumentList @(
            "--host=$HostName",
            "--port=$Port",
            "--user=$User",
            '--default-character-set=utf8mb4',
            $Database
        ) -RedirectStandardInput $path -NoNewWindow -Wait -PassThru
        if ($process.ExitCode -ne 0) {
            throw "Failed to apply $path (mysql exit $($process.ExitCode))"
        }
    } finally {
        Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
    }
}

Write-Host "Creating database $Database if missing..."
& $Mysql @mysqlArgs -e "CREATE DATABASE IF NOT EXISTS ``$Database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
if ($LASTEXITCODE -ne 0) {
    throw "Failed to create database $Database"
}

$usersTable = (& $Mysql @mysqlArgs '--database=mysql' '--batch' '--skip-column-names' -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Database' AND table_name='users';").Trim()
if ($LASTEXITCODE -ne 0) {
    throw 'Failed to inspect database schema'
}

$fresh = $usersTable -eq '0'
if ($fresh) {
    Write-Host 'Fresh database detected. Applying base schema...'
    Invoke-MysqlFile $baseSchema
    Invoke-MysqlFile $adminSchema
} else {
    Write-Host 'Existing database detected. Skipping base schema.'
}

$migrateParams = @{
    Mysql = $Mysql
    HostName = $HostName
    Port = $Port
    User = $User
    Password = $Password
    Database = $Database
}
if ($Baseline) {
    $migrateParams.Baseline = $true
}
& $migrationScript @migrateParams
if ($LASTEXITCODE -ne 0) {
    throw 'Database migration failed'
}

if ($fresh -and -not $SkipCareerSeed) {
    $manualDir = Join-Path $SchemaDir 'migrations\manual'
    if (Test-Path $manualDir) {
        Write-Host 'Seeding career baseline data...'
        foreach ($seed in @(
            'seed-career-families.sql',
            'seed-career-baseline.sql',
            'seed-career-expanded-directions.sql',
            'seed-career-alias-fixes.sql',
            'seed-match-aliases.sql'
        )) {
            $seedPath = Join-Path $manualDir $seed
            if (Test-Path $seedPath) {
                Write-Host "seed  $seed"
                Invoke-MysqlFile $seedPath
            }
        }
    }
}

$fkCount = (& $Mysql @mysqlArgs $Database --batch --skip-column-names -e "SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS WHERE CONSTRAINT_SCHEMA='$Database';").Trim()
if ($LASTEXITCODE -ne 0) {
    throw 'Failed to inspect physical foreign keys'
}
if ($fkCount -ne '0') {
    throw "Physical foreign keys remain: $fkCount (expected 0)"
}
Write-Host 'Physical foreign keys: 0'

Write-Host 'Database initialization complete.'
