[CmdletBinding()]
param(
    [ValidateSet('SelfTest', 'VerifyLocalArtifacts', 'CaptureState', 'CaptureAndCompareState',
        'InstallQa', 'RunQaOnly', 'PrepareCrossArtifact', 'InstallCandidate',
        'VerifyCrossArtifact', 'VerifyCandidateIsolation')]
    [string]$Action = 'SelfTest',
    [ValidateSet('Compression', 'Text')]
    [string]$Suite = 'Compression',
    [string]$Serial = '',
    [string]$StateDir = '',
    [string]$FixtureRoot = '',
    [string]$Method = 'markerTamperIsRejected',
    [string]$BaselineState = '',
    [string]$ArtifactRoot = '',
    [string]$AdbExecutable = 'adb',
    [string]$OfflineAdbScript = '',
    [ValidateRange(1, 180000)][int]$TimeoutMs = 120000
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$manifestRoot = Join-Path $projectRoot 'build/archive-variants'
if ($ArtifactRoot) {
    if (-not $OfflineAdbScript) { throw '只允许离线进程 selftest 改用自有工件根' }
    $manifestRoot = $ArtifactRoot
}
$allowedSerials = @('192.168.192.159:5556', '10.144.144.1:5556', '100.89.227.112:5556')

function Assert-AllowedSerial([string]$value) {
    if ($allowedSerials -notcontains $value) {
        throw "BLOCKED: 只允许 $($allowedSerials -join ', ')，拒绝设备序列号 $value；SelfTest: -Action SelfTest"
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
        throw '内部错误：ADB 命令缺少当前显式 -s 序列号'
    }
    if (($Arguments -join ' ') -match 'adb devices|connectedAndroidTest|uninstall|pm clear') {
        throw '内部错误：禁止的设备命令'
    }
    $target = Assert-SafeStateDir $StateDir
    $startInfo = [Diagnostics.ProcessStartInfo]::new()
    $startInfo.FileName = $AdbExecutable
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $startInfo.Environment['TEMP'] = $target
    $startInfo.Environment['TMP'] = $target
    if ($OfflineAdbScript) {
        $offlinePath = [IO.Path]::GetFullPath($OfflineAdbScript)
        $buildPath = [IO.Path]::GetFullPath((Join-Path $projectRoot 'build'))
        if (-not $offlinePath.StartsWith($buildPath + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) { throw 'fake ADB 只允许本项目 build 内脚本' }
        foreach ($item in @('-I', '-B', $offlinePath)) { $startInfo.ArgumentList.Add($item) }
    }
    foreach ($item in $Arguments) { $startInfo.ArgumentList.Add($item) }
    $process = [Diagnostics.Process]::new()
    $process.StartInfo = $startInfo
    $id = [Guid]::NewGuid().ToString('N')
    [IO.File]::WriteAllText((Join-Path $target "$id-command.json"),
        (@{ executable = $AdbExecutable; prefix = $OfflineAdbScript; argv = $Arguments } | ConvertTo-Json -Depth 4), [Text.UTF8Encoding]::new($false))
    try {
        if (-not $process.Start()) { throw 'ADB 进程未启动' }
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        $timedOut = -not $process.WaitForExit($TimeoutMs)
        if ($timedOut) { $process.Kill($true); $process.WaitForExit() }
        $text = $stdout.GetAwaiter().GetResult()
        $errorText = $stderr.GetAwaiter().GetResult()
        $code = $process.ExitCode
        [IO.File]::WriteAllText((Join-Path $target "$id-stdout.txt"), $text, [Text.UTF8Encoding]::new($false))
        [IO.File]::WriteAllText((Join-Path $target "$id-stderr.txt"), $errorText, [Text.UTF8Encoding]::new($false))
        [IO.File]::WriteAllText((Join-Path $target "$id-exit.json"),
            (@{exitCode=$code;timedOut=$timedOut}|ConvertTo-Json), [Text.UTF8Encoding]::new($false))
        if ($timedOut) { throw 'ADB 超时；远端是否完成未知，停止该链' }
        if ($code -ne 0) { throw "ADB 失败，退出码 $code" }
        return @($text -split '\r?\n' | Where-Object Length -gt 0)
    } finally { $process.Dispose() }
}

function Read-Manifest([string]$Mode) {
    $directoryName = switch ($Mode) {
        'QaSeam' { 'qa-seam' }
        'ReleaseCheck' { 'release-check' }
        default { $Mode.ToLowerInvariant() }
    }
    $path = Join-Path $manifestRoot ("$directoryName/manifest.json")
    if (-not (Test-Path -LiteralPath $path)) { throw "缺少 $Mode manifest" }
    $data = Get-Content -Raw -LiteralPath $path | ConvertFrom-Json
    if ($data.status -cne 'COMPLETE_GUARDS_PASSED' -or $data.finalGuard.passed -ne $true) { throw '工件没有最终成功守卫' }
    Assert-FileHash $data.finalGuard.nativeInventoryPath $data.finalGuard.nativeInventorySha256
    return [pscustomobject]@{ Path = $path; Data = $data }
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
    Assert-FileHash $candidate.Data.nativePath $candidate.Data.jniLibsNativeSha256
    if ($candidate.Data.apkNativeSha256 -ne $candidate.Data.jniLibsNativeSha256) {
        throw 'Candidate APK/Native 哈希不一致'
    }
    $qa = Read-Manifest 'QaSeam'
    if (-not $qa.Data.seamPresent) { throw 'QaSeam 未发现 seam' }
    Assert-FileHash $qa.Data.apkPath $qa.Data.apkSha256
    Assert-FileHash $qa.Data.testApkPath $qa.Data.testApkSha256
    $golden='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
    if ($candidate.Data.appSigningCertSha256 -cne $golden -or $qa.Data.appSigningCertSha256 -cne $golden -or
        $qa.Data.testSigningCertSha256 -cne $golden -or $qa.Data.testIdentityVerified -ne $true -or
        $qa.Data.testApplicationId -cne 'is.xyz.mpv.test' -or $qa.Data.targetPackage -cne 'is.xyz.mpv' -or
        $qa.Data.testRunner -cne 'is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner') { throw 'App/Test 签名或测试目标绑定不符' }
    foreach ($manifest in @($candidate, $qa)) {
        if (@($manifest.Data.sourceBindings).Count -eq 0) { throw '缺少真实源绑定' }
        foreach ($source in $manifest.Data.sourceBindings) { Assert-FileHash $source.path $source.sha256 }
    }
    Write-Output 'LOCAL_ARTIFACTS_OK'
}

function Capture-State {
    $target = Assert-SafeStateDir $StateDir
    $stamp = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmssfffZ')
    $package = Invoke-TargetAdb @('-s', $Serial, 'shell', 'dumpsys', 'package', 'is.xyz.mpv')
    $installTime = @($package | Where-Object { $_ -match '^\s*firstInstallTime=(.+)$' })
    if ($installTime.Count -ne 1) { throw '安装身份不可唯一读取' }
    $configuration = @(Invoke-TargetAdb @('-s', $Serial, 'shell', 'run-as', 'is.xyz.mpv',
        'sha256sum', 'shared_prefs/smb_roots_manual.xml'))
    if ($configuration.Count -ne 1 -or $configuration[0] -notmatch '^([0-9a-fA-F]{64})\s+shared_prefs/smb_roots_manual.xml$') { throw 'SMB 配置摘要读取失败' }
    $configHash = $Matches[1].ToLowerInvariant()
    $state = [ordered]@{
        serial = $Serial
        suite = $Suite
        capturedAtUtc = $stamp
        firstInstallTime = ([regex]::Match($installTime[0], 'firstInstallTime=(.+)$').Groups[1].Value).Trim()
        configurationSha256 = $configHash
        packageDumpSha256 = [Convert]::ToHexString(
            [Security.Cryptography.SHA256]::HashData(
                [Text.Encoding]::UTF8.GetBytes(($package -join "`n"))))
    }
    $path = Join-Path $target "$stamp-$($Suite.ToLowerInvariant())-state.json"
    $state | ConvertTo-Json | Set-Content -Encoding UTF8 -LiteralPath $path
    Write-Output "STATE_SNAPSHOT=$path"
    return [pscustomobject]@{ Path=$path; Data=[pscustomobject]$state }
}

function Compare-State {
    if (-not (Test-Path -LiteralPath $BaselineState -PathType Leaf)) { throw '缺少片前真实状态' }
    $before = Get-Content -LiteralPath $BaselineState -Raw | ConvertFrom-Json
    $captured = @(Capture-State)
    $after = $captured[-1].Data
    foreach ($field in @('serial','firstInstallTime','configurationSha256')) {
        if ($before.$field -cne $after.$field) { throw "状态比较不等: $field" }
    }
    Write-Output 'STATE_COMPARE_OK'
}

function Require-Fixture {
    if ([string]::IsNullOrWhiteSpace($FixtureRoot) -or -not (Test-Path -LiteralPath $FixtureRoot)) {
        throw 'BLOCKED: 缺少安全 SMB 夹具、第二客户端或授权故障注入能力'
    }
}

function Install-Variant([string]$Mode) {
    Assert-AllowedSerial $Serial
    Verify-LocalArtifacts
    Assert-DevicePreflight
    $manifest = Read-Manifest $Mode
    Assert-FileHash $manifest.Data.apkPath $manifest.Data.apkSha256
    Invoke-TargetAdb @('-s', $Serial, 'install', '-r', '-t', $manifest.Data.apkPath) | Out-Null
    if ($Mode -eq 'QaSeam') { Invoke-TargetAdb @('-s', $Serial, 'install', '-r', '-t', $manifest.Data.testApkPath) | Out-Null }
    Assert-InstalledVariant $Mode
    Write-Output "INSTALLED=$Mode"
}

function Assert-DevicePreflight {
    $preflightPath = Join-Path (Assert-SafeStateDir $StateDir) 'preflight.json'
    if (-not (Test-Path -LiteralPath $preflightPath -PathType Leaf)) { throw '缺少本轮设备前置锁' }
    $preflight = Get-Content -LiteralPath $preflightPath -Raw | ConvertFrom-Json
    $qa = Read-Manifest 'QaSeam'
    if ($preflight.serial -cne $Serial -or -not $preflight.r1TrustedTerminal -or
        -not $preflight.typedJniVerified -or -not $preflight.idleRegistryEmpty -or
        $preflight.allowedActions -cnotcontains $Action -or
        $preflight.qaApkSha256 -ine $qa.Data.apkSha256 -or
        [DateTimeOffset]::Parse($preflight.expiresUtc) -le [DateTimeOffset]::UtcNow) { throw '设备前置身份/动作/时限不符' }
}

function Assert-InstalledVariant([string]$Mode) {
    $manifest = Read-Manifest $Mode
    Assert-InstalledApk 'is.xyz.mpv' $manifest.Data.apkSha256
    if ($Mode -eq 'QaSeam') { Assert-InstalledApk $manifest.Data.testApplicationId $manifest.Data.testApkSha256 }
}

function Assert-InstalledApk([string]$Package, [string]$ExpectedHash) {
    $paths = @(Invoke-TargetAdb @('-s', $Serial, 'shell', 'pm', 'path', $Package))
    if ($paths.Count -ne 1 -or $paths[0] -notmatch '^package:(/data/app/[^\s]+\.apk)$') { throw '安装回读路径不唯一' }
    $remote = $Matches[1]
    $readback = Join-Path (Assert-SafeStateDir $StateDir) ([Guid]::NewGuid().ToString('N') + '.apk')
    Invoke-TargetAdb @('-s', $Serial, 'pull', $remote, $readback) | Out-Null
    # 全 APK 字节相等同时绑定构建阶段已实核的证书、包名与 instrumentation target。
    Assert-FileHash $readback $ExpectedHash
}

function Run-G1 {
    Assert-AllowedSerial $Serial
    if ($Suite -ne 'Compression' -or $Method -cne 'markerTamperIsRejected') { throw 'G1 仅允许固定 markerTamperIsRejected，一切其它方法未准入' }
    Require-Fixture
    Verify-LocalArtifacts
    Assert-DevicePreflight
    $qa = Read-Manifest 'QaSeam'
    if (Test-Path -LiteralPath (Join-Path $StateDir 'g1-result.json')) { throw '本轮结果已存在，不覆盖旧证据' }
    Assert-InstalledVariant 'QaSeam'
    Compare-State | Out-Null
    $class = 'is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest'
    $output = @(Invoke-TargetAdb @('-s', $Serial, 'shell', 'am', 'instrument', '-w', '-r',
        '-e', 'class', "$class#$Method", '-e', 'deliveryJniPreflight', '5556-idle-registry-empty',
        'is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner'))
    $raw = $output -join "`n"
    if (@([regex]::Matches($raw, '(?m)^OK \(1 test\)$')).Count -ne 1 -or
        @([regex]::Matches($raw, '(?m)^INSTRUMENTATION_STATUS_CODE: 1$')).Count -ne 1 -or
        @([regex]::Matches($raw, '(?m)^INSTRUMENTATION_STATUS_CODE: 0$')).Count -ne 1 -or
        @([regex]::Matches($raw, '(?m)^INSTRUMENTATION_CODE: -1$')).Count -ne 1 -or
        @([regex]::Matches($raw, '(?m)^INSTRUMENTATION_STATUS: test=markerTamperIsRejected$')).Count -ne 2 -or
        @([regex]::Matches($raw, '(?m)^INSTRUMENTATION_STATUS: class=is\.xyz\.mpv\.archive\.ArchiveFaultInjectionInstrumentedTest$')).Count -ne 2 -or
        $raw -match '(?i)FAILURES|ignored|skipped|INSTRUMENTATION_FAILED|shortMsg=|STATUS_CODE: -[1234]') {
        throw 'Instrumentation 结果不完整、非唯一一例或含跳过/失败'
    }
    Compare-State | Out-Null
    [IO.File]::WriteAllText((Join-Path $StateDir 'g1-result.json'),
        (@{status='PASS';method=$Method;tests=1;serial=$Serial;qaApkSha256=$qa.Data.apkSha256;offlineSelftest=[bool]$OfflineAdbScript}|ConvertTo-Json), [Text.UTF8Encoding]::new($false))
    Write-Output 'G1_CASE_PASS markerTamperIsRejected'
}

function Run-BlockedSuite {
    Require-Fixture
    throw 'BLOCKED: 本轮只实现了安全入口，未提供可授权的故障注入 capability'
}

switch ($Action) {
    'SelfTest' {
        $oldSerial = $Serial
        try {
            foreach ($rejectedSerial in @('192.168.192.159:5555', '100.89.227.112:5555', '100.89.227.112:5554', '100.66.1.2:5554')) {
                try {
                    Assert-AllowedSerial $rejectedSerial
                    throw "SelfTest 未拒绝 $rejectedSerial"
                } catch {
                    if (-not $_.Exception.Message.StartsWith('BLOCKED:')) { throw }
                }
            }
            foreach ($approvedSerial in $allowedSerials) { Assert-AllowedSerial $approvedSerial }
            $Serial = '100.89.227.112:5556'
            try {
                Invoke-TargetAdb @('shell', 'get-state')
                throw 'SelfTest 未拒绝缺少 -s'
            } catch {
                if (-not $_.Exception.Message.Contains('显式 -s')) { throw }
            }
            Write-Output 'SELF_TEST_OK'
        } finally {
            $Serial = $oldSerial
        }
    }
    'VerifyLocalArtifacts' { Verify-LocalArtifacts }
    'CaptureState' { Capture-State | ForEach-Object { if ($_ -is [string]) { $_ } } }
    'CaptureAndCompareState' { Compare-State }
    'InstallQa' { Install-Variant 'QaSeam' }
    'InstallCandidate' { Install-Variant 'Candidate' }
    'RunQaOnly' { Run-G1 }
    'PrepareCrossArtifact' { Run-BlockedSuite }
    'VerifyCrossArtifact' { Run-BlockedSuite }
    'VerifyCandidateIsolation' { Run-BlockedSuite }
}
