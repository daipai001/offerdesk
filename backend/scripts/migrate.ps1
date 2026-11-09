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
    # 历史迁移里有一条硬编码 USE offerdesk；初始化脚本支持自定义库名时要剥掉它。
    # 用文件重定向而不是 PowerShell 管道，避免 Windows 把 UTF-8 中文转成 ?。
    $content = (Get-Content -Raw -Encoding UTF8 $path) -replace '(?im)^\s*USE\s+offerdesk\s*;\s*$', ''
    $tempFile = [System.IO.Path]::GetTempFileName()
    try {
        [System.IO.File]::WriteAllText($tempFile, $content, (New-Object System.Text.UTF8Encoding($false)))
        $env:MYSQL_PWD = $Password
        try {
            $process = Start-Process -FilePath $Mysql -ArgumentList @(
                "--host=$HostName",
                "--port=$Port",
                "--user=$User",
                '--default-character-set=utf8mb4',
                $Database
            ) -RedirectStandardInput $tempFile -NoNewWindow -Wait -PassThru
            if ($process.ExitCode -ne 0) {
                throw "Failed to apply $path (mysql exit $($process.ExitCode))"
            }
        } finally {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        }
    } finally {
        Remove-Item $tempFile -Force -ErrorAction SilentlyContinue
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

function Get-MigrationSortKey([string]$name) {
    # 历史文件名中 multi-resume.sql 会和 multi-resume-import-target.sql 排反。
    # 这里把多简历三件套固定成：主表 -> 清理 -> 导入目标。
    switch ($name) {
        '2026-10-27-multi-resume.sql' { return '2026-10-27-01-multi-resume.sql' }
        '2026-10-27-multi-resume-purge.sql' { return '2026-10-27-02-multi-resume-purge.sql' }
        '2026-10-27-multi-resume-import-target.sql' { return '2026-10-27-03-multi-resume-import-target.sql' }
        default { return $name }
    }
}

$files = Get-ChildItem $migrationsDir -Filter '*.sql' -File |
    Sort-Object @{ Expression = { Get-MigrationSortKey $_.Name } }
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
