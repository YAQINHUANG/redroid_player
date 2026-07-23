# collect_gpu_cpu.ps1 - GPU/CPU 周期采集脚本
# 通过 adb 周期采集 CPU 占用和 GPU 频率，输出 CSV 并汇总统计

param(
    [int]$Duration = 60,
    [string]$Mode = "vaapi",
    [string]$Serial = "192.168.192.159:5556",
    [string]$OutputDir = "."
)

. "$PSScriptRoot\parse_stats.ps1"

# CSV 文件路径
$csvFile = Join-Path $OutputDir "${Mode}_gpu_cpu_${Duration}s.csv"
"timestamp,cpu_pct,gpu_freq_mhz" | Set-Content -Path $csvFile -Encoding UTF8

$samples = @()
$endTime = (Get-Date).AddSeconds($Duration)
$iteration = 0

Write-Host "开始 GPU/CPU 采集 (时长=${Duration}s, 模式=${Mode}, 设备=${Serial})" -ForegroundColor Cyan

while ((Get-Date) -lt $endTime) {
    $iteration++
    $timestamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss"

    # 获取 CPU 占用：top -n 1 -b 输出中过滤 mpv 进程行
    $topLine = adb -s $Serial shell "top -n 1 -b" 2>$null | Select-String "is.xyz.mpv" | Select-Object -First 1
    $cpuPct = $null
    if ($topLine) {
        $cpuPct = Extract-CpuPct $topLine.ToString()
    }

    # 获取 GPU 频率
    $gpuFreqRaw = adb -s $Serial shell "cat /sys/class/drm/card0/gt_cur_freq_mhz" 2>$null
    $gpuFreq = $null
    if (-not [string]::IsNullOrWhiteSpace($gpuFreqRaw)) {
        $trimmed = $gpuFreqRaw.Trim()
        $freqVal = 0
        if ([int]::TryParse($trimmed, [ref]$freqVal)) {
            $gpuFreq = $freqVal
        }
    }

    # 写入 CSV 行
    $cpuStr = if ($null -ne $cpuPct) { "$cpuPct" } else { "" }
    $gpuStr = if ($null -ne $gpuFreq) { "$gpuFreq" } else { "" }
    "$timestamp,$cpuStr,$gpuStr" | Add-Content -Path $csvFile -Encoding UTF8

    $samples += [PSCustomObject]@{
        Timestamp = $timestamp
        CpuPct    = $cpuPct
        GpuFreq   = $gpuFreq
    }

    Write-Host "  [$iteration] $timestamp  CPU%=$cpuStr  GPU=$gpuStr" -ForegroundColor Gray
    Start-Sleep -Seconds 1
}

# 输出统计汇总
Write-Host ""
Write-Host "=== GPU/CPU 采集统计 ===" -ForegroundColor Cyan
Write-Host "采集时长: ${Duration}s"
Write-Host "采样数: $($samples.Count)"

$cpuValues = $samples | Where-Object { $null -ne $_.CpuPct } | ForEach-Object { $_.CpuPct }
$gpuValues = $samples | Where-Object { $null -ne $_.GpuFreq } | ForEach-Object { $_.GpuFreq }

if ($cpuValues.Count -gt 0) {
    $cpuStats = $cpuValues | Measure-Object -Minimum -Average -Maximum
    Write-Host ("CPU% - min: {0}, avg: {1}, max: {2}" -f $cpuStats.Minimum, [math]::Round($cpuStats.Average, 2), $cpuStats.Maximum)
}

if ($gpuValues.Count -gt 0) {
    $gpuStats = $gpuValues | Measure-Object -Minimum -Average -Maximum
    Write-Host ("GPU频率(MHz) - min: {0}, avg: {1}, max: {2}" -f $gpuStats.Minimum, [math]::Round($gpuStats.Average, 2), $gpuStats.Maximum)
}

Write-Host "CSV 文件: $csvFile"
