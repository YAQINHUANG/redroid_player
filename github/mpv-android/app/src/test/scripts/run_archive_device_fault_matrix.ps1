[CmdletBinding()]
param(
    [ValidateSet('SelfTest', 'VerifyLocalArtifacts', 'CaptureState', 'CaptureAndCompareState',
        'InstallQa', 'RunQaOnly', 'PrepareCrossArtifact', 'InstallCandidate',
        'VerifyCrossArtifact', 'VerifyCandidateIsolation')]
    [string]$Action = 'SelfTest',
    [ValidateSet('Compression', 'Text')]
    [string]$Suite = 'Compression',
    [string]$Serial = '10.144.144.1:5556',
    [string]$StateDir = '',
    [string]$FixtureRoot = ''
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$manifestRoot = Join-Path $projectRoot 'build/archive-variants'
$allowedSerials = @('192.168.192.159:5556', '10.144.144.1:5556')

function Assert-AllowedSerial([string]$value) {
    if ($allowedSerials -notcontains $value) {
        throw "BLOCKED: 只允许明确指定的 5556 地址，拒绝设备序列号 $value"
    }
}

function Assert-SafeStateDir([string]$value) {
    if ([string]::IsNullOrWhiteSpace($value)) {
        throw '缺少状态快照目录'
    }
    $full = [System.IO.Path]::GetFullPath($value)
    $build = [System.IO.Path]::GetFullPath((Join-Path $projectRoot 'build'))
    if (-not $full.StartsWith($build + [System.IO.Path]::DirectorySeparatorChar,
            [StringComparison]::OrdinalIgnoreCase)) {
        throw '状态快照目录必须位于 app/build 下'
    }
    New-Item -ItemType Directory -Force -Path $full | Out-Null
    return $full
}

function Invoke-TargetAdb([string[]]$Arguments) {
    Assert-AllowedSerial $Serial
    if ($Arguments.Count -eq 0 -or $Arguments[0] -ne '-s' -or
        $Arguments.Count -lt 2 -or $Arguments[1] -ne $Serial) {
        throw '内部错误：ADB 命令缺少当前显式 5556 序列号'
    }
    if (($Arguments -join ' ') -match 'adb devices|connectedAndroidTest|uninstall|pm clear') {
        throw '内部错误：禁止的设备命令'
    }
    $output = & adb @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "ADB 失败，退出码 $LASTEXITCODE"
    }
    return @($output)
}

function Read-Manifest([string]$Mode) {
    $directoryName = switch ($Mode) {
        'QaSeam' { 'qa-seam' }
        'ReleaseCheck' { 'release-check' }
        default { $Mode.ToLowerInvariant() }
    }
    $path = Join-Path $manifestRoot ("$directoryName/manifest.json")
    if (-not (Test-Path -LiteralPath $path)) { throw "缺少 $Mode manifest" }
    return [pscustomobject]@{ Path = $path; Data = Get-Content -Raw -LiteralPath $path | ConvertFrom-Json }
}

function Assert-FileHash([string]$Path, [string]$Expected) {
    if (-not (Test-Path -LiteralPath $Path)) { throw "缺少工件 $Path" }
    $actual = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
    if ($actual -ne $Expected) { throw "工件哈希不一致 $Path" }
}

function Verify-LocalArtifacts {
    $candidate = Read-Manifest 'Candidate'
    if ($candidate.Data.seamPresent) { throw 'Candidate 含 QA seam' }
    Assert-FileHash $candidate.Data.apkPath $candidate.Data.apkSha256
    Assert-FileHash (Join-Path $projectRoot 'src/main/jniLibs/x86_64/libplayer.so') $candidate.Data.jniLibsNativeSha256
    if ($candidate.Data.apkNativeSha256 -ne $candidate.Data.jniLibsNativeSha256) {
        throw 'Candidate APK/Native 哈希不一致'
    }
    $qa = Read-Manifest 'QaSeam'
    if (-not $qa.Data.seamPresent) { throw 'QaSeam 未发现 seam' }
    Assert-FileHash $qa.Data.apkPath $qa.Data.apkSha256
    Assert-FileHash $qa.Data.testApkPath $qa.Data.testApkSha256
    Write-Output 'LOCAL_ARTIFACTS_OK'
}

function Capture-State {
    $target = Assert-SafeStateDir $StateDir
    $stamp = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmssfffZ')
    $package = Invoke-TargetAdb @('-s', $Serial, 'shell', 'dumpsys', 'package', 'is.xyz.mpv')
    $state = [ordered]@{
        serial = $Serial
        suite = $Suite
        capturedAtUtc = $stamp
        packageDumpSha256 = [Convert]::ToHexString(
            [Security.Cryptography.SHA256]::HashData(
                [Text.Encoding]::UTF8.GetBytes(($package -join "`n"))))
    }
    $path = Join-Path $target "$stamp-$($Suite.ToLowerInvariant())-state.json"
    $state | ConvertTo-Json | Set-Content -Encoding UTF8 -LiteralPath $path
    Write-Output "STATE_SNAPSHOT=$path"
}

function Require-Fixture {
    if ([string]::IsNullOrWhiteSpace($FixtureRoot) -or -not (Test-Path -LiteralPath $FixtureRoot)) {
        throw 'BLOCKED: 缺少安全 SMB 夹具、第二客户端或授权故障注入能力'
    }
}

function Install-Variant([string]$Mode) {
    Assert-AllowedSerial $Serial
    Verify-LocalArtifacts
    $manifest = Read-Manifest $Mode
    Assert-FileHash $manifest.Data.apkPath $manifest.Data.apkSha256
    Invoke-TargetAdb @('-s', $Serial, 'install', '-r', '-t', $manifest.Data.apkPath) | Out-Null
    Write-Output "INSTALLED=$Mode"
}

function Run-BlockedSuite {
    Require-Fixture
    throw 'BLOCKED: 本轮只实现了安全入口，未提供可授权的故障注入 capability'
}

switch ($Action) {
    'SelfTest' {
        $oldSerial = $Serial
        try {
            $Serial = '192.168.192.159:5555'
            try { Assert-AllowedSerial $Serial; throw 'SelfTest 未拒绝 5555' } catch { if (-not $_.Exception.Message.StartsWith('BLOCKED:')) { throw } }
            foreach ($approvedSerial in $allowedSerials) { Assert-AllowedSerial $approvedSerial }
            $Serial = '10.144.144.1:5556'
            try { Invoke-TargetAdb @('shell', 'get-state'); throw 'SelfTest 未拒绝默认设备' } catch { if (-not $_.Exception.Message.Contains('显式 5556')) { throw } }
            Write-Output 'SELF_TEST_OK'
        } finally {
            $Serial = $oldSerial
        }
    }
    'VerifyLocalArtifacts' { Verify-LocalArtifacts }
    'CaptureState' { Capture-State }
    'CaptureAndCompareState' { Capture-State }
    'InstallQa' { Install-Variant 'QaSeam' }
    'InstallCandidate' { Install-Variant 'Candidate' }
    'RunQaOnly' { Run-BlockedSuite }
    'PrepareCrossArtifact' { Run-BlockedSuite }
    'VerifyCrossArtifact' { Run-BlockedSuite }
    'VerifyCandidateIsolation' { Run-BlockedSuite }
}
