[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Variant,

    [Parameter(Mandatory = $true)]
    [string]$ApkPath,

    [Parameter(Mandatory = $true)]
    [string]$NativePath,

    [string]$OutputPath = '',

    [switch]$AllowDirtyWorktree
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$appRoot = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$gitRoot = (& git -C $appRoot rev-parse --show-toplevel).Trim()
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($gitRoot)) {
    throw '无法确定 Git 根目录'
}

function Resolve-InputPath([string]$Path) {
    if ([System.IO.Path]::IsPathRooted($Path)) {
        return [System.IO.Path]::GetFullPath($Path)
    }
    return [System.IO.Path]::GetFullPath((Join-Path (Get-Location) $Path)
    )
}

function Get-Sha256Bytes([byte[]]$Bytes) {
    $sha = [Security.Cryptography.SHA256]::Create()
    try {
        return ([Convert]::ToHexString($sha.ComputeHash($Bytes))).ToUpperInvariant()
    } finally {
        $sha.Dispose()
    }
}

function Get-FileSha256([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw "工件不存在: $Path"
    }
    return (Get-FileHash -Algorithm SHA256 -LiteralPath $Path).Hash.ToUpperInvariant()
}

function Get-ApkNativeSha256([string]$Path) {
    $zip = [IO.Compression.ZipFile]::OpenRead($Path)
    try {
        $entry = $zip.GetEntry('lib/x86_64/libplayer.so')
        if ($null -eq $entry) {
            throw "APK 缺少 x86_64 Native: $Path"
        }
        $stream = $entry.Open()
        try {
            $sha = [Security.Cryptography.SHA256]::Create()
            try {
                return ([Convert]::ToHexString($sha.ComputeHash($stream))).ToUpperInvariant()
            } finally {
                $sha.Dispose()
            }
        } finally {
            $stream.Dispose()
        }
    } finally {
        $zip.Dispose()
    }
}

function Invoke-Git([string[]]$Arguments) {
    $result = @(& git -C $gitRoot @Arguments)
    if ($LASTEXITCODE -ne 0) {
        throw "Git 命令失败: git $($Arguments -join ' ')"
    }
    return $result
}

$apk = Resolve-InputPath $ApkPath
$native = Resolve-InputPath $NativePath
$statusLines = @(Invoke-Git @('status', '--porcelain=v1', '--untracked-files=all'))
$headCommit = (Invoke-Git @('rev-parse', 'HEAD')).Trim()
$headTree = (Invoke-Git @('rev-parse', 'HEAD^{tree}')).Trim()
$diffText = ((Invoke-Git @('diff', '--binary', '--no-ext-diff', 'HEAD')) -join "`n")
$trackedDiffSha256 = Get-Sha256Bytes ([Text.Encoding]::UTF8.GetBytes($diffText))
$untrackedFiles = @(
    Invoke-Git @('ls-files', '--others', '--exclude-standard') |
        ForEach-Object {
            $relative = [string]$_
            $path = Join-Path $gitRoot $relative
            [ordered]@{
                path = $relative.Replace('\', '/')
                sha256 = Get-FileSha256 $path
            }
        }
)
$snapshotPayload = [ordered]@{
    headCommit = $headCommit
    headTree = $headTree
    statusLines = $statusLines
    trackedDiffSha256 = $trackedDiffSha256
    untrackedFiles = $untrackedFiles
}
$snapshotJson = $snapshotPayload | ConvertTo-Json -Depth 12 -Compress
$snapshotSha256 = Get-Sha256Bytes ([Text.Encoding]::UTF8.GetBytes($snapshotJson))
$dirty = $statusLines.Count -gt 0
if ($dirty -and -not $AllowDirtyWorktree) {
    throw 'SOURCE_DIRTY: 工作树有未提交变化；如需记录精确工作树快照，显式传入 -AllowDirtyWorktree'
}

$apkSha256 = Get-FileSha256 $apk
$nativeSha256 = Get-FileSha256 $native
$apkNativeSha256 = Get-ApkNativeSha256 $apk
if ($nativeSha256 -ne $apkNativeSha256) {
    throw "APK/Native 哈希不一致: native=$nativeSha256 apkEmbedded=$apkNativeSha256"
}

$output = if ([string]::IsNullOrWhiteSpace($OutputPath)) {
    Join-Path $appRoot "build/provenance/$Variant.json"
} else {
    Resolve-InputPath $OutputPath
}
$outputDirectory = Split-Path -Parent $output
New-Item -ItemType Directory -Force -Path $outputDirectory | Out-Null

$record = [ordered]@{
    schemaVersion = 2
    generatedAtUtc = (Get-Date).ToUniversalTime().ToString('o')
    variant = $Variant
    source = [ordered]@{
        gitRoot = $gitRoot
        headCommit = $headCommit
        headTree = $headTree
        worktreeDirty = $dirty
        # This script inspects existing files and never observes the build.
        binding = 'UNBOUND'
        bindingReason = 'BUILD_RECEIPT_NOT_VERIFIED'
        releaseEligible = $false
        worktreeSnapshotSha256 = $snapshotSha256
        trackedDiffSha256 = $trackedDiffSha256
        statusLines = $statusLines
        untrackedFiles = $untrackedFiles
    }
    binary = [ordered]@{
        apkPath = $apk
        apkSha256 = $apkSha256
        nativePath = $native
        nativeSha256 = $nativeSha256
        apkEmbeddedNativePath = 'lib/x86_64/libplayer.so'
        apkEmbeddedNativeSha256 = $apkNativeSha256
        apkNativeMatchesExternal = $true
    }
    device = [ordered]@{
        status = 'NOT_RUN'
        evidenceBinding = 'UNBOUND'
        blocker = '【外部条件阻断】本轮未授权 5556，未读取已安装工件或运行设备场景。'
    }
}
$record | ConvertTo-Json -Depth 20 | Set-Content -LiteralPath $output -Encoding UTF8
Write-Output "PROVENANCE=$output"
