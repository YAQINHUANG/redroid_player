#!/system/bin/sh
APK="/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/base.apk"
SPLIT="/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/split_config.x86_64.apk"

echo "=== base.apk 中的.so文件 ==="
unzip -l "$APK" 2>/dev/null | grep -E "\.so$" | awk '{print $NF}' | sort
echo ""
echo "=== split_config.x86_64.apk 中的.so文件 ==="
unzip -l "$SPLIT" 2>/dev/null | grep -E "\.so$" | awk '{print $NF}' | sort
echo ""
echo "=== /data/app/.../lib/x86_64/ 实际安装的库 ==="
ls -la /data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/lib/x86_64/ 2>/dev/null
echo ""
echo "=== 验证libjnidispatch.so是否真的不存在 ==="
find /data/app -name "libjnidispatch*" 2>/dev/null
echo ""
echo "=== JNA native lib存放路径 ==="
ls /data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/lib/x86_64/ 2>/dev/null