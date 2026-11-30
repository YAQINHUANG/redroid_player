#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
tag=${1:-native-deps-x86_64-20261201}
if [[ $# -gt 1 || ! $tag =~ ^native-deps-x86_64-[0-9]{8}$ ]]; then
    echo 'Usage: scripts/fetch-native-deps.sh [native-deps-x86_64-YYYYMMDD]' >&2
    exit 2
fi

download=$(mktemp -d)
trap 'rm -rf -- "$download"' EXIT
gh release download "$tag" --repo YAQINHUANG/redroid_player \
    --pattern "$tag.tar.gz" --dir "$download"
python3 "$root/scripts/native-deps.py" install "$download/$tag.tar.gz"
