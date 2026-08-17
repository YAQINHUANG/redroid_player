[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$ManifestPath,

    [string]$Serial = '192.168.192.159:5556',

    [string]$OutputPath = ''
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

if (@('192.168.192.159:5556', '10.144.144.1:5556') -notcontains $Serial) {
    throw 'BLOCKED: 设备证据只允许明确指定的 5556 地址，拒绝其他序列号。'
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
$scenarioPath = Join-Path (Split-Path -Parent $manifest) 'device-scenario.json'
$scenarioEvidence = 'NOT_RUN'
$scenarioRecordSha256 = $null
$scenarioStatus = 'NOT_RUN'
if (Test-Path -LiteralPath $scenarioPath -PathType Leaf) {
    $scenario = Get-Content -Raw -LiteralPath $scenarioPath -Encoding UTF8 | ConvertFrom-Json
    if ($scenario.device.installedApkSha256.ToUpperInvariant() -ne $remoteApkSha256) {
        throw '场景证据中的设备 APK 哈希与当前设备不一致'
    }
    $scenarioEvidence = 'BOUND_SCENARIO_RECORD'
    $scenarioRecordSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $scenarioPath).Hash.ToUpperInvariant()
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
    provenanceManifestSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $manifest).Hash.ToUpperInvariant()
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
$record | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath $output -Encoding UTF8
Write-Output "DEVICE_PROVENANCE=$output"
