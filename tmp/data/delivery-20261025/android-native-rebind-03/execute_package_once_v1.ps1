$ErrorActionPreference='Stop'
$root='E:/Qin/ai/redroid_player/tmp/data/delivery-20261025/android-native-rebind-03'
$out=Join-Path $root 'package-execution-01'
if(Test-Path $out){throw '不覆盖封包执行记录'}
New-Item -ItemType Directory -Path $out|Out-Null
function Save-New($name,$value){
 $s=[IO.File]::Open((Join-Path $out $name),[IO.FileMode]::CreateNew)
 try{$b=[Text.UTF8Encoding]::new($false).GetBytes(($value|ConvertTo-Json -Depth 8));$s.Write($b,0,$b.Length)}finally{$s.Dispose()}
}
function Identity {
 $paths=@('package_android_source_v1.ps1','prepare_android_native_v1.py','launch_android_native_v1.py','cache-preparation-01/prepare_owned_cache_v1.py','cache-preparation-01/resolve_build_dependencies_v1.gradle')|ForEach-Object{Join-Path $root $_}
 @($paths|ForEach-Object{@{path=$_;bytes=(Get-Item $_).Length;sha256=(Get-FileHash $_).Hash.ToLowerInvariant()}})
}
$before=Identity
Save-New 'helper-before.json' $before
$executable='D:/Dev/PowerShell/7.6.4/pwsh.exe'
$arguments=@('-NoProfile','-File',"$root/package_android_source_v1.ps1")
Save-New 'command.json' @{argv=@($executable)+$arguments;cwd=(Get-Location).Path;startUtc=[DateTime]::UtcNow.ToString('o');authority='package-go.json'}
& $executable @arguments 1> "$out/stdout.log" 2> "$out/stderr.log"
$code=$LASTEXITCODE
$after=Identity
Save-New 'helper-after.json' $after
$unchanged=@(Compare-Object $before $after -Property path,bytes,sha256).Count -eq 0
Save-New 'exit.json' @{actualChildExit=$code;outerExit=$code;executorExit=$code;helpersUnchanged=$unchanged;endUtc=[DateTime]::UtcNow.ToString('o')}
Get-Content "$out/exit.json"
Get-Content "$out/stderr.log" -Tail 8
if(-not $unchanged){throw 'helper执行前后变化'}
exit $code
