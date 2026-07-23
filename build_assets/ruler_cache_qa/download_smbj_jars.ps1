# 离线拉取 R0-THUMB-RULER-CACHE 所需 smbj 依赖到 app/libs
$ErrorActionPreference = 'Stop'
$base = Join-Path $PSScriptRoot '..\..\github\mpv-android\app\libs'
New-Item -ItemType Directory -Force -Path $base | Out-Null
$urls = @(
  'https://repo1.maven.org/maven2/com/hierynomus/smbj/0.13.0/smbj-0.13.0.jar',
  'https://repo1.maven.org/maven2/com/hierynomus/asn-one/0.6.0/asn-one-0.6.0.jar',
  'https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk18on/1.78.1/bcprov-jdk18on-1.78.1.jar',
  'https://repo1.maven.org/maven2/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar',
  'https://repo1.maven.org/maven2/net/engio/mbassador/1.3.2/mbassador-1.3.2.jar'
)
foreach ($u in $urls) {
  $name = Split-Path $u -Leaf
  $out = Join-Path $base $name
  Write-Host "GET $name"
  curl.exe -L --tlsv1.2 --retry 3 -o $out $u
  if (-not (Test-Path $out) -or (Get-Item $out).Length -lt 1000) {
    throw "download failed: $name"
  }
}
Write-Host "OK -> $base"
