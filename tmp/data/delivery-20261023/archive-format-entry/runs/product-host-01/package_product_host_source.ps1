param([ValidatePattern('^[A-Za-z0-9-]+$')][string]$Name,[switch]$After)
$ErrorActionPreference='Stop'
$root='E:/Qin/ai/redroid_player'
$out="$root/tmp/data/delivery-20261023/archive-format-entry/runs/$Name"
foreach($evidenceName in $(if($After){@('source-original-after.json','original-source-validation.json')}else{@('source-before.json','source.zip','package-binding.json')})) {
    if(Test-Path -LiteralPath "$out/$evidenceName"){throw "不覆盖已有输入或验证证据：$evidenceName"}
}
if(-not $After){[IO.Directory]::CreateDirectory($out) | Out-Null}
$paths=[Collections.Generic.List[string]]::new()
# 只锁实际Host所读JNI/SDK、全部旧cpp测试和QA入口；排除并行轻量脚本与Core assets。
foreach($scope in @('github/mpv-android/app/src/main/jni','github/mpv-android/app/src/test/cpp','github/mpv-android/app/src/qa/jni','github/libmpv/include')) {
    Get-ChildItem -LiteralPath "$root/$scope" -File -Recurse | ForEach-Object {
        $relative=$_.FullName.Substring($root.Length+1).Replace('\','/')
        $paths.Add($relative)
    }
}
$specs=Get-Content "$root/tmp/data/delivery-20261021/archive-format-coverage/runs/product-tests-preparation-01/fixed-input-specs.json" -Raw | ConvertFrom-Json
foreach($spec in $specs){foreach($input in @($spec.volumes)+@($spec.payloads)){$paths.Add($input.disk)}}
$rows=@(foreach($p in ($paths | Sort-Object -Unique)){
    $file=Get-Item -LiteralPath "$root/$p"
    if($file.Attributes -band [IO.FileAttributes]::ReparsePoint){throw "输入存在链接：$p"}
    [ordered]@{path=$p;bytes=$file.Length;sha256=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
})
$utf8=[Text.UTF8Encoding]::new($false)
if($After){
    [IO.File]::WriteAllText("$out/source-original-after.json",($rows | ConvertTo-Json -Depth 5),$utf8)
    $before=Get-Content "$out/source-before.json" -Raw | ConvertFrom-Json
    if(($before | ConvertTo-Json -Depth 5 -Compress) -cne ($rows | ConvertTo-Json -Depth 5 -Compress)){throw '原源码执行前后变化'}
    [IO.File]::WriteAllText("$out/original-source-validation.json",'{"sourceUnchanged":true}',$utf8)
    return
}
[IO.File]::WriteAllText("$out/source-before.json",($rows | ConvertTo-Json -Depth 5),$utf8)
$stream=[IO.File]::Open("$out/source.zip",'CreateNew','ReadWrite')
$zip=[IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create,$false)
try{foreach($row in $rows){
    $entry=$zip.CreateEntry($row.path,[IO.Compression.CompressionLevel]::NoCompression)
    $src=[IO.File]::OpenRead("$root/$($row.path)");$dst=$entry.Open()
    try{$src.CopyTo($dst)}finally{$dst.Dispose();$src.Dispose()}
}}finally{$zip.Dispose();$stream.Dispose()}
foreach($row in $rows){if((Get-FileHash -LiteralPath "$root/$($row.path)" -Algorithm SHA256).Hash.ToLowerInvariant() -ne $row.sha256){throw '打包期间源变化'}}
$sourceBytes=0L
foreach($row in $rows){$sourceBytes += [long]$row.bytes}
$binding=[ordered]@{sourceFiles=$rows.Count;sourceBytes=$sourceBytes;manifestSha256=(Get-FileHash "$out/source-before.json").Hash.ToLowerInvariant();packageSha256=(Get-FileHash "$out/source.zip").Hash.ToLowerInvariant();excluded=@('github/mpv-android/app/src/main/obj');allCurrentSource=$false;scope='当前Host实际JNI-SDK/cpp/QA/libmpv include与固定25输入行去重；非全app状态'}
[IO.File]::WriteAllText("$out/package-binding.json",($binding | ConvertTo-Json -Depth 4),$utf8)
$binding | ConvertTo-Json
