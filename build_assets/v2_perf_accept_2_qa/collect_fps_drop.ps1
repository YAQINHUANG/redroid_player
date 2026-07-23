# collect_fps_drop.ps1 - 稳定帧 + 丢帧周期采集（方案 B）
# 通过 adb uiautomator dump 周期采样：
#   - statsTextView → estimated-vf-fps（需 stats_mode=native_fps）
#   - diagnosticsHudDropped → frame-drop-count（解码器层下界）
#   - diagnosticsHudDecode → hwdec-current
#   - diagnosticsHudCache / diagnosticsHudSmb → 旁证
# CSV: timestamp,estimated_vf_fps,frame_drop_count,hwdec_current,cache_state,smb_status

param(
    [int]$Duration = 90,
    [int]$Interval = 3,
    [string]$Serial = "192.168.192.159:5556",
    [string]$OutputDir = "."
)

. "$PSScriptRoot\parse_stats.ps1"

$csvFile = Join-Path $OutputDir "fps_drop_${Duration}s.csv"
"timestamp,estimated_vf_fps,frame_drop_count,hwdec_current,cache_state,smb_status" | Set-Content -Path $csvFile -Encoding UTF8

$samples = @()
$endTime = (Get-Date).AddSeconds($Duration)
$iteration = 0

Write-Host "Start FPS/drop collection (duration=${Duration}s, interval=${Interval}s, serial=${Serial})" -ForegroundColor Cyan

while ((Get-Date) -lt $endTime) {
    $iteration++
    $timestamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss"

    # 唤起控件以显示 statsTextView（stats_mode=native_fps）；HUD 独立常驻不受影响
    # KEYCODE_INFO = toggleControls；若控件已显示则开始淡出，下一轮再唤起
    $null = adb -s $Serial shell "input keyevent KEYCODE_INFO" 2>&1
    Start-Sleep -Milliseconds 500

    $null = adb -s $Serial shell "uiautomator dump --compressed /sdcard/ui_dump.xml" 2>&1
    $localXml = Join-Path $env:TEMP "ui_dump_$(Get-Random).xml"
    $null = adb -s $Serial pull /sdcard/ui_dump.xml $localXml 2>&1
    $xmlContent = ""
    if (Test-Path $localXml) {
        $xmlContent = Get-Content $localXml -Raw -Encoding UTF8
        Remove-Item $localXml -Force
    }

    $estimatedVfFps = $null
    $frameDropCount = $null
    $hwdecCurrent = $null
    $cacheState = $null
    $smbStatus = $null

    if ($xmlContent.Length -gt 0) {
        $parsed = Parse-UiAutomatorDump $xmlContent

        $statsText = $parsed["is.xyz.mpv:id/statsTextView"]
        if ($statsText) {
            $estimatedVfFps = Extract-Fps $statsText
        }

        $droppedText = $parsed["is.xyz.mpv:id/diagnosticsHudDropped"]
        if ($droppedText) {
            $frameDropCount = Extract-DropCount $droppedText
        }

        $decodeText = $parsed["is.xyz.mpv:id/diagnosticsHudDecode"]
        if ($decodeText) {
            $arrowIdx = $decodeText.IndexOf([char]0x2192)
            if ($arrowIdx -ge 0) {
                $afterArrow = $decodeText.Substring($arrowIdx + 1).Trim()
                $parts = $afterArrow -split '\s+'
                if ($parts.Length -gt 0) {
                    $hwdecCurrent = $parts[0]
                }
            }
        }

        $cacheText = $parsed["is.xyz.mpv:id/diagnosticsHudCache"]
        if ($cacheText) {
            $cm = [regex]::Match($cacheText, '(\d+)%')
            if ($cm.Success) {
                $cacheState = $cm.Groups[1].Value
            }
        }

        $smbText = $parsed["is.xyz.mpv:id/diagnosticsHudSmb"]
        if ($smbText) {
            $sm = [regex]::Match($smbText, 'SMB:\s*(\S+)')
            if ($sm.Success) {
                $smbStatus = $sm.Groups[1].Value
            } else {
                # 中文标签「SMB: xxx」或「本地」
                $sm2 = [regex]::Match($smbText, ':\s*(\S+)')
                if ($sm2.Success) {
                    $smbStatus = $sm2.Groups[1].Value
                }
            }
        }
    }

    $fpsStr = if ($null -ne $estimatedVfFps) { "$estimatedVfFps" } else { "" }
    $dropStr = if ($null -ne $frameDropCount) { "$frameDropCount" } else { "" }
    $hwdecStr = if ($null -ne $hwdecCurrent) { "$hwdecCurrent" } else { "" }
    $cacheStr = if ($null -ne $cacheState) { "$cacheState" } else { "" }
    $smbStr = if ($null -ne $smbStatus) { "$smbStatus" } else { "" }
    "$timestamp,$fpsStr,$dropStr,$hwdecStr,$cacheStr,$smbStr" | Add-Content -Path $csvFile -Encoding UTF8

    $samples += [PSCustomObject]@{
        Timestamp      = $timestamp
        EstimatedVfFps = $estimatedVfFps
        FrameDrop      = $frameDropCount
        HwdecCurrent   = $hwdecCurrent
        CacheState     = $cacheState
        SmbStatus      = $smbStatus
    }

    Write-Host "  [$iteration] $timestamp  FPS=$fpsStr  Drop=$dropStr  Hwdec=$hwdecStr  Cache=$cacheStr%  SMB=$smbStr  XmlLen=$($xmlContent.Length)"
    Start-Sleep -Seconds $Interval
}

Write-Host ""
Write-Host "=== FPS/Drop Collection Stats ===" -ForegroundColor Cyan
Write-Host "Duration: ${Duration}s"
Write-Host "Samples: $($samples.Count)"

$fpsValues = @($samples | Where-Object { $null -ne $_.EstimatedVfFps } | ForEach-Object { $_.EstimatedVfFps })
if ($fpsValues.Count -gt 0) {
    $fpsStats = $fpsValues | Measure-Object -Minimum -Average -Maximum
    Write-Host ("FPS - min: {0}, avg: {1}, max: {2}" -f $fpsStats.Minimum, [math]::Round($fpsStats.Average, 3), $fpsStats.Maximum)
    $gate = 23.976 * 0.95
    $avgOk = $fpsStats.Average -ge $gate
    Write-Host ("Gate avg>=22.78 (23.976*0.95): {0} (avg={1})" -f $(if ($avgOk) { 'PASS' } else { 'FAIL' }), [math]::Round($fpsStats.Average, 3))
} else {
    Write-Host "No FPS values collected (check stats_mode=native_fps)"
}

$dropValues = @($samples | Where-Object { $null -ne $_.FrameDrop } | ForEach-Object { $_.FrameDrop })
if ($dropValues.Count -gt 0) {
    $dropStats = $dropValues | Measure-Object -Minimum -Average -Maximum
    $firstDrop = $dropValues[0]
    $lastDrop = $dropValues[-1]
    $dropIncrement = $lastDrop - $firstDrop
    Write-Host ("Drop - min: {0}, avg: {1}, max: {2}" -f $dropStats.Minimum, [math]::Round($dropStats.Average, 2), $dropStats.Maximum)
    Write-Host "Drop increment (first->last): $dropIncrement"
    Write-Host ("Gate drop increment <=5: {0}" -f $(if ($dropIncrement -le 5) { 'PASS' } else { 'FAIL' }))
} else {
    Write-Host "No drop values collected (check HUD visible)"
}

$hwdecValues = @($samples | Where-Object { $null -ne $_.HwdecCurrent } | ForEach-Object { $_.HwdecCurrent } | Sort-Object -Unique)
Write-Host "hwdec-current unique: $($hwdecValues -join ', ')"

$cacheValues = @($samples | Where-Object { $null -ne $_.CacheState } | ForEach-Object { $_.CacheState } | Sort-Object -Unique)
Write-Host "Cache state unique: $($cacheValues -join ', ')"

Write-Host "CSV: $csvFile"
