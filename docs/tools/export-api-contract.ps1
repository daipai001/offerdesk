# 导出当前接口契约快照（以运行的 SpringDoc 为准，用户端 + 管理端两个 group）。
# 用法：先以 SPRINGDOC_ENABLED=true 启动后端（本地 profile 已默认开启），再执行：
# powershell -File docs/tools/export-api-contract.ps1 [-BaseUrl http://localhost:8080]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$OutDir = ''
)

$ErrorActionPreference = 'Stop'
if (-not $OutDir) {
    $OutDir = Join-Path (Split-Path -Parent $PSScriptRoot) 'contracts'
}
if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Path $OutDir -Force | Out-Null }

<#
一个 group 导出一对文件：*.json 是机器可校验的原文，*.md 是可读的接口与数据结构清单。
#>
function Export-Group {
    param(
        [string]$Group,
        [string]$Title,
        [string]$JsonName,
        [string]$MdName
    )
    Write-Host "fetch $BaseUrl/v3/api-docs/$Group"
    $doc = Invoke-RestMethod -Uri "$BaseUrl/v3/api-docs/$Group" -TimeoutSec 30

    $jsonPath = Join-Path $OutDir $JsonName
    $doc | ConvertTo-Json -Depth 100 | Out-File -FilePath $jsonPath -Encoding UTF8
    $normalizer = Join-Path $PSScriptRoot 'normalize-openapi-naming.js'
    if (Test-Path $normalizer) {
        node $normalizer $jsonPath
    }
    Write-Host "wrote $jsonPath"

    $lines = New-Object System.Collections.Generic.List[string]
    $lines.Add("# $Title")
    $lines.Add('')
    $lines.Add('本文件由 `docs/tools/export-api-contract.ps1` 从运行中的 SpringDoc 导出，是当前实现的机器可校验视图。')
    $lines.Add('接口或字段变更后重新运行脚本即可刷新；面向人的逐接口说明见 `docs/OfferDesk-接口文档-*.docx`。')
    $lines.Add('')
    $lines.Add("## 接口清单（$($doc.paths.PSObject.Properties.Name.Count) 个路径）")
    $lines.Add('')
    $lines.Add('| 方法 | 路径 | 模块 | operationId |')
    $lines.Add('| --- | --- | --- | --- |')
    foreach ($path in ($doc.paths.PSObject.Properties.Name | Sort-Object)) {
        $item = $doc.paths.$path
        foreach ($method in ($item.PSObject.Properties.Name | Sort-Object)) {
            $op = $item.$method
            $tags = if ($op.tags) { $op.tags -join '/' } else { '' }
            $operationId = if ($op.operationId) { $op.operationId } else { '' }
            $lines.Add("| $($method.ToUpper()) | $path | $tags | $operationId |")
        }
    }
    $lines.Add('')
    $schemaNames = @($doc.components.schemas.PSObject.Properties.Name | Sort-Object)
    $lines.Add("## 数据结构（$($schemaNames.Count) 个）")
    $lines.Add('')
    $lines.Add(($schemaNames -join '、'))
    $lines.Add('')

    $mdPath = Join-Path $OutDir $MdName
    $lines -join "`n" | Out-File -FilePath $mdPath -Encoding UTF8
    Write-Host "wrote $mdPath"
}

Export-Group -Group 'user' -Title 'OfferDesk 用户端接口契约快照' `
    -JsonName 'openapi-user.json' -MdName 'openapi-user.md'
Export-Group -Group 'admin' -Title 'OfferDesk 管理端接口契约快照' `
    -JsonName 'openapi-admin.json' -MdName 'openapi-admin.md'
