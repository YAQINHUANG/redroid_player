param([ValidatePattern('^[A-Za-z0-9-]+$')][string]$Name,[switch]$After)
$ErrorActionPreference='Stop'
$root='E:/Qin/ai/redroid_player'
$out="$root/tmp/data/delivery-20261023/archive-fault-g1-validation/$Name"
foreach($evidenceName in $(if($After){@('source-original-after.json','original-source-validation.json')}else{@('source-before.json','source.zip','package-binding.json')})) {
    if(Test-Path -LiteralPath "$out/$evidenceName"){throw "不覆盖已有输入或验证证据：$evidenceName"}
}
if(-not $After){[IO.Directory]::CreateDirectory($out) | Out-Null}
$paths=[Collections.Generic.List[string]]::new()
foreach($p in @('AGENTS.md','docs/PROJECT-PROGRESS.md','docs/THIRD-PARTY-NOTICES.md','docs/superpowers/plans/2026-10-11-delivery-remediation-plan.md')){$paths.Add($p)}
foreach($p in @('build.gradle','settings.gradle','gradle.properties','app/build.gradle','gradlew','gradlew.bat','gradle/wrapper/gradle-wrapper.jar','gradle/wrapper/gradle-wrapper.properties')){$paths.Add("github/mpv-android/$p")}
foreach($p in @('asn-one-0.6.0.jar','bcprov-jdk18on-1.78.1.jar','mbassador-1.3.2.jar','slf4j-api-1.7.36.jar','smbj-0.13.0.jar')){$paths.Add("github/mpv-android/app/libs/$p")}
Get-ChildItem -LiteralPath "$root/github/mpv-android/app/src" -File -Recurse | ForEach-Object {
    $relative=$_.FullName.Substring($root.Length+1).Replace('\','/')
    if(-not $relative.StartsWith('github/mpv-android/app/src/main/obj/')){$paths.Add($relative)}
}
Get-ChildItem -LiteralPath "$root/github/libmpv/include" -File -Recurse | ForEach-Object {
    $paths.Add($_.FullName.Substring($root.Length+1).Replace('\','/'))
}
Get-ChildItem -LiteralPath "$root/github/libsmb2" -File -Recurse | ForEach-Object {
    $relative=$_.FullName.Substring($root.Length+1).Replace('\','/')
    if(-not $relative.StartsWith('github/libsmb2/.git/')){$paths.Add($relative)}
}
$rows=@(foreach($p in ($paths | Sort-Object)){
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
$binding=[ordered]@{sourceFiles=$rows.Count;sourceBytes=$sourceBytes;manifestSha256=(Get-FileHash "$out/source-before.json").Hash.ToLowerInvariant();packageSha256=(Get-FileHash "$out/source.zip").Hash.ToLowerInvariant();excluded=@('github/mpv-android/app/src/main/obj');allCurrentSource=$true}
[IO.File]::WriteAllText("$out/package-binding.json",($binding | ConvertTo-Json -Depth 4),$utf8)
$binding | ConvertTo-Json
