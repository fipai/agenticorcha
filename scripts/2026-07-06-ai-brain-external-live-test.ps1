# AI Brain / Engram 生产联调脚本
# 用法:
#   $env:ENGRAM_TEST_DATASET_TOKEN = '<从 AI 大脑 msgInput.datasetToken 复制>'
#   .\scripts\2026-07-06-ai-brain-external-live-test.ps1
#
# 或:
#   .\scripts\2026-07-06-ai-brain-external-live-test.ps1 -Token 'eyJ...'

param(
    [string]$Token = $env:ENGRAM_TEST_DATASET_TOKEN,
    [string]$AceBase = 'https://ace.nxin.com',
    [string]$EngramBase = 'https://engram.nxin.com',
    [string]$ConversationId = "Cc-live-test-$(Get-Date -Format 'yyyyMMddHHmmss')",
    [string]$Query = '你有哪些技能？'
)

function Get-JwtClaims([string]$jwt) {
    $payload = $jwt.Split('.')[1]
    $pad = '=' * ((4 - ($payload.Length % 4)) % 4)
    $bytes = [Convert]::FromBase64String(($payload.Replace('-', '+').Replace('_', '/') + $pad))
    return [Text.Encoding]::UTF8.GetString($bytes) | ConvertFrom-Json
}

function Invoke-ApiTest {
    param(
        [string]$Name,
        [string]$Method,
        [string]$Url,
        [hashtable]$Headers = @{},
        [string]$Body = $null
    )
    Write-Host "`n=== $Name ===" -ForegroundColor Cyan
    Write-Host "$Method $Url"
    try {
        $params = @{
            Uri             = $Url
            Method          = $Method
            Headers         = $Headers
            UseBasicParsing = $true
            TimeoutSec      = 30
        }
        if ($Body) {
            $params.ContentType = 'application/json'
            $params.Body = $Body
        }
        $r = Invoke-WebRequest @params
        Write-Host "HTTP $($r.StatusCode)" -ForegroundColor Green
        if ($r.Content.Length -le 3000) { Write-Host $r.Content } else { Write-Host ($r.Content.Substring(0, 3000) + '...') }
    }
    catch {
        if ($_.Exception.Response) {
            $code = [int]$_.Exception.Response.StatusCode
            $reader = New-Object IO.StreamReader($_.Exception.Response.GetResponseStream())
            $text = $reader.ReadToEnd()
            $color = if ($code -ge 500) { 'Red' } elseif ($code -eq 401) { 'Yellow' } else { 'DarkYellow' }
            Write-Host "HTTP $code" -ForegroundColor $color
            if ($text) {
                if ($text.Length -le 3000) { Write-Host $text } else { Write-Host ($text.Substring(0, 3000) + '...') }
            }
        }
        else {
            Write-Host $_.Exception.Message -ForegroundColor Red
        }
    }
}

if (-not $Token -or $Token.Trim().Length -eq 0) {
    Write-Error '缺少 Token：设置环境变量 ENGRAM_TEST_DATASET_TOKEN 或 -Token 参数'
    exit 1
}

$Token = $Token.Trim()
if ($Token.StartsWith('Bearer ', [System.StringComparison]::OrdinalIgnoreCase)) {
    $Token = $Token.Substring(7).Trim()
}

$claims = Get-JwtClaims $Token
$expDate = (Get-Date '1970-01-01').AddSeconds([int64]$claims.exp)
Write-Host "user_id=$($claims.user_id) exp=$expDate (UTC+0 基准)"
if ($expDate -lt (Get-Date)) {
    Write-Warning 'Token 已过期，请从生产 AI 大脑请求 msgInput.datasetToken 换新票后再测'
}

$auth = @{ Authorization = "Bearer $Token" }

Invoke-ApiTest -Name '健康检查' -Method GET -Url "$AceBase/ping"
Invoke-ApiTest -Name 'AI Brain 记忆列表' -Method GET -Url "$AceBase/brain/memory" -Headers $auth
Invoke-ApiTest -Name 'AI Brain 引导状态' -Method GET -Url "$AceBase/brain/onboarding" -Headers $auth

$recallBody = @{
    source_system            = 'chatbot-zxh2'
    external_conversation_id = $ConversationId
    query                    = $Query
    top_k                    = 8
    min_score                = 0.3
    include_profile          = $true
    include_rules            = $true
    include_history          = $false
    create_conversation      = $true
} | ConvertTo-Json -Compress

Invoke-ApiTest -Name 'External recall (迁移目标)' -Method POST -Url "$AceBase/brain/external/memory/recall" -Headers $auth -Body $recallBody

$commitBody = @{
    source_system            = 'chatbot-zxh2'
    external_conversation_id = $ConversationId
    title                    = $Query.Substring(0, [Math]::Min(20, $Query.Length))
    user_message             = @{ external_message_id = 'live-u-001'; content = $Query }
    assistant_message        = @{ external_message_id = 'live-a-001'; content = '联调探针回复：已收到。' }
    reflect                  = $true
} | ConvertTo-Json -Compress -Depth 5

Invoke-ApiTest -Name 'External turns commit (迁移目标)' -Method POST -Url "$AceBase/brain/external/turns/commit" -Headers $auth -Body $commitBody

$engramRecall = @{ query = $Query; k = 8 } | ConvertTo-Json -Compress
Invoke-ApiTest -Name 'Engram recall (现网)' -Method POST -Url "$EngramBase/v1/recall" -Headers $auth -Body $engramRecall
Invoke-ApiTest -Name 'Engram soul (现网)' -Method GET -Url "$EngramBase/v1/soul" -Headers $auth
Invoke-ApiTest -Name 'ace 误配 /v1/recall' -Method POST -Url "$AceBase/v1/recall" -Headers $auth -Body $engramRecall

Write-Host "`n完成。External 接口若 HTTP 404，通常表示 ace 尚未发布 /brain/external/*。" -ForegroundColor Gray
