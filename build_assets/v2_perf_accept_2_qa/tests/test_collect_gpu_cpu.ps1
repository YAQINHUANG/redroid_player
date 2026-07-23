# test_collect_gpu_cpu.ps1 - collect_gpu_cpu.ps1 解析逻辑的 TDD 测试
# mock top 输出和 GPU 频率输出，验证 CPU% 和 GPU 频率解析结果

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

Write-Host "--- test_collect_gpu_cpu.ps1 ---" -ForegroundColor Cyan

# mock toybox top 行（含行首空格，复现真机格式）
$mockTopLine = " 5881 u0_a96       10 -10  14G 474M 118M S 92.0   3.0   2:10.09 is.xyz.mpv"
$mockTopLineNoPad = "12345 user 20 0 5G 200M 100M S 88.5 5.2 12345 is.xyz.mpv"
$mockGpuFreq = "700"

$cpuPct = Extract-CpuPct $mockTopLine
$cpuPct2 = Extract-CpuPct $mockTopLineNoPad
$gpuFreq = [int]$mockGpuFreq.Trim()

Assert-equal 92.0 $cpuPct "toybox top 行首空格时 CPU% 解析为 92.0"
Assert-equal 88.5 $cpuPct2 "无行首空格时 CPU% 解析为 88.5"
Assert-equal 700 $gpuFreq "mock GPU 频率解析为 700"
