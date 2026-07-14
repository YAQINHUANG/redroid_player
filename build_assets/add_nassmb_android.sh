#!/bin/bash
set -e

BUILD_DIR=~/build/mpv-android
MANIFEST=$BUILD_DIR/app/src/main/AndroidManifest.xml
MPVACTIVITY=$BUILD_DIR/app/src/main/java/is/xyz/mpv/MPVActivity.kt

cd $BUILD_DIR

# 1. 修改AndroidManifest.xml：在file scheme后添加nassmb
if ! grep -q 'scheme="nassmb"' $MANIFEST; then
    python3 << 'PYEOF'
import os
manifest = os.path.expanduser("~/build/mpv-android/app/src/main/AndroidManifest.xml")
with open(manifest, "r") as f:
    content = f.read()
old = '<data android:scheme="file" />'
new = '<data android:scheme="file" />\n                <data android:scheme="nassmb" />'
content = content.replace(old, new, 1)
with open(manifest, "w") as f:
    f.write(content)
print("AndroidManifest.xml: added nassmb scheme")
PYEOF
else
    echo "AndroidManifest.xml: nassmb already exists"
fi

# 2. 修改MPVActivity.kt：在resolveUri中添加nassmb
if ! grep -q '"nassmb"' $MPVACTIVITY; then
    python3 << 'PYEOF'
import os
kt = os.path.expanduser("~/build/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt")
with open(kt, "r") as f:
    content = f.read()
# 在"ftp"后面添加"nassmb"
old = '"tcp", "udp", "lavf", "ftp"'
new = '"tcp", "udp", "lavf", "ftp", "nassmb"'
if old in content:
    content = content.replace(old, new, 1)
    with open(kt, "w") as f:
        f.write(content)
    print("MPVActivity.kt: added nassmb to resolveUri")
else:
    print("MPVActivity.kt: pattern not found, searching...")
    for i, line in enumerate(content.split('\n')):
        if 'ftp' in line and 'lavf' in line:
            print(f"Line {i}: {line.strip()}")
PYEOF
else
    echo "MPVActivity.kt: nassmb already exists"
fi

echo ""
echo "=== Verify AndroidManifest ==="
grep -n "nassmb\|scheme=\"file\"" $MANIFEST | head -5
echo ""
echo "=== Verify MPVActivity.kt ==="
grep -n "nassmb\|ftp.*lavf" $MPVACTIVITY
