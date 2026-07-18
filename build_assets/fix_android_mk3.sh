#!/bin/bash
JNI_DIR=~/build/mpv-android/app/src/main/jni
cd $JNI_DIR

# 用Python正确修复Android.mk
python3 << 'PYEOF'
with open('Android.mk', 'rb') as f:
    content = f.read()

# 找到问题段：thumbnail.cpp后面的内容
# 删除错误的行，重新写入正确的
old = b'\tthumbnail.cpp \\\n^Ismb_stream.cpp\nLOCAL_LDLIBS'
new = b'\tthumbnail.cpp \\\n\tsmb_stream.cpp\nLOCAL_LDLIBS'

if old in content:
    content = content.replace(old, new)
    with open('Android.mk', 'wb') as f:
        f.write(content)
    print("Fixed!")
else:
    print("Pattern not found, checking current state...")
    # 找包含thumbnail.cpp和smb_stream.cpp的区域
    lines = content.split(b'\n')
    for i, line in enumerate(lines):
        if b'smb_stream' in line:
            print(f"Line {i}: {repr(line)}")
        if b'thumbnail' in line:
            print(f"Line {i}: {repr(line)}")
PYEOF

echo ""
echo "=== Verify ==="
sed -n '108,112p' Android.mk | od -c
echo ""
sed -n '102,115p' Android.mk
