# Dump docx body text to txt for consistency checks (read-only helper).
# Usage: powershell -File extract-docx-text.ps1 -Path <docx> -Out <txt>
param([string]$Path, [string]$Out)

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
try {
    $entry = $zip.GetEntry('word/document.xml')
    if (-not $entry) { throw "word/document.xml not found in $Path" }
    $reader = New-Object System.IO.StreamReader($entry.Open(), [System.Text.Encoding]::UTF8)
    try { $xml = $reader.ReadToEnd() } finally { $reader.Dispose() }
} finally {
    $zip.Dispose()
}

$text = $xml -replace '</w:p>', "`n"
$text = $text -replace '</w:tc>', "`t"
$text = $text -replace '</w:tr>', "`n"
$text = $text -replace '<[^>]+>', ''
$text = $text -replace '&lt;', '<' -replace '&gt;', '>' -replace '&amp;', '&' -replace '&quot;', '"'

$dir = Split-Path -Parent $Out
if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
$text | Out-File -FilePath $Out -Encoding UTF8
Write-Host "wrote $Out"
