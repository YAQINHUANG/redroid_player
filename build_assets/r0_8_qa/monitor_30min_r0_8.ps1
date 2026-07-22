# R0-8 30min stability regression monitor
# Collects HUD screenshot + logcat + meminfo + GPU freq + CPU usage every 5min

$ErrorActionPreference = 'Continue'
$device = '192.168.192.159:5556'
$outDir = 'e:\Qin\ai\redroid_player\build_output\r0_8_qa\stability_30min'
if (-not (Test-Path $outDir)) { New-Item -ItemType Directory -Path $outDir -Force | Out-Null }

$startTime = Get-Date
"=== R0-8 30min monitor start: $startTime ===" | Out-File "$outDir\monitor_log.txt" -Encoding UTF8

$baselineMem = & adb -s $device shell "dumpsys meminfo is.xyz.mpv" | Select-String "TOTAL"
"[$(Get-Date)] baseline meminfo TOTAL: $baselineMem" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8
$baselineMem | Out-File "$outDir\baseline_meminfo.txt" -Encoding UTF8

for ($i = 1; $i -le 6; $i++) {
    $min = $i * 5
    "[$(Get-Date)] waiting 5 min (collecting ${min}min)..." | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8
    Start-Sleep -Seconds 300

    $ts = Get-Date -Format 'HHmmss'
    $screen = "$outDir\hud_${min}min_${ts}.png"
    $log = "$outDir\logcat_${min}min_${ts}.txt"
    $mem = "$outDir\meminfo_${min}min_${ts}.txt"

    & adb -s $device exec-out screencap -p > $screen
    $sz = (Get-Item $screen).Length
    "[$(Get-Date)] screenshot ${min}min: $screen ($sz bytes)" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

    & adb -s $device logcat -d -v time -t 2000 | Select-String -Pattern "mpv|smb_stream|smb2|SmbError|SmbCookie|vaapi|hwdec|libva" | Select-Object -Last 500 | Out-File $log -Encoding UTF8
    $logSz = (Get-Item $log).Length
    "[$(Get-Date)] logcat ${min}min: $log ($logSz bytes)" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

    & adb -s $device shell "dumpsys meminfo is.xyz.mpv" | Out-File $mem -Encoding UTF8
    $totalLine = (Get-Content $mem) | Select-String "TOTAL"
    "[$(Get-Date)] meminfo ${min}min: $totalLine" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

    $gpuFreq = & adb -s $device shell "cat /sys/class/drm/card0/gt_cur_freq_mhz"
    "[$(Get-Date)] GPU freq ${min}min: $gpuFreq MHz" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

    $cpu = & adb -s $device shell "top -n 1 -b | grep is.xyz.mpv" 2>$null
    "[$(Get-Date)] CPU ${min}min: $cpu" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

    $proc = & adb -s $device shell "ps -A | grep is.xyz.mpv | head -3"
    "[$(Get-Date)] process ${min}min: $proc" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

    $criticalErrors = & adb -s $device logcat -d -v time -t 2000 | Select-String -Pattern "failed to start|eof-reached|FATAL|SIGSEGV|ANR in is.xyz.mpv"
    if ($criticalErrors) {
        "[$(Get-Date)] CRITICAL error detected: $criticalErrors" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8
        $criticalErrors | Out-File "$outDir\critical_errors_${min}min.txt" -Encoding UTF8
    }
}

& adb -s $device shell "input tap 540 540"
Start-Sleep -Seconds 2
& adb -s $device exec-out screencap -p > "$outDir\hud_30min_final.png"
& adb -s $device shell "dumpsys meminfo is.xyz.mpv" | Out-File "$outDir\meminfo_30min_final.txt" -Encoding UTF8

$endTime = Get-Date
$elapsed = ($endTime - $startTime).TotalMinutes
"=== R0-8 30min monitor end: $endTime (elapsed $elapsed min) ===" | Out-File "$outDir\monitor_log.txt" -Append -Encoding UTF8

"===== R0-8 30min stability summary =====" | Out-File "$outDir\summary.txt" -Encoding UTF8
"Start: $startTime" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"End: $endTime" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"Elapsed: $elapsed min" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"Baseline meminfo: $baselineMem" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"Final meminfo: $totalLine" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"Critical error files: $((Get-ChildItem $outDir -Filter 'critical_errors_*.txt').Count)" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"Manual checks:" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"1. No premature EOF (no eof-reached in logcat until playback ends)" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"2. No 'failed to start' decode errors" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"3. CPU usage drop >= 40% vs software decode" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"4. meminfo TOTAL growth < 10% over 30min" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
"5. HUD always shows vaapi-copy (no fallback)" | Out-File "$outDir\summary.txt" -Append -Encoding UTF8
