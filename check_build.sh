#!/system/bin/sh
echo "=== 直接属性检查 ==="
echo "ro.product.model: $(getprop ro.product.model)"
echo "ro.build.fingerprint: $(getprop ro.build.fingerprint)"
echo "ro.hardware: $(getprop ro.hardware)"
echo ""

echo "=== 检查Java Build类返回值（通过app_process） ==="
cat > /data/local/tmp/CheckBuild.java << 'JAVAEOF'
import android.os.Build;
public class CheckBuild {
    public static void main(String[] args) {
        System.out.println("Build.MODEL=" + Build.MODEL);
        System.out.println("Build.BRAND=" + Build.BRAND);
        System.out.println("Build.MANUFACTURER=" + Build.MANUFACTURER);
        System.out.println("Build.DEVICE=" + Build.DEVICE);
        System.out.println("Build.PRODUCT=" + Build.PRODUCT);
        System.out.println("Build.FINGERPRINT=" + Build.FINGERPRINT);
        System.out.println("Build.HARDWARE=" + Build.HARDWARE);
        System.out.println("Build.TAGS=" + Build.TAGS);
        System.out.println("Build.TYPE=" + Build.TYPE);
        System.out.println("Build.VERSION.SDK_INT=" + Build.VERSION.SDK_INT);
        System.out.println("Build.VERSION.RELEASE=" + Build.VERSION.RELEASE);
        System.out.println("Build.DISPLAY=" + Build.DISPLAY);
        System.out.println("Build.ID=" + Build.ID);
    }
}
JAVAEOF

cd /data/local/tmp
javac CheckBuild.java 2>/dev/null
if [ $? -eq 0 ]; then
    app_process -Djava.class.path=. /data/local/tmp CheckBuild 2>&1
else
    echo "javac not available, using alternative method..."
    # Use existing framework to query
    app_process /system/bin com.android.commands.am.Am 2>&1 | head -1
    echo "Trying with existing classes..."
fi
