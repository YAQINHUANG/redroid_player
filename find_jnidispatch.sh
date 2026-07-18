#!/system/bin/sh
echo "=== 查找x86_64的libjnidispatch.so ==="
find /data/app -name "libjnidispatch.so" 2>/dev/null | while read so; do
    echo "Found: $so"
    file "$so" 2>/dev/null
done
echo ""
echo "=== 全系统查找 ==="
find /system /apex /vendor /data -name "libjnidispatch.so" 2>/dev/null | while read so; do
    echo "Found: $so"
done
echo ""
echo "=== 检查抖音的lib ==="
ls /data/app/*com.zhiliaoapp.musically*/lib/x86_64/ 2>/dev/null