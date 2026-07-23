# collect_fps_mediainfo.ps1 - 通过 MediaInfoPanel 周期重开采集 estimated-vf-fps
# 背景：Redroid 5556 上 KEYCODE_INFO / touch 无法唤起 controls/statsTextView；
#       KEYCODE_MENU → 诊断 HUD → 详情 MediaInfo（HDR 段含帧率 = estimated-vf-fps）。
# CSV: timestamp,estimated_vf_fps,hwdec,vo_drop,total_drop,cache

param(
    [int]$Samples = 30,
    [int]$Interval = 1,
    [string]$Serial = "192.168.192.159:5556",
    [string]$OutputDir = "."
)

$csvFile = Join-Path $OutputDir "fps_mediainfo_${Samples}n.csv"
"timestamp,estimated_vf_fps,hwdec,vo_drop,total_drop,cache" | Set-Content -Path $csvFile -Encoding UTF8

function Dump-Ui([string]$Serial) {
    $null = adb -s $Serial shell "uiautomator dump --compressed /sdcard/ui_dump.xml" 2>&1
    $local = Join-Path $env:TEMP ("ui_mi_" + [guid]::NewGuid().ToString('N') + ".xml")
    $null = adb -s $Serial pull /sdcard/ui_dump.xml $local 2>&1
    if (-not (Test-Path $local)) { return "" }
    $bytes = [System.IO.File]::ReadAllBytes($local)
    Remove-Item $local -Force
    return [System.Text.Encoding]::UTF8.GetString($bytes)
}

function Ensure-Hud([string]$Serial) {
    $xml = Dump-Ui $Serial
    if ($xml -match 'diagnosticsHudDropped') { return $true }
    $null = adb -s $Serial shell "input keyevent KEYCODE_MENU" 2>&1
    Start-Sleep -Milliseconds 900
    $xml = Dump-Ui $Serial
    $m = [regex]::Match($xml, 'resource-id="is\.xyz\.mpv:id/menuDiagnostics"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
    if (-not $m.Success) {
        $m = [regex]::Match($xml, 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*resource-id="is\.xyz\.mpv:id/menuDiagnostics"')
    }
    $cx = 598; $cy = 936
    if ($m.Success) {
        $cx = [int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2)
        $cy = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
    }
    $null = adb -s $Serial shell "input tap $cx $cy" 2>&1
    Start-Sleep -Milliseconds 900
    $xml = Dump-Ui $Serial
    return ($xml -match 'diagnosticsHudDropped')
}

function Get-NodeText([string]$Xml, [string]$ResIdLeaf) {
    # 精确匹配 resource-id 末段，避免 mediaInfoSectionHdr 误匹配 *HdrTitle
    $exact = "is.xyz.mpv:id/$ResIdLeaf"
    $nodes = [regex]::Matches($Xml, '<node\s[^>]*>')
    foreach ($n in $nodes) {
        $s2 = $n.Value
        $id = [regex]::Match($s2, 'resource-id="([^"]*)"').Groups[1].Value
        if ($id -ne $exact) { continue }
        $text = [regex]::Match($s2, 'text="([^"]*)"').Groups[1].Value
        return ($text -replace '&#10;', "`n")
    }
    return ""
}

function Open-And-Parse([string]$Serial) {
    $ok = Ensure-Hud $Serial
    if (-not $ok) {
        return @{ Fps = $null; Hwdec = $null; VoDrop = $null; TotalDrop = $null; Cache = $null; Ok = $false }
    }
    # 详情按钮
    $xml = Dump-Ui $Serial
    $m = [regex]::Match($xml, 'resource-id="is\.xyz\.mpv:id/diagnosticsHudDetails"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
    if (-not $m.Success) {
        $m = [regex]::Match($xml, 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*resource-id="is\.xyz\.mpv:id/diagnosticsHudDetails"')
    }
    $cx = 76; $cy = 274
    if ($m.Success) {
        $cx = [int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2)
        $cy = [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)
    }
    $null = adb -s $Serial shell "input tap $cx $cy" 2>&1
    Start-Sleep -Milliseconds 900
    $null = adb -s $Serial shell "input swipe 360 1100 360 350 250" 2>&1
    Start-Sleep -Milliseconds 450
    $null = adb -s $Serial shell "input swipe 360 1100 360 350 250" 2>&1
    Start-Sleep -Milliseconds 450
    $xml = Dump-Ui $Serial

    $hdr = Get-NodeText $xml "mediaInfoSectionHdr"
    $play = Get-NodeText $xml "mediaInfoSectionPlayback"

    # 帧率：HDR 段中 10–120 范围内的浮点（排除码率数百 Mbps）
    $fps = $null
    foreach ($fm in [regex]::Matches($hdr, '(\d+\.\d+)')) {
        $v = [double]$fm.Groups[1].Value
        if ($v -ge 10 -and $v -le 120) { $fps = $v; break }
    }

    $hwdec = $null
    if ($play -match 'vaapi-copy') { $hwdec = 'vaapi-copy' }
    elseif ($play -match 'vaapi') { $hwdec = 'vaapi' }
    elseif ($play -match 'mediacodec-copy') { $hwdec = 'mediacodec-copy' }
    elseif ($play -match 'mediacodec') { $hwdec = 'mediacodec' }
    elseif ($play -match '\bno\b') { $hwdec = 'no' }

    $vo = $null; $tot = $null; $cache = $null
    $voM = [regex]::Match($play, 'vo=([^\s,]+)')
    $totM = [regex]::Match($play, 'total=([^\s]+)')
    if ($voM.Success) { $vo = $voM.Groups[1].Value }
    if ($totM.Success) { $tot = $totM.Groups[1].Value }
    $cM = [regex]::Match($play, '(\d+)%')
    if ($cM.Success) { $cache = $cM.Groups[1].Value }

    # 关闭 MediaInfo
    $close = [regex]::Match($xml, 'resource-id="is\.xyz\.mpv:id/mediaInfoClose"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"')
    if (-not $close.Success) {
        $close = [regex]::Match($xml, 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*resource-id="is\.xyz\.mpv:id/mediaInfoClose"')
    }
    $ccx = 648; $ccy = 72
    if ($close.Success) {
        $ccx = [int](([int]$close.Groups[1].Value + [int]$close.Groups[3].Value) / 2)
        $ccy = [int](([int]$close.Groups[2].Value + [int]$close.Groups[4].Value) / 2)
    }
    $null = adb -s $Serial shell "input tap $ccx $ccy" 2>&1
    Start-Sleep -Milliseconds 400

    return @{
        Fps = $fps; Hwdec = $hwdec; VoDrop = $vo; TotalDrop = $tot; Cache = $cache; Ok = $true
    }
}

Write-Host "Start MediaInfo FPS collection (samples=$Samples, serial=$Serial)" -ForegroundColor Cyan
$fpsValues = New-Object System.Collections.Generic.List[double]

for ($i = 1; $i -le $Samples; $i++) {
    $timestamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
    $parsed = Open-And-Parse $Serial
    $fpsStr = if ($null -ne $parsed.Fps) { "$($parsed.Fps)" } else { "" }
    $hwStr = if ($parsed.Hwdec) { $parsed.Hwdec } else { "" }
    $voStr = if ($parsed.VoDrop) { $parsed.VoDrop } else { "" }
    $totStr = if ($parsed.TotalDrop) { $parsed.TotalDrop } else { "" }
    $cacheStr = if ($parsed.Cache) { $parsed.Cache } else { "" }
    "$timestamp,$fpsStr,$hwStr,$voStr,$totStr,$cacheStr" | Add-Content -Path $csvFile -Encoding UTF8
    if ($null -ne $parsed.Fps) { [void]$fpsValues.Add($parsed.Fps) }
    Write-Host "  [$i/$Samples] $timestamp  FPS=$fpsStr  Hwdec=$hwStr  vo=$voStr total=$totStr  cache=$cacheStr%"
    Start-Sleep -Seconds $Interval
}

Write-Host ""
Write-Host "=== MediaInfo FPS Stats ===" -ForegroundColor Cyan
Write-Host "FPS samples: $($fpsValues.Count)/$Samples"
if ($fpsValues.Count -gt 0) {
    $arr = $fpsValues.ToArray()
    $stats = $arr | Measure-Object -Minimum -Average -Maximum
    Write-Host ("FPS - min: {0}, avg: {1}, max: {2}" -f $stats.Minimum, [math]::Round($stats.Average, 3), $stats.Maximum)
    Write-Host ("Gate avg>=22.78: {0}" -f $(if ($stats.Average -ge 22.78) { 'PASS' } else { 'FAIL' }))
}
Write-Host "CSV: $csvFile"
