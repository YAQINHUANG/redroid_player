# monitor_30min_v2.ps1 - V2-PERF-ACCEPT-2 主线 2：30min 稳定性监控
# 基于 V54/R0-8 monitor_30min 改进：每 5min 采 HUD 截图 + logcat + meminfo + GPU/CPU
# 密码过滤：logcat 仅保留 pass_len= 相关行语义，禁止明文 password=

param(
    [string]$Serial = "192.168.192.159:5556",
    [string]$OutputDir = "e:\Qin\ai\redroid_player\build_output\v2_perf_accept_2_qa\main2_30min",
    [int]$Intervals = 6,
    [int]$IntervalSeconds = 300
)

$ErrorActionPreference = 'Continue'
if (-not (Test-Path $OutputDir)) {
    New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
}

$startTime = Get-Date
$logFile = Join-Path $OutputDir "monitor_log.txt"
$summaryFile = Join-Path $OutputDir "summary.txt"

"=== V2-PERF-ACCEPT-2 30min monitor start: $startTime ===" | Out-File $logFile -Encoding UTF8
"Serial: $Serial" | Out-File $logFile -Append -Encoding UTF8

# 0min 基线
& adb -s $Serial exec-out screencap -p > (Join-Path $OutputDir "hud_00min.png")
& adb -s $Serial shell "dumpsys meminfo is.xyz.mpv" | Out-File (Join-Path $OutputDir "baseline_meminfo.txt") -Encoding UTF8
$baselinePss = (Select-String -Path (Join-Path $OutputDir "baseline_meminfo.txt") -Pattern 'TOTAL PSS:\s*(\d+)').Matches.Groups[1].Value
"[$(Get-Date)] baseline meminfo TOTAL PSS: $baselinePss" | Out-File $logFile -Append -Encoding UTF8
$baselineMem = "TOTAL PSS: $baselinePss"

$gpu0 = & adb -s $Serial shell "cat /sys/class/drm/card0/gt_cur_freq_mhz"
$cpu0 = & adb -s $Serial shell "top -n 1 -b" 2>$null | Select-String "is.xyz.mpv" | Select-Object -First 1
"[$(Get-Date)] baseline GPU=$gpu0 CPU=$cpu0" | Out-File $logFile -Append -Encoding UTF8

for ($i = 1; $i -le $Intervals; $i++) {
    $min = $i * 5
    "[$(Get-Date)] waiting ${IntervalSeconds}s (collecting ${min}min)..." | Out-File $logFile -Append -Encoding UTF8
    Start-Sleep -Seconds $IntervalSeconds

    $ts = Get-Date -Format 'HHmmss'
    $screen = Join-Path $OutputDir "hud_${min}min_${ts}.png"
    $log = Join-Path $OutputDir "logcat_${min}min_${ts}.txt"
    $mem = Join-Path $OutputDir "meminfo_${min}min_${ts}.txt"
    $topCsv = Join-Path $OutputDir "top_${min}min.csv"

    & adb -s $Serial exec-out screencap -p > $screen
    $sz = (Get-Item $screen).Length
    "[$(Get-Date)] screenshot ${min}min: $screen ($sz bytes)" | Out-File $logFile -Append -Encoding UTF8

    # logcat：过滤敏感字段；仅保留诊断相关关键字
    $rawLog = & adb -s $Serial logcat -d -v time -t 2000
    $filtered = $rawLog | Select-String -Pattern "mpv|smb_stream|smb2|SmbError|SmbCookie|vaapi|hwdec|libva|pass_len=|ANR|FATAL|SIGSEGV|eof-reached|failed to start"
    # 二次过滤：剔除可能含明文 password= 或 URI user:pass@ 的行
    $safe = $filtered | Where-Object {
        $line = $_.Line
        -not ($line -match 'password\s*=\s*\S+') -and -not ($line -match '://[^/\s]+:[^/\s]+@')
    }
    $safe | Out-File $log -Encoding UTF8
    "[$(Get-Date)] logcat ${min}min: $log ($((Get-Item $log).Length) bytes)" | Out-File $logFile -Append -Encoding UTF8

    & adb -s $Serial shell "dumpsys meminfo is.xyz.mpv" | Out-File $mem -Encoding UTF8
    $pssMatch = Select-String -Path $mem -Pattern 'TOTAL PSS:\s*(\d+)'
    $totalLine = if ($pssMatch) { "TOTAL PSS: $($pssMatch.Matches.Groups[1].Value)" } else { "TOTAL PSS: N/A" }
    "[$(Get-Date)] meminfo ${min}min: $totalLine" | Out-File $logFile -Append -Encoding UTF8

    $gpuFreq = & adb -s $Serial shell "cat /sys/class/drm/card0/gt_cur_freq_mhz"
    $cpu = & adb -s $Serial shell "top -n 1 -b" 2>$null | Select-String "is.xyz.mpv" | Select-Object -First 1
    "timestamp,cpu_line,gpu_freq_mhz" | Set-Content $topCsv -Encoding UTF8
    "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss'),$($cpu.Line),$($gpuFreq.Trim())" | Add-Content $topCsv -Encoding UTF8
    "[$(Get-Date)] GPU freq ${min}min: $gpuFreq MHz; CPU: $cpu" | Out-File $logFile -Append -Encoding UTF8

    $proc = & adb -s $Serial shell "ps -A | grep is.xyz.mpv | head -3"
    "[$(Get-Date)] process ${min}min: $proc" | Out-File $logFile -Append -Encoding UTF8

    $criticalErrors = $safe | Select-String -Pattern "failed to start|eof-reached|FATAL|SIGSEGV|ANR in is.xyz.mpv"
    if ($criticalErrors) {
        "[$(Get-Date)] CRITICAL error detected" | Out-File $logFile -Append -Encoding UTF8
        $criticalErrors | Out-File (Join-Path $OutputDir "critical_errors_${min}min.txt") -Encoding UTF8
    }
}

# 结束快照：点一下唤起控件后截图
& adb -s $Serial shell "input tap 540 540"
Start-Sleep -Seconds 2
& adb -s $Serial exec-out screencap -p > (Join-Path $OutputDir "hud_30min_final.png")
& adb -s $Serial shell "dumpsys meminfo is.xyz.mpv" | Out-File (Join-Path $OutputDir "meminfo_30min_final.txt") -Encoding UTF8

$endTime = Get-Date
$elapsed = ($endTime - $startTime).TotalMinutes
"=== V2-PERF-ACCEPT-2 30min monitor end: $endTime (elapsed $elapsed min) ===" | Out-File $logFile -Append -Encoding UTF8

@"
===== V2-PERF-ACCEPT-2 30min stability summary =====
Start: $startTime
End: $endTime
Elapsed: $elapsed min
Baseline meminfo: $baselineMem
Final meminfo: $totalLine
Critical error files: $((Get-ChildItem $OutputDir -Filter 'critical_errors_*.txt' -ErrorAction SilentlyContinue).Count)

Manual checks:
1. No crash/ANR/OOM
2. No premature EOF (no eof-reached until playback ends)
3. No 'failed to start' decode errors
4. Cache not continuously declining / no underrun storm
5. SMB connection stable (no reconnect storm)
6. meminfo TOTAL growth < 10% over 30min
7. HUD always shows vaapi-copy (no fallback)
8. Media size: >=80GB single or >=100GB multi-file cumulative; else PASS-WEAK (42GB X-Men, 47.5% deviation)
"@ | Out-File $summaryFile -Encoding UTF8

Write-Host "30min monitor complete. Evidence: $OutputDir" -ForegroundColor Green
