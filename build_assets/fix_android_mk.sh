#!/bin/bash
# 修复Android.mk的TAB和续行符问题
JNI_DIR=~/build/mpv-android/app/src/main/jni
cd $JNI_DIR

# 用Python修复
python3 << 'PYEOF'
with open('Android.mk', 'r') as f:
    content = f.read()

lines = content.split('\n')
fixed = []
for i, line in enumerate(lines):
    # 修复thumbnail.cpp行尾缺少反斜杠
    if 'thumbnail.cpp' in line and '\\' not in line.split('thumbnail.cpp')[-1]:
        if line.rstrip().endswith('cpp'):
            line = line.rstrip() + ' \\'
    # 修复smb_stream.cpp前的空格为TAB
    stripped = line.lstrip()
    if stripped == 'smb_stream.cpp' and not line.startswith('\t'):
        line = '\t' + stripped
    fixed.append(line)

with open('Android.mk', 'w') as f:
    f.write('\n'.join(fixed))

print("Fixed Android.mk")
PYEOF

echo "=== Result ==="
sed -n '105,115p' Android.mk | cat -A
