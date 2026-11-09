param(
    [switch]$NoBuild
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $repoRoot '.env'
$example = Join-Path $repoRoot '.env.docker.example'

function New-HexSecret([int]$byteCount) {
    $bytes = New-Object byte[] $byteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

if (-not (Test-Path $example)) {
    throw ".env.docker.example not found: $example"
}

if (-not (Test-Path $envFile)) {
    Write-Host 'Creating .env with random database password and JWT secrets...'
    $content = Get-Content -Raw -Encoding UTF8 $example
    $content = $content.Replace('__MYSQL_ROOT_PASSWORD__', (New-HexSecret 24))
    $content = $content.Replace('__DB_PASSWORD__', (New-HexSecret 24))
    $content = $content.Replace('__JWT_SECRET__', (New-HexSecret 48))
    $content = $content.Replace('__ADMIN_JWT_SECRET__', (New-HexSecret 48))
    [System.IO.File]::WriteAllText($envFile, $content, (New-Object System.Text.UTF8Encoding($false)))
    Write-Host "Created $envFile"
    Write-Host 'AI_API_KEY is empty by default; edit .env if you want external AI enabled.'
} else {
    Write-Host 'Using existing .env'
}

Push-Location $repoRoot
try {
    if ($NoBuild) {
        docker compose up -d
    } else {
        docker compose up -d --build
    }
    if ($LASTEXITCODE -ne 0) {
        throw 'docker compose failed'
    }
} finally {
    Pop-Location
}

Write-Host ''
Write-Host 'OfferDesk is starting:'
Write-Host '  Admin: http://localhost:8081'
Write-Host '  API:   http://localhost:8080'
Write-Host ''
Write-Host 'First admin account: follow docs/deployment.md (Docker section) to bootstrap one admin.'
Write-Host 'Check status: docker compose ps'
