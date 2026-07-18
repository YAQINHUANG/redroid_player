#!/bin/bash
set -e
MANIFEST=~/build/mpv-android/app/src/main/AndroidManifest.xml
cd ~/build/mpv-android

if grep -q 'nassmb' $MANIFEST; then
    echo "nassmb scheme already in AndroidManifest"
else
    # 在file scheme之后添加nassmb
    python3 << 'PYEOF'
import os
manifest = os.path.expanduser("~/build/mpv-android/app/src/main/AndroidManifest.xml")
with open(manifest, "r") as f:
    content = f.read()

# 在 <data android:scheme="file" /> 之后添加nassmb
old = '<data android:scheme="file" />'
new = '<data android:scheme="file" />\n                <data android:scheme="nassmb" />'
if old in content:
    content = content.replace(old, new, 1)
    with open(manifest, "w") as f:
        f.write(content)
    print("Added nassmb scheme to AndroidManifest")
else:
    print("file scheme line not found, checking...")
    # 找所有scheme行
    for i, line in enumerate(content.split('\n')):
        if 'scheme' in line:
            print(f"{i}: {line.strip()}")
PYEOF
fi

echo "=== Verifying ==="
grep -n "nassmb\|scheme=\"file\"" $MANIFEST
