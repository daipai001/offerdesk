param(
    [string]$ProjectPath = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path,
    [int]$Port = 9420,
    [string]$CliPath = ''
)

$ErrorActionPreference = 'Stop'

if (-not $CliPath) {
    $roots = @('C:\Program Files (x86)\Tencent', 'C:\Program Files\Tencent')
    $CliPath = $roots |
        ForEach-Object { Get-ChildItem $_ -Directory -ErrorAction SilentlyContinue } |
        ForEach-Object { Join-Path $_.FullName 'cli.bat' } |
        Where-Object { Test-Path $_ } |
        Select-Object -First 1
}

if (-not $CliPath -or -not (Test-Path $CliPath)) {
    throw 'WeChat DevTools CLI not found. Pass -CliPath with the real cli.bat path.'
}

$listening = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
if ($listening) {
    Write-Host "Automation port $Port is already listening. Run: npm run test:integration"
    exit 0
}

Write-Host "Starting WeChat DevTools automation for $ProjectPath on port $Port ..."
& $CliPath auto --project $ProjectPath --auto-port $Port --trust-project

$deadline = (Get-Date).AddSeconds(60)
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 1
    $listening = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    if ($listening) {
        Write-Host "Automation ready: ws://127.0.0.1:$Port"
        exit 0
    }
}

throw "Timed out waiting for automation port $Port. Make sure the project is open in DevTools and not blocked by another automation session."
