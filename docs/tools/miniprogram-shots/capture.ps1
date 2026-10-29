﻿# 一键截图：启动开发者工具自动化 → 等待端口 → 逐页截图。
# 用法：powershell -File capture.ps1 [--only a,b] [--out <目录>]
# 前置：微信开发者工具 → 设置 → 安全设置 → 服务端口 已开启；后端已在 8080 运行。
param(
    [string]$Only = '',
    [string]$Out = ''
)

$ErrorActionPreference = 'Stop'
$cli = 'C:\Program Files (x86)\Tencent\微信web开发者工具\cli.bat'
$project = (Resolve-Path (Join-Path $PSScriptRoot '../../../frontend/user-xcx')).Path
$autoPort = 9420

$listening = Get-NetTCPConnection -LocalPort $autoPort -State Listen -ErrorAction SilentlyContinue
if (-not $listening) {
    Write-Host "启动开发者工具自动化（端口 $autoPort）…"
    Start-Process -FilePath $cli -ArgumentList 'auto', '--project', $project, '--auto-port', $autoPort -WindowStyle Hidden
    $ok = $false
    for ($i = 0; $i -lt 30; $i++) {
        Start-Sleep -Seconds 2
        if (Get-NetTCPConnection -LocalPort $autoPort -State Listen -ErrorAction SilentlyContinue) {
            $ok = $true
            break
        }
    }
    if (-not $ok) { throw "自动化端口 $autoPort 未就绪，请确认服务端口已开启" }
}
Write-Host "自动化端口就绪"

$nodeArgs = @((Join-Path $PSScriptRoot 'capture.js'))
if ($Only) { $nodeArgs += @('--only', $Only) }
if ($Out) { $nodeArgs += @('--out', $Out) }
Push-Location $PSScriptRoot
try {
    & node @nodeArgs
} finally {
    Pop-Location
}