param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('QaSeam', 'Candidate', 'ReleaseCheck')]
    [string]$Mode,
    [string]$WslSnapshot = '',
    [string]$GradleEnvironmentJson = ''
)

$ErrorActionPreference = 'Stop'
$goldenCertificate = '09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
function Assert-BuildEnvironment($Record, [string]$Snapshot, [string]$BuildMode, [string]$EvidenceRoot) {
    $stage = @{QaSeam='build-qa-02';Candidate='build-candidate-02';ReleaseCheck='build-release-02'}[$BuildMode]
    $run = $Snapshot -replace '/snapshot$', ''
    if ($Record.mode -cne $BuildMode -or $Record.stage -cne $stage -or
        $Record.snapshot -cne $Snapshot -or ($run -split '/')[-1] -cne $stage) { throw '构建 stage/Mode/snapshot 不匹配' }
    $binding = Get-Content -Raw -LiteralPath (Join-Path $EvidenceRoot 'package-binding.json') | ConvertFrom-Json
    foreach ($pair in @(@('source-before.json','manifestSha256','sourceManifestSha256'),@('source.zip','packageSha256','packageSha256'))) {
        $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath (Join-Path $EvidenceRoot $pair[0])).Hash
        if ($actual -ine $binding.($pair[1]) -or $actual -ine $Record.($pair[2])) { throw '构建源/包绑定不符' }
    }
    $expected = @{HOME='home';GRADLE_USER_HOME='gradle-home';ANDROID_USER_HOME='android-user';XDG_CACHE_HOME='xdg-cache';XDG_CONFIG_HOME='xdg-config';XDG_DATA_HOME='xdg-data';TMPDIR='tmp';TMP='tmp';TEMP='tmp'}
    foreach ($key in $expected.Keys) { if ($Record.environment.$key -cne "$run/$($expected[$key])") { throw "构建可写环境越界/缺失: $key" } }
    foreach ($pair in @(@('JAVA_HOME','/usr/lib/jvm/java-17-openjdk-amd64'),@('ANDROID_HOME','/home/huang/android-sdk'),@('ANDROID_SDK_ROOT','/home/huang/android-sdk'),@('PYTHONDONTWRITEBYTECODE','1'))) {
        if ($Record.environment.($pair[0]) -cne $pair[1]) { throw '构建只读工具环境不符' }
    }
    $javaOptions = "-XX:+PerfDisableSharedMem -Djava.io.tmpdir=$run/tmp -Duser.home=$run/home -Drobolectric.offline=true -Drobolectric.dependency.dir=$run/robolectric-jars"
    if ($Record.environment.JAVA_TOOL_OPTIONS -cne $javaOptions -or @($Record.environment.psobject.Properties).Count -ne 14) { throw '构建 JVM 环境不符或含未知项' }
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
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).ProviderPath
if ($WslSnapshot) {
    if ($WslSnapshot -notmatch '^/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261023/archive-fault-g1-validation/[A-Za-z0-9-]+/snapshot$') {
        throw 'WSL 源必须是本轮 G1 独占 ext4 镜像'
    }
    $repoRoot = '\\wsl.localhost\Ubuntu' + $WslSnapshot.Replace('/', '\') + '\github\mpv-android'
    if (-not (Test-Path -LiteralPath $repoRoot -PathType Container)) { throw 'WSL 镜像不存在' }
}
$projectRoot = (Resolve-Path (Join-Path $repoRoot '../..')).ProviderPath
$stageRoot = Split-Path -Parent ([IO.Path]::GetFullPath($GradleEnvironmentJson))
$ownedValidation = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../../../../../tmp/data/delivery-20261023/archive-fault-g1-validation'))
$expectedStage = @{QaSeam='build-qa-02';Candidate='build-candidate-02';ReleaseCheck='build-release-02'}[$Mode]
if ($stageRoot -ine (Join-Path $ownedValidation $expectedStage) -or (Split-Path -Leaf $GradleEnvironmentJson) -cne 'build-environment.json') { throw '环境文件不属于目标 stage' }
$buildEnvironment = Get-Content -Raw -LiteralPath $GradleEnvironmentJson | ConvertFrom-Json
Assert-BuildEnvironment $buildEnvironment $WslSnapshot $Mode $stageRoot
$inputRows = Get-Content -Raw -LiteralPath (Join-Path $stageRoot 'source-before.json') | ConvertFrom-Json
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
$env:JAVA_HOME = 'D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME = 'D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
Set-Location $repoRoot
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Invoke-Gradle {
    param([Parameter(Mandatory = $true)][string[]]$Tasks)
    if (-not $WslSnapshot) { throw 'G1 构建必须使用已锁定 ext4 镜像，禁止 Windows/9p Gradle' }
    $environmentPath = [IO.Path]::GetFullPath($GradleEnvironmentJson)
    $ownedValidation = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../../../../../tmp/data/delivery-20261023/archive-fault-g1-validation'))
    if (-not $environmentPath.StartsWith($ownedValidation + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Gradle 环境必须来自本轮项目内证据目录'
    }
    $environment = $buildEnvironment.environment
    $arguments = @('-d', 'Ubuntu', '--cd', "$WslSnapshot/github/mpv-android", '--exec', 'env')
    foreach ($property in $environment.psobject.Properties) {
        if ($property.Name -notmatch '^[A-Z][A-Z0-9_]*$' -or [string]$property.Value -match "[`r`n`0]") { throw '非法构建环境' }
        $arguments += "$($property.Name)=$($property.Value)"
    }
    $arguments += @('bash', './gradlew') + $Tasks + @('--offline', '--no-daemon', '--rerun-tasks', '--no-build-cache', '--no-configuration-cache', '--max-workers=1')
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

function Get-SigningCertSha256 {
    param([Parameter(Mandatory = $true)][string]$Path)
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
    if ($signExit -ne 0) { throw "apksigner 失败: $Path" }
    $line = $output | Where-Object { $_ -match 'certificate SHA-256 digest:\s*([0-9A-Fa-f:]+)' } | Select-Object -First 1
    if ($null -eq $line) { throw "缺少 APK 证书 SHA-256: $Path" }
    $certificate = ([regex]::Match([string]$line, 'certificate SHA-256 digest:\s*([0-9A-Fa-f:]+)').Groups[1].Value -replace ':', '').ToUpperInvariant()
    if ($certificate -cne $goldenCertificate) { throw 'APK 不是既有调试签名，禁止发布' }
    return $certificate
}
function Assert-TestApkTarget([string]$Path) {
    $aapt = Join-Path $env:ANDROID_HOME 'build-tools/35.0.0/aapt2.exe'
    $output = @(& $aapt dump badging $Path 2>&1)
    if ($LASTEXITCODE -ne 0 -or @($output | Where-Object { $_ -match "^package: name='is.xyz.mpv.test' " }).Count -ne 1 -or
        @($output | Where-Object { $_ -match "^instrumentation: name='androidx.test.runner.AndroidJUnitRunner' targetPackage='is.xyz.mpv'" }).Count -ne 1) { throw '实际 test APK 包名/runner/target 不符' }
    return $true
}

function New-ApkOutputRecord {
    param(
        [Parameter(Mandatory = $true)]$MetadataFile,
        [Parameter(Mandatory = $true)]$Element
    )
    $path = Get-ElementPath $MetadataFile $Element
    $seamTokens = @('NASPLAYER_TEST_SEAMS', 'nasplayer_test_seam_sentinel', 'ArchiveQaControl', 'nativeArmMarkerTamper', 'arm_marker_tamper', 'before_recover')
    $hits = @($seamTokens | Where-Object { Test-ApkContainsText $path $_ })
    if ($Mode -ne 'QaSeam' -and $hits.Count -ne 0) { throw "普通 APK 含 QA 入口: $($hits -join ',')" }
    [pscustomobject]@{
        outputType = [string]$Element.type
        apkFilters = @($Element.filters | ForEach-Object { "$($_.filterType)=$($_.value)" })
        apkPath = $path
        apkSha256 = Get-ApkSha256 $path
        apkNativeSha256 = Get-ApkNativeSha256 $path
        seamPresent = Test-ApkContainsText $path 'NASPLAYER_TEST_SEAMS'
        seamTokenHits = $hits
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
        $appUniversal = Get-UniversalElement $appMetadata.Metadata
        $testElements = @($testMetadata.Metadata.elements | Where-Object { $_.type -eq 'SINGLE' })
        if ($testElements.Count -ne 1 -or @($testElements[0].filters).Count -ne 0) {
            throw 'QA androidTest APK 不是唯一无 filter 输出'
        }
        $appRecord = New-ApkOutputRecord $appMetadata $appUniversal
        $testPath = Get-ElementPath $testMetadata $testElements[0]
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
            testApkPath = $testPath
            testApkSha256 = Get-ApkSha256 $testPath
            testApplicationId = 'is.xyz.mpv.test'
            targetPackage = 'is.xyz.mpv'
            testRunner = 'is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner'
            testIdentityVerified = Assert-TestApkTarget $testPath
            appSigningCertSha256 = Get-SigningCertSha256 $appRecord.apkPath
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
        $universal = Get-UniversalElement $metadata.Metadata
        $record = New-ApkOutputRecord $metadata $universal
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
            appSigningCertSha256 = Get-SigningCertSha256 $record.apkPath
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
try { Invoke-Mode } catch { $firstFailure=$_ }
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
    Assert-BuildEnvironment $buildEnvironment $WslSnapshot $Mode $stageRoot
} catch { $guardFailure=$_ }
if ($null -ne $firstFailure -or $null -ne $guardFailure) {
    [IO.Directory]::CreateDirectory($archiveVariantRoot) | Out-Null
    @{status='FAILED_NOT_PUBLISHED';firstError=if($firstFailure){$firstFailure.ToString()}else{$guardFailure.ToString()};firstTrace=if($firstFailure){$firstFailure.ScriptStackTrace}else{$guardFailure.ScriptStackTrace};guardError=if($guardFailure){$guardFailure.ToString()}else{$null}} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $archiveVariantRoot ('failure-'+[Guid]::NewGuid().ToString('N')+'.json')) -Encoding UTF8
    if ($firstFailure) { throw $firstFailure }; throw $guardFailure
}
$pendingManifest['sourceManifestSha256']=$buildEnvironment.sourceManifestSha256
$pendingManifest['packageSha256']=$buildEnvironment.packageSha256
$pendingManifest['nativeEvidenceDirectory']=$nativeEvidenceDirectory
Publish-SuccessManifest $pendingManifest $pendingManifestPath @{passed=$true;nativeInventoryPath=$guardPath;nativeInventorySha256=(Get-FileHash -LiteralPath $guardPath -Algorithm SHA256).Hash;sourceAndPackageUnchanged=$true}
Write-Output "V19_VARIANT_MANIFEST=$pendingManifestPath"
