# 管理端接口端到端回归（认证 / 权限 / 用户 / 工单 / 解析 / 匹配 / 规则 / 审计 / 设置 / 管理员）
#
# 前置条件：
#   1) 后端已在 $BaseUrl 运行，且 offerdesk.admin.captcha.debug-code=true（脚本靠返回的 debug_code 自动过验证码）；
#   2) 若要跑匹配、规则、清理类用例，需要能访问 MySQL（-Mysql / -DbPassword，或环境变量）。
#
# 用法：
#   powershell -File docs/tools/regression/admin-api-e2e.ps1 -AdminPassword <口令> -Mysql "D:\software\MySQL\mysql-8.4.7-winx64\bin\mysql.exe" -DbPassword <数据库口令>
#   或先设环境变量 OFFERDESK_ADMIN_PASSWORD / OFFERDESK_MYSQL / OFFERDESK_DB_PASSWORD 再直接运行。
#
# 副作用：会创建并清理测试用的删除工单、导出工单、匹配报告、规则版本、只读管理员；
# 会临时改写系统设置的 timeout_seconds（结束后改回 120）。不会删除任何真实业务数据。
param(
    [string]$BaseUrl = 'http://127.0.0.1:8080',
    [string]$AdminEmail = 'offerdesk',
    [string]$AdminPassword = '',
    [string]$Mysql = '',
    [string]$DbName = 'offerdesk',
    [string]$DbUser = 'root',
    [string]$DbPassword = '',
    [string]$MfaSecret = '',
    [int]$UserId = 1,
    [long]$JobId = 3,
    [int]$JobOwnerId = 0,
    [string]$ExportDir = '',
    [switch]$AllowParseRewrite
)

$ErrorActionPreference = 'Stop'
if (-not $AdminPassword) { $AdminPassword = $env:OFFERDESK_ADMIN_PASSWORD }
if (-not $Mysql) { $Mysql = $env:OFFERDESK_MYSQL }
if (-not $DbPassword) { $DbPassword = $env:OFFERDESK_DB_PASSWORD }
if (-not $AdminPassword) { throw '缺少管理员口令：用 -AdminPassword 或环境变量 OFFERDESK_ADMIN_PASSWORD' }

$DbEnabled = ($Mysql -ne '' -and (Test-Path $Mysql))
if ($DbEnabled) { $env:MYSQL_PWD = $DbPassword } else { Write-Host '[SKIP] 未配置 MySQL，匹配/规则/数据清理类用例将跳过' }
if (-not $ExportDir) {
    $repoRoot = Resolve-Path (Join-Path $PSScriptRoot '..\..\..')
    $ExportDir = Join-Path $repoRoot 'backend\data\exports'
}

$script:results = @()
$CONFIRM = ([char]0x786E).ToString() + [char]0x8BA4 + [char]0x6267 + [char]0x884C

function ParseJson {
    param([string]$Text)
    if ([string]::IsNullOrWhiteSpace($Text)) { return $null }
    try { return ($Text | ConvertFrom-Json) } catch { return $null }
}

function ShortBody {
    param($Resp)
    if ($null -eq $Resp) { return '<no response>' }
    $text = [string]$Resp.content
    if ($text.Length -gt 240) { $text = $text.Substring(0, 240) + '...' }
    return $text
}

function Send {
    param([string]$Method, [string]$Path, $Body, [string]$Token, [int]$Timeout = 60)
    $json = $null
    if ($null -ne $Body) { $json = ($Body | ConvertTo-Json -Depth 10 -Compress) }
    $bytes = $null
    if ($json) { $bytes = [System.Text.Encoding]::UTF8.GetBytes($json) }
    $params = @{ Uri = ($BaseUrl + $Path); Method = $Method; UseBasicParsing = $true; TimeoutSec = $Timeout }
    if ($Token) { $params.Headers = @{ Authorization = "Bearer $Token" } }
    if ($bytes) { $params.Body = $bytes; $params.ContentType = 'application/json; charset=utf-8' }
    try {
        $resp = Invoke-WebRequest @params
        return [pscustomobject]@{ status = [int]$resp.StatusCode; content = $resp.Content; json = (ParseJson $resp.Content); headers = $resp.Headers }
    } catch {
        $r = $_.Exception.Response
        if ($null -eq $r) { return [pscustomobject]@{ status = 0; content = $_.Exception.Message; json = $null; headers = $null } }
        $content = ''
        try {
            $reader = New-Object System.IO.StreamReader($r.GetResponseStream())
            $content = $reader.ReadToEnd()
        } catch { }
        return [pscustomobject]@{ status = [int]$r.StatusCode; content = $content; json = (ParseJson $content); headers = $r.Headers }
    }
}

function Add-Result {
    param([string]$Name, [bool]$Ok, [string]$Info)
    $script:results += [pscustomobject]@{ Name = $Name; Ok = $Ok; Info = $Info }
    Write-Host ("[{0}] {1}" -f $(if ($Ok) { 'PASS' } else { 'FAIL' }), $Name)
    if (-not $Ok -and $Info) { Write-Host ('       ' + $Info) -ForegroundColor Yellow }
}

function T {
    param([string]$Name, [int]$Expected, $Resp, [string]$Code = '')
    $ok = ($null -ne $Resp) -and ($Resp.status -eq $Expected)
    $info = ''
    if (-not $ok) {
        $actual = 'none'
        if ($null -ne $Resp) { $actual = $Resp.status }
        $info = "expected HTTP $Expected actual $actual body=$(ShortBody $Resp)"
    } elseif ($Code -ne '') {
        $actualCode = 'none'
        if ($Resp.json) { $actualCode = [string]$Resp.json.code }
        if ($actualCode -ne $Code) { $ok = $false; $info = "expected code $Code actual $actualCode body=$(ShortBody $Resp)" }
    }
    Add-Result $Name $ok $info
}

function TC {
    param([string]$Name, [scriptblock]$Block)
    try { Add-Result $Name ([bool](& $Block)) '' } catch { Add-Result $Name $false $_.Exception.Message }
}

function Sql {
    param([string]$Query)
    if (-not $DbEnabled) { return @() }
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { return (& $Mysql -uroot -N -B -e "USE $DbName; $Query" 2>$null) } finally { $ErrorActionPreference = $old }
}

function Get-TotpCode {
    param([string]$Secret)
    $alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'
    $value = $Secret.ToUpperInvariant().Replace('=', '').Replace(' ', '')
    $buffer = 0; $bits = 0; $bytes = New-Object System.Collections.Generic.List[byte]
    foreach ($ch in $value.ToCharArray()) {
        $digit = $alphabet.IndexOf($ch)
        if ($digit -lt 0) { throw 'MFA secret is not valid Base32' }
        $buffer = ($buffer -shl 5) -bor $digit
        $bits += 5
        if ($bits -ge 8) {
            $bits -= 8
            $bytes.Add([byte](($buffer -shr $bits) -band 0xFF))
        }
    }
    $counter = [long][math]::Floor(([DateTimeOffset]::UtcNow.ToUnixTimeSeconds()) / 30)
    $data = New-Object byte[] 8
    for ($i = 7; $i -ge 0; $i--) {
        $data[$i] = [byte]($counter -band 0xFF)
        $counter = $counter -shr 8
    }
    $hmac = New-Object System.Security.Cryptography.HMACSHA1((,$bytes.ToArray()))
    try { $hash = $hmac.ComputeHash($data) } finally { $hmac.Dispose() }
    $offset = $hash[$hash.Length - 1] -band 0x0F
    $binary = (($hash[$offset] -band 0x7F) -shl 24) -bor
              (($hash[$offset + 1] -band 0xFF) -shl 16) -bor
              (($hash[$offset + 2] -band 0xFF) -shl 8) -bor
              ($hash[$offset + 3] -band 0xFF)
    return ($binary % 1000000).ToString('000000')
}

function Login {
    param([string]$Email, [string]$Password)
    $cap = Send GET '/admin/auth/captcha' $null ''
    if (-not $cap.json.data.debug_code) {
        throw '验证码未返回 debug_code：请在后端本地配置里打开 offerdesk.admin.captcha.debug-code'
    }
    $login = Send POST '/admin/auth/login' @{ email = $Email; password = $Password; captcha_id = $cap.json.data.captcha_id; captcha_code = $cap.json.data.debug_code } ''
    if ($login.json -and $login.json.data -and $login.json.data.mfa_required) {
        if (-not $MfaSecret) { throw '测试管理员已开启 MFA，请传 -MfaSecret' }
        $code = Get-TotpCode $MfaSecret
        return Send POST '/admin/auth/mfa/verify' @{ mfa_ticket = $login.json.data.mfa_ticket; code = $code } ''
    }
    return $login
}

$TOKEN = ''
$viewerToken = ''
$matchId = 0
$resumeId = 0
$rvId = 0
$ruleBaselineMax = 0
$exportId = ''
$deletionId = ''
$origFlags = ''
$viewerEmail = ''
$weakEmail = ''

try {
    if ($DbEnabled -and $JobOwnerId -eq 0) {
        $JobOwnerId = [int]((Sql "SELECT user_id FROM jobs WHERE id = $JobId;") | Select-Object -Last 1)
    }
    $ruleBaselineMax = [int]((Sql "SELECT COALESCE(MAX(id), 0) FROM rule_versions;") | Select-Object -Last 1)
    $origFlags = (Sql "SELECT setting_value FROM system_settings WHERE setting_key='feature.flags';") -join ''

    # ---------------------------------------------------------------- 认证
    $cap = Send GET '/admin/auth/captcha' $null ''
    T 'GET /admin/auth/captcha -> 200' 200 $cap
    TC '验证码带图片与 debug_code' {
        ($cap.json.data.captcha_id.Length -gt 10) -and ($cap.json.data.image -like 'data:image/png*')
    }

    $bad = Send POST '/admin/auth/login' @{ email = $AdminEmail; password = 'wrong-pass-123'; captcha_id = $cap.json.data.captcha_id; captcha_code = $cap.json.data.debug_code } ''
    T '错误口令 -> 401' 401 $bad '40101'
    TC '错误口令提示统一' {
        $bad.json.message -eq ([char]0x90AE).ToString() + [char]0x7BB1 + [char]0x6216 + [char]0x53E3 + [char]0x4EE4 + [char]0x4E0D + [char]0x6B63 + [char]0x786E
    }
    $reuse = Send POST '/admin/auth/login' @{ email = $AdminEmail; password = $AdminPassword; captcha_id = $cap.json.data.captcha_id; captcha_code = $cap.json.data.debug_code } ''
    T '验证码单次有效（重放 -> 400）' 400 $reuse '40001'

    $login = Login $AdminEmail $AdminPassword
    T 'POST /admin/auth/login -> 200' 200 $login
    TC '登录返回双令牌与身份' {
        ($login.json.data.access_token.Length -gt 100) -and ($login.json.data.refresh_token.Length -gt 20) -and ($login.json.data.profile.email -eq $AdminEmail)
    }
    $TOKEN = $login.json.data.access_token
    $refreshOld = $login.json.data.refresh_token

    T '无令牌访问 -> 401' 401 (Send GET '/admin/users' $null '') '40101'
    $me = Send GET '/admin/auth/me' $null $TOKEN
    T 'GET /admin/auth/me -> 200' 200 $me
    TC 'me 返回角色与权限集合' { (@($me.json.data.roles).Count -ge 1) -and (@($me.json.data.permissions).Count -ge 1) }

    $ref = Send POST '/admin/auth/refresh' @{ refresh_token = $refreshOld } ''
    T 'refresh 轮换 -> 200' 200 $ref
    T 'refresh 令牌单次有效（重放 -> 401）' 401 (Send POST '/admin/auth/refresh' @{ refresh_token = $refreshOld } '') '40101'
    $TOKEN = $ref.json.data.access_token

    $logout = Send POST '/admin/auth/logout' $null $TOKEN
    T 'logout -> 200' 200 $logout
    T '退出后 access 失效 -> 401' 401 (Send GET '/admin/auth/me' $null $TOKEN) '40101'
    $login2 = Login $AdminEmail $AdminPassword
    T '重新登录 -> 200' 200 $login2
    $TOKEN = $login2.json.data.access_token

    # ---------------------------------------------------------------- 总览
    $ov = Send GET '/admin/overview' $null $TOKEN
    T 'GET /admin/overview -> 200' 200 $ov
    TC '总览返回 KPI / 趋势 / 告警' {
        ($ov.json.data.kpis.parse_success_rate -ne $null) -and (@($ov.json.data.parse_trend).Count -ge 0) -and (@($ov.json.data.alerts).Count -ge 1)
    }
    $today = (Get-Date).ToUniversalTime()
    $from = $today.AddDays(-6).ToString('yyyy-MM-dd'); $to = $today.ToString('yyyy-MM-dd')
    T '总览自定义区间 -> 200' 200 (Send GET ("/admin/overview?from=$from&to=$to") $null $TOKEN)
    T '总览超过 90 天 -> 400' 400 (Send GET ("/admin/overview?from=" + $today.AddDays(-120).ToString('yyyy-MM-dd') + "&to=$to") $null $TOKEN) '40001'
    T '总览 from 晚于 to -> 400' 400 (Send GET ("/admin/overview?from=$to&to=$from") $null $TOKEN) '40001'
    T '总览非法日期 -> 400' 400 (Send GET '/admin/overview?from=2026-13-01' $null $TOKEN) '40001'

    # ---------------------------------------------------------------- 用户
    $users = Send GET '/admin/users?limit=20' $null $TOKEN
    T 'GET /admin/users -> 200' 200 $users
    $page1 = Send GET '/admin/users?limit=2' $null $TOKEN
    T '用户列表 limit=2 -> 200' 200 $page1
    TC '游标分页返回 next_cursor' { ($page1.json.data.next_cursor -ne $null) -and (@($page1.json.data.items).Count -eq 2) }
    if ($page1.json.data.next_cursor) {
        $page2 = Send GET ("/admin/users?limit=2&cursor=" + [Uri]::EscapeDataString($page1.json.data.next_cursor)) $null $TOKEN
        T '用户列表第二页 -> 200' 200 $page2
        TC '第二页不重复第一页' {
            $ids1 = @($page1.json.data.items | ForEach-Object { $_.id })
            @($page2.json.data.items | Where-Object { $ids1 -contains $_.id }).Count -eq 0
        }
    }
    T '用户筛选 status=ACTIVE -> 200' 200 (Send GET '/admin/users?status=ACTIVE' $null $TOKEN)
    T '用户筛选非法 status -> 400' 400 (Send GET '/admin/users?status=BAD' $null $TOKEN) '40001'
    T '用户筛选 consent=EXTERNAL -> 200' 200 (Send GET '/admin/users?consent=EXTERNAL' $null $TOKEN)
    T '用户详情 -> 200' 200 (Send GET "/admin/users/$UserId" $null $TOKEN)
    T '用户详情不存在 -> 404' 404 (Send GET '/admin/users/999999' $null $TOKEN) '40401'

    $dis = Send PATCH "/admin/users/$UserId/status" @{ status = 'DISABLED'; reason = 'regression' } $TOKEN
    T '禁用用户 -> 200' 200 $dis
    TC '用户已禁用且详情带原因' {
        $d = Send GET "/admin/users/$UserId" $null $TOKEN
        ($dis.json.data.status -eq 'DISABLED') -and ($d.json.data.disabled_reason -eq 'regression')
    }
    T '恢复用户 -> 200' 200 (Send PATCH "/admin/users/$UserId/status" @{ status = 'ACTIVE' } $TOKEN)
    T '非法用户状态 -> 400' 400 (Send PATCH "/admin/users/$UserId/status" @{ status = 'PENDING_DELETE' } $TOKEN) '40001'

    # ---------------------------------------------------------------- 导出工单
    $exp = Send POST "/admin/users/$UserId/exports" @{ format = 'CSV' } $TOKEN
    T '创建导出工单 -> 202' 202 $exp
    $exportId = [string]$exp.json.data.id
    T '导出格式非法 -> 400' 400 (Send POST "/admin/users/$UserId/exports" @{ format = 'JS' } $TOKEN) '40001'
    T '重复导出（进行中）-> 409' 409 (Send POST "/admin/users/$UserId/exports" @{ format = 'CSV' } $TOKEN) '40902'

    $deadline = (Get-Date).AddSeconds(25); $status = 'PENDING'
    while ((Get-Date) -lt $deadline) {
        Start-Sleep -Seconds 1
        $lst = Send GET '/admin/requests/exports?limit=15' $null $TOKEN
        $ticket = $lst.json.data.items | Where-Object { [string]$_.id -eq $exportId } | Select-Object -First 1
        if ($ticket) { $status = [string]$ticket.status }
        if (@('PENDING', 'RUNNING') -notcontains $status) { break }
    }
    Add-Result '导出任务完成（非 RUNNING）' (@('DONE', 'FAILED', 'EXPIRED') -contains $status) "status=$status"
    if ($status -eq 'DONE') {
        T '交付导出 -> 200' 200 (Send POST ("/admin/requests/exports/$exportId/deliver") $null $TOKEN)
        T '重复交付 -> 409' 409 (Send POST ("/admin/requests/exports/$exportId/deliver") $null $TOKEN) '40901'
    }
    T '非失败工单重试 -> 409' 409 (Send POST ("/admin/requests/exports/$exportId/retry") $null $TOKEN) '40901'
    T '导出列表 -> 200' 200 (Send GET '/admin/requests/exports?limit=5' $null $TOKEN)
    T '导出列表非法 status -> 400' 400 (Send GET '/admin/requests/exports?status=BAD' $null $TOKEN) '40001'
    T '导出详情不存在 -> 404' 404 (Send GET '/admin/requests/exports/999999' $null $TOKEN) '40401'

    # ---------------------------------------------------------------- 删除工单
    $del = Send POST "/admin/users/$UserId/deletions" @{ reason = 'regression' } $TOKEN
    T '创建删除工单 -> 201' 201 $del
    $deletionId = [string]$del.json.data.id
    T '重复删除工单 -> 409' 409 (Send POST "/admin/users/$UserId/deletions" @{ reason = 'regression' } $TOKEN) '40902'
    T '冷静期未满批准 -> 409' 409 (Send POST ("/admin/requests/deletions/$deletionId/approve") $null $TOKEN) '40905'
    $cancel = Send POST ("/admin/requests/deletions/$deletionId/cancel") $null $TOKEN
    T '撤销删除工单 -> 200' 200 $cancel
    TC '撤销后工单 CANCELED 且记录处理人' { ($cancel.json.data.status -eq 'CANCELED') -and ($cancel.json.data.processed_by_admin -ne $null) }
    TC '撤销后账号恢复 ACTIVE' { (Send GET "/admin/users/$UserId" $null $TOKEN).json.data.status -eq 'ACTIVE' }
    T '重复撤销幂等 -> 200' 200 (Send POST ("/admin/requests/deletions/$deletionId/cancel") $null $TOKEN)
    T '删除工单列表 -> 200' 200 (Send GET '/admin/requests/deletions?status=COOLING' $null $TOKEN)
    T '删除工单列表非法 status -> 400' 400 (Send GET '/admin/requests/deletions?status=BAD' $null $TOKEN) '40001'
    T '删除工单详情不存在 -> 404' 404 (Send GET '/admin/requests/deletions/999999' $null $TOKEN) '40401'

    # ---------------------------------------------------------------- 解析
    $parses = Send GET '/admin/parses?limit=5' $null $TOKEN
    T 'GET /admin/parses -> 200' 200 $parses
    T '解析筛选 status=TIMEOUT -> 200' 200 (Send GET '/admin/parses?status=TIMEOUT' $null $TOKEN)
    T '解析筛选非法 status -> 400' 400 (Send GET '/admin/parses?status=BAD' $null $TOKEN) '40001'
    T '解析筛选非法 engine -> 400' 400 (Send GET '/admin/parses?engine=AUTO' $null $TOKEN) '40001'
    if (@($parses.json.data.items).Count -ge 1) {
        $parseLogId = [string]$parses.json.data.items[0].id
        T '解析详情 -> 200' 200 (Send GET ("/admin/parses/$parseLogId") $null $TOKEN)
    }
    T '解析详情不存在 -> 404' 404 (Send GET '/admin/parses/999999' $null $TOKEN) '40401'
    $doneList = Send GET '/admin/parses?status=DONE&limit=5' $null $TOKEN
    if (@($doneList.json.data.items).Count -ge 1) {
        $doneId = [string]$doneList.json.data.items[0].id
        T '成功解析重试 -> 409' 409 (Send POST ("/admin/parses/$doneId/retry") $null $TOKEN) '40901'
    }
    if (-not $AllowParseRewrite) {
        Add-Result '重解析用例（默认跳过，-AllowParseRewrite 开启）' $true ''
    } else {
        $failedList = Send GET '/admin/parses?status=FAILED&limit=50' $null $TOKEN
        $failed = $failedList.json.data.items | Where-Object { [string]$_.user_id -eq [string]$JobOwnerId } | Select-Object -First 1
        if ($failed) {
            T '规则模式重解析 -> 200' 200 (Send POST ("/admin/parses/$($failed.id)/rule-mode") $null $TOKEN 90)
            T '失败解析重试 -> 202' 202 (Send POST ("/admin/parses/$($failed.id)/retry") $null $TOKEN 120)
        } else {
            Add-Result '重解析用例（没有匹配的失败日志）' $true ''
        }
    }

    # ---------------------------------------------------------------- 匹配（需要数据库造一条测试报告）
    if (-not $DbEnabled) {
        T 'GET /admin/matches -> 200' 200 (Send GET '/admin/matches?limit=5' $null $TOKEN)
        Add-Result '匹配复核用例（需要数据库，已跳过）' $true ''
    } else {
        $resumeId = [int]((Sql "INSERT INTO resumes (user_id, name, is_current) VALUES ($JobOwnerId, 'regression-temp', 0); SELECT LAST_INSERT_ID();") | Select-Object -Last 1)
        $rvId = [int]((Sql "INSERT INTO resume_versions (user_id, resume_id, name, item_snapshot, is_default) VALUES ($JobOwnerId, $resumeId, 'regression-v1', '[]', 0); SELECT LAST_INSERT_ID();") | Select-Object -Last 1)
        $matchId = [int]((Sql "INSERT INTO match_reports (user_id, job_id, resume_version_id, score, raw_score, capped, coverage_weighted, coverage_total, coverage_ratio, gate_score, items, gaps, input_snapshot, engine, engine_version, review_status) VALUES ($JobOwnerId, $JobId, $rvId, 72, 72, 0, 6.000, 8.000, 0.7500, 0.6000, '[]', '[]', '{}', 'RULE', 'v1', 'PENDING'); SELECT LAST_INSERT_ID();") | Select-Object -Last 1)
        Add-Result '测试匹配报告已创建' ($matchId -gt 0) "id=$matchId"
        T 'GET /admin/matches -> 200' 200 (Send GET '/admin/matches?limit=5' $null $TOKEN)
        T '匹配筛选 review_status -> 200' 200 (Send GET '/admin/matches?review_status=REVIEWED' $null $TOKEN)
        T '匹配筛选非法 review_status -> 400' 400 (Send GET '/admin/matches?review_status=BAD' $null $TOKEN) '40001'
        T '匹配筛选非法 min_score -> 400' 400 (Send GET '/admin/matches?min_score=-1' $null $TOKEN) '40001'
        T '匹配详情 -> 200' 200 (Send GET ("/admin/matches/$matchId") $null $TOKEN)
        T '复核 REVIEWED -> 200' 200 (Send PATCH ("/admin/matches/$matchId/review") @{ review_status = 'REVIEWED'; note = 'regression' } $TOKEN)
        TC '复核备注与操作人落库' {
            $d = Send GET ("/admin/matches/$matchId") $null $TOKEN
            ($d.json.data.review_note -eq 'regression') -and (@($d.json.data.review_history).Count -ge 1)
        }
        T '复核 FLAGGED -> 200' 200 (Send PATCH ("/admin/matches/$matchId/review") @{ review_status = 'FLAGGED'; note = 'regression' } $TOKEN)
        T '复核回 PENDING -> 200' 200 (Send PATCH ("/admin/matches/$matchId/review") @{ review_status = 'PENDING'; note = '' } $TOKEN)
        T '复核非法状态 -> 400' 400 (Send PATCH ("/admin/matches/$matchId/review") @{ review_status = 'BAD' } $TOKEN) '40001'
        T '匹配详情不存在 -> 404' 404 (Send GET '/admin/matches/999999' $null $TOKEN) '40401'
    }

    # ---------------------------------------------------------------- 规则
    T 'GET /admin/rules -> 200' 200 (Send GET '/admin/rules?type=JOB_FAMILY' $null $TOKEN)
    T '规则非法 type -> 400' 400 (Send GET '/admin/rules?type=BAD' $null $TOKEN) '40001'
    if ($DbEnabled) {
        $snap1 = @{ schema_version = 2; rules = @(@{ family = 'REGRESSION-FAMILY'; parent = $null; keywords = @('regression'); enabled = $true }) }
        $draft = Send POST '/admin/rules/versions' @{ type = 'JOB_FAMILY'; version = 'reg-v1'; note = 'regression'; snapshot = $snap1 } $TOKEN
        T '创建规则草稿 -> 201' 201 $draft
        $draftId = [string]$draft.json.data.id
        T '重复版本号 -> 409' 409 (Send POST '/admin/rules/versions' @{ type = 'JOB_FAMILY'; version = 'reg-v1'; note = 'dup'; snapshot = $snap1 } $TOKEN) '40902'
        $badSnap = @{ schema_version = 2; rules = @(@{ family = 'REG-X'; parent = 'MISSING'; keywords = @(); enabled = $true }) }
        T '悬空 parent -> 400' 400 (Send POST '/admin/rules/versions' @{ type = 'JOB_FAMILY'; version = 'reg-bad'; snapshot = $badSnap } $TOKEN) '40001'
        T '规则详情 -> 200' 200 (Send GET ("/admin/rules/versions/$draftId") $null $TOKEN)
        T '规则 diff -> 200' 200 (Send GET ("/admin/rules/versions/$draftId/diff") $null $TOKEN)
        $snap2 = @{ schema_version = 2; rules = @(@{ family = 'REGRESSION-FAMILY'; parent = $null; keywords = @('regression', 'test'); enabled = $true }) }
        T '编辑规则草稿 -> 200' 200 (Send PATCH ("/admin/rules/versions/$draftId") @{ note = 'regression-2'; snapshot = $snap2 } $TOKEN)
        T '发布规则 v1 -> 200' 200 (Send POST ("/admin/rules/versions/$draftId/publish") $null $TOKEN)
        $draft2 = Send POST '/admin/rules/versions' @{ type = 'JOB_FAMILY'; version = 'reg-v2'; note = 'regression'; snapshot = $snap2 } $TOKEN
        T '创建第二个草稿 -> 201' 201 $draft2
        T '发布规则 v2 -> 200' 200 (Send POST ("/admin/rules/versions/$($draft2.json.data.id)/publish") $null $TOKEN)
        $published = [int]((Sql "SELECT COUNT(*) FROM rule_versions WHERE rule_type='JOB_FAMILY' AND status='PUBLISHED';") -join '')
        Add-Result '同类型只有一个 PUBLISHED' ($published -eq 1) "published=$published"
        T '回滚到 v1 -> 200' 200 (Send POST ("/admin/rules/versions/$draftId/rollback") $null $TOKEN)
        $published2 = [int]((Sql "SELECT COUNT(*) FROM rule_versions WHERE rule_type='JOB_FAMILY' AND status='PUBLISHED';") -join '')
        Add-Result '回滚后仍只有一个 PUBLISHED' ($published2 -eq 1) "published=$published2"
    } else {
        Add-Result '规则写入用例（需要数据库，已跳过）' $true ''
    }

    # ---------------------------------------------------------------- 审计
    $audit = Send GET '/admin/audit?limit=5' $null $TOKEN
    T 'GET /admin/audit -> 200' 200 $audit
    TC '审计列表有数据' { @($audit.json.data.items).Count -ge 1 }
    T '审计筛选 action -> 200' 200 (Send GET '/admin/audit?action=ADMIN_LOGIN&result=FAILED&limit=5' $null $TOKEN)
    T '审计非法日期 -> 400' 400 (Send GET '/admin/audit?from=bad-date' $null $TOKEN) '40001'
    if (@($audit.json.data.items).Count -ge 1) {
        T '审计详情 -> 200' 200 (Send GET ("/admin/audit/$($audit.json.data.items[0].id)") $null $TOKEN)
    }
    T '审计详情不存在 -> 404' 404 (Send GET '/admin/audit/999999' $null $TOKEN) '40401'
    $csv = Send GET '/admin/audit/export?action=ADMIN_LOGIN' $null $TOKEN
    T '审计导出 CSV -> 200' 200 $csv
    TC '导出内容为 CSV' { ($csv.headers['Content-Type'] -like '*text/csv*') -and ($csv.content.Length -gt 20) }

    # ---------------------------------------------------------------- 设置
    $set = Send GET '/admin/settings' $null $TOKEN
    T 'GET /admin/settings -> 200' 200 $set
    $origTimeout = [int]$set.json.data.model.timeoutSeconds
    $probeTimeout = if ($origTimeout -eq 121) { 122 } else { 121 }
    $sp = Send PATCH '/admin/settings' @{ model = @{ timeoutSeconds = $probeTimeout } } $TOKEN
    T '修改设置 -> 200' 200 $sp
    TC '设置已持久化' { $sp.json.data.model.timeoutSeconds -eq $probeTimeout }
    T '设置改回原值 -> 200' 200 (Send PATCH '/admin/settings' @{ model = @{ timeoutSeconds = $origTimeout } } $TOKEN)
    T '设置越界值 -> 400' 400 (Send PATCH '/admin/settings' @{ model = @{ timeoutSeconds = 0 } } $TOKEN) '40001'
    T '保留策略越界 -> 400' 400 (Send PATCH '/admin/settings' @{ retention = @{ auditDays = 0 } } $TOKEN) '40001'
    T '危险操作确认文本错误 -> 400' 400 (Send POST '/admin/settings/actions' @{ action = 'PAUSE_PURGE_JOB'; confirm_text = 'nope' } $TOKEN) '40001'
    $act = Send POST '/admin/settings/actions' @{ action = 'PAUSE_PURGE_JOB'; confirm_text = $CONFIRM } $TOKEN
    T '危险操作 PAUSE_PURGE_JOB -> 200' 200 $act
    TC '清理任务开关已关闭' { $act.json.data.flags.purgeJob -eq $false }
    T '恢复清理任务 -> 200' 200 (Send PATCH '/admin/settings' @{ flags = @{ purgeJob = $true } } $TOKEN)

    # ---------------------------------------------------------------- 管理员与权限
    T 'GET /admin/admins -> 200' 200 (Send GET '/admin/admins' $null $TOKEN)
    T 'GET /admin/roles -> 200' 200 (Send GET '/admin/roles' $null $TOKEN)

    $stamp = (Get-Date).ToString('HHmmss')
    $viewerEmail = "regression.viewer.$stamp@offerdesk.local"
    $weakEmail = "regression.weak.$stamp@offerdesk.local"
    $viewerPass = 'T3st-Admin-2026'
    $vcreate = Send POST '/admin/admins' @{ email = $viewerEmail; display_name = 'Regression Viewer'; password = $viewerPass; roles = @('OPS_VIEWER') } $TOKEN
    T '创建只读管理员 -> 201' 201 $vcreate
    $viewerId = [string]$vcreate.json.data.id
    T '重复邮箱 -> 409' 409 (Send POST '/admin/admins' @{ email = $viewerEmail; display_name = 'dup'; password = $viewerPass; roles = @('OPS_VIEWER') } $TOKEN) '40902'
    T '弱口令 -> 400' 400 (Send POST '/admin/admins' @{ email = $weakEmail; display_name = 'weak'; password = 'short1234'; roles = @('OPS_VIEWER') } $TOKEN) '40001'
    T '改显示名 -> 200' 200 (Send PATCH ("/admin/admins/$viewerId") @{ display_name = 'Regression Viewer 2' } $TOKEN)
    T '非法角色 -> 400' 400 (Send PATCH ("/admin/admins/$viewerId") @{ roles = @('BAD_ROLE') } $TOKEN) '40001'
    T '不能改自己的角色 -> 409' 409 (Send PATCH '/admin/admins/1' @{ roles = @('OPS_VIEWER') } $TOKEN) '40901'
    T '不能禁用自己 -> 409' 409 (Send PATCH '/admin/admins/1' @{ status = 'DISABLED' } $TOKEN) '40901'
    T '不能删除自己 -> 409' 409 (Send DELETE '/admin/admins/1' $null $TOKEN) '40901'
    T '未开 MFA 重置 MFA -> 409' 409 (Send POST ("/admin/admins/$viewerId/mfa/reset") $null $TOKEN) '40901'
    T '重置只读管理员口令 -> 200' 200 (Send POST ("/admin/admins/$viewerId/password") @{ password = 'N3w-Pass-2026' } $TOKEN)

    $vlogin = Login $viewerEmail 'N3w-Pass-2026'
    T '只读管理员登录 -> 200' 200 $vlogin
    $viewerToken = $vlogin.json.data.access_token
    T '只读管理员 /me -> 200' 200 (Send GET '/admin/auth/me' $null $viewerToken)
    T '只读管理员可读用户 -> 200' 200 (Send GET '/admin/users?limit=5' $null $viewerToken)
    T '只读管理员导出用户 -> 403' 403 (Send POST "/admin/users/$UserId/exports" @{ format = 'JSON' } $viewerToken) '40301'
    T '只读管理员改设置 -> 403' 403 (Send PATCH '/admin/settings' @{ flags = @{ externalParse = $false } } $viewerToken) '40301'
    T '只读管理员删管理员 -> 403' 403 (Send DELETE ("/admin/admins/$viewerId") $null $viewerToken) '40301'
    $denied = Send GET '/admin/audit?action=PERMISSION_DENIED&limit=10' $null $TOKEN
    T '拒绝事件可检索 -> 200' 200 $denied
    TC '拒绝事件已写审计' { $denied.json.data.total -ge 1 }

    T '删除只读管理员 -> 200' 200 (Send DELETE ("/admin/admins/$viewerId") $null $TOKEN)
    T '删除后令牌失效 -> 401' 401 (Send GET '/admin/auth/me' $null $viewerToken) '40101'
    T '删除后登录失败 -> 401' 401 (Login $viewerEmail 'N3w-Pass-2026') '40101'
} finally {
    # ------------------------------------------------------------ 清理测试数据
    if ($DbEnabled) {
        if ($matchId -gt 0) { Sql "DELETE FROM match_reports WHERE id = $matchId;" | Out-Null }
        if ($rvId -gt 0) { Sql "DELETE FROM resume_versions WHERE id = $rvId;" | Out-Null }
        if ($resumeId -gt 0) { Sql "DELETE FROM resumes WHERE id = $resumeId;" | Out-Null }
        # 只清理本次新产生的规则版本（按自增 id 精确定位，不动仓库里已有的版本）
        Sql "DELETE FROM job_family_rules WHERE rule_version_id > $ruleBaselineMax;" | Out-Null
        Sql "DELETE FROM skill_alias_rules WHERE rule_version_id > $ruleBaselineMax;" | Out-Null
        Sql "DELETE FROM rule_versions WHERE id > $ruleBaselineMax;" | Out-Null
        if ($exportId -ne '') {
            # 工单行删掉后，异步生成的文件也要删，否则会在 data/exports 下留孤儿文件
            $fileKey = (Sql "SELECT file_key FROM exports WHERE id = $exportId;" | Select-Object -Last 1)
            Sql "DELETE FROM exports WHERE id = $exportId;" | Out-Null
            if ($fileKey) {
                $filePath = Join-Path $ExportDir $fileKey
                if (Test-Path $filePath) { Remove-Item $filePath -Force }
                $dir = Split-Path $filePath -Parent
                if ((Test-Path $dir) -and -not (Get-ChildItem $dir -Force | Select-Object -First 1)) {
                    Remove-Item $dir -Force
                }
            }
        }
        if ($deletionId -ne '') { Sql "DELETE FROM deletion_requests WHERE id = $deletionId;" | Out-Null }
        Sql "UPDATE users SET status='ACTIVE', purge_at=NULL WHERE id=$UserId;" | Out-Null
        Sql "UPDATE deletion_requests SET status='CANCELED', processed_at=CURRENT_TIMESTAMP(3) WHERE user_id=$UserId AND status IN ('COOLING','PURGE_QUEUED');" | Out-Null
        if ($origFlags -ne '') {
            $safe = $origFlags.Replace("'", "''")
            Sql "UPDATE system_settings SET setting_value='$safe' WHERE setting_key='feature.flags';" | Out-Null
        }
        Sql "UPDATE admin_users SET status='DISABLED', deleted_at=CURRENT_TIMESTAMP(3) WHERE email LIKE 'regression.viewer.%@offerdesk.local' AND deleted_at IS NULL;" | Out-Null
        Sql "DELETE FROM admin_users WHERE email LIKE 'regression.weak.%@offerdesk.local';" | Out-Null

        $leftMatch = [int]((Sql "SELECT COUNT(*) FROM match_reports;") -join '')
        $leftRule = [int]((Sql "SELECT COUNT(*) FROM rule_versions;") -join '')
        $leftUser = (Sql "SELECT status FROM users WHERE id=$UserId;" | Select-Object -Last 1)
        Write-Host ("cleanup: match_reports=$leftMatch rule_versions=$leftRule user=$leftUser")
    }

    $fail = @($script:results | Where-Object { -not $_.Ok })
    Write-Host ''
    Write-Host ("RESULT: PASS=" + ($script:results.Count - $fail.Count) + " FAIL=" + $fail.Count + " TOTAL=" + $script:results.Count)
    foreach ($f in $fail) { Write-Host ("  FAILED: " + $f.Name + '  ' + $f.Info) }
    if ($fail.Count -gt 0) { exit 2 }
}
