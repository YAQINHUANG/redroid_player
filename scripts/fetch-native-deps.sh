#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
tag=${1:-native-deps-x86_64-20261201}
if [[ $# -gt 1 || ! $tag =~ ^native-deps-x86_64-[0-9]{8}$ ]]; then
    echo 'Usage: scripts/fetch-native-deps.sh [native-deps-x86_64-YYYYMMDD]' >&2
    exit 2
fi
expected_sha256=$(awk -v tag="$tag" '$1 == tag {print $2}' "$root/scripts/native-deps.lock")
if [[ ! $expected_sha256 =~ ^[0-9a-f]{64}$ ]]; then
    printf 'Expected exactly one pinned SHA-256 for %s in scripts/native-deps.lock\n' "$tag" >&2
    exit 2
fi

download=$(mktemp -d)
trap 'rm -rf -- "$download"' EXIT
gh release download "$tag" --repo YAQINHUANG/redroid_player \
    --pattern "$tag.tar.gz" --dir "$download"
(
    cd -- "$download"
    printf '%s  %s\n' "$expected_sha256" "$tag.tar.gz" | sha256sum --check --strict
)
python3 "$root/scripts/native-deps.py" install "$download/$tag.tar.gz"
