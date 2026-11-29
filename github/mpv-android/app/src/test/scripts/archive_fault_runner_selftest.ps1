param([string]$OutputDirectory = '', [switch]$BuildContractsOnly)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$appRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$ownedRoot = [IO.Path]::GetFullPath((Join-Path $appRoot 'build/archive-fault-selftest'))
if (-not $OutputDirectory) { $OutputDirectory = Join-Path $ownedRoot ([Guid]::NewGuid().ToString('N')) }
$OutputDirectory = [IO.Path]::GetFullPath($OutputDirectory)
if (-not $OutputDirectory.StartsWith($ownedRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) { throw 'selftest 输出须在本项目独占 build 子目录' }
if (Test-Path -LiteralPath $OutputDirectory) { throw '不覆盖已有 selftest 输出' }
New-Item -ItemType Directory -Path $OutputDirectory | Out-Null
$previousTemp=$env:TEMP; $previousTmp=$env:TMP
$env:TEMP=Join-Path $OutputDirectory 'tmp'; $env:TMP=$env:TEMP
New-Item -ItemType Directory -Path $env:TEMP | Out-Null
$python = 'C:/Users/huang/AppData/Local/Programs/Python/Python313/python.exe'
$runner = Join-Path $PSScriptRoot 'run_archive_device_fault_matrix.ps1'
$fake = Join-Path $OutputDirectory 'fake_adb.py'
$fakeSource = @'
import json, os, pathlib, shutil, sys, time
args=sys.argv[1:]
with open(os.environ['G1_FAKE_RECORD'],'a',encoding='utf-8') as f:
    f.write(json.dumps(args)+'\n')
assert len(args)>2 and args[:2]==['-s','192.168.192.159:5556']
command=args[2:]; case=os.environ['G1_FAKE_CASE']
if command[:3]==['shell','pm','path']:
    test=command[3]=='is.xyz.mpv.test'
    if not (test and case=='missingTestPackage'):print('package:/data/app/'+('test' if test else 'owned')+'/base.apk')
    if case=='multiplePackages' or (test and case=='multipleTestPackages'):print('package:/data/app/foreign/base.apk')
elif command[0]=='pull':
    destination=pathlib.Path(command[2]);assert not destination.exists()
    test='/test/' in command[1]
    if case=='readbackMismatch' or (test and case=='oldTestPackage'):destination.write_bytes(b'wrong')
    else:shutil.copyfile(os.environ['G1_FAKE_TEST_APK' if test else 'G1_FAKE_APK'],destination)
    print('1 file pulled')
elif command[:3]==['shell','dumpsys','package']:
    print(' firstInstallTime='+('different' if case=='installTimeMismatch' else '2026-10-23 00:00:00'))
elif command[:3]==['shell','run-as','is.xyz.mpv']:
    print(('b' if case=='configurationMismatch' else 'a')*64+'  shared_prefs/smb_roots_manual.xml')
elif command[:3]==['shell','am','instrument']:
    assert command==['shell','am','instrument','-w','-r','-e','class','is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#markerTamperIsRejected','-e','deliveryJniPreflight','5556-idle-registry-empty','is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner']
    if case=='timeout':time.sleep(2)
    if case=='nonzero':sys.exit(7)
    name='foreign' if case=='wrongMethodResult' else 'markerTamperIsRejected'
    cls='foreign.Class' if case=='wrongClassResult' else 'is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest'
    for status in [1,0]:
        print('INSTRUMENTATION_STATUS: class='+cls)
        print('INSTRUMENTATION_STATUS: test='+name)
        print('INSTRUMENTATION_STATUS_CODE: '+str(status))
    if case=='zeroTests':print('OK (0 tests)')
    elif case=='ignored':print('OK (1 test)\nignored')
    elif case=='duplicateOk':print('OK (1 test)\nOK (1 test)')
    elif case=='failure':print('FAILURES!!!')
    else:print('OK (1 test)')
    if case!='truncated':print('INSTRUMENTATION_CODE: -1')
elif command[:3]==['install','-r','-t']:print('Success')
else:raise AssertionError(command)
'@
[IO.File]::WriteAllText($fake, $fakeSource, [Text.UTF8Encoding]::new($false))
$cases = @(
    'valid', 'missingSerial', 'reference5555', 'old5554', 'unknownMethod', 'otherGroupMethod',
    'sourceDrift', 'missingPreflight', 'expiredPreflight', 'wrongPreflightSerial', 'wrongPreflightArtifact',
    'untrustedR1', 'typedJniMissing', 'notIdle', 'missingBaseline', 'multiplePackages', 'readbackMismatch',
    'installTimeMismatch', 'configurationMismatch', 'zeroTests', 'ignored', 'duplicateOk', 'truncated',
    'wrongMethodResult', 'wrongClassResult', 'failure', 'nonzero', 'timeout', 'installValid', 'installReadbackMismatch',
    'oldTestPackage','multipleTestPackages','missingTestPackage','wrongCertificate','wrongTarget','incompleteGuard')
$results = @()
if ($BuildContractsOnly) { $cases=@() }
function Save-Json([string]$Path, $Value) {
    if (Test-Path -LiteralPath $Path) { throw "不覆盖 $Path" }
    [IO.File]::WriteAllText($Path, ($Value | ConvertTo-Json -Depth 8), [Text.UTF8Encoding]::new($false))
}
function Test-BuildContracts {
    $buildScript=Join-Path $PSScriptRoot 'build_archive_variants.ps1'
    $tokens=$null;$errors=$null
    $ast=[Management.Automation.Language.Parser]::ParseFile($buildScript,[ref]$tokens,[ref]$errors)
    if ($errors.Count) { throw '构建脚本语法错误' }
    foreach ($name in @('Get-ControlledBuildRoot','Assert-BuildEnvironment','Publish-SuccessManifest','Get-SourceNativeInventory','Assert-NativeInventory','Convert-ToWslPath','Get-ElementPath')) {
        $function=$ast.FindAll({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst]},$true) | Where-Object Name -CEQ $name
        Invoke-Expression $function.Extent.Text
    }
    $goldenCertificate='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
    $golden='C:/Users/huang/.android/debug.keystore'
    $keyHash=(Get-FileHash -LiteralPath $golden -Algorithm SHA256).Hash
    $contracts=Join-Path $OutputDirectory 'build-contracts'
    New-Item -ItemType Directory -Path $contracts|Out-Null
    $contractResults=@()
    # 真实 ext4 UNC 源目录与既有 APK metadata，只验证路径行为，不冒当前工件证据。
    $existingSnapshot='/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261023/archive-fault-g1-validation/build-qa-01/snapshot'
    $unc='\\wsl.localhost\Ubuntu'+$existingSnapshot.Replace('/','\')
    $resolved=Resolve-Path -LiteralPath (Join-Path $unc 'github/mpv-android/../..')
    if ($resolved.Path -notmatch 'FileSystem::' -or $resolved.ProviderPath -match 'FileSystem::' -or
        (Convert-ToWslPath $resolved.ProviderPath) -cne $existingSnapshot) {throw '实际 UNC ProviderPath 到 WSL 源路径转换失败'}
    $contractResults+=@{case='actualUncSourceProviderPath';accepted=$true;providerPath=$resolved.ProviderPath;wslPath=(Convert-ToWslPath $resolved.ProviderPath)}
    # 历史ext4产物可能已归档；将既有实际APK及metadata按原字节复制到本次独占路径夹具。
    $existingApkRoot=Join-Path $PSScriptRoot '../../../build/outputs/apk/default/debug'
    $existingMetadata=Get-Content -LiteralPath (Join-Path $existingApkRoot 'output-metadata.json') -Raw|ConvertFrom-Json
    $existingUniversal=@($existingMetadata.elements|Where-Object type -CEQ 'UNIVERSAL')
    if($existingUniversal.Count -ne 1){throw '既有实际APK元素不唯一'}
    $apkDirectory='/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03/prebuild-contracts-'+(Split-Path -Leaf $OutputDirectory)+'/apk-path-fixture'
    & wsl.exe -d Ubuntu --exec mkdir -p $apkDirectory
    if($LASTEXITCODE -ne 0){throw '实际APK路径夹具目录创建失败'}
    foreach($name in @('output-metadata.json',$existingUniversal[0].outputFile)){
        $source=(Resolve-Path -LiteralPath (Join-Path $existingApkRoot $name)).ProviderPath
        & wsl.exe -d Ubuntu --exec cp --no-clobber (Convert-ToWslPath $source) "$apkDirectory/$name"
        if($LASTEXITCODE -ne 0){throw '实际APK路径夹具复制失败'}
        $copy='\\wsl.localhost\Ubuntu'+"$apkDirectory/$name".Replace('/','\')
        if((Get-FileHash -LiteralPath $source).Hash -cne (Get-FileHash -LiteralPath $copy).Hash){throw '实际APK路径夹具复制不符'}
    }
    $apkUnc='\\wsl.localhost\Ubuntu'+$apkDirectory.Replace('/','\')
    $metadataFile=Get-Item -LiteralPath (Join-Path $apkUnc 'output-metadata.json')
    $metadataData=Get-Content -LiteralPath $metadataFile.FullName -Raw|ConvertFrom-Json
    $apkElement=@($metadataData.elements|Where-Object type -CEQ 'UNIVERSAL')
    if($apkElement.Count -ne 1){throw '既有实际APK元素不唯一'}
    $apkPath=Get-ElementPath ([pscustomobject]@{File=$metadataFile}) $apkElement[0]
    if($apkPath -match 'FileSystem::' -or (Convert-ToWslPath $apkPath) -cne "$apkDirectory/$($apkElement[0].outputFile)"){throw '实际APK metadata元素路径转换失败'}
    $contractResults+=@{case='actualApkMetadataProviderPath';accepted=$true;providerPath=$apkPath;wslPath=(Convert-ToWslPath $apkPath)}
    $appRoot=Join-Path $contracts 'native-guard-fixture'
    $nativeDirectory=Join-Path $appRoot 'src/main/jniLibs/x86_64'
    New-Item -ItemType Directory -Path $nativeDirectory|Out-Null
    $nativeFile=Join-Path $nativeDirectory 'libplayer.so'
    [IO.File]::WriteAllBytes($nativeFile,[byte[]](1,2,3))
    $nativeBefore=@(Get-SourceNativeInventory)
    [IO.File]::WriteAllBytes($nativeFile,[byte[]](4,5,6))
    $nativeAfter=@(Get-SourceNativeInventory)
    foreach($case in @('allowedCandidateChange','qaNativeChange','foreignNativeChange','addedNative')){
        $published=Join-Path $contracts "$case-manifest.json";$accepted=$false;$message=$null
        try{
            $allowed=if($case -eq 'foreignNativeChange'){'foreign.so'}else{$nativeFile}
            $after=if($case -eq 'addedNative'){@($nativeAfter)+@{path='new.so';sha256='a';bytes=1}}else{$nativeAfter}
            Assert-NativeInventory $nativeBefore $after $(if($case -eq 'qaNativeChange'){'QaSeam'}else{'Candidate'}) $allowed
            Publish-SuccessManifest ([ordered]@{mode='fixture'}) $published @{passed=$true}
            $accepted=$true
        }catch{$message=$_.Exception.Message}
        if($accepted -ne ($case -eq 'allowedCandidateChange') -or (Test-Path -LiteralPath $published) -ne $accepted){throw "Native 最终守卫反例失败: $case"}
        $contractResults+=@{case=$case;accepted=$accepted;published=(Test-Path -LiteralPath $published);error=$message}
    }
    # 固定产品路径由真实守卫核；五个共享包文件映射到独占夹具，禁止污染正式封包。
    $fixedPackageRoot='E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03'
    $controlledRoot=Get-ControlledBuildRoot $fixedPackageRoot
    $sharedFixture=Join-Path $contracts 'shared-package'
    New-Item -ItemType Directory -Path $sharedFixture|Out-Null
    function Get-Content {
        param([string]$LiteralPath,[switch]$Raw)
        if($LiteralPath.Replace('\','/') -cin @('source-package-lock.json','package-binding.json','source-paths.json','source-before.json','source.zip'|ForEach-Object {"$fixedPackageRoot/$_"})){$LiteralPath="$sharedFixture/"+[IO.Path]::GetFileName($LiteralPath)}
        Microsoft.PowerShell.Management\Get-Content -LiteralPath $LiteralPath -Raw:$Raw
    }
    function Get-FileHash {
        param([string]$LiteralPath,[string]$Algorithm='SHA256')
        if($LiteralPath.Replace('\','/') -cin @('source-package-lock.json','package-binding.json','source-paths.json','source-before.json','source.zip'|ForEach-Object {"$fixedPackageRoot/$_"})){$LiteralPath="$sharedFixture/"+[IO.Path]::GetFileName($LiteralPath)}
        $virtualPrefix='\\wsl.localhost\Ubuntu'+$run.Replace('/','\')+'\'
        if($LiteralPath.StartsWith($virtualPrefix)){$LiteralPath='\\wsl.localhost\Ubuntu'+$fixtureRun.Replace('/','\')+'\'+$LiteralPath.Substring($virtualPrefix.Length)}
        Microsoft.PowerShell.Utility\Get-FileHash -LiteralPath $LiteralPath -Algorithm $Algorithm
    }
    [IO.File]::WriteAllText((Join-Path $sharedFixture 'source-before.json'),'[]')
    [IO.File]::WriteAllBytes((Join-Path $sharedFixture 'source.zip'),[byte[]](1,2,3))
    [IO.File]::WriteAllText((Join-Path $sharedFixture 'source-paths.json'),'[]')
    $run='';$fixtureRun=''
    $manifestHash=(Get-FileHash -LiteralPath (Join-Path $sharedFixture 'source-before.json')).Hash
    $packageHash=(Get-FileHash -LiteralPath (Join-Path $sharedFixture 'source.zip')).Hash
    $pathsHash=(Get-FileHash -LiteralPath (Join-Path $sharedFixture 'source-paths.json')).Hash
    Save-Json (Join-Path $sharedFixture 'package-binding.json') @{packageRoot=$fixedPackageRoot;manifestSha256=$manifestHash;packageSha256=$packageHash;sourcePathsSha256=$pathsHash}
    Save-Json (Join-Path $sharedFixture 'source-package-lock.json') @{packageRoot=$fixedPackageRoot;freezeReference='C5-ANDROID-BUILD-DEPENDENCY-CLOSURE-20261025-f61c4c8-V1';manifestSha256=$manifestHash;packageSha256=$packageHash;sourcePathsSha256=$pathsHash}
    $lockHash=(Get-FileHash -LiteralPath (Join-Path $sharedFixture 'source-package-lock.json')).Hash
    foreach ($mode in @('QaSeam','Candidate','ReleaseCheck')) {
        $stage=@{QaSeam='build-qa-01';Candidate='build-candidate-01';ReleaseCheck='build-release-01'}[$mode]
        $directory=Join-Path $contracts $stage
        New-Item -ItemType Directory -Path $directory|Out-Null
        $run="/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03/$stage"
        $fixtureRun='/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03/prebuild-contracts-'+(Split-Path -Leaf $OutputDirectory)+'/'+$stage
        $environment=[ordered]@{}
        foreach ($pair in @(@('HOME','home'),@('GRADLE_USER_HOME','gradle-home'),@('ANDROID_USER_HOME','android-user'),@('XDG_CACHE_HOME','xdg-cache'),@('XDG_CONFIG_HOME','xdg-config'),@('XDG_DATA_HOME','xdg-data'),@('TMPDIR','tmp'),@('TMP','tmp'),@('TEMP','tmp'))) {$environment[$pair[0]]="$run/$($pair[1])"}
        $environment.JAVA_HOME='/usr/lib/jvm/java-17-openjdk-amd64';$environment.ANDROID_HOME='/home/huang/android-sdk';$environment.ANDROID_SDK_ROOT='/home/huang/android-sdk';$environment.PYTHONDONTWRITEBYTECODE='1'
        $environment.JAVA_TOOL_OPTIONS="-XX:+PerfDisableSharedMem -Djava.io.tmpdir=$run/tmp -Duser.home=$run/home -Drobolectric.offline=true -Drobolectric.dependency.dir=$run/robolectric-jars"
        $copies=@()
        if($mode -ne 'ReleaseCheck') {
            foreach($relative in @('android-user/debug.keystore','home/.android/debug.keystore')) {
                $destination="$fixtureRun/$relative"
                & wsl.exe -d Ubuntu --exec mkdir -p ($destination -replace '/[^/]+$','')
                if($LASTEXITCODE -ne 0){throw '签名测试副本目录创建失败'}
                & wsl.exe -d Ubuntu --exec cp --no-clobber /mnt/c/Users/huang/.android/debug.keystore $destination
                if($LASTEXITCODE -ne 0){throw '签名测试副本创建失败'}
                & wsl.exe -d Ubuntu --exec chmod 600 $destination
                if($LASTEXITCODE -ne 0){throw '签名测试副本权限失败'}
                $copies+=@{path="$run/$relative";sha256=$keyHash}
            }
        }
        $record=[ordered]@{mode=$mode;stage=$stage;snapshot="$run/snapshot";packageRoot=$fixedPackageRoot;sourcePackageLockSha256=$lockHash;environment=$environment;sourceManifestSha256=$manifestHash;packageSha256=$packageHash;goldenSigning=@{source='/mnt/c/Users/huang/.android/debug.keystore';sha256=$keyHash;certificateSha256=$goldenCertificate;copies=$copies}}
        $json=$record|ConvertTo-Json -Depth 8
        foreach($case in @('valid','crossStage','wrongSnapshot','wrongSource','wrongPackage','missingEnvironment','foreignHome','foreignJavaHome','unknownEnvironment','wrongCertificate','missingKeyCopy','failedPostGuard')) {
            if($mode -eq 'ReleaseCheck' -and $case -eq 'missingKeyCopy'){continue}
            $inputRecord=$json|ConvertFrom-Json
            switch($case){
                'crossStage' {$inputRecord.stage='other-stage'}
                'wrongSnapshot' {$inputRecord.snapshot='/foreign/snapshot'}
                'wrongSource' {$inputRecord.sourceManifestSha256='0'*64}
                'wrongPackage' {$inputRecord.packageSha256='0'*64}
                'missingEnvironment' {$inputRecord.environment.PSObject.Properties.Remove('TMPDIR')}
                'foreignHome' {$inputRecord.environment.HOME='/foreign/home'}
                'foreignJavaHome' {$inputRecord.environment.JAVA_HOME='/foreign/jdk'}
                'unknownEnvironment' {$inputRecord.environment|Add-Member NoteProperty FOREIGN '/foreign'}
                'wrongCertificate' {$inputRecord.goldenSigning.certificateSha256='0'*64}
                'missingKeyCopy' {$inputRecord.goldenSigning.copies=@()}
            }
            $success=$false;$message=$null
            $publication=Join-Path $directory "$case-manifest.json"
            try{
                Assert-BuildEnvironment $inputRecord "$run/snapshot" $mode "$fixedPackageRoot/$stage" $controlledRoot
                Publish-SuccessManifest ([ordered]@{mode=$mode}) $publication @{passed=($case -ne 'failedPostGuard')}
                $success=$true
            }catch{$message=$_.Exception.Message}
            if($success -ne ($case -eq 'valid') -or ((Test-Path -LiteralPath $publication) -ne ($case -eq 'valid'))) {throw "构建门反例失败: $mode/$case/$message"}
            $contractResults+=@{mode=$mode;case=$case;accepted=$success;published=(Test-Path -LiteralPath $publication);error=$message}
        }
    }
    if((Get-FileHash -LiteralPath $golden -Algorithm SHA256).Hash -cne $keyHash){throw '既有key发生变化'}
    $nativeAssignment=$ast.FindAll({param($node) $node -is [Management.Automation.Language.AssignmentStatementAst] -and $node.Left.Extent.Text -eq '$nativeScript'},$true)
    $nativeText=$nativeAssignment.Right.Expression.Value
    $checker=[regex]::Match($nativeText,'(?ms)^check_native_symbols\(\) \{.*?^\}').Value
    if(-not $checker){throw '未找到真实静态符号检查函数'}
    $symbolRoot='/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261025/android-native-rebind-03/prebuild-contracts-'+(Split-Path -Leaf $OutputDirectory)+'/symbols'
    $symbolScript=@'
set -euo pipefail
test "$(awk '/MemAvailable:/{print $2}' /proc/meminfo)" -ge 4194304
mkdir "$1"
cd "$1"
cat > qa.cpp <<'CPP'
namespace archive { namespace qa { void arm_marker_tamper() {} void before_recover() {} } }
extern "C" void nativeArmMarkerTamper() {}
CPP
printf 'extern "C" void ordinary_control() {}\n' > ordinary.cpp
g++ -shared -fPIC qa.cpp -o qa-unstripped.so
g++ -shared -fPIC ordinary.cpp -o ordinary-unstripped.so
cp qa-unstripped.so qa-stripped.so
strip --strip-all qa-stripped.so
CHECKER_BODY
check_native_symbols qa-unstripped.so qa-symbols.txt 1
check_native_symbols ordinary-unstripped.so ordinary-symbols.txt 0
if check_native_symbols qa-stripped.so stripped-symbols.txt 1; then exit 40; fi
if check_native_symbols qa-unstripped.so rejected-ordinary-symbols.txt 0; then exit 41; fi
printf 'SYMBOL_CHECKER_CONTROLS_PASS 4\n'
'@
    $symbolScript=$symbolScript.Replace('CHECKER_BODY',$checker)
    $info=[Diagnostics.ProcessStartInfo]::new('wsl.exe');$info.UseShellExecute=$false;$info.CreateNoWindow=$true
    $info.RedirectStandardInput=$true;$info.RedirectStandardOutput=$true;$info.RedirectStandardError=$true
    foreach($argument in @('-d','Ubuntu','--exec','bash','-s','--',$symbolRoot)){$info.ArgumentList.Add($argument)}
    $process=[Diagnostics.Process]::new();$process.StartInfo=$info
    try{
        [void]$process.Start();$stdout=$process.StandardOutput.ReadToEndAsync();$stderr=$process.StandardError.ReadToEndAsync()
        $process.StandardInput.Write($symbolScript.Replace("`r`n","`n"));$process.StandardInput.Close();$process.WaitForExit()
        $symbolOutput=$stdout.GetAwaiter().GetResult()+$stderr.GetAwaiter().GetResult()
        [IO.File]::WriteAllText((Join-Path $contracts 'symbol-controls.log'),$symbolOutput,[Text.UTF8Encoding]::new($false))
        Save-Json (Join-Path $contracts 'symbol-controls.json') @{argv=@('-d','Ubuntu','--exec','bash','-s','--',$symbolRoot);exitCode=$process.ExitCode;checkerSha256=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($checker)));productNative='NOT_RUN'}
        if($process.ExitCode -ne 0){throw '真实静态符号检查器控制组失败'}
    }finally{$process.Dispose()}
    Save-Json (Join-Path $contracts 'result.json') @{status='PASS_BUILD_CONTRACTS_ONLY';cases=$contractResults;actualNative='NOT_RUN';signerSourceUnchanged=$true}
    return $contractResults.Count
}
try {
    foreach ($case in $cases) {
        $directory = Join-Path $OutputDirectory $case
        New-Item -ItemType Directory -Path $directory | Out-Null
        $apk = Join-Path $directory 'app.apk'
        $testApk = Join-Path $directory 'test.apk'
        $native = Join-Path $directory 'libplayer.so'
        [IO.File]::WriteAllBytes($apk, [Text.Encoding]::UTF8.GetBytes('owned synthetic APK'))
        [IO.File]::WriteAllBytes($testApk, [Text.Encoding]::UTF8.GetBytes('owned synthetic test APK'))
        [IO.File]::WriteAllBytes($native, [Text.Encoding]::UTF8.GetBytes('owned synthetic native'))
        $hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash
        $nativeHash = (Get-FileHash -LiteralPath $native -Algorithm SHA256).Hash
        $artifacts = Join-Path $directory 'artifacts'
        $guard = Join-Path $directory 'guard.json'
        Save-Json $guard @{passed=$true}
        foreach ($mode in @('candidate','qa-seam')) {
            $manifestDir = Join-Path $artifacts $mode
            New-Item -ItemType Directory -Path $manifestDir | Out-Null
            Save-Json (Join-Path $manifestDir 'manifest.json') ([ordered]@{
                status=if($case -eq 'incompleteGuard'){'PENDING'}else{'COMPLETE_GUARDS_PASSED'}
                finalGuard=@{passed=$true;nativeInventoryPath=$guard;nativeInventorySha256=(Get-FileHash -LiteralPath $guard -Algorithm SHA256).Hash}
                seamPresent=($mode -eq 'qa-seam');apkPath=$apk;apkSha256=$hash;nativePath=$native
                jniLibsNativeSha256=$nativeHash;apkNativeSha256=$nativeHash;testApkPath=$testApk
                testApkSha256=(Get-FileHash -LiteralPath $testApk -Algorithm SHA256).Hash
                appSigningCertSha256='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
                testSigningCertSha256=if($case -eq 'wrongCertificate'){'0'*64}else{'09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'}
                testIdentityVerified=$true;testApplicationId='is.xyz.mpv.test';targetPackage=if($case -eq 'wrongTarget'){'foreign'}else{'is.xyz.mpv'}
                testRunner='is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner'
                sourceBindings=@(@{path=$runner;sha256=if($case -eq 'sourceDrift'){'0'*64}else{(Get-FileHash -LiteralPath $runner -Algorithm SHA256).Hash}})
            })
        }
        $baseline = Join-Path $directory 'baseline.json'
        Save-Json $baseline @{serial='192.168.192.159:5556';firstInstallTime='2026-10-23 00:00:00';configurationSha256='a'*64}
        $preflight = [ordered]@{serial='192.168.192.159:5556';qaApkSha256=$hash;r1TrustedTerminal=$true;typedJniVerified=$true;idleRegistryEmpty=$true;allowedActions=@('InstallQa','RunQaOnly');expiresUtc=[DateTimeOffset]::UtcNow.AddMinutes(5).ToString('O')}
        switch ($case) {
            'expiredPreflight' {$preflight.expiresUtc=[DateTimeOffset]::UtcNow.AddMinutes(-1).ToString('O')}
            'wrongPreflightSerial' {$preflight.serial='foreign'}
            'wrongPreflightArtifact' {$preflight.qaApkSha256='0'*64}
            'untrustedR1' {$preflight.r1TrustedTerminal=$false}
            'typedJniMissing' {$preflight.typedJniVerified=$false}
            'notIdle' {$preflight.idleRegistryEmpty=$false}
        }
        if ($case -ne 'missingPreflight') { Save-Json (Join-Path $directory 'preflight.json') $preflight }
        $serial = switch ($case) {'missingSerial' {''} 'reference5555' {'192.168.192.159:5555'} 'old5554' {'100.89.227.112:5554'} default {'192.168.192.159:5556'}}
        $method = switch ($case) {'unknownMethod' {'foreign'} 'otherGroupMethod' {'committedBeforeCleanupReady'} default {'markerTamperIsRejected'}}
        $action = if ($case -in @('installValid','installReadbackMismatch')) {'InstallQa'} else {'RunQaOnly'}
        $record = Join-Path $directory 'adb-argv.jsonl'
        $env:G1_FAKE_RECORD=$record; $env:G1_FAKE_APK=$apk; $env:G1_FAKE_TEST_APK=$testApk
        $env:G1_FAKE_CASE=if($case -eq 'installReadbackMismatch'){'readbackMismatch'}else{$case}
        $arguments=@('-NoProfile','-File',$runner,'-Action',$action,'-Serial',$serial,'-Method',$method,
            '-StateDir',$directory,'-FixtureRoot',$directory,'-ArtifactRoot',$artifacts,
            '-AdbExecutable',$python,'-OfflineAdbScript',$fake,'-BaselineState',$(if($case -eq 'missingBaseline'){Join-Path $directory 'missing.json'}else{$baseline}),
            '-TimeoutMs',$(if($case -eq 'timeout'){'200'}else{'3000'}))
        Save-Json (Join-Path $directory 'runner-command.json') @{executable='pwsh';argv=$arguments}
        & 'D:/Dev/PowerShell/7.6.4/pwsh.exe' @arguments *> (Join-Path $directory 'runner.log')
        $exitCode=$LASTEXITCODE
        $expectedPass=$case -in @('valid','installValid')
        $commands=@(if(Test-Path -LiteralPath $record){Get-Content -LiteralPath $record|ForEach-Object{ConvertFrom-Json -InputObject $_ -NoEnumerate}})
        $instrument=@($commands|Where-Object {$_[2] -eq 'shell' -and $_[3] -eq 'am'})
        $installs=@($commands|Where-Object {$_[2] -eq 'install'})
        $result=[ordered]@{case=$case;exitCode=$exitCode;expectedPass=$expectedPass;commands=$commands.Count;instrumentCalls=$instrument.Count;installCalls=$installs.Count}
        Save-Json (Join-Path $directory 'result.json') $result
        if (($exitCode -eq 0) -ne $expectedPass) { throw "runner 反例不符: $case, exit=$exitCode" }
        if ($case -eq 'valid' -and ($instrument.Count -ne 1 -or $installs.Count -ne 0)) { throw '合法 G1 未产生唯一固定 instrumentation argv' }
        if ($case -eq 'installValid' -and $installs.Count -ne 2) { throw '合法安装没有经过 App/Test 两次真实 dispatch' }
        if ($case -in @('oldTestPackage','multipleTestPackages','missingTestPackage','wrongCertificate','wrongTarget','incompleteGuard') -and $instrument.Count -ne 0) { throw '测试包身份失败后仍执行 instrumentation' }
        if ($case -in @('missingSerial','reference5555','old5554','unknownMethod','otherGroupMethod','sourceDrift','missingPreflight','expiredPreflight','wrongPreflightSerial','wrongPreflightArtifact','untrustedR1','typedJniMissing','notIdle') -and $commands.Count -ne 0) { throw '前置拒绝后仍调用了 ADB' }
        foreach ($command in $commands) {
            if ($command.Count -lt 3 -or $command[0] -cne '-s' -or $command[1] -cne '192.168.192.159:5556') { throw '实际 argv 缺当前显式序列号' }
            if (($command -join ' ') -match 'uninstall|pm clear|kill|force-stop') { throw 'G1 离线流程出现未准入动作' }
        }
        $results+=[pscustomobject]$result
    }
    $buildContracts=Test-BuildContracts
    Save-Json (Join-Path $OutputDirectory 'result.json') @{status=if($BuildContractsOnly){'PASS_BUILD_CONTRACTS_ONLY'}else{'PASS_OFFLINE_RUNNER_ONLY'};caseCount=$results.Count;cases=$results;buildContractCases=$buildContracts;realAdbCalls=0;device='NOT_RUN';g2ToG5='未实现，仅验证未准入方法被拒绝，不声称READY/kill/verifier通过'}
    Write-Output "RUNNER_SELFTEST_PASS cases=$($results.Count) evidence=$OutputDirectory"
} catch {
    Save-Json (Join-Path $OutputDirectory 'first-error.json') @{message=$_.Exception.Message;trace=$_.ScriptStackTrace;completedCases=$results}
    throw
} finally {
    $env:TEMP=$previousTemp; $env:TMP=$previousTmp
    Remove-Item Env:G1_FAKE_RECORD, Env:G1_FAKE_APK, Env:G1_FAKE_TEST_APK, Env:G1_FAKE_CASE -ErrorAction SilentlyContinue
}
