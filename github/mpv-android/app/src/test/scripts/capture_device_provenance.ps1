[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$ManifestPath,

    [string]$Serial = '192.168.192.159:5556',

    [string]$OutputPath = ''
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$allowedSerials = @('192.168.192.159:5556', '10.144.144.1:5556', '100.89.227.112:5556')
if ($allowedSerials -notcontains $Serial) {
    throw "BLOCKED: 设备证据只允许 $($allowedSerials -join ', ')；SelfTest: run_archive_device_fault_matrix.ps1 -Action SelfTest。"
}

function Get-Sha256Bytes([byte[]]$Bytes) {
    $sha = [Security.Cryptography.SHA256]::Create()
    try {
        return ([Convert]::ToHexString($sha.ComputeHash($Bytes))).ToUpperInvariant()
    } finally {
        $sha.Dispose()
    }
}

function Resolve-InputPath([string]$Path) {
    if ([System.IO.Path]::IsPathRooted($Path)) {
        return [System.IO.Path]::GetFullPath($Path)
    }
    return [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $Path)
    )
}

function Invoke-TargetAdb([string[]]$Arguments) {
    $output = @(& adb '-s' $Serial @Arguments 2>&1)
    if ($LASTEXITCODE -ne 0) {
        throw "ADB 只读查询失败，退出码 $LASTEXITCODE"
    }
    return $output
}

$manifest = Resolve-InputPath $ManifestPath
if (-not (Test-Path -LiteralPath $manifest -PathType Leaf)) {
    throw "provenance manifest 不存在: $manifest"
}
$data = Get-Content -Raw -LiteralPath $manifest -Encoding UTF8 | ConvertFrom-Json
if ($data.binary.apkSha256 -notmatch '^[0-9A-Fa-f]{64}$') {
    throw 'manifest 缺少有效 APK SHA-256'
}
$manifestSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $manifest).Hash.ToUpperInvariant()
$scenarioPath = Join-Path (Split-Path -Parent $manifest) 'device-scenario.json'
$scenario = $null
$scenarioRecordSha256 = $null
if (Test-Path -LiteralPath $scenarioPath -PathType Leaf) {
    $scenarioBytes = [System.IO.File]::ReadAllBytes($scenarioPath)
    $scenarioRecordSha256 = Get-Sha256Bytes $scenarioBytes
    $scenarioJson = [Text.UTF8Encoding]::new($false, $true).GetString($scenarioBytes).TrimStart([char]0xFEFF)
    $scenario = $scenarioJson | ConvertFrom-Json
    if ($scenario.device.serial -ne $Serial -or
        $scenario.provenanceManifestSha256 -ne $manifestSha256 -or
        $scenario.device.installedApkSha256 -ne $data.binary.apkSha256) {
        throw '场景证据的 serial、manifest SHA-256 或 APK SHA-256 与当前采集不一致'
    }
}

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
$packageDump = @(Invoke-TargetAdb @('shell', 'dumpsys', 'package', 'is.xyz.mpv'))
$packageDumpSha256 = Get-Sha256Bytes ([Text.Encoding]::UTF8.GetBytes(($packageDump -join "`n")))
$scenarioEvidence = 'NOT_RUN'
$scenarioStatus = 'NOT_RUN'
if ($null -ne $scenario) {
    $scenarioEvidence = 'BOUND_SCENARIO_RECORD'
    $scenarioStatus = [string]$scenario.device.scenarioStatus
}

$output = if ([string]::IsNullOrWhiteSpace($OutputPath)) {
    Join-Path (Split-Path -Parent $manifest) 'device-provenance.json'
} else {
    Resolve-InputPath $OutputPath
}
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $output) | Out-Null
$record = [ordered]@{
    schemaVersion = 1
    capturedAtUtc = (Get-Date).ToUniversalTime().ToString('o')
    source = $data.source
    binary = $data.binary
    provenanceManifestSha256 = $manifestSha256
    device = [ordered]@{
        serial = $Serial
        package = 'is.xyz.mpv'
        installedApkPath = $remoteApkPath
        installedApkSha256 = $remoteApkSha256
        packageDumpSha256 = $packageDumpSha256
        evidenceBinding = 'EXACT_APK_HASH_MATCH'
        scenarioEvidence = $scenarioEvidence
        scenarioRecordPath = if ($scenarioEvidence -eq 'NOT_RUN') { $null } else { $scenarioPath }
        scenarioRecordSha256 = $scenarioRecordSha256
        scenarioStatus = $scenarioStatus
        scenarioBlocker = if ($scenarioEvidence -eq 'NOT_RUN') {
            '【外部条件阻断】设备场景和人工双指证据需另行授权并绑定本记录。'
        } else {
            '人工双指/物理触控仍未运行；场景记录仅覆盖当前 APK 的自动化启动证据。'
        }
    }
}
if ($null -ne $scenario -and
    (Get-FileHash -Algorithm SHA256 -LiteralPath $scenarioPath).Hash.ToUpperInvariant() -ne $scenarioRecordSha256) {
    throw '场景证据在采集期间被替换，拒绝绑定旧状态'
}
$record | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath $output -Encoding UTF8
Write-Output "DEVICE_PROVENANCE=$output"
