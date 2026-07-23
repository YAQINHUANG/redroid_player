# test_parse_stats.ps1 - parse_stats.ps1 函数的 TDD 测试
# 测试 Parse-UiAutomatorDump、Extract-Fps、Extract-DropCount、Extract-CpuPct

. "$PSScriptRoot\..\parse_stats.ps1"

# 初始化全局计数器（run_tests.ps1 可能已初始化）
if ($null -eq $Global:TotalPass) { $Global:TotalPass = 0 }
if ($null -eq $Global:TotalFail) { $Global:TotalFail = 0 }

# 断言函数：比较期望值与实际值
# 处理 $null 比较的特殊情况（避免 0 -eq $null 在 PowerShell 中返回 true）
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

Write-Host "--- test_parse_stats.ps1 ---" -ForegroundColor Cyan

# 测试 Parse-UiAutomatorDump：标准 XML 输入返回 2 个键值对
$mockXml = '<hierarchy><node resource-id="is.xyz.mpv:id/statsTextView" text="FPS: 23.97"/><node resource-id="is.xyz.mpv:id/hudTextView" text="Dropped: 3"/></hierarchy>'
$parsed = Parse-UiAutomatorDump $mockXml
Assert-Equal 2 $parsed.Count "Parse-UiAutomatorDump 返回 2 个键值对"

# 测试 Extract-Fps：正常输入和空输入
Assert-Equal 23.97 (Extract-Fps "FPS: 23.97") "Extract-Fps 解析 'FPS: 23.97' 返回 23.97"
Assert-Equal $null (Extract-Fps "") "Extract-Fps 空字符串返回 null"

# 测试 Extract-DropCount：正常输入和空输入
Assert-Equal 5 (Extract-DropCount "Dropped: 5") "Extract-DropCount 解析 'Dropped: 5' 返回 5"
Assert-Equal $null (Extract-DropCount "") "Extract-DropCount 空字符串返回 null"

# 测试 Extract-CpuPct：top 命令输出行（含行首空格的真机格式）
Assert-Equal 88.5 (Extract-CpuPct "12345 user 20 0 5G 200M 100M S 88.5 5.2 12345 is.xyz.mpv") "Extract-CpuPct 解析 top 输出行返回 88.5"
Assert-equal 92.0 (Extract-CpuPct " 5881 u0_a96       10 -10  14G 474M 118M S 92.0   3.0   2:10.09 is.xyz.mpv") "Extract-CpuPct 行首空格仍解析为 92.0"
