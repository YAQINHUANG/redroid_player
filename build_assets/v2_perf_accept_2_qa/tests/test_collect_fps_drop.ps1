# test_collect_fps_drop.ps1 - collect_fps_drop.ps1 解析逻辑的 TDD 测试
# mock uiautomator dump XML（真实 resource-id），验证 estimated_vf_fps + frame_drop_count + hwdec

. "$PSScriptRoot\..\parse_stats.ps1"

if ($null -eq $Global:TotalPass) { $Global:TotalPass = 0 }
if ($null -eq $Global:TotalFail) { $Global:TotalFail = 0 }

function Assert-Equal {
    param($Expected, $Actual, $Name)
    $passed = $false
    if ($null -eq $Expected -and $null -eq $Actual) {
        $passed = $true
    } elseif ($null -eq $Expected -or $null -eq $Actual) {
        $passed = $false
    } else {
        $passed = ($Expected -eq $Actual)
    }
    if ($passed) {
        Write-Host "[PASS] $Name" -ForegroundColor Green
        $Global:TotalPass++
    } else {
        Write-Host "[FAIL] $Name (期望: $Expected, 实际: $Actual)" -ForegroundColor Red
        $Global:TotalFail++
    }
}

Write-Host "--- test_collect_fps_drop.ps1 ---" -ForegroundColor Cyan

# 真实 UI 格式：statsTextView = "%.3f FPS"；HUD dropped/decode 分块
$mockXml = @'
<hierarchy>
  <node resource-id="is.xyz.mpv:id/statsTextView" text="23.976 FPS"/>
  <node resource-id="is.xyz.mpv:id/diagnosticsHudDropped" text="丢帧: 2"/>
  <node resource-id="is.xyz.mpv:id/diagnosticsHudDecode" text="解码: VAAPI_COPY → vaapi-copy"/>
  <node resource-id="is.xyz.mpv:id/diagnosticsHudCache" text="缓存: 85% / 12.3s"/>
  <node resource-id="is.xyz.mpv:id/diagnosticsHudSmb" text="SMB: connected"/>
</hierarchy>
'@

$parsed = Parse-UiAutomatorDump $mockXml

$estimatedVfFps = Extract-Fps $parsed["is.xyz.mpv:id/statsTextView"]
$frameDropCount = Extract-DropCount $parsed["is.xyz.mpv:id/diagnosticsHudDropped"]

$decodeText = $parsed["is.xyz.mpv:id/diagnosticsHudDecode"]
$arrowIdx = $decodeText.IndexOf([char]0x2192)
$hwdecCurrent = $null
if ($arrowIdx -ge 0) {
    $hwdecCurrent = ($decodeText.Substring($arrowIdx + 1).Trim() -split '\s+')[0]
}

$cacheText = $parsed["is.xyz.mpv:id/diagnosticsHudCache"]
$cacheState = $null
$cm = [regex]::Match($cacheText, '(\d+)%')
if ($cm.Success) { $cacheState = $cm.Groups[1].Value }

Assert-Equal 23.976 $estimatedVfFps "estimated_vf_fps 解析为 23.976"
Assert-Equal 2 $frameDropCount "frame_drop_count 解析为 2"
Assert-equal "vaapi-copy" $hwdecCurrent "hwdec-current 解析为 vaapi-copy"
Assert-Equal "85" $cacheState "cache_state 解析为 85"

# 兼容旧 mock 格式（FPS: xx / Dropped: n）
$legacyXml = '<hierarchy><node resource-id="is.xyz.mpv:id/statsTextView" text="FPS: 23.97"/><node resource-id="is.xyz.mpv:id/hudTextView" text="Dropped: 2"/></hierarchy>'
$legacy = Parse-UiAutomatorDump $legacyXml
Assert-Equal 23.97 (Extract-Fps $legacy["is.xyz.mpv:id/statsTextView"]) "legacy estimated_vf_fps 解析为 23.97"
Assert-Equal 2 (Extract-DropCount $legacy["is.xyz.mpv:id/hudTextView"]) "legacy frame_drop_count 解析为 2"
