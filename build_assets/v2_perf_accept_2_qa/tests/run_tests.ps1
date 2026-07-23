# run_tests.ps1 - 运行全部测试并汇总 PASS/FAIL 结果

# 初始化全局计数器
$Global:TotalPass = 0
$Global:TotalFail = 0

Write-Host "================================" -ForegroundColor Yellow
Write-Host "运行全部 TDD 测试" -ForegroundColor Yellow
Write-Host "================================" -ForegroundColor Yellow
Write-Host ""

# dot-source 引入所有测试脚本（每个脚本内部会引入 parse_stats.ps1）
. "$PSScriptRoot\test_parse_stats.ps1"
Write-Host ""
. "$PSScriptRoot\test_collect_gpu_cpu.ps1"
Write-Host ""
. "$PSScriptRoot\test_collect_fps_drop.ps1"
Write-Host ""

# 汇总结果
Write-Host "================================" -ForegroundColor Yellow
Write-Host "测试汇总" -ForegroundColor Yellow
Write-Host "================================" -ForegroundColor Yellow
Write-Host ("PASS: {0}" -f $Global:TotalPass) -ForegroundColor Green
Write-Host ("FAIL: {0}" -f $Global:TotalFail) -ForegroundColor $(if ($Global:TotalFail -gt 0) { 'Red' } else { 'Green' })
Write-Host ""

if ($Global:TotalFail -gt 0) {
    Write-Host "存在失败测试！" -ForegroundColor Red
    exit 1
} else {
    Write-Host "全部测试通过。" -ForegroundColor Green
    exit 0
}
