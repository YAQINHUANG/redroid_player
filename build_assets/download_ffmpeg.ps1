$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$zip  = 'E:\Qin\ai\redroid_player\build_assets\ffmpeg.zip'
$out  = 'E:\Qin\ai\redroid_player\build_assets\ffmpeg'
$url  = 'https://www.gyan.dev/ffmpeg/builds/ffmpeg-release-essentials.zip'

Remove-Item $zip -Force -ErrorAction SilentlyContinue
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue

$ok = $false
for ($i = 1; $i -le 3; $i++) {
    try {
        Write-Host "download attempt $i ..."
        Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $zip
        $z = [System.IO.Compression.ZipFile]::OpenRead($zip)
        $c = $z.Entries.Count
        $z.Dispose()
        Write-Host "valid zip, entries=$c"
        $ok = $true
        break
    }
    catch {
        Write-Host "attempt $i failed: $($_.Exception.Message)"
        Start-Sleep -Seconds 3
    }
}
if (-not $ok) { Write-Host "DOWNLOAD FAILED after retries"; exit 1 }

Expand-Archive -Force -Path $zip -DestinationPath $out
$exe = Get-ChildItem -Path $out -Recurse -Filter ffmpeg.exe | Select-Object -First 1
if (-not $exe) { Write-Host "ffmpeg.exe NOT FOUND after extract"; exit 1 }
Write-Host "ffmpeg.exe -> $($exe.FullName)"
& $exe.FullName -hide_banner -version | Select-Object -First 1
Write-Host "DONE"
