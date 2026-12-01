#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
    echo 'Usage: sign-apk.sh <verified-build-dir> <signed-output-dir>' >&2
    exit 2
fi

prepared=$(cd -- "$1" && pwd)
signed_parent=$(cd -- "$(dirname -- "$2")" && pwd)
signed="$signed_parent/$(basename -- "$2")"
build_tools="${ANDROID_HOME:?}/build-tools/36.0.0"
expected_certificate=${REDROID_5556_CERT_SHA256:-}
signing_key=${REDROID_DEBUG_KEYSTORE_B64:-}
unset REDROID_DEBUG_KEYSTORE_B64
if [[ ! $expected_certificate =~ ^[[:xdigit:]]{64}$ || -z $signing_key ]]; then
    echo 'Configure the signing keystore and the verified 5556 certificate fingerprint.' >&2
    exit 1
fi

apk="$prepared/redroid-player-x86_64-unsigned.apk"
receipt="$prepared/source.json"
expected_apk=$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1]))["unsignedApkSha256"])' "$receipt")
actual_apk=$(sha256sum -- "$apk" | cut -d ' ' -f 1)
if [[ ! $expected_apk =~ ^[0-9a-f]{64}$ || $actual_apk != "$expected_apk" ]]; then
    echo 'Verified APK contents changed before signing.' >&2
    exit 1
fi

badging=$("$build_tools/aapt2" dump badging "$apk")
version_code=$(sed -n "s/^package: name='is\.xyz\.mpv' versionCode='\([0-9]*\)'.*/\1/p" <<< "$badging")
if [[ ! $version_code =~ ^[1-9][0-9]{0,9}$ ]] || ((version_code <= 8050)) ||
    ! grep -Eq "^native-code: 'x86_64'[[:space:]]*$" <<< "$badging"; then
    echo 'Signing requires the is.xyz.mpv x86_64 APK with versionCode above 8050.' >&2
    exit 1
fi
"$build_tools/zipalign" -c -P 16 4 "$apk"
if "$build_tools/apksigner" verify "$apk" >/dev/null 2>&1; then
    echo 'Expected an unsigned input APK.' >&2
    exit 1
fi

if [[ -e $signed || -L $signed ]]; then
    echo 'Signed output directory already exists.' >&2
    exit 1
fi
umask 077
work=$(mktemp -d "$signed_parent/.redroid-signing.XXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir -- "$work/output"
keystore="$work/debug.keystore"
printf '%s' "$signing_key" | base64 --decode > "$keystore"
unset signing_key
"$build_tools/apksigner" sign --ks "$keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --v4-signing-enabled false \
    --out "$work/output/redroid-player-x86_64.apk" "$apk"
rm -f -- "$keystore"

cd -- "$work/output"
certificate=$("$build_tools/apksigner" verify --print-certs redroid-player-x86_64.apk \
    | sed -n 's/^Signer #[0-9][0-9]* certificate SHA-256 digest: //p')
if [[ $certificate != "${expected_certificate,,}" ]]; then
    echo 'Signed APK certificate differs from the configured 5556 certificate.' >&2
    exit 1
fi
"$build_tools/zipalign" -c -P 16 4 redroid-player-x86_64.apk
cp -- "$receipt" .
printf '%s\n' "$certificate" > certificate-sha256.txt
sha256sum redroid-player-x86_64.apk > SHA256SUMS
cat SHA256SUMS
printf 'Certificate SHA-256 %s\nversionCode %s\n' "$certificate" "$version_code"
cd -- "$signed_parent"
mv -T -- "$work/output" "$signed"
