param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('TaskGraph', 'Host', 'Kotlin', 'Wrapper', 'TestApk')]
    [string]$Stage,
    [Parameter(Mandatory = $true)]
    [string]$EvidenceDirectory,
    [string]$ReviewedTaskGraph
)

# 每次执行独立留档；首次失败立即停止，不包含设备或 Git 操作。
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../../../..')).Path
$project = (Resolve-Path (Join-Path $repo '../..')).Path
$evidenceRoot = [IO.Path]::GetFullPath((Join-Path $project 'tmp/data/delivery-20261021/r1-marker-rebind-01/tests-build'))
$output = [IO.Path]::GetFullPath($EvidenceDirectory)
if (-not $output.StartsWith($evidenceRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
    throw '证据目录必须位于本片项目 tmp/data 内'
}
if (Test-Path -LiteralPath $output) { throw '证据目录已存在，禁止覆盖首次结果' }
[void](New-Item -ItemType Directory -Path $output)
[void](New-Item -ItemType Directory -Path (Join-Path $output 'temp'))
$env:TEMP = Join-Path $output 'temp'
$env:TMP = $env:TEMP
$javaHome = 'D:/Dev/Tools/MicrosoftOpenJDK21/jdk-21.0.11+10'
$sdk = 'D:/Dev/Android/sdk'
$ndk = '/home/huang/android-sdk/ndk/29.0.14206865'
$llvm = "$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
$linuxOutput = '/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/r1-marker-rebind-01/tests-build/' + (Split-Path $output -Leaf)
$source = '/mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src'

function Save-Json($Name, $Value) {
    $Value | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $output "$Name.json") -Encoding utf8
}
function Get-Binding([string]$Path) {
    $file = Get-Item -LiteralPath $Path
    [ordered]@{ path = $file.FullName; bytes = $file.Length; sha256 = (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash }
}
function Invoke-Recorded([string]$Name, [string]$Program, [string[]]$Arguments) {
    Save-Json "$Name-command" ([ordered]@{ program = $Program; argv = $Arguments; cwd = (Get-Location).Path; utc = [DateTime]::UtcNow.ToString('o') })
    $log = Join-Path $output "$Name.log"
    & $Program @Arguments > $log 2>&1
    $code = $LASTEXITCODE
    $first = @(Get-Content -LiteralPath $log | Where-Object { $_ -match 'error:|fatal error|Exception|FAILURE:|Assertion|runtime error:|AddressSanitizer' } | Select-Object -First 1)
    Save-Json "$Name-result" ([ordered]@{ exitCode = $code; firstError = $first; log = Get-Binding $log })
    if ($code -ne 0) { throw "$Name 失败，exit=$code；保留该步完整日志后停止" }
}
function Invoke-Linux([string]$Name, [string[]]$Arguments) {
    Invoke-Recorded $Name 'wsl.exe' (@('-d', 'Ubuntu', '--') + $Arguments)
}
function Save-CompilerDependencies([string]$Name, [string]$DependencyFile) {
    $python = 'import sys,pathlib,hashlib,json,shlex; text=pathlib.Path(sys.argv[1]).read_text().replace(chr(92)+chr(10), " "); paths=sorted(set(shlex.split(text.split(":",1)[1]))); print(json.dumps([dict(path=p,bytes=pathlib.Path(p).stat().st_size,sha256=hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()) for p in paths],indent=2))'
    Invoke-Linux $Name @('python3', '-c', $python, $DependencyFile)
}
function Get-Protected {
    # 全部生产源码、现有 Native 和 Gradle 输入均受保护，禁止构建改变它们。
    $paths = @('app/src/main', 'app/src/qa', 'app/build/generated/archiveQaJniLibs')
    $files = @($paths | ForEach-Object { Get-ChildItem -LiteralPath (Join-Path $repo $_) -File -Recurse })
    $files += @(Get-Item -LiteralPath (Join-Path $repo 'build.gradle'), (Join-Path $repo 'app/build.gradle'), (Join-Path $repo 'gradle.properties'))
    $files += @(Get-ChildItem -LiteralPath (Join-Path $repo 'app/build/outputs/apk/default') -Filter '*.apk' -Recurse)
    @($files | Sort-Object FullName -Unique | ForEach-Object { Get-Binding $_.FullName })
}
function Get-KotlinJars {
    $coordinates = @(
        'org.jetbrains.kotlin/kotlin-compiler-embeddable/2.2.21',
        'org.jetbrains.kotlin/kotlin-stdlib/2.2.21',
        'org.jetbrains.kotlin/kotlin-script-runtime/2.2.21',
        'org.jetbrains.kotlin/kotlin-reflect/1.6.10',
        'org.jetbrains.kotlin/kotlin-daemon-embeddable/2.2.21',
        'org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.8.0',
        'org.jetbrains/annotations/13.0'
    )
    @($coordinates | ForEach-Object {
        $jars = @(Get-ChildItem -LiteralPath (Join-Path 'C:/Users/huang/.gradle/caches/modules-2/files-2.1' $_) -Recurse -Filter '*.jar')
        if ($jars.Count -ne 1) { throw "编译器依赖不唯一：$_" }
        $jars[0].FullName
    })
}

$before = @()
$completed = $false
try {
    $phaseInputs = [ordered]@{
        'tmp/data/delivery-20261020/r1-process-rebind-plan/phase-two-exact-four-current-process-proposed-v2.json' = '3D92D40B28A72E4E67E2DAF9DE434CB955C6B7F53B3EA676B83030DA6C6EA90A'
        'tmp/data/delivery-20261020/r1-process-rebind-plan/local-c4-phase-two-clock-adjudication-v1.json' = 'D490B6B5A67A2870CC9B4441B0666F68DD523D35AF8C49549A05109096F34411'
        'tmp/data/delivery-20261020/r1-process-rebind-review/phase-two-exact-four-plan-v2-independent-review-01.json' = '4387E32A7F80695112E28BEE2B9A9E8320810E0E9899B812FEB8EA455A90BD1D'
        'tmp/data/delivery-20261020/r1-process-rebind-plan/local-c4-and-phase-two-freeze-v1.json' = '1CD023EA697DDFE3A0CDB4082F232E7BA2D46F508DF52D9B5E35AADB1E51E332'
        'tmp/data/delivery-20261020/r1-process-rebind-plan/local-c4-phase-two-finish-evidence-v1.json' = 'C24F004C2A2573227DD12BD428ACA7F2772945F4F8B2CCB22615C745A601DBD2'
        'tmp/data/delivery-20261021/activity-gate-plan/code-review-v1.json' = 'A9BBAB0DE0F0E56974412EE9A9AE9ACBF2BE47C89C23758EA4721050FFC91E10'
        'tmp/data/delivery-20261021/r1-normal-reentry-01/pre-receipt.json' = 'F6189BA45E489AAB1CCCB2D94E3D109F8A346A446090D0F1561B7E90414C7942'
        'tmp/data/delivery-20261021/r1-normal-reentry-01/result.json' = '9A0EA65707D0C9B80674EA74927C14B7F2285EA3D3B7F83D4806199FD83F0205'
        'tmp/data/delivery-20261021/r1-log-scope-01/result.json' = 'B1DCDC50794D3683FF49EA7B9AE33432E5203D32CB96444530C0B9E573DEC502'
        'tmp/data/delivery-20261020/r1-device-preflight-01/verify_retained_snapshot.py' = 'C2C74F2BA6A78FFE795D1E85E65761916B7C421E537DC964C6179EDB893019D7'
        'tmp/data/delivery-20261021/r1-marker-rebind-plan/plan-v1.json' = '1052A7B18CA6D94DFAAA13959243E919FBF15274E7EBFBB1A6A72550F44CBCAB'
        'tmp/data/delivery-20261021/r1-marker-rebind-plan/independent-plan-review-v1.json' = 'A2EF55ADDE33633CC9B549BBA94C3861F904561552C0CED974E2541615BC770B'
        'tmp/data/delivery-20261021/r1-marker-rebind-plan/local-c4-c5-implementation-freeze-v1.json' = '3E36522A4A9A5CA3A5FDF3E5926CDC0BD4E5514FA7DFAD3E8293749E881A4763'
    }
    foreach ($item in $phaseInputs.GetEnumerator()) {
        if ((Get-FileHash -LiteralPath (Join-Path $project $item.Key)).Hash -ne $item.Value) { throw '本片计划、独审或Freeze摘要变化' }
    }
    Save-Json 'phase-two-freeze' ([ordered]@{ freezeReference = 'C5-R1-MARKER-EXACT-FOUR-REBIND-20261021-32db9a04-V1'; inputs = $phaseInputs })
    Save-Json 'phase-two-execution-sources' @('tmp/data/delivery-20261021/r1-marker-rebind-01/phase_two_once.py', 'tmp/data/delivery-20261021/r1-marker-rebind-01/test_phase_two_once.py' | ForEach-Object { Get-Binding (Join-Path $project $_) })
    $plan = Join-Path $project 'docs/superpowers/plans/2026-10-19-r1-retained-readonly-diagnosis-plan.md'
    if ((Get-FileHash -LiteralPath $plan).Hash -ne '7E6953A6C0FA5A8FD9F0B10FB12131CAA555E1D3415725B2B345A40905DF1DE4') { throw '冻结计划摘要不符' }
    $frozenSources = Get-Content -LiteralPath (Join-Path $project 'docs/provenance/delivery-20261019/r1-diagnostic-plan/source-bindings.json') -Raw | ConvertFrom-Json
    foreach ($item in $frozenSources.sourceBindings) {
        if ((Get-FileHash -LiteralPath (Join-Path $project $item.path)).Hash -ne $item.sha256) { throw "冻结生产来源摘要变化：$($item.path)" }
    }
    $os = Get-CimInstance Win32_OperatingSystem
    Save-Json 'resources' ([ordered]@{ utc = [DateTime]::UtcNow.ToString('o'); freePhysicalBytes = [long]$os.FreePhysicalMemory * 1024; freeVirtualBytes = [long]$os.FreeVirtualMemory * 1024 })
    if ([long]$os.FreePhysicalMemory * 1024 -lt 4GB) { throw '物理可用内存低于4GiB，停止本次执行' }
    $before = Get-Protected
    Save-Json 'protected-before' $before
    $inputs = @('app/src/androidTest/jni/r1_retained_readonly.h', 'app/src/androidTest/jni/r1_retained_readonly.cpp', 'app/src/test/cpp/r1_retained_readonly_test.cpp', 'app/src/main/jni/smb_directory_handle_guard.cpp', 'app/src/main/jni/smb_directory_handle_guard.h', 'app/src/main/jni/archive_smb_io.h', 'app/src/main/jni/archive_utf8.h', 'app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedMarkerParser.kt', 'app/src/test/kotlinHost/is/xyz/mpv/archive/R1RetainedMarkerParserHostTest.kt', 'app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedReadOnlyInstrumentation.kt', 'app/src/androidTest/AndroidManifest.xml', 'app/src/test/scripts/build_r1_retained_readonly.ps1')
    Save-Json 'source-inputs' @($inputs | ForEach-Object { Get-Binding (Join-Path $repo $_) })
    Save-Json 'tools' @((Get-Binding "$javaHome/bin/java.exe"), (Get-Binding "$sdk/build-tools/35.0.0/aapt.exe"), (Get-Binding $PSCommandPath))
    Set-Location $repo
    if ($Stage -in @('Host', 'Wrapper')) {
        Invoke-Linux 'create-output-parent' @('mkdir', '-p', (Split-Path $linuxOutput -Parent).Replace('\', '/'))
        Invoke-Linux 'create-output' @('mkdir', $linuxOutput)
        Invoke-Linux 'linux-tools' @('bash', '-c', 'set -eu; sha256sum /usr/bin/g++ /home/huang/android-sdk/ndk/29.0.14206865/source.properties /home/huang/android-sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++ /home/huang/android-sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/x86_64-linux-android/libc++_shared.so; /usr/bin/g++ --version; /home/huang/android-sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++ --version; head -n 3 /proc/meminfo; df -B1 /home/huang/build/redroid_player-delivery-20261018-01/tmp/data')
    }
    switch ($Stage) {
        'Host' {
            $arguments = @('env', "TMPDIR=$linuxOutput", 'g++', '-std=c++11', '-Wall', '-Wextra', '-Werror', '-pthread', '-fsanitize=address,undefined', '-fno-omit-frame-pointer', '-DR1_DIAG_HOST', "-I$source/main/jni", "-I$source/androidTest/jni", "$source/test/cpp/r1_retained_readonly_test.cpp", "$source/androidTest/jni/r1_retained_readonly.cpp", "$source/main/jni/smb_directory_handle_guard.cpp", '-o', "$linuxOutput/r1-host")
            Invoke-Linux 'host-compile' $arguments
            Invoke-Linux 'host-run' @('bash', '-c', "ulimit -c 0; exec env ASAN_OPTIONS=detect_leaks=1:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1:print_stacktrace=1 '$linuxOutput/r1-host'")
        }
        'Kotlin' {
            $jars = Get-KotlinJars
            Save-Json 'kotlin-tools' @($jars | ForEach-Object { Get-Binding $_ })
            $classes = Join-Path $output 'classes'
            $classpath = $jars -join ';'
            Invoke-Recorded 'kotlin-compile' "$javaHome/bin/java.exe" @('-Xmx512m', "-Djava.io.tmpdir=$env:TEMP", '-cp', $classpath, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-Werror', '-classpath', $classpath, '-d', $classes, 'app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedMarkerParser.kt', 'app/src/test/kotlinHost/is/xyz/mpv/archive/R1RetainedMarkerParserHostTest.kt')
            Invoke-Recorded 'kotlin-run' "$javaHome/bin/java.exe" @('-Xmx256m', "-Djava.io.tmpdir=$env:TEMP", '-cp', "$classes;$classpath", 'is.xyz.mpv.archive.R1RetainedMarkerParserHostTest')
        }
        'Wrapper' {
            $destination = Join-Path $repo 'app/src/androidTest/jniLibs/x86_64/libr1_retained_readonly.so'
            $previousWrapper = $null
            if (Test-Path -LiteralPath $destination) {
                $previousWrapper = Get-Binding $destination
                if ($previousWrapper.sha256 -ne 'E83B3E9D4B3003D072302317E45A42D5FB0286B25C5B719412155FF263286605') {
                    throw 'wrapper目标已存在且非本任务已知原版，禁止覆盖未知二进制'
                }
                Copy-Item -LiteralPath $destination -Destination (Join-Path $output 'original-wrapper.so')
                Save-Json 'original-wrapper-binding' $previousWrapper
                if ((Get-FileHash -LiteralPath (Join-Path $output 'original-wrapper.so')).Hash -ne $previousWrapper.sha256) { throw 'wrapper原版归档摘要不符' }
            }
            $runtimeIdentity = Get-Content -LiteralPath (Join-Path $output 'linux-tools.log') -Raw
            if ($runtimeIdentity -notmatch '(?i)e28cb9e0f456caf8498d0e8562b3ac3f73bf78c07555a52b5602396f240abec3') { throw 'NDK共享runtime与ABC6包内来源不一致' }
            $flags = @('env', "TMPDIR=$linuxOutput", "$llvm/x86_64-linux-android23-clang++", '-std=c++11', '-fexceptions', '-frtti', '-Wall', '-Wextra', '-Werror', '-fPIC', '-fvisibility=hidden', '-fvisibility-inlines-hidden', "-I$source/main/jni", "-I$source/androidTest/jni")
            Invoke-Linux 'wrapper-compile' ($flags + @('-MD', '-MF', "$linuxOutput/wrapper.d", '-c', "$source/androidTest/jni/r1_retained_readonly.cpp", '-o', "$linuxOutput/wrapper.o"))
            Invoke-Linux 'guard-compile' ($flags + @('-MD', '-MF', "$linuxOutput/guard.d", '-c', "$source/main/jni/smb_directory_handle_guard.cpp", '-o', "$linuxOutput/guard.o"))
            Invoke-Linux 'wrapper-link' @('env', "TMPDIR=$linuxOutput", "$llvm/x86_64-linux-android23-clang++", '-shared', '-Wl,--no-undefined', '-Wl,-z,defs', '-Wl,-soname,libr1_retained_readonly.so', '-nostdlib++', "$linuxOutput/wrapper.o", "$linuxOutput/guard.o", '-lc++_shared', '-ldl', '-o', "$linuxOutput/libr1_retained_readonly.so")
            Save-CompilerDependencies 'wrapper-headers' "$linuxOutput/wrapper.d"
            Save-CompilerDependencies 'guard-headers' "$linuxOutput/guard.d"
            Invoke-Linux 'wrapper-elf' @("$llvm/llvm-readelf", '-h', '-d', '--dyn-syms', "$linuxOutput/libr1_retained_readonly.so")
            $elf = Get-Content -LiteralPath (Join-Path $output 'wrapper-elf.log') -Raw
            if ($elf -notmatch 'Advanced Micro Devices X86-64' -or $elf -notmatch 'Shared library: \[libc\+\+_shared.so\]' -or $elf -match 'Shared library: \[(libplayer|libmpv)\.so\]') { throw 'wrapper ABI或依赖不符合冻结要求' }
            $unknown = @($elf -split "`n" | Where-Object { $_ -match 'GLOBAL\s+DEFAULT\s+\d+\s+' -and $_ -notmatch '\bJava_|\bJNI_OnLoad\b' })
            if ($unknown.Count -gt 0) { throw 'wrapper包含非JNI全局导出，停止打包' }
            [void](New-Item -ItemType Directory -Path (Split-Path $destination) -Force)
            $newWrapper = $destination + '.r1-20261020-new'
            if (Test-Path -LiteralPath $newWrapper) { throw 'wrapper临时目标已存在，禁止覆盖未知二进制' }
            Invoke-Linux 'wrapper-copy' @('cp', '-n', "$linuxOutput/libr1_retained_readonly.so", "$source/androidTest/jniLibs/x86_64/libr1_retained_readonly.so.r1-20261020-new")
            if ($null -ne $previousWrapper) {
                if ((Get-FileHash -LiteralPath $destination).Hash -ne $previousWrapper.sha256) { throw 'wrapper在编译期间变化，停止替换' }
                [IO.File]::Replace($newWrapper, $destination, [NullString]::Value)
            } else {
                [IO.File]::Move($newWrapper, $destination)
            }
            Save-Json 'wrapper-binding' (Get-Binding $destination)
        }
        { $_ -in @('TaskGraph', 'TestApk') } {
            $env:JAVA_HOME = $javaHome
            $env:ANDROID_HOME = $sdk
            $env:ANDROID_SDK_ROOT = $sdk
            # 沿用已成功的原Windows缓存与产物，不搬空镜像、不强制重建、不排除任务。
            if ($env:GRADLE_USER_HOME -and $env:GRADLE_USER_HOME -ne 'C:\Users\huang\.gradle') { throw 'Gradle缓存环境与原成功构建不符' }
            $arguments = @(':app:assembleDefaultQaAndroidTest', '--offline', '--no-daemon', '--max-workers=1', '--console=plain', '--stacktrace')
            if ($Stage -eq 'TaskGraph') { $arguments += '--dry-run' }
            else {
                if (-not $ReviewedTaskGraph -or -not (Test-Path -LiteralPath $ReviewedTaskGraph)) { throw '实际构建前必须提供已由主编排复核的标准任务图' }
                Save-Json 'reviewed-taskgraph' (Get-Binding $ReviewedTaskGraph)
                $graph = Get-Content -LiteralPath $ReviewedTaskGraph -Raw
                if ($graph -match ':app:(externalNativeBuild|configureCMake|buildCMake|buildNdkBuild)') { throw '图包含目标App Native任务，停止复核' }
                [void](New-Item -ItemType Directory -Path (Join-Path $output 'original-apks'))
                Get-ChildItem -LiteralPath (Join-Path $repo 'app/build/outputs/apk') -Recurse -Filter '*.apk' | ForEach-Object {
                    $relative = [IO.Path]::GetRelativePath((Join-Path $repo 'app/build/outputs/apk'), $_.FullName)
                    $saved = Join-Path $output ('original-apks/' + $relative)
                    [void](New-Item -ItemType Directory -Path (Split-Path $saved) -Force)
                    Copy-Item -LiteralPath $_.FullName -Destination $saved
                }
            }
            Invoke-Recorded 'gradle' (Join-Path $repo 'gradlew.bat') $arguments
            if ($Stage -eq 'TestApk') {
                $actualGraph = Get-Content -LiteralPath (Join-Path $output 'gradle.log') -Raw
                $targetPackaging = @([regex]::Matches($actualGraph, '(?m)^> Task :app:packageDefaultQa(?:[ \t]+([^\r\n]+))?\r?$'))
                $packagingExpected = $graph -match ':app:packageDefaultQa\s'
                if (($packagingExpected -and ($targetPackaging.Count -eq 0 -or $targetPackaging[-1].Groups[1].Value.Trim() -ne 'UP-TO-DATE')) -or
                    (-not $packagingExpected -and $targetPackaging.Count -gt 0)) {
                    throw '原目标App打包没有实际UP-TO-DATE，停止；不得重建或覆盖原App'
                }
                $apk = Join-Path $repo 'app/build/outputs/apk/androidTest/default/qa/app-default-qa-androidTest.apk'
                Save-Json 'test-apk-binding' (Get-Binding $apk)
                Copy-Item -LiteralPath $apk -Destination (Join-Path $output 'built-test.apk')
                $zip = [IO.Compression.ZipFile]::OpenRead($apk)
                try {
                    $nativeEntries = @($zip.Entries | Where-Object { $_.FullName -match '^lib/.+\.so$' } | ForEach-Object { $_.FullName })
                    Save-Json 'test-native-entries' $nativeEntries
                    if ($nativeEntries.Count -ne 1 -or $nativeEntries[0] -ne 'lib/x86_64/libr1_retained_readonly.so') { throw 'test APK Native条目不符合仅wrapper要求' }
                    $nativeStream = $zip.GetEntry($nativeEntries[0]).Open()
                    try { $packedWrapperSha = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($nativeStream)) }
                    finally { $nativeStream.Dispose() }
                    $sourceWrapper = Get-Binding (Join-Path $repo 'app/src/androidTest/jniLibs/x86_64/libr1_retained_readonly.so')
                    $strippedWrapper = Get-Binding (Join-Path $repo 'app/build/intermediates/stripped_native_libs/defaultQaAndroidTest/stripDefaultQaAndroidTestDebugSymbols/out/lib/x86_64/libr1_retained_readonly.so')
                    Save-Json 'packed-wrapper-binding' ([ordered]@{ sha256 = $packedWrapperSha; source = $sourceWrapper; standardGradleStripped = $strippedWrapper })
                    if ($packedWrapperSha -ne $strippedWrapper.sha256) { throw 'test APK中wrapper与标准Gradle打包输入摘要不符' }
                    $dexDirectory = Join-Path $output 'dex'
                    [void](New-Item -ItemType Directory -Path $dexDirectory)
                    foreach ($entry in $zip.Entries | Where-Object { $_.FullName -match '^classes[0-9]*\.dex$' }) {
                        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $dexDirectory $entry.FullName))
                    }
                } finally { $zip.Dispose() }
                Invoke-Recorded 'apk-manifest' "$sdk/build-tools/35.0.0/aapt.exe" @('dump', 'xmltree', $apk, 'AndroidManifest.xml')
                $manifest = Get-Content -LiteralPath (Join-Path $output 'apk-manifest.log') -Raw
                $nodes = [regex]::Matches($manifest, '(?ms)^[ \t]*E: instrumentation .*?(?=^[ \t]*E:|\z)')
                $expectedRunners = @('androidx.test.runner.AndroidJUnitRunner', 'is.xyz.mpv.archive.R1RetainedReadOnlyInstrumentation')
                if ($nodes.Count -ne 2) { throw 'test APK instrumentation节点数量不为2' }
                for ($index = 0; $index -lt 2; ++$index) {
                    $name = [regex]::Match($nodes[$index].Value, 'A: android:name\([^)]*\)="([^"]+)"').Groups[1].Value
                    $target = [regex]::Match($nodes[$index].Value, 'A: android:targetPackage\([^)]*\)="([^"]+)"').Groups[1].Value
                    if ($name -ne $expectedRunners[$index] -or $target -ne 'is.xyz.mpv') { throw 'test APK runner顺序、名称或targetPackage不符合冻结要求' }
                }
                Invoke-Recorded 'apk-signature' "$sdk/build-tools/35.0.0/apksigner.bat" @('verify', '--print-certs', $apk)
                $signature = Get-Content -LiteralPath (Join-Path $output 'apk-signature.log') -Raw
                if ($signature -notmatch '(?i)09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347') { throw 'test APK证书与既有App不符' }
                $dexFiles = @(Get-ChildItem -LiteralPath $dexDirectory -Filter '*.dex')
                if ($dexFiles.Count -eq 0) { throw 'test APK缺少DEX' }
                foreach ($dex in $dexFiles) {
                    Invoke-Recorded ('apk-dex-' + $dex.BaseName) "$sdk/build-tools/35.0.0/dexdump.exe" @('-f', $dex.FullName)
                }
                foreach ($descriptor in @('Lis/xyz/mpv/archive/R1RetainedReadOnlyInstrumentation;', 'Lis/xyz/mpv/archive/R1RetainedMarkerParser;', 'Lis/xyz/mpv/archive/R1RetainedAdmission;', 'Landroidx/test/runner/AndroidJUnitRunner;')) {
                    $found = @($dexFiles | Where-Object { Select-String -LiteralPath (Join-Path $output ('apk-dex-' + $_.BaseName + '.log')) -SimpleMatch ("Class descriptor  : '" + $descriptor + "'") -Quiet })
                    if ($found.Count -ne 1) { throw "test APK DEX class缺失或不唯一：$descriptor" }
                }
                Save-Json 'dex-bindings' @($dexFiles | ForEach-Object { Get-Binding $_.FullName })
                Copy-Item -LiteralPath $apk -Destination (Join-Path $output 'r1-retained-readonly-test.apk')
            }
        }
    }
    $completed = $true
} catch {
    Save-Json 'failure' ([ordered]@{ stage = $Stage; processExitCode = 1; message = $_.Exception.Message; errorType = $_.Exception.GetType().FullName; hresult = $_.Exception.HResult; innerHresult = $(if ($_.Exception.InnerException) { $_.Exception.InnerException.HResult } else { $null }); scriptStackTrace = $_.ScriptStackTrace; utc = [DateTime]::UtcNow.ToString('o') })
    throw
} finally {
    if ($before.Count -gt 0) {
        $after = Get-Protected
        Save-Json 'protected-after' $after
        $drift = @(Compare-Object ($before | ConvertTo-Json -Depth 5) ($after | ConvertTo-Json -Depth 5))
        if ($drift.Count -gt 0) {
            Save-Json 'protected-drift' $drift
            Save-Json 'failure' ([ordered]@{ stage = $Stage; processExitCode = 1; message = '原生产/QA/Native/App工件发生变化'; utc = [DateTime]::UtcNow.ToString('o') })
            throw '原生产/QA/Native/App工件发生变化，停止并复核，不尝试恢复覆盖'
        }
    }
}
if ($completed) {
    Save-Json 'result' ([ordered]@{ stage = $Stage; status = 'PASS_STAGE_ONLY'; processExitCode = 0; device = 'NOT_RUN'; r1TypedJniS2 = 'NOT_PASSED' })
}
