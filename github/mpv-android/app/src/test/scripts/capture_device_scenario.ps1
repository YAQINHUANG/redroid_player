[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$ManifestPath,

    [string]$Serial = '192.168.192.159:5556',

    [string]$Activity = 'is.xyz.mpv/.home.HomeActivity',

    [string]$IntentAction = '',

    [string]$IntentData = '',

    [string]$ExpectedLogPattern = '',

    [string]$OutputPath = ''
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if (@('192.168.192.159:5556', '10.144.144.1:5556') -notcontains $Serial) {
    throw 'BLOCKED: 设备场景证据只允许明确指定的 5556 地址。'
}

function Resolve-InputPath([string]$Path) {
    if ([System.IO.Path]::IsPathRooted($Path)) {
        return [System.IO.Path]::GetFullPath($Path)
    }
    return [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $Path))
}

function Get-Sha256Bytes([byte[]]$Bytes) {
    $sha = [Security.Cryptography.SHA256]::Create()
    try {
        return ([Convert]::ToHexString($sha.ComputeHash($Bytes))).ToUpperInvariant()
    } finally {
        $sha.Dispose()
    }
}

function Invoke-TargetAdb([string[]]$Arguments) {
    $output = @(& adb '-s' $Serial @Arguments 2>&1)
    if ($LASTEXITCODE -ne 0) {
        throw "ADB 5556 查询/场景失败，退出码 $LASTEXITCODE"
    }
    return $output
}

$manifest = Resolve-InputPath $ManifestPath
if (-not (Test-Path -LiteralPath $manifest -PathType Leaf)) {
    throw "provenance manifest 不存在: $manifest"
}
$data = Get-Content -Raw -LiteralPath $manifest -Encoding UTF8 | ConvertFrom-Json

$packageLines = @(Invoke-TargetAdb @('shell', 'pm', 'path', 'is.xyz.mpv'))
$baseLine = $packageLines | Where-Object { $_ -match '^package:.+\.apk\s*$' } | Select-Object -First 1
if ($null -eq $baseLine) {
    throw '设备未返回 is.xyz.mpv base.apk 路径'
}
$remoteApkPath = ([regex]::Match([string]$baseLine, '^package:(.+\.apk)\s*$')).Groups[1].Value
$hashLine = Invoke-TargetAdb @('shell', 'sha256sum', $remoteApkPath) | Select-Object -First 1
$remoteHashMatch = [regex]::Match([string]$hashLine, '^([0-9A-Fa-f]{64})\s+')
if (-not $remoteHashMatch.Success) {
    throw '设备未返回可解析的 APK SHA-256'
}
$remoteApkSha256 = $remoteHashMatch.Groups[1].Value.ToUpperInvariant()
if ($remoteApkSha256 -ne $data.binary.apkSha256.ToUpperInvariant()) {
    throw "设备 APK 与 provenance 不一致: device=$remoteApkSha256 manifest=$($data.binary.apkSha256)"
}

$launchArguments = @('shell', 'am', 'start', '-W')
if (-not [string]::IsNullOrWhiteSpace($IntentAction)) {
    $launchArguments += @('-a', $IntentAction)
}
if (-not [string]::IsNullOrWhiteSpace($IntentData)) {
    $launchArguments += @('-d', $IntentData)
}
$launchArguments += @('-n', $Activity)
$launchOutput = @(Invoke-TargetAdb $launchArguments)
$launchStatus = ($launchOutput | Where-Object { $_ -match '^Status:\s*' } | Select-Object -First 1)
$pidText = (Invoke-TargetAdb @('shell', 'pidof', 'is.xyz.mpv')) -join ' '
$pidMatch = [regex]::Match($pidText, '\b(\d+)\b')
$processId = if ($pidMatch.Success) { $pidMatch.Groups[1].Value } else { '' }
if ([string]::IsNullOrWhiteSpace($processId)) {
    throw 'HomeActivity 启动后未取得 is.xyz.mpv PID'
}

$log = @(Invoke-TargetAdb @('shell', 'logcat', '-d', '--pid', $processId, '-v', 'threadtime', '-t', '500'))
$activityDump = @(Invoke-TargetAdb @('shell', 'dumpsys', 'activity', 'activities'))
$fatalLines = @($log | Where-Object { $_ -match 'FATAL EXCEPTION|ANR in|am_anr|AndroidRuntime' })
$expectedLogMatches = if ([string]::IsNullOrWhiteSpace($ExpectedLogPattern)) {
    @()
} else {
    @($log | Where-Object { $_ -match $ExpectedLogPattern })
}
$fatalCount = @($fatalLines).Count
$expectedLogMatchCount = @($expectedLogMatches).Count
$resumed = ($activityDump -join "`n") -match [regex]::Escape($Activity)
$launchOk = $null -ne $launchStatus -and ([string]$launchStatus -match '^Status:\s*ok\s*$')
$expectedRejectPass =
    -not [string]::IsNullOrWhiteSpace($ExpectedLogPattern) -and
    $expectedLogMatchCount -gt 0 -and
    $fatalCount -eq 0
$scenarioStatus = if ($expectedRejectPass) {
    'EXPECTED_REJECT_PASS'
} elseif ($launchOk -and $resumed -and $fatalCount -eq 0) {
    'LAUNCH_PASS'
} else {
    'LAUNCH_FAIL'
}

$manifestDirectory = Split-Path -Parent $manifest
$output = if ([string]::IsNullOrWhiteSpace($OutputPath)) {
    Join-Path $manifestDirectory 'device-scenario.json'
} else {
    Resolve-InputPath $OutputPath
}
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $output) | Out-Null
$logPath = [System.IO.Path]::ChangeExtension($output, '.log')
$log -join "`r`n" | Set-Content -LiteralPath $logPath -Encoding UTF8
$dumpSha256 = Get-Sha256Bytes ([Text.Encoding]::UTF8.GetBytes(($activityDump -join "`n")))

$record = [ordered]@{
    schemaVersion = 1
    capturedAtUtc = (Get-Date).ToUniversalTime().ToString('o')
    provenanceManifestSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $manifest).Hash.ToUpperInvariant()
    source = $data.source
    binary = $data.binary
    device = [ordered]@{
        serial = $Serial
        package = 'is.xyz.mpv'
        installedApkPath = $remoteApkPath
        installedApkSha256 = $remoteApkSha256
        artifactBinding = 'EXACT_APK_HASH_MATCH'
        activity = $Activity
        intentAction = $IntentAction
        intentData = $IntentData
        expectedLogPattern = if ([string]::IsNullOrWhiteSpace($ExpectedLogPattern)) { $null } else { $ExpectedLogPattern }
         expectedLogMatchCount = $expectedLogMatchCount
        launchStatus = [string]$launchStatus
        pid = $processId
        resumedActivityObserved = $resumed
        processLogPath = $logPath
        processLogSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $logPath).Hash.ToUpperInvariant()
        activityDumpSha256 = $dumpSha256
         fatalOrAnrLines = $fatalCount
        scenarioStatus = $scenarioStatus
        manualTouchEvidence = 'NOT_RUN'
        manualTouchBlocker = '【外部条件阻断】本轮未执行人工双指；该字段不等同于要求非 Redroid 实体 Android。'
    }
}
$record | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath $output -Encoding UTF8
Write-Output "DEVICE_SCENARIO=$output"
