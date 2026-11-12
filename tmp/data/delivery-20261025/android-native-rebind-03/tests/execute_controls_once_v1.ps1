$ErrorActionPreference='Stop'
$root='E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03'
$out=Join-Path $root 'tests/control-execution-01'
if([IO.Path]::GetFullPath($out) -cne 'E:\Qin\ai\redroid_player\tmp\data\delivery-20261025\android-native-rebind-03\tests\control-execution-01'){throw '宿主输出归属不符'}
if(Test-Path $out){throw '不覆盖宿主输出'}
New-Item -ItemType Directory -Path $out|Out-Null
function Save-New($name,$value){
 $s=[IO.File]::Open((Join-Path $out $name),[IO.FileMode]::CreateNew)
 try{$b=[Text.UTF8Encoding]::new($false).GetBytes(($value|ConvertTo-Json -Depth 8));$s.Write($b,0,$b.Length)}finally{$s.Dispose()}
}
function Identity {
 $names=@('package_android_source_v1.ps1','prepare_android_native_v1.py','launch_android_native_v1.py','cache-preparation-01/prepare_owned_cache_v1.py','cache-preparation-01/resolve_build_dependencies_v1.gradle','tests/build_dependency_controls_v1.py')
 $paths=@($names|ForEach-Object{Join-Path $root $_})+@('E:/Qin/ai/redroid_player/github/mpv-android/app/src/test/scripts/archive_fault_runner_selftest.ps1','E:/Qin/ai/redroid_player/github/mpv-android/app/src/test/scripts/build_archive_variants.ps1')
 @($paths|ForEach-Object{@{path=$_;bytes=(Get-Item $_).Length;sha256=(Get-FileHash $_).Hash.ToLowerInvariant()}})
}
$before=Identity
Save-New 'source-before.json' $before
$arguments=@('-d','Ubuntu','--exec','python3','-B','-u','/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03/tests/build_dependency_controls_v1.py')
Save-New 'command.json' @{argv=@('wsl.exe')+$arguments;cwd=(Get-Location).Path;startUtc=[DateTime]::UtcNow.ToString('o');timeoutSeconds=300}
$child=Start-Process wsl.exe -ArgumentList $arguments -PassThru -WindowStyle Hidden -RedirectStandardOutput "$out/stdout.log" -RedirectStandardError "$out/stderr.log"
$ended=$child.WaitForExit(300000)
if($ended){$child.WaitForExit();$code=$child.ExitCode}else{$code=124}
$after=Identity
Save-New 'source-after.json' $after
$unchanged=@(Compare-Object $before $after -Property path,bytes,sha256).Count -eq 0
Save-New 'exit.json' @{actualChildExit=if($ended){$code}else{$null};outerExit=$code;executorExit=$code;sourceUnchanged=$unchanged;descendantsStatus=if($ended){'DIRECT_CHILD_EXITED_REQUIRES_CHECK'}else{'UNKNOWN_BLOCK_NEXT_HEAVY'};childPid=$child.Id;endUtc=[DateTime]::UtcNow.ToString('o')}
if($ended){
 $run='\\wsl.localhost\Ubuntu\home\huang\build\redroid_player-delivery-20261018-01\tmp\data\delivery-20261025\android-native-rebind-03\tests\build-dependency-controls-01'
 foreach($name in @('results.json','first-error.json')){
  $source=Join-Path $run $name
  if(Test-Path $source){$s=[IO.File]::OpenRead($source);$t=[IO.File]::Open((Join-Path $out $name),[IO.FileMode]::CreateNew);try{$s.CopyTo($t)}finally{$s.Dispose();$t.Dispose()}}
 }
}
Get-Content "$out/exit.json"
Get-Content "$out/stderr.log" -Tail 12
if(-not $unchanged){throw '源身份变化'}
exit $code
