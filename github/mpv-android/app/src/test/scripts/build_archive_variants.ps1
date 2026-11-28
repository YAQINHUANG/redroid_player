param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('QaSeam', 'Candidate', 'ReleaseCheck')]
    [string]$Mode,
    [string]$WslSnapshot = '',
    [string]$GradleEnvironmentJson = ''
)

$ErrorActionPreference = 'Stop'
$goldenCertificate = '09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
# This entry point preserves the frozen Windows/WSL 03 and 04 inputs and APK identities.
# Use the stage 1 Linux build for the current checkout.
function Get-ControlledBuildRoot([string]$PackageRoot) {
    switch -CaseSensitive ($PackageRoot) {
        'E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03' {
            [pscustomobject]@{packageRoot=$_;relativeRoot='tmp/data/delivery-20261025/android-native-rebind-03';guestRoot='/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03';freezeReference='C5-ANDROID-BUILD-DEPENDENCY-CLOSURE-20261025-f61c4c8-V1'}
        }
        'E:/Qin/ai/redroid_player/tmp/data/delivery-20261030/android-source-closure-04' {
            [pscustomobject]@{packageRoot=$_;relativeRoot='tmp/data/delivery-20261030/android-source-closure-04';guestRoot='/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261030/android-source-closure-04';freezeReference='C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'}
        }
        default { throw '构建环境不属于固定03/04受控根' }
    }
}
function Assert-BuildEnvironment($Record, [string]$Snapshot, [string]$BuildMode, [string]$EvidenceRoot, $ControlledRoot) {
    $is04 = $ControlledRoot.freezeReference -ceq 'C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'
    $stage = @{QaSeam='build-qa-01';Candidate='build-candidate-01';ReleaseCheck='build-release-01'}[$BuildMode]
    $run = $Snapshot -replace '/snapshot$', ''
    $packageRoot = $controlledRoot.packageRoot
    $expectedSnapshot = "$($controlledRoot.guestRoot)/$stage/snapshot"
    if ($Record.mode -cne $BuildMode -or $Record.stage -cne $stage -or
        $Record.snapshot -cne $Snapshot -or $Snapshot -cne $expectedSnapshot -or
        [IO.Path]::GetFullPath($EvidenceRoot) -ine [IO.Path]::GetFullPath("$packageRoot/$stage") -or
        $Record.packageRoot -cne $packageRoot) { throw '构建 stage/Mode/snapshot/packageRoot 不匹配' }
    $binding = Get-Content -Raw -LiteralPath (Join-Path $packageRoot 'package-binding.json') | ConvertFrom-Json
    $lockPath = Join-Path $packageRoot 'source-package-lock.json'
    $lock = Get-Content -Raw -LiteralPath $lockPath | ConvertFrom-Json
    if ($lock.freezeReference -cne $controlledRoot.freezeReference -or
        $lock.packageRoot -cne $packageRoot -or $binding.packageRoot -cne $packageRoot -or
        (Get-FileHash -LiteralPath $lockPath -Algorithm SHA256).Hash -ine $Record.sourcePackageLockSha256) { throw '共享源包锁不符' }
    $pathsHash = (Get-FileHash -LiteralPath (Join-Path $packageRoot 'source-paths.json') -Algorithm SHA256).Hash
    if ($pathsHash -ine $lock.sourcePathsSha256 -or $pathsHash -ine $binding.sourcePathsSha256) { throw '唯一源清单绑定不符' }
    foreach ($pair in @(@('source-before.json','manifestSha256','sourceManifestSha256'),@('source.zip','packageSha256','packageSha256'))) {
        $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath (Join-Path $packageRoot $pair[0])).Hash
        if ($actual -ine $binding.($pair[1]) -or $actual -ine $lock.($pair[1]) -or $actual -ine $Record.($pair[2])) { throw '构建源/包绑定不符' }
    }
    $expected = @{HOME='home';GRADLE_USER_HOME='gradle-home';ANDROID_USER_HOME='android-user';XDG_CACHE_HOME='xdg-cache';XDG_CONFIG_HOME='xdg-config';XDG_DATA_HOME='xdg-data';TMPDIR='tmp';TMP='tmp';TEMP='tmp'}
    foreach ($key in $expected.Keys) { if ($Record.environment.$key -cne "$run/$($expected[$key])") { throw "构建可写环境越界/缺失: $key" } }
    $sdk = if ($is04) { "$run/sdk" } else { '/home/huang/android-sdk' }
    foreach ($pair in @(@('JAVA_HOME','/usr/lib/jvm/java-17-openjdk-amd64'),@('ANDROID_HOME',$sdk),@('ANDROID_SDK_ROOT',$sdk),@('PYTHONDONTWRITEBYTECODE','1'))) {
        if ($Record.environment.($pair[0]) -cne $pair[1]) { throw '构建只读工具环境不符' }
    }
    $javaOptions = "-XX:+PerfDisableSharedMem -Djava.io.tmpdir=$run/tmp -Duser.home=$run/home -Drobolectric.offline=true -Drobolectric.dependency.dir=$run/robolectric-jars"
    $environmentCount = if ($is04) { 17 } else { 14 }
    if ($Record.environment.JAVA_TOOL_OPTIONS -cne $javaOptions -or @($Record.environment.psobject.Properties).Count -ne $environmentCount) { throw '构建 JVM 环境不符或含未知项' }
    if ($is04) {
        foreach ($pair in @(@('PATH','/usr/lib/jvm/java-17-openjdk-amd64/bin:/usr/bin:/bin'),@('LANG','C.UTF-8'),@('LC_ALL','C.UTF-8'))) {
            if ($Record.environment.($pair[0]) -cne $pair[1]) { throw '04构建显式环境不符' }
        }
        $toolPath = Join-Path $packageRoot 'tool-inputs-v1.json'
        $toolHash = (Get-FileHash -LiteralPath $toolPath -Algorithm SHA256).Hash
        $tools = Get-Content -LiteralPath $toolPath -Raw | ConvertFrom-Json
        $launcher = '/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01/gradle-home/wrapper/dists/gradle-9.3.1-bin/23ovyewtku6u96viwx3xl3oks/gradle-9.3.1/bin/gradle'
        if ($toolHash -ine $lock.toolInputsSha256 -or $toolHash -ine $Record.toolInputsSha256 -or
            $tools.schemaVersion -ne 1 -or $tools.freezeReference -cne $controlledRoot.freezeReference -or
            $Record.gradleLauncher -cne $launcher -or "$($tools.gradleDistribution.root)/bin/gradle" -cne $launcher) { throw '04工具清单/固定发行版绑定不符' }
        $overlays = @($tools.ownedOverlays.$stage)
        $recorded = @($Record.ownedOverlays)
        $expectedPaths = @('gradle-home/gradle.properties','snapshot/github/mpv-android/gradle/verification-metadata.xml','snapshot/github/mpv-android/local.properties')
        if ($overlays.Count -ne 3 -or $recorded.Count -ne 3 -or (($overlays.path | Sort-Object) -join '|') -cne (($expectedPaths | Sort-Object) -join '|')) { throw '04派生overlay集合不符' }
        foreach ($overlay in $overlays) {
            $overlayMatches = @($recorded | Where-Object { $_.path -ceq $overlay.path })
            if ($overlayMatches.Count -ne 1 -or $overlayMatches[0].bytes -ne $overlay.bytes -or $overlayMatches[0].sha256 -ine $overlay.sha256) { throw '04派生overlay记录不符' }
            $file = '\\wsl.localhost\Ubuntu' + "$run/$($overlay.path)".Replace('/','\')
            if ((Get-Item -LiteralPath $file).Length -ne $overlay.bytes -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ine $overlay.sha256) { throw '04实际派生overlay字节不符' }
        }
        $propertyPath = '\\wsl.localhost\Ubuntu' + "$run/gradle-home/gradle.properties".Replace('/','\')
        $properties = @(Get-Content -LiteralPath $propertyPath)
        foreach ($line in @('org.gradle.java.installations.auto-download=false','org.gradle.java.installations.auto-detect=false',
            'org.gradle.java.installations.paths=/usr/lib/jvm/java-17-openjdk-amd64','org.gradle.java.installations.fromEnv=',
            'kotlin.compiler.execution.strategy=in-process')) {
            if ($line -cnotin $properties) { throw "04实际JDK/Kotlin属性缺失：$line" }
        }
    }
    if ($Record.goldenSigning.certificateSha256 -cne $goldenCertificate -or $Record.goldenSigning.source -cne '/mnt/c/Users/huang/.android/debug.keystore') { throw '既有签名绑定不符' }
    if ((Get-FileHash -LiteralPath 'C:/Users/huang/.android/debug.keystore' -Algorithm SHA256).Hash -ine $Record.goldenSigning.sha256) { throw '既有签名输入已变' }
    if ($BuildMode -ne 'ReleaseCheck') {
        $copies = @($Record.goldenSigning.copies)
        if ($copies.Count -ne 2 -or (($copies.path | Sort-Object) -join '|') -cne ((@("$run/android-user/debug.keystore","$run/home/.android/debug.keystore") | Sort-Object) -join '|')) { throw '缺受控签名副本' }
        foreach ($copy in $copies) {
            $path = '\\wsl.localhost\Ubuntu' + $copy.path.Replace('/','\')
            if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ine $Record.goldenSigning.sha256 -or $copy.sha256 -ine $Record.goldenSigning.sha256) { throw '受控签名副本不符' }
        }
    } elseif (@($Record.goldenSigning.copies).Count -ne 0) { throw 'ReleaseCheck 不得注入调试签名' }
}
if (-not $WslSnapshot -or -not (Test-Path -LiteralPath $GradleEnvironmentJson -PathType Leaf)) {
    throw '必须显式给出 G1 ext4 镜像与已核 Gradle 环境；不启动原目录构建'
}
$buildEnvironment = Get-Content -Raw -LiteralPath $GradleEnvironmentJson | ConvertFrom-Json
# 只接原03和已冻结04，输入根不是可扩展配置。
$controlledRoot = Get-ControlledBuildRoot $buildEnvironment.packageRoot
$is04 = $controlledRoot.freezeReference -ceq 'C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'
$expectedStage = @{QaSeam='build-qa-01';Candidate='build-candidate-01';ReleaseCheck='build-release-01'}[$Mode]
if ($WslSnapshot -cne "$($controlledRoot.guestRoot)/$expectedStage/snapshot") { throw 'WSL 源不是目标Mode的固定独占ext4镜像' }
$repoRoot = '\\wsl.localhost\Ubuntu' + $WslSnapshot.Replace('/', '\') + '\github\mpv-android'
if (-not (Test-Path -LiteralPath $repoRoot -PathType Container)) { throw 'WSL 镜像不存在' }
$projectRoot = (Resolve-Path (Join-Path $repoRoot '../..')).ProviderPath
$stageRoot = Split-Path -Parent ([IO.Path]::GetFullPath($GradleEnvironmentJson))
$ownedValidation = [IO.Path]::GetFullPath($controlledRoot.packageRoot)
$packageRoot = $ownedValidation
if ($stageRoot -ine (Join-Path $ownedValidation $expectedStage) -or (Split-Path -Leaf $GradleEnvironmentJson) -cne 'build-environment.json') { throw '环境文件不属于目标 stage' }
Assert-BuildEnvironment $buildEnvironment $WslSnapshot $Mode $stageRoot $controlledRoot
$inputRows = Get-Content -Raw -LiteralPath (Join-Path $packageRoot 'source-before.json') | ConvertFrom-Json
foreach ($row in $inputRows) {
    if ($row.path -match '(^/|\\|(^|/)\.\.(/|$))') { throw '非法镜像输入路径' }
    $file = Join-Path $projectRoot $row.path
    if ((Get-Item -LiteralPath $file).Length -ne $row.bytes -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ine $row.sha256) { throw "镜像源不符: $($row.path)" }
}
$projectTemporaryRoot = Join-Path $projectRoot 'tmp/data'
$appRoot = Join-Path $repoRoot 'app'
$jniSource = Join-Path $appRoot 'src/main/jni'
$qaSeamSource = Join-Path $appRoot 'src/qa/jni/qa_seam.cpp'
$archiveVariantRoot = Join-Path $appRoot 'build/archive-variants'
if (-not $is04) {
    $env:JAVA_HOME = 'D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
    $env:ANDROID_HOME = 'D:\Dev\Android\sdk'
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
}
Set-Location $repoRoot
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Invoke-Gradle {
    param([Parameter(Mandatory = $true)][string[]]$Tasks)
    if (-not $WslSnapshot) { throw 'G1 构建必须使用已锁定 ext4 镜像，禁止 Windows/9p Gradle' }
    $environmentPath = [IO.Path]::GetFullPath($GradleEnvironmentJson)
    $ownedValidation = [IO.Path]::GetFullPath($controlledRoot.packageRoot)
    if (-not $environmentPath.StartsWith($ownedValidation + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Gradle 环境必须来自本轮项目内证据目录'
    }
    $environment = $buildEnvironment.environment
    $arguments = @('-d', 'Ubuntu', '--cd', "$WslSnapshot/github/mpv-android", '--exec', 'env')
    if ($is04) { $arguments[-1] = '/usr/bin/env'; $arguments += '-i' }
    foreach ($property in $environment.psobject.Properties) {
        if ($property.Name -notmatch '^[A-Z][A-Z0-9_]*$' -or [string]$property.Value -match "[`r`n`0]") { throw '非法构建环境' }
        $arguments += "$($property.Name)=$($property.Value)"
    }
    if ($is04) {
        $arguments += @('/bin/sh', $buildEnvironment.gradleLauncher) + $Tasks + @('-Pandroid.builder.sdkDownload=false', '--offline', '--dependency-verification=strict', '--no-daemon', '--rerun-tasks', '--no-build-cache', '--no-configuration-cache', '--max-workers=1')
    } else {
        $arguments += @('bash', './gradlew') + $Tasks + @('--offline', '--no-daemon', '--rerun-tasks', '--no-build-cache', '--no-configuration-cache', '--max-workers=1')
    }
    & wsl.exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "Gradle 任务失败: $($Tasks -join ' ')" }
}

function Read-OutputMetadata {
    param(
        [Parameter(Mandatory = $true)][string]$VariantName,
        [Parameter(Mandatory = $true)][bool]$AndroidTest
    )
    $metadataFiles = @(Get-ChildItem -LiteralPath (Join-Path $appRoot 'build/outputs/apk') -Recurse -File -Filter 'output-metadata.json')
    $metadataMatches = @()
    foreach ($file in $metadataFiles) {
        $metadata = Get-Content -Raw -LiteralPath $file.FullName -Encoding UTF8 | ConvertFrom-Json
        if ($metadata.variantName -eq $VariantName -and
            (($file.FullName -match '[\\/]androidTest[\\/]') -eq $AndroidTest)) {
            $metadataMatches += [pscustomobject]@{ File = $file; Metadata = $metadata }
        }
    }
    if ($metadataMatches.Count -ne 1) {
        throw "无法唯一确定输出 metadata: $VariantName, androidTest=$AndroidTest, count=$($metadataMatches.Count)"
    }
    return $metadataMatches[0]
}

function Get-UniversalElement {
    param([Parameter(Mandatory = $true)]$Metadata)
    $elements = @($Metadata.elements | Where-Object { $_.type -eq 'UNIVERSAL' })
    if ($elements.Count -ne 1) { throw "Universal APK 数量不是 1: $($Metadata.variantName)" }
    if (@($elements[0].filters).Count -ne 0) { throw "Universal APK 含 ABI filter: $($Metadata.variantName)" }
    return $elements[0]
}

function Get-ElementPath {
    param(
        [Parameter(Mandatory = $true)]$MetadataFile,
        [Parameter(Mandatory = $true)]$Element
    )
    $path = Join-Path $MetadataFile.File.DirectoryName $Element.outputFile
    if (-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "APK 产物不存在: $path" }
    return (Resolve-Path -LiteralPath $path).ProviderPath
}

function Get-ApkSha256 {
    param([Parameter(Mandatory = $true)][string]$Path)
    return (Get-FileHash -Algorithm SHA256 -LiteralPath $Path).Hash.ToUpperInvariant()
}

function Get-ApkNativeSha256 {
    param([Parameter(Mandatory = $true)][string]$Path)
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $zip.GetEntry('lib/x86_64/libplayer.so')
        if ($null -eq $entry) { throw "APK 缺少 x86_64 Native: $Path" }
        $stream = $entry.Open()
        try {
            $sha = [System.Security.Cryptography.SHA256]::Create()
            try { return ([Convert]::ToHexString($sha.ComputeHash($stream))).ToUpperInvariant() }
            finally { $sha.Dispose() }
        } finally { $stream.Dispose() }
    } finally { $zip.Dispose() }
}

function Test-ApkContainsText {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][string]$Text
    )
    $zip = [System.IO.Compression.ZipFile]::OpenRead($Path)
    try {
        foreach ($entry in $zip.Entries) {
            if ($entry.FullName -notmatch '\.(so|dex|xml)$') { continue }
            $stream = $entry.Open()
            $memory = [System.IO.MemoryStream]::new()
            try {
                $stream.CopyTo($memory)
                $content = [System.Text.Encoding]::ASCII.GetString($memory.ToArray())
                if ($content.IndexOf($Text, [System.StringComparison]::Ordinal) -ge 0) { return $true }
            } finally {
                $memory.Dispose()
                $stream.Dispose()
            }
        }
        return $false
    } finally { $zip.Dispose() }
}

function Invoke-OwnedSdkTool {
    param([ValidateSet('aapt2','apksigner')][string]$Name, [string[]]$ToolArguments)
    $run = $WslSnapshot -replace '/snapshot$', ''
    $arguments = @('-d','Ubuntu','--cd',"$WslSnapshot/github/mpv-android",'--exec','/usr/bin/env','-i')
    foreach ($property in $buildEnvironment.environment.psobject.Properties) { $arguments += "$($property.Name)=$($property.Value)" }
    $arguments += "$run/sdk/build-tools/36.0.0/$Name"
    $arguments += $ToolArguments
    $output = @(& wsl.exe @arguments 2>&1)
    return [pscustomobject]@{output=$output;exitCode=$LASTEXITCODE}
}

function Get-SigningCertSha256 {
    param([Parameter(Mandatory = $true)][string]$Path)
    if ($is04) {
        $result = Invoke-OwnedSdkTool 'apksigner' @('verify','--print-certs',(Convert-ToWslPath $Path))
        $output = @($result.output); $signExit = $result.exitCode
    } else {
        $apksigner = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0/apksigner.bat'
        if (-not (Test-Path -LiteralPath $apksigner)) {
            $apksigner = (Get-ChildItem -LiteralPath (Join-Path $env:ANDROID_HOME 'build-tools') -Directory |
                Sort-Object Name -Descending |
                ForEach-Object { Join-Path $_.FullName 'apksigner.bat' } |
                Where-Object { Test-Path -LiteralPath $_ } |
                Select-Object -First 1)
        }
        if ([string]::IsNullOrWhiteSpace($apksigner)) { throw '缺少 apksigner' }
        Push-Location $stageRoot
        try { $output = @(& $apksigner verify --print-certs $Path 2>&1); $signExit=$LASTEXITCODE }
        finally { Pop-Location }
    }
    if ($signExit -ne 0) { throw "apksigner 失败: $Path" }
    $line = $output | Where-Object { $_ -match 'certificate SHA-256 digest:\s*([0-9A-Fa-f:]+)' } | Select-Object -First 1
    if ($null -eq $line) { throw "缺少 APK 证书 SHA-256: $Path" }
    $certificate = ([regex]::Match([string]$line, 'certificate SHA-256 digest:\s*([0-9A-Fa-f:]+)').Groups[1].Value -replace ':', '').ToUpperInvariant()
    if ($certificate -cne $goldenCertificate) { throw 'APK 不是既有调试签名，禁止发布' }
    return $certificate
}
function Read-ApkIdentity([string]$Path, [switch]$TestApk) {
    if ($is04) {
        $result = Invoke-OwnedSdkTool 'aapt2' @('dump','badging',(Convert-ToWslPath $Path))
        $output = @($result.output); $identityExit = $result.exitCode
    } else {
        $aapt = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0/aapt2.exe'
        $output = @(& $aapt dump badging $Path 2>&1)
        $identityExit = $LASTEXITCODE
    }
    if ($identityExit -ne 0) { throw '实际 APK AAPT 读取失败' }
    $packages = @($output | Where-Object { $_ -match "^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'" })
    if ($packages.Count -ne 1) { throw '实际 APK 包身份不唯一' }
    $package = [regex]::Match([string]$packages[0], "^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'")
    $code = [long]$package.Groups[2].Value
    $debuggable = @($output | Where-Object { $_ -match '^application-debuggable(?:\s|$)' }).Count -eq 1
    $abiLines = @($output | Where-Object { $_ -match '^native-code:' })
    if ($abiLines.Count -gt 1) { throw '实际 APK ABI 声明不唯一' }
    $abis = @(if ($abiLines.Count -eq 1) { [regex]::Matches([string]$abiLines[0], "'([^']+)'") | ForEach-Object { $_.Groups[1].Value } })
    if ($code -le 0 -or $code -gt 2100000000 -or @($abis | Where-Object { $_ -cne 'x86_64' }).Count -ne 0 -or $abis.Count -gt 1) { throw '实际 APK 版本或 ABI 无效' }
    if ($TestApk) {
        if ($Mode -cne 'QaSeam' -or $package.Groups[1].Value -cne 'is.xyz.mpv.test' -or -not $debuggable -or
            @($output | Where-Object { $_ -match "^instrumentation: name='androidx.test.runner.AndroidJUnitRunner' targetPackage='is.xyz.mpv'" }).Count -ne 1) { throw '实际 test APK 包名/runner/target/角色不符' }
    } elseif ($package.Groups[1].Value -cne 'is.xyz.mpv' -or $package.Groups[3].Value -cne '2026-10-25' -or
        $code -notin @(4047,8047) -or $abis.Count -ne 1 -or $debuggable -ne ($Mode -ne 'ReleaseCheck')) { throw '实际 APK 包名/版本/日期/ABI/调试角色不符' }
    return [pscustomobject]@{applicationId=$package.Groups[1].Value;versionCode=$code;versionName=$package.Groups[3].Value;debuggable=$debuggable;abis=$abis}
}
function Assert-TestApkTarget([string]$Path) {
    $null = Read-ApkIdentity $Path -TestApk
    return $true
}

function Assert-UnsignedApk([string]$Path) {
    $zip = [IO.Compression.ZipFile]::OpenRead($Path)
    try { if (@($zip.Entries | Where-Object { $_.FullName -match '^META-INF/.*\.(RSA|DSA|EC|SF)$' }).Count -ne 0) { throw 'ReleaseCheck 含 JAR 签名' } } finally { $zip.Dispose() }
    $stream = [IO.File]::OpenRead($Path)
    try {
        $length = [int][Math]::Min(65557,$stream.Length)
        $tail = [byte[]]::new($length); $stream.Position = $stream.Length - $length; $stream.ReadExactly($tail)
        $centralOffset = $null
        for ($index=$length-22; $index -ge 0; $index--) {
            if ([BitConverter]::ToUInt32($tail,$index) -eq 0x06054b50 -and $index+22+[BitConverter]::ToUInt16($tail,$index+20) -eq $length) {
                $centralOffset = [long][BitConverter]::ToUInt32($tail,$index+16); break
            }
        }
        if ($null -eq $centralOffset -or $centralOffset -lt 16 -or $centralOffset -gt $stream.Length) { throw 'ReleaseCheck ZIP 目录无效' }
        $magic = [byte[]]::new(16); $stream.Position=$centralOffset-16; $stream.ReadExactly($magic)
        if ([Text.Encoding]::ASCII.GetString($magic) -ceq 'APK Sig Block 42') { throw 'ReleaseCheck 含 APK 签名块' }
    } finally { $stream.Dispose() }
    if ($is04) {
        $result = Invoke-OwnedSdkTool 'apksigner' @('verify','--print-certs',(Convert-ToWslPath $Path))
        $output = @($result.output); $signExit = $result.exitCode
    } else {
        $apksigner = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0/apksigner.bat'
        $output = @(& $apksigner verify --print-certs $Path 2>&1)
        $signExit = $LASTEXITCODE
    }
    if ($signExit -eq 0 -or @($output | Where-Object { $_ -match 'certificate SHA-256 digest:' }).Count -ne 0) { throw 'ReleaseCheck 必须为 unsigned 检查件' }
    return 'UNSIGNED_RELEASE_CHECK_ONLY'
}

function Get-ApkNativeInventory([string]$Path, [switch]$TestApk) {
    $zip = [IO.Compression.ZipFile]::OpenRead($Path)
    $records = @(); $expected = @{}
    try {
        $entries = @($zip.Entries | Where-Object { $_.FullName.StartsWith('lib/') -and $_.Name })
        if (-not $TestApk -and $entries.Count -eq 0) { throw 'APK 缺 Native 库' }
        if (@($entries | Where-Object { $_.FullName -cnotmatch '^lib/x86_64/[A-Za-z0-9_+.-]+\.so$' }).Count -ne 0 -or
            @($entries | ForEach-Object { $_.FullName } | Sort-Object -Unique).Count -ne $entries.Count) { throw 'APK 含额外 ABI、非法或重复库路径' }
        if ($entries.Count -eq 0) { return @() }
        $directory = Join-Path $archiveVariantRoot ('apk-native-' + [Guid]::NewGuid().ToString('N'))
        [IO.Directory]::CreateDirectory($directory) | Out-Null
        foreach ($source in Get-ChildItem -LiteralPath (Join-Path $appRoot 'src/main/jniLibs/x86_64') -File -Filter '*.so') { $expected[$source.Name]=$source.FullName }
        if ($Mode -eq 'QaSeam') { $expected['libplayer.so']=Join-Path $appRoot 'build/generated/archiveQaJniLibs/qa/x86_64/libplayer.so' }
        foreach ($entry in $entries) {
            $target = Join-Path $directory $entry.Name
            $input = $entry.Open(); $output = [IO.File]::Open($target,'CreateNew','Write')
            try { $input.CopyTo($output) } finally { $output.Dispose(); $input.Dispose() }
            $stream = [IO.File]::OpenRead($target)
            try { $header=[byte[]]::new(64); $stream.ReadExactly($header) } finally { $stream.Dispose() }
            if ([Convert]::ToHexString([byte[]]$header[0..3]) -cne '7F454C46' -or $header[4] -ne 2 -or $header[5] -ne 1 -or
                [BitConverter]::ToUInt16($header,16) -ne 3 -or [BitConverter]::ToUInt16($header,18) -ne 62) { throw "APK 库不是 x86_64 ELF64 共享库: $($entry.Name)" }
            $hash = (Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash
            $bindings = @()
            if ($expected.ContainsKey($entry.Name)) {
                if ((Get-FileHash -LiteralPath $expected[$entry.Name] -Algorithm SHA256).Hash -cne $hash) { throw "APK 库与镜像不符: $($entry.Name)" }
                $bindings = @($expected[$entry.Name])
            } else {
                throw "APK 库没有锁定镜像来源: $($entry.Name)"
            }
            $elf = @(& wsl.exe -d Ubuntu --exec /home/huang/build/android-ndk-r29/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf --wide --dynamic (Convert-ToWslPath $target) 2>&1)
            if ($LASTEXITCODE -ne 0) { throw "ELF 动态表读取失败: $($entry.Name)" }
            [IO.File]::WriteAllLines("$target.readelf.txt", [string[]]$elf, [Text.UTF8Encoding]::new($false))
            $needed = @($elf | ForEach-Object { if ($_ -match '\(NEEDED\).*\[([^\]]+)\]') { $Matches[1] } })
            $sonames = @($elf | ForEach-Object { if ($_ -match '\(SONAME\).*\[([^\]]+)\]') { $Matches[1] } })
            if ($sonames.Count -gt 1 -or ($sonames.Count -eq 1 -and $sonames[0] -cne $entry.Name)) { throw "ELF SONAME 与库名不符: $($entry.Name)" }
            $records += [pscustomobject]@{path=$entry.FullName;name=$entry.Name;bytes=$entry.Length;sha256=$hash;sources=$bindings;soname=$sonames;needed=$needed}
        }
        if (-not $TestApk -and @($expected.Keys | Where-Object { $_ -cnotin $records.name }).Count -ne 0) { throw 'APK 缺镜像播放器依赖库' }
        $platform = @('libandroid.so','libc.so','libdl.so','libEGL.so','libGLESv1_CM.so','libGLESv2.so','libGLESv3.so','libjnigraphics.so','liblog.so','libm.so','libmediandk.so','libOpenSLES.so','libvulkan.so','libz.so','libaaudio.so','libcamera2ndk.so','libnativewindow.so','libsync.so')
        foreach ($record in $records) {
            if (@($record.needed | Where-Object { $_ -cnotin $records.name -and $_ -cnotin $platform }).Count -ne 0) { throw "APK ELF 依赖未闭合: $($record.name)" }
        }
        return $records
    } finally { $zip.Dispose() }
}

function Assert-NativeLinkBindings($Inventory) {
    $lock = Get-Content -LiteralPath (Join-Path $packageRoot 'source-package-lock.json') -Raw | ConvertFrom-Json
    $compatibility = 'NOT_REQUIRED'
    foreach ($record in $Inventory) {
        $prefix = '/home/huang/build/prefix-x86_64/lib/' + $record.name
        $rows = @($lock.externalInputs | Where-Object { $_.path -ceq $prefix })
        if ($rows.Count -eq 0) {
            if ($record.name -cin @('libswscale.so','libavcodec.so','libmpv.so','libva.so','libva-drm.so','libdrm.so','libdrm_intel.so','libigdgmm.so')) { throw "缺实际链接库绑定: $($record.name)" }
            continue
        }
        if ($rows.Count -ne 1) { throw '外部链接库绑定不唯一' }
        if ($rows[0].sha256 -ieq $record.sha256) { continue }
        $evidencePath = '/mnt/e/Qin/ai/redroid_player/docs/provenance/delivery-20261019/r0-local-artifact-review-sol61-xhigh.json'
        $evidenceRows = @($lock.externalInputs | Where-Object { $_.path -ceq $evidencePath })
        $evidenceFile = 'E:/Qin/ai/redroid_player/docs/provenance/delivery-20261019/r0-local-artifact-review-sol61-xhigh.json'
        if ($record.name -cne 'libmpv.so' -or $evidenceRows.Count -ne 1 -or
            $evidenceRows[0].sha256 -ine '779B63A9C1E2337EA1BA80C604CEE11D2DCF9BA4494AC28A7F1EA6DBF2C6DA4E' -or
            (Get-FileHash -LiteralPath $evidenceFile -Algorithm SHA256).Hash -ine $evidenceRows[0].sha256) { throw '链接库与打包库不同且缺固定兼容证据' }
        $evidence = (Get-Content -LiteralPath $evidenceFile -Raw | ConvertFrom-Json).prebuiltProvenanceDecision
        if ($rows[0].sha256 -ine $evidence.linkInput.sha256 -or $record.sha256 -ine $evidence.runtimeInput.sha256) { throw '当前库不符原有限兼容证据' }
        $compatibility = 'LEGACY_STATIC_COMPAT_ACCEPTED_SOURCE_NOT_PROVEN'
    }
    return $compatibility
}

function Invoke-InputLockGuard {
    $moduleRoot = '/mnt/e/Qin/ai/redroid_player/' + $controlledRoot.relativeRoot
    $guard = 'import sys; sys.dont_write_bytecode=True; sys.path.insert(0,"' + $moduleRoot + '"); from prepare_android_native_v1 import verify_inputs; verify_inputs()'
    & wsl.exe -d Ubuntu --exec python3 -B -c $guard
    if ($LASTEXITCODE -ne 0) { throw '共享源包/外部输入/镜像/不可变依赖守卫失败' }
}

function New-ApkOutputRecord {
    param(
        [Parameter(Mandatory = $true)]$MetadataFile,
        [Parameter(Mandatory = $true)]$Element
    )
    $path = Get-ElementPath $MetadataFile $Element
    $identity = Read-ApkIdentity $path
    $filters = @($Element.filters)
    $expectedCode = if ($Element.type -ceq 'UNIVERSAL' -and $filters.Count -eq 0) { 8047 }
        elseif ($Element.type -ceq 'ONE_OF_MANY' -and $filters.Count -eq 1 -and $filters[0].filterType -ceq 'ABI' -and $filters[0].value -ceq 'x86_64') { 4047 }
        else { throw 'APK 输出角色或 ABI filter 不符' }
    if ($identity.versionCode -ne $expectedCode -or [long]$Element.versionCode -ne $expectedCode) { throw '实际 APK 与输出版本身份不符' }
    $seamTokens = @('NASPLAYER_TEST_SEAMS', 'nasplayer_test_seam_sentinel', 'ArchiveQaControl', 'nativeArmMarkerTamper', 'arm_marker_tamper', 'before_recover')
    $hits = @($seamTokens | Where-Object { Test-ApkContainsText $path $_ })
    if ($Mode -ne 'QaSeam' -and $hits.Count -ne 0) { throw "普通 APK 含 QA 入口: $($hits -join ',')" }
    if ($Mode -eq 'QaSeam' -and @('NASPLAYER_TEST_SEAMS','ArchiveQaControl','nativeArmMarkerTamper' | Where-Object { $_ -cnotin $hits }).Count -ne 0) { throw 'QA APK 缺真实 seam 入口' }
    $inventory = @(Get-ApkNativeInventory $path)
    $compatibility = Assert-NativeLinkBindings $inventory
    $signing = if ($Mode -eq 'ReleaseCheck') { Assert-UnsignedApk $path } else { Get-SigningCertSha256 $path }
    [pscustomobject]@{
        outputType = [string]$Element.type
        apkFilters = @($Element.filters | ForEach-Object { "$($_.filterType)=$($_.value)" })
        apkPath = $path
        apkSha256 = Get-ApkSha256 $path
        apkNativeSha256 = Get-ApkNativeSha256 $path
        seamPresent = Test-ApkContainsText $path 'NASPLAYER_TEST_SEAMS'
        seamTokenHits = $hits
        identity = $identity
        nativeLibraryInventory = $inventory
        nativeSourceStatus = $compatibility
        signingIdentity = $signing
    }
}

function Write-Manifest {
    param(
        [Parameter(Mandatory = $true)][string]$DirectoryName,
        [Parameter(Mandatory = $true)]$Manifest
    )
    $paths = @(
        'src/qa/java/is/xyz/mpv/archive/ArchiveQaControl.kt', 'src/qa/jni/qa_seam.h', 'src/qa/jni/qa_seam.cpp',
        'src/main/jni/main.cpp', 'src/main/jni/smb_stream.cpp',
        'src/androidTest/java/is/xyz/mpv/archive/ArchiveFaultInjectionInstrumentedTest.kt',
        'src/test/cpp/archive_qa_seam_host_test.cpp', 'src/test/cpp/run_archive_host_tests.sh',
        'src/test/scripts/build_archive_variants.ps1', 'src/test/scripts/run_archive_device_fault_matrix.ps1',
        'src/test/scripts/archive_fault_runner_selftest.ps1')
    $Manifest['sourceBindings'] = @($paths | ForEach-Object {
        $file = Join-Path $appRoot $_
        [ordered]@{path=$file;sha256=(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash;bytes=(Get-Item -LiteralPath $file).Length}
    })
    $Manifest['nativePath'] = if ($Mode -eq 'QaSeam') {
        Join-Path $appRoot 'build/generated/archiveQaJniLibs/qa/x86_64/libplayer.so'
    } else { Join-Path $appRoot 'src/main/jniLibs/x86_64/libplayer.so' }
    $directory = Join-Path $archiveVariantRoot $DirectoryName
    New-Item -ItemType Directory -Force -Path $directory | Out-Null
    $path = Join-Path $directory 'manifest.json'
    if (Test-Path -LiteralPath $path) { throw '不覆盖已有变体证据；请用新候选目录' }
    $script:pendingManifest = $Manifest
    $script:pendingManifestPath = $path
}
function Invoke-Mode {

switch ($Mode) {
    'QaSeam' {
        $generated = Join-Path $appRoot 'build/generated/archiveQaJniLibs/qa'
        $nativeDestination = Join-Path $generated 'x86_64/libplayer.so'
        $native = Invoke-NativeBuild -IncludeSeam $true -Destination $nativeDestination
        $native.Output | ForEach-Object { Write-Output $_ }
        Invoke-Gradle @(':app:assembleDefaultQa', ':app:assembleDefaultQaAndroidTest')

        $appMetadata = Read-OutputMetadata 'defaultQa' $false
        $testMetadata = Read-OutputMetadata 'defaultQaAndroidTest' $true
        $null = Get-UniversalElement $appMetadata.Metadata
        $testElements = @($testMetadata.Metadata.elements | Where-Object { $_.type -eq 'SINGLE' })
        if ($testElements.Count -ne 1 -or @($testElements[0].filters).Count -ne 0) {
            throw 'QA androidTest APK 不是唯一无 filter 输出'
        }
        $appRecords = @($appMetadata.Metadata.elements | ForEach-Object { New-ApkOutputRecord $appMetadata $_ })
        $appRecord = $appRecords | Where-Object { $_.outputType -ceq 'UNIVERSAL' }
        $testPath = Get-ElementPath $testMetadata $testElements[0]
        $testIdentity = Read-ApkIdentity $testPath -TestApk
        $testNativeInventory = @(Get-ApkNativeInventory $testPath -TestApk)
        $manifest = [ordered]@{
            mode = 'QaSeam'
            seamPresent = $appRecord.seamPresent
            wslNativeSha256 = $native.Hash
            nativeBuiltAbi = 'x86_64'
            otherNativeAbiIdentity = 'NOT_VERIFIED'
            jniLibsNativeSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $nativeDestination).Hash.ToUpperInvariant()
            apkNativeSha256 = $appRecord.apkNativeSha256
            apkPath = $appRecord.apkPath
            apkSha256 = $appRecord.apkSha256
            apkOutputType = $appRecord.outputType
            apkFilters = $appRecord.apkFilters
            apkOutputs = $appRecords
            apkIdentity = $appRecord.identity
            nativeLibraryInventory = $appRecord.nativeLibraryInventory
            nativeSourceStatus = $appRecord.nativeSourceStatus
            testApkPath = $testPath
            testApkSha256 = Get-ApkSha256 $testPath
            testApplicationId = 'is.xyz.mpv.test'
            targetPackage = 'is.xyz.mpv'
            testRunner = 'is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner'
            testIdentityVerified = Assert-TestApkTarget $testPath
            testApkIdentity = $testIdentity
            testNativeLibraryInventory = $testNativeInventory
            appSigningCertSha256 = $appRecord.signingIdentity
            testSigningCertSha256 = Get-SigningCertSha256 $testPath
        }
        Write-Manifest 'qa-seam' $manifest
    }
    'Candidate' {
        $nativeDestination = Join-Path $appRoot 'src/main/jniLibs/x86_64/libplayer.so'
        $native = Invoke-NativeBuild -IncludeSeam $false -Destination $nativeDestination
        $native.Output | ForEach-Object { Write-Output $_ }
        Invoke-Gradle @(':app:assembleDefaultDebug')

        $metadata = Read-OutputMetadata 'defaultDebug' $false
        $null = Get-UniversalElement $metadata.Metadata
        $records = @($metadata.Metadata.elements | ForEach-Object { New-ApkOutputRecord $metadata $_ })
        $record = $records | Where-Object { $_.outputType -ceq 'UNIVERSAL' }
        if ($record.seamPresent) { throw 'Candidate APK 含 Native seam' }
        $manifest = [ordered]@{
            mode = 'Candidate'
            seamPresent = $record.seamPresent
            wslNativeSha256 = $native.Hash
            nativeBuiltAbi = 'x86_64'
            otherNativeAbiIdentity = 'NOT_VERIFIED'
            jniLibsNativeSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $nativeDestination).Hash.ToUpperInvariant()
            apkNativeSha256 = $record.apkNativeSha256
            apkPath = $record.apkPath
            apkSha256 = $record.apkSha256
            apkOutputType = $record.outputType
            apkFilters = $record.apkFilters
            apkOutputs = $records
            apkIdentity = $record.identity
            nativeLibraryInventory = $record.nativeLibraryInventory
            nativeSourceStatus = $record.nativeSourceStatus
            appSigningCertSha256 = $record.signingIdentity
        }
        Write-Manifest 'candidate' $manifest
    }
    'ReleaseCheck' {
        $nativeDestination = Join-Path $appRoot 'src/main/jniLibs/x86_64/libplayer.so'
        $native = Invoke-NativeBuild -IncludeSeam $false -Destination $nativeDestination
        $native.Output | ForEach-Object { Write-Output $_ }
        Invoke-Gradle @(':app:assembleDefaultRelease')

        $metadata = Read-OutputMetadata 'defaultRelease' $false
        $records = @($metadata.Metadata.elements | ForEach-Object { New-ApkOutputRecord $metadata $_ })
        if ($records.Count -lt 1) { throw 'ReleaseCheck 缺少 APK 输出' }
        if (@($records | Where-Object { $_.outputType -eq 'UNIVERSAL' }).Count -ne 1) {
            throw 'ReleaseCheck 缺少唯一 universal APK'
        }
        if (@($records | Where-Object { $_.seamPresent }).Count -ne 0) {
            throw 'ReleaseCheck APK 含 Native seam'
        }
        $universal = $records | Where-Object { $_.outputType -eq 'UNIVERSAL' }
        $manifest = [ordered]@{
            mode = 'ReleaseCheck'
            seamPresent = $false
            wslNativeSha256 = $native.Hash
            nativeBuiltAbi = 'x86_64'
            otherNativeAbiIdentity = 'NOT_VERIFIED'
            jniLibsNativeSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $nativeDestination).Hash.ToUpperInvariant()
            apkNativeSha256 = $universal.apkNativeSha256
            apkPath = $universal.apkPath
            apkSha256 = $universal.apkSha256
            apkOutputs = $records
            apkIdentity = $universal.identity
            nativeLibraryInventory = $universal.nativeLibraryInventory
            nativeSourceStatus = $universal.nativeSourceStatus
            signingIdentity = 'UNSIGNED_RELEASE_CHECK_ONLY'
        }
        Write-Manifest 'release-check' $manifest
    }
}
}



function Convert-ToWslPath {
    param([Parameter(Mandatory = $true)][string]$Path)
    $fullPath = [System.IO.Path]::GetFullPath($Path)
    if ($fullPath.StartsWith('\\wsl.localhost\Ubuntu\', [StringComparison]::OrdinalIgnoreCase)) {
        return '/' + $fullPath.Substring('\\wsl.localhost\Ubuntu\'.Length).Replace('\', '/')
    }
    if ($fullPath -notmatch '^([A-Za-z]):\\(.*)$') {
        throw "无法转换 WSL 路径: $fullPath"
    }
    return "/mnt/$($Matches[1].ToLowerInvariant())/$($Matches[2].Replace('\', '/'))"
}

function Invoke-NativeBuild {
    param(
        [Parameter(Mandatory = $true)][bool]$IncludeSeam,
        [Parameter(Mandatory = $true)][string]$Destination
    )
    $destinationParent = Split-Path -Parent $Destination
    New-Item -ItemType Directory -Force -Path $destinationParent | Out-Null
    New-Item -ItemType Directory -Force -Path $projectTemporaryRoot | Out-Null
    $evidenceDirectory = Join-Path $archiveVariantRoot ("native-$Mode-" + [Guid]::NewGuid().ToString('N'))
    $script:nativeEvidenceDirectory = $evidenceDirectory
    New-Item -ItemType Directory -Path $evidenceDirectory | Out-Null
    $sourceWsl = Convert-ToWslPath $jniSource
    $destinationWsl = Convert-ToWslPath $Destination
    $qaSeamWsl = Convert-ToWslPath $qaSeamSource
    $temporaryWsl = Convert-ToWslPath $projectTemporaryRoot
    $evidenceWsl = Convert-ToWslPath $evidenceDirectory
    $seamFlag = if ($IncludeSeam) { '1' } else { '0' }
    $nativeScript = @'
set -euo pipefail
source_dir=$1
destination=$2
qa_seam=$3
include_seam=$4
project_tmp=$5
evidence_dir=$6
workdir=$(mktemp -d "$project_tmp/v19-archive-native.XXXXXX")
cleanup() {
  local first_status=$?
  trap - EXIT
  set +e
  if [[ "$first_status" -eq 0 ]] && ! rm -rf -- "$workdir"; then first_status=1; fi
  if [[ -e "$workdir" ]]; then printf 'V19_NATIVE_RESIDUAL=%s\n' "$workdir" >&2; fi
  exit "$first_status"
}
trap cleanup EXIT
printf 'V19_NATIVE_WORKDIR=%s\n' "$workdir"
mkdir -p "$workdir/temp" "$workdir/jni"
export TMPDIR="$workdir/temp"
export TMP="$TMPDIR"
export TEMP="$TMPDIR"
native_work="$workdir/jni"
cp -a "$source_dir/." "$native_work/"
if [[ "$include_seam" == "1" ]]; then
  cp "$qa_seam" "$native_work/qa_seam.cpp"
  cp "$(dirname "$qa_seam")/qa_seam.h" "$native_work/qa_seam.h"
fi
export PREFIX_X64=/home/huang/build/prefix-x86_64
if [[ "$include_seam" == "1" ]]; then
  /home/huang/build/android-ndk-r29/ndk-build -C "$native_work" -B -j1 \
    TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH="$native_work" \
    NDK_OUT="$workdir/obj" \
    NDK_LIBS_OUT="$workdir/libs" \
    APP_BUILD_SCRIPT="$native_work/Android.mk" \
    NDK_APPLICATION_MK="$native_work/Application.mk" \
    PREFIX_X64="$PREFIX_X64" \
    NASPLAYER_TEST_SEAMS=1
else
  /home/huang/build/android-ndk-r29/ndk-build -C "$native_work" -B -j1 \
    TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH="$native_work" \
    NDK_OUT="$workdir/obj" \
    NDK_LIBS_OUT="$workdir/libs" \
    APP_BUILD_SCRIPT="$native_work/Android.mk" \
    NDK_APPLICATION_MK="$native_work/Application.mk" \
    PREFIX_X64="$PREFIX_X64"
fi
dry_args=(-C "$native_work" -B -n -j1 TARGET_ARCH_ABI=x86_64
  NDK_PROJECT_PATH="$native_work" NDK_OUT="$workdir/obj" NDK_LIBS_OUT="$workdir/libs"
  APP_BUILD_SCRIPT="$native_work/Android.mk" NDK_APPLICATION_MK="$native_work/Application.mk"
  PREFIX_X64="$PREFIX_X64")
if [[ "$include_seam" == "1" ]]; then dry_args+=(NASPLAYER_TEST_SEAMS=1); fi
/home/huang/build/android-ndk-r29/ndk-build "${dry_args[@]}" > "$evidence_dir/ndk-dry-run.txt"
python3 -B - "$evidence_dir/ndk-dry-run.txt" "$evidence_dir" "$native_work" <<'PY'
import json, pathlib, shlex, subprocess, sys
lines=pathlib.Path(sys.argv[1]).read_text().splitlines()
out=pathlib.Path(sys.argv[2]); cwd=sys.argv[3]
records=[]
for name in ['main.cpp','smb_stream.cpp']:
    commands=[shlex.split(line) for line in lines if 'clang++' in line and ('/'+name) in line and ' -c ' in line]
    assert len(commands)==1, (name,len(commands))
    args=commands[0]
    assert 'clang++' in pathlib.Path(args[0]).name, args[0]
    filtered=[]; index=0
    while index<len(args):
        arg=args[index]
        if arg in ['-MF','-MT','-MQ']:
            index+=2; continue
        if arg in ['-MMD','-MP']:
            index+=1; continue
        if arg=='-c': arg='-E'
        if arg=='-o':
            filtered.extend(['-o',str(out/(name+'.preprocessed.cpp'))]); index+=2; continue
        filtered.append(arg); index+=1
    result=subprocess.run(filtered,cwd=cwd)
    records.append({'source':name,'argv':filtered,'exitCode':result.returncode})
    assert result.returncode==0, name
(out/'preprocessor-commands.json').write_text(json.dumps(records,indent=2))
PY
native="$workdir/libs/x86_64/libplayer.so"
test -s "$native"
unstripped="$workdir/obj/local/x86_64/libplayer.so"
test -s "$unstripped"
check_native_symbols() {
  local input=$1 output=$2 qa=$3
  nm -C --defined-only "$input" > "$output"
  test -s "$output" || return 25
  if [[ "$qa" == "1" ]]; then
    for token in 'arm_marker_tamper' 'before_recover' 'nativeArmMarkerTamper'; do
      grep -Fq "$token" "$output" || return 26
    done
  elif grep -Eq 'ArchiveQaControl|arm_marker_tamper|before_recover|nativeArmMarkerTamper|nasplayer_test_seam_sentinel' "$output"; then
    echo 'ordinary unstripped Native contains QA symbol' >&2
    return 24
  fi
}
cp -- "$unstripped" "$evidence_dir/libplayer-unstripped.so"
check_native_symbols "$evidence_dir/libplayer-unstripped.so" "$evidence_dir/native-all-symbols.txt" "$include_seam"
sha256sum "$evidence_dir/libplayer-unstripped.so" > "$evidence_dir/unstripped-sha256.txt"
if [[ "$include_seam" == "1" ]]; then
  grep -aFq 'NASPLAYER_TEST_SEAMS' "$native"
else
  if grep -aEq 'ArchiveQaControl|arm_marker_tamper|before_recover|NASPLAYER_TEST_SEAMS' "$evidence_dir/main.cpp.preprocessed.cpp" "$evidence_dir/smb_stream.cpp.preprocessed.cpp"; then
    echo 'Candidate/Release preprocessor contains QA entry' >&2
    exit 20
  fi
  if grep -aEq 'NASPLAYER_TEST_SEAMS|ArchiveQaControl|nativeArmMarkerTamper|arm_marker_tamper|before_recover|nasplayer_test_seam_sentinel' "$native"; then
    echo 'Candidate/Release Native contains seam text' >&2
    exit 21
  fi
  if nm -D "$native" | grep -F 'nasplayer_test_seam_sentinel' >/dev/null; then
    echo 'Candidate/Release Native contains seam symbol' >&2
    exit 22
  fi
fi
native_hash=$(sha256sum "$native" | awk '{print toupper($1)}')
nm -D --defined-only "$native" > "$evidence_dir/native-dynamic-symbols.txt"
destination_parent=$(dirname "$destination")
mkdir -p "$destination_parent"
# 同一项目文件系统内原子发布，失败不拿旧 native 继续构建 APK。
if [[ $(stat -c '%d' "$native") != $(stat -c '%d' "$destination_parent") ]]; then
  echo 'Native destination must be on the project filesystem' >&2
  exit 23
fi
mv -T -- "$native" "$destination"
test "$(sha256sum "$destination" | awk '{print toupper($1)}')" = "$native_hash"
printf 'V19_NDK_NATIVE_SHA256=%s\n' "$native_hash"
'@
    # 用真实 argv 传路径，Bash 正文不拼接或替换用户路径。
    $startInfo = [System.Diagnostics.ProcessStartInfo]::new()
    $startInfo.FileName = 'wsl.exe'
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardInput = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $startInfo.StandardInputEncoding = [System.Text.UTF8Encoding]::new($false)
    $startInfo.StandardOutputEncoding = [System.Text.UTF8Encoding]::new($false)
    $startInfo.StandardErrorEncoding = [System.Text.UTF8Encoding]::new($false)
    foreach ($argument in @('-d', 'Ubuntu', '--exec', 'bash', '-s', '--',
            $sourceWsl, $destinationWsl, $qaSeamWsl, $seamFlag, $temporaryWsl, $evidenceWsl)) {
        $startInfo.ArgumentList.Add($argument)
    }
    $process = [System.Diagnostics.Process]::new()
    $process.StartInfo = $startInfo
    try {
        if (-not $process.Start()) { throw 'WSL 进程未启动' }
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()
        $inputFailure = $null
        try { $process.StandardInput.Write($nativeScript.Replace(([string][char]13 + [char]10), [string][char]10)) }
        catch { $inputFailure = $_ }
        finally {
            try { $process.StandardInput.Close() }
            catch { if ($null -eq $inputFailure) { $inputFailure = $_ } }
        }
        $process.WaitForExit()
        $stdout = $stdoutTask.GetAwaiter().GetResult()
        $stderr = $stderrTask.GetAwaiter().GetResult()
        $nativeExitCode = $process.ExitCode
    } finally { $process.Dispose() }
    $logPath = Join-Path $evidenceDirectory 'native-build.log'
    [System.IO.File]::WriteAllText($logPath, $stdout + $stderr, [System.Text.UTF8Encoding]::new($false))
    [ordered]@{
        mode = $Mode
        includeSeam = $IncludeSeam
        nativeBuiltAbi = 'x86_64'
        otherNativeAbiIdentity = 'NOT_VERIFIED'
        exitCode = $nativeExitCode
        inputWriteFailed = $null -ne $inputFailure
        sourcePath = $jniSource
        destinationPath = $Destination
        logPath = $logPath
    } | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $evidenceDirectory 'native-build.json') -Encoding UTF8
    $output = @(($stdout + [Environment]::NewLine + $stderr) -split '\r?\n' | Where-Object { $_.Length -gt 0 })
    if ($nativeExitCode -ne 0) {
        $output | ForEach-Object { Write-Output $_ }
        throw "WSL NDK 构建失败: $Mode, exit=$nativeExitCode, 日志=$logPath"
    }
    if ($null -ne $inputFailure) { throw "WSL 构建脚本输入失败: $logPath" }
    $hashes = @($output | Where-Object { $_ -match '^V19_NDK_NATIVE_SHA256=([0-9A-F]{64})$' })
    if ($hashes.Count -ne 1) { throw "WSL Native 哈希 sentinel 缺失或重复: $logPath" }
    $hash = [regex]::Match($hashes[0], '^V19_NDK_NATIVE_SHA256=([0-9A-F]{64})$').Groups[1].Value
    return [pscustomobject]@{
        Hash = $hash
        Output = @($output)
        EvidenceDirectory = $evidenceDirectory
    }
}

function Get-SourceNativeInventory {
    return @(Get-ChildItem -LiteralPath (Join-Path $appRoot 'src') -Recurse -File -Filter '*.so' | ForEach-Object {
        [pscustomobject]@{path=$_.FullName;bytes=$_.Length;sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash}
    } | Sort-Object path)
}
function Assert-NativeInventory($Before, $After, [string]$BuildMode, [string]$Allowed) {
    $beforeByPath = @{}; foreach ($item in $Before) { $beforeByPath[$item.path]=$item }
    $afterByPath = @{}; foreach ($item in $After) { $afterByPath[$item.path]=$item }
    $changed = @($Before | Where-Object { -not $afterByPath.ContainsKey($_.path) -or
        $_.sha256 -cne $afterByPath[$_.path].sha256 -or $_.bytes -ne $afterByPath[$_.path].bytes })
    $added = @($After | Where-Object { -not $beforeByPath.ContainsKey($_.path) })
    if ($added.Count -ne 0 -or @($changed | Where-Object { $BuildMode -eq 'QaSeam' -or $_.path -cne $Allowed }).Count -ne 0) {
        throw '变体构建改动了未授权的非 build Native 集合'
    }
}
function Publish-SuccessManifest($Manifest, [string]$Path, $Guard) {
    if ($Guard.passed -ne $true) { throw '最终守卫未通过，禁止发布成功 manifest' }
    $Manifest['status']='COMPLETE_GUARDS_PASSED'
    $Manifest['finalGuard']=$Guard
    $temporary = $Path + '.pending-' + [Guid]::NewGuid().ToString('N')
    $stream = [IO.File]::Open($temporary,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write)
    try { $bytes=[Text.UTF8Encoding]::new($false).GetBytes(($Manifest | ConvertTo-Json -Depth 14));$stream.Write($bytes) }
    finally { $stream.Dispose() }
    [IO.File]::Move($temporary,$Path,$false)
}
$nativeBefore = @(Get-SourceNativeInventory)
$firstFailure=$null; $guardFailure=$null
try { Invoke-InputLockGuard; Invoke-Mode } catch { $firstFailure=$_ }
try {
    $nativeAfter = @(Get-SourceNativeInventory)
    $beforeByPath = @{}; foreach ($item in $nativeBefore) { $beforeByPath[$item.path]=$item }
    $afterByPath = @{}; foreach ($item in $nativeAfter) { $afterByPath[$item.path]=$item }
    $changed = @($nativeBefore | Where-Object { -not $afterByPath.ContainsKey($_.path) -or
        $_.sha256 -cne $afterByPath[$_.path].sha256 -or $_.bytes -ne $afterByPath[$_.path].bytes })
    $added = @($nativeAfter | Where-Object { -not $beforeByPath.ContainsKey($_.path) })
    New-Item -ItemType Directory -Force -Path $archiveVariantRoot | Out-Null
    $guardPath=Join-Path $archiveVariantRoot ("$Mode-source-native-" + [Guid]::NewGuid().ToString('N') + '.json')
    [IO.File]::WriteAllText($guardPath,
        (@{before=$nativeBefore;after=$nativeAfter;changed=$changed;added=$added}|ConvertTo-Json -Depth 6), [Text.UTF8Encoding]::new($false))
    $allowed = [IO.Path]::GetFullPath((Join-Path $appRoot 'src/main/jniLibs/x86_64/libplayer.so'))
    Assert-NativeInventory $nativeBefore $nativeAfter $Mode $allowed
    foreach ($row in $inputRows) {
        if ($Mode -ne 'QaSeam' -and $row.path -ceq 'github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so') { continue }
        $file=Join-Path $projectRoot $row.path
        if ((Get-Item -LiteralPath $file).Length -ne $row.bytes -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ine $row.sha256) { throw "最终源守卫失败: $($row.path)" }
    }
    Assert-BuildEnvironment $buildEnvironment $WslSnapshot $Mode $stageRoot $controlledRoot
    Invoke-InputLockGuard
} catch { $guardFailure=$_ }
if ($null -ne $firstFailure -or $null -ne $guardFailure) {
    [IO.Directory]::CreateDirectory($archiveVariantRoot) | Out-Null
    @{status='FAILED_NOT_PUBLISHED';firstError=if($firstFailure){$firstFailure.ToString()}else{$guardFailure.ToString()};firstTrace=if($firstFailure){$firstFailure.ScriptStackTrace}else{$guardFailure.ScriptStackTrace};guardError=if($guardFailure){$guardFailure.ToString()}else{$null}} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $archiveVariantRoot ('failure-'+[Guid]::NewGuid().ToString('N')+'.json')) -Encoding UTF8
    if ($firstFailure) { throw $firstFailure }; throw $guardFailure
}
$pendingManifest['sourceManifestSha256']=$buildEnvironment.sourceManifestSha256
$pendingManifest['packageSha256']=$buildEnvironment.packageSha256
$pendingManifest['sourcePackageLockSha256']=$buildEnvironment.sourcePackageLockSha256
$pendingManifest['packageRoot']=$buildEnvironment.packageRoot
$pendingManifest['nativeEvidenceDirectory']=$nativeEvidenceDirectory
Publish-SuccessManifest $pendingManifest $pendingManifestPath @{passed=$true;nativeInventoryPath=$guardPath;nativeInventorySha256=(Get-FileHash -LiteralPath $guardPath -Algorithm SHA256).Hash;sourceAndPackageUnchanged=$true}
Write-Output "V19_VARIANT_MANIFEST=$pendingManifestPath"
