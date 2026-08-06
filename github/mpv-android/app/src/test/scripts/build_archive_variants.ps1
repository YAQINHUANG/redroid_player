param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('QaSeam', 'Candidate', 'ReleaseCheck')]
    [string]$Mode
)

$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path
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
    & (Join-Path $repoRoot 'gradlew.bat') @Tasks '--rerun-tasks'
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
    return (Resolve-Path -LiteralPath $path).Path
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
    $output = @(& $apksigner verify --print-certs $Path 2>&1)
    if ($LASTEXITCODE -ne 0) { throw "apksigner 失败: $Path" }
    $line = $output | Where-Object { $_ -match 'certificate SHA-256 digest:\s*([0-9A-Fa-f:]+)' } | Select-Object -First 1
    if ($null -eq $line) { throw "缺少 APK 证书 SHA-256: $Path" }
    return ([regex]::Match([string]$line, 'certificate SHA-256 digest:\s*([0-9A-Fa-f:]+)').Groups[1].Value -replace ':', '').ToUpperInvariant()
}

function New-ApkOutputRecord {
    param(
        [Parameter(Mandatory = $true)]$MetadataFile,
        [Parameter(Mandatory = $true)]$Element
    )
    $path = Get-ElementPath $MetadataFile $Element
    [pscustomobject]@{
        outputType = [string]$Element.type
        apkFilters = @($Element.filters | ForEach-Object { "$($_.filterType)=$($_.value)" })
        apkPath = $path
        apkSha256 = Get-ApkSha256 $path
        apkNativeSha256 = Get-ApkNativeSha256 $path
        seamPresent = Test-ApkContainsText $path 'NASPLAYER_TEST_SEAMS'
    }
}

function Write-Manifest {
    param(
        [Parameter(Mandatory = $true)][string]$DirectoryName,
        [Parameter(Mandatory = $true)]$Manifest
    )
    $directory = Join-Path $archiveVariantRoot $DirectoryName
    New-Item -ItemType Directory -Force -Path $directory | Out-Null
    $path = Join-Path $directory 'manifest.json'
    $Manifest | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $path -Encoding UTF8
    Write-Output "V19_VARIANT_MANIFEST=$path"
}
function Invoke-Mode {

switch ($Mode) {
    'QaSeam' {
        $generated = Join-Path $appRoot 'build/generated/archiveQaJniLibs/qa'
        if (Test-Path -LiteralPath $generated) { Remove-Item -LiteralPath $generated -Recurse -Force }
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
            jniLibsNativeSha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $nativeDestination).Hash.ToUpperInvariant()
            apkNativeSha256 = $record.apkNativeSha256
            apkPath = $record.apkPath
            apkSha256 = $record.apkSha256
            apkOutputType = $record.outputType
            apkFilters = $record.apkFilters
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
    $sourceWsl = Convert-ToWslPath $jniSource
    $destinationWsl = Convert-ToWslPath $Destination
    $qaSeamWsl = Convert-ToWslPath $qaSeamSource
    $seamFlag = if ($IncludeSeam) { '1' } else { '0' }
    $nativeScript = @'
set -euo pipefail
source_dir='__SOURCE_DIR__'
destination='__DESTINATION__'
qa_seam='__QA_SEAM__'
include_seam='__INCLUDE_SEAM__'
workdir=$(mktemp -d /home/huang/build/v19-archive-native.XXXXXX)
trap 'rm -rf "$workdir"' EXIT
cp -a "$source_dir/." "$workdir/"
if [[ "$include_seam" == "1" ]]; then
  cp "$qa_seam" "$workdir/qa_seam.cpp"
fi
export PREFIX_X64=/home/huang/build/prefix-x86_64
if [[ "$include_seam" == "1" ]]; then
  /home/huang/build/android-ndk-r29/ndk-build -C "$workdir" -B \
    TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH="$workdir" \
    APP_BUILD_SCRIPT="$workdir/Android.mk" \
    NDK_APPLICATION_MK="$workdir/Application.mk" \
    PREFIX_X64="$PREFIX_X64" \
    NASPLAYER_TEST_SEAMS=1
else
  /home/huang/build/android-ndk-r29/ndk-build -C "$workdir" -B \
    TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH="$workdir" \
    APP_BUILD_SCRIPT="$workdir/Android.mk" \
    NDK_APPLICATION_MK="$workdir/Application.mk" \
    PREFIX_X64="$PREFIX_X64"
fi
native="$workdir/libs/x86_64/libplayer.so"
test -s "$native"
if [[ "$include_seam" == "1" ]]; then
  grep -aFq 'NASPLAYER_TEST_SEAMS' "$native"
else
  if grep -aFq 'NASPLAYER_TEST_SEAMS' "$native"; then
    echo 'Candidate/Release Native 含 seam 字符串' >&2
    exit 21
  fi
  if nm -D "$native" | grep -F 'nasplayer_test_seam_sentinel' >/dev/null; then
    echo 'Candidate/Release Native 含 seam 符号' >&2
    exit 22
  fi
fi
mkdir -p "$(dirname "$destination")"
cp "$native" "$destination"
native_hash=$(sha256sum "$native" | awk '{print toupper($1)}')
printf 'V19_NDK_NATIVE_SHA256=%s\n' "$native_hash"
'@
    $nativeScript = $nativeScript.Replace('__SOURCE_DIR__', $sourceWsl)
    $nativeScript = $nativeScript.Replace('__DESTINATION__', $destinationWsl)
    $nativeScript = $nativeScript.Replace('__QA_SEAM__', $qaSeamWsl)
    $nativeScript = $nativeScript.Replace('__INCLUDE_SEAM__', $seamFlag)
    $output = @($nativeScript | wsl.exe -d Ubuntu -- bash -s 2>&1)
    if ($LASTEXITCODE -ne 0) {
        $output | ForEach-Object { Write-Output $_ }
        throw "WSL NDK 构建失败: $Mode"
    }
    $hashes = @($output | Where-Object { $_ -match '^V19_NDK_NATIVE_SHA256=([0-9A-F]{64})$' })
    if ($hashes.Count -ne 1) { throw 'WSL Native 哈希 sentinel 缺失或重复' }
    $hash = [regex]::Match($hashes[0], '^V19_NDK_NATIVE_SHA256=([0-9A-F]{64})$').Groups[1].Value
    return [pscustomobject]@{
        Hash = $hash
        Output = @($output)
    }
}

Invoke-Mode
