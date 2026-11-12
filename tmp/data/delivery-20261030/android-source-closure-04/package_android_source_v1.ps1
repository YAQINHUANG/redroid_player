param([switch]$After)
$ErrorActionPreference = 'Stop'
$root = 'E:/Qin/ai/redroid_player'
$out = "$root/tmp/data/delivery-20261030/android-source-closure-04"
$utf8 = [Text.UTF8Encoding]::new($false)
function Write-NewJson([string]$Name, $Value) {
    $stream = [IO.File]::Open("$out/$Name", 'CreateNew', 'Write')
    try {
        $bytes = $utf8.GetBytes(($Value | ConvertTo-Json -Depth 10))
        $stream.Write($bytes, 0, $bytes.Length)
    } finally { $stream.Dispose() }
}
function Assert-SourceFile([string]$Relative) {
    if ($Relative -match '(^/|\\|:|(^|/)\.\.(/|$))') { throw "非法输入路径：$Relative" }
    $file = Get-Item -LiteralPath "$root/$Relative"
    for ($part = $file; $part.FullName.Length -gt $root.Length; $part = $part.Parent) {
        if ($part.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "输入存在链接：$Relative" }
        if ($part -is [IO.FileInfo]) { $part = $part.Directory; if ($part.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "输入存在链接：$Relative" } }
    }
    if ($file -isnot [IO.FileInfo]) { throw "输入不是文件：$Relative" }
    return $file
}
function Get-SourceRows($Paths) {
    @(foreach ($relative in $Paths) {
        $file = Assert-SourceFile $relative
        [ordered]@{path=$relative;bytes=$file.Length;sha256=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
    })
}
if ($After) {
    foreach ($name in @('source-original-after.json', 'original-source-validation.json')) {
        if (Test-Path -LiteralPath "$out/$name") { throw "不覆盖验证证据：$name" }
    }
    $paths = @(Get-Content -LiteralPath "$out/source-paths.json" -Raw | ConvertFrom-Json)
    $rows = Get-SourceRows $paths
    Write-NewJson 'source-original-after.json' $rows
    $before = Get-Content -LiteralPath "$out/source-before.json" -Raw | ConvertFrom-Json
    if (($before | ConvertTo-Json -Depth 5 -Compress) -cne ($rows | ConvertTo-Json -Depth 5 -Compress)) { throw '原源码执行前后变化' }
    $lock = Get-Content -LiteralPath "$out/source-package-lock.json" -Raw | ConvertFrom-Json
    foreach ($pair in @(@('source-paths.json','sourcePathsSha256'),@('source-before.json','manifestSha256'),@('source.zip','packageSha256'))) {
        if ((Get-FileHash -LiteralPath "$out/$($pair[0])" -Algorithm SHA256).Hash -ine $lock.($pair[1])) { throw '源包锁已变' }
    }
    Write-NewJson 'original-source-validation.json' @{sourceUnchanged=$true;packageUnchanged=$true}
    return
}
# Root 先关闭所有源码写窗并核 helper 审核；本脚本不自行签发封包许可。
$go = Get-Content -LiteralPath "$out/package-go.json" -Raw | ConvertFrom-Json
if ($go.freezeReference -cne 'C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1' -or
    $go.packageRoot -cne $out -or $go.sourceWritersClosed -ne $true -or $go.helperReviewPassed -ne $true) { throw '缺 Root 精确封包准入' }
foreach ($name in @('source-paths.json','source-before.json','source.zip','package-binding.json')) {
    if (Test-Path -LiteralPath "$out/$name") { throw "不覆盖已有输入：$name" }
}
$paths = [Collections.Generic.List[string]]::new()
$paths.Add('tmp/data/delivery-20261029/versionless-request-supplement-01/root-production-c5-freeze-v1.json')
$paths.Add('tmp/data/delivery-20261029/versionless-request-supplement-01/local-stage-design-correction-v7.json')
$paths.Add('tmp/data/delivery-20261025/android-native-rebind-02/build-tool-diagnosis-01/local-c4-c5-profile03-freeze-v1.json')
$paths.Add('tmp/data/delivery-20261025/android-native-rebind/dependency-diagnosis-01/local-c4-c5-cache-completion-v1.json')
$paths.Add('tmp/data/delivery-20261025/android-native-rebind/dependency-diagnosis-01/local-c4-cache-unknown-bridge-v1.json')
foreach ($p in @('AGENTS.md','docs/AI-ENGINEERING-WORKFLOW.md','docs/AI-BROWSER-RELAY.md','docs/PROJECT-AGENT-OVERLAY.md','docs/PROJECT-PROGRESS.md','docs/THIRD-PARTY-NOTICES.md','docs/superpowers/plans/2026-10-11-delivery-remediation-plan.md','docs/superpowers/plans/2026-10-19-s2-fault-matrix-supplement-plan.md','tmp/data/delivery-20261025/zcode-audit/local-next-scopes-freeze-v1.json')) { $paths.Add($p) }
foreach ($p in @('tmp/data/delivery-20261021/remaining-fault-software/plan-v3.json','tmp/data/delivery-20261023/archive-fault-entry/local-c5-freeze-g1-v1.json','tmp/data/delivery-20261023/archive-fault-entry/g1-qa-interface-v1.json')) { $paths.Add($p) }
foreach ($p in @('contextual-request-sources-v1.json','request-source-binding-v2.json','verification-metadata.xml','tool-inputs-v1.json')) {
    $paths.Add("tmp/data/delivery-20261030/android-source-closure-04/$p")
}
foreach ($p in @('build.gradle','settings.gradle','gradle.properties','app/build.gradle','gradlew','gradlew.bat','gradle/wrapper/gradle-wrapper.jar','gradle/wrapper/gradle-wrapper.properties')) { $paths.Add("github/mpv-android/$p") }
foreach ($p in @('asn-one-0.6.0.jar','bcprov-jdk18on-1.78.1.jar','mbassador-1.3.2.jar','slf4j-api-1.7.36.jar','smbj-0.13.0.jar')) { $paths.Add("github/mpv-android/app/libs/$p") }
foreach ($directory in @('github/mpv-android/app/src','github/libmpv/include','github/libsmb2')) {
    Get-ChildItem -LiteralPath "$root/$directory" -Recurse -Force | ForEach-Object {
        $relative = $_.FullName.Substring($root.Length+1).Replace('\','/')
        if ($relative -notmatch '^github/mpv-android/app/src/main/obj(/|$)' -and $relative -notmatch '^github/libsmb2/\.git(/|$)') {
            if ($_.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "输入存在链接：$relative" }
            if ($_ -is [IO.FileInfo]) { $paths.Add($relative) }
        }
    }
}
$paths = @([Collections.Generic.SortedSet[string]]::new($paths, [StringComparer]::Ordinal))
$rows = Get-SourceRows $paths
Write-NewJson 'source-paths.json' $paths
Write-NewJson 'source-before.json' $rows
$stream = [IO.File]::Open("$out/source.zip", 'CreateNew', 'ReadWrite')
$zip = [IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create,$false)
try { foreach ($row in $rows) {
    $entry = $zip.CreateEntry($row.path,[IO.Compression.CompressionLevel]::NoCompression)
    $src = [IO.File]::OpenRead("$root/$($row.path)"); $dst = $entry.Open()
    try { $src.CopyTo($dst) } finally { $dst.Dispose(); $src.Dispose() }
} } finally { $zip.Dispose(); $stream.Dispose() }
$afterRows = Get-SourceRows $paths
if (($rows | ConvertTo-Json -Depth 5 -Compress) -cne ($afterRows | ConvertTo-Json -Depth 5 -Compress)) { throw '打包期间源变化' }
$zip = [IO.Compression.ZipFile]::OpenRead("$out/source.zip")
try {
    [string[]]$members = @($zip.Entries.FullName)
    [Array]::Sort($members, [StringComparer]::Ordinal)
    if (($members -join "`n") -cne ($paths -join "`n")) { throw '源包成员与唯一清单不符' }
} finally { $zip.Dispose() }
$sourceBytes = 0L
foreach ($row in $rows) { $sourceBytes += [long]$row.bytes }
$binding = [ordered]@{packageRoot=$out;sourceFiles=$rows.Count;sourceBytes=$sourceBytes;sourcePathsSha256=(Get-FileHash -LiteralPath "$out/source-paths.json").Hash.ToLowerInvariant();manifestSha256=(Get-FileHash -LiteralPath "$out/source-before.json").Hash.ToLowerInvariant();packageSha256=(Get-FileHash -LiteralPath "$out/source.zip").Hash.ToLowerInvariant();excluded=@('github/mpv-android/app/src/main/obj');allCurrentSource=$true}
Write-NewJson 'package-binding.json' $binding
$binding | ConvertTo-Json
