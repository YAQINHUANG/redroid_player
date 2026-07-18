#!/system/bin/sh
echo "=== Setting device properties to Pixel 7 ==="

# Set all product properties
for prefix in ro.product ro.product.odm ro.product.product ro.product.system ro.product.system_ext ro.product.vendor ro.vendor.product; do
    resetprop -n "${prefix}.model" "Pixel 7"
    resetprop -n "${prefix}.brand" "google"
    resetprop -n "${prefix}.name" "panther"
    resetprop -n "${prefix}.device" "panther"
    resetprop -n "${prefix}.manufacturer" "Google"
done

resetprop -n ro.product.board "panther"
resetprop -n ro.board.platform "gs201"
resetprop -n ro.hardware "panther"
resetprop -n ro.build.product "panther"
resetprop -n ro.build.fingerprint "google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys"
resetprop -n ro.build.flavor "panther-user"
resetprop -n ro.build.type "user"
resetprop -n ro.build.tags "release-keys"
resetprop -n ro.build.description "panther-user 13 TQ3A.230901.001 10750268 release-keys"
resetprop -n ro.debuggable "0"
resetprop -n ro.secure "1"
resetprop -n ro.tags "release-keys"
resetprop -n ro.bootimage.build.fingerprint "google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys"
resetprop -n ro.system.build.fingerprint "google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys"
resetprop -n ro.vendor.build.fingerprint "google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys"
resetprop -n ro.boot.hardware "panther"
resetprop -n ro.bootmode "normal"
resetprop -n ro.boot.mode "normal"
resetprop -n ro.kernel.qemu "0" 2>/dev/null
resetprop -n ro.kernel.qemu.gles "0" 2>/dev/null

# Fix all build.tags and build.type variants
for prop in $(resetprop 2>/dev/null | grep -oE 'ro\..*\.build\.tags'); do
    val=$(resetprop "$prop")
    [ "$val" != "release-keys" ] && { echo "Fixing $prop: $val -> release-keys"; resetprop -n "$prop" "release-keys"; }
done
for prop in $(resetprop 2>/dev/null | grep -oE 'ro\..*\.build\.type'); do
    val=$(resetprop "$prop")
    [ "$val" != "user" ] && { echo "Fixing $prop: $val -> user"; resetprop -n "$prop" "user"; }
done

echo "=== Checking for emulator indicators ==="
echo "ro.kernel.qemu: $(getprop ro.kernel.qemu)"
echo "ro.hardware: $(getprop ro.hardware)"
echo "ro.product.model: $(getprop ro.product.model)"
echo "ro.build.fingerprint: $(getprop ro.build.fingerprint)"
echo "ro.debuggable: $(getprop ro.debuggable)"
echo "ro.build.tags: $(getprop ro.build.tags)"
echo "ro.build.type: $(getprop ro.build.type)"
echo "ro.boot.verifiedbootstate: $(getprop ro.boot.verifiedbootstate)"
echo "ro.boot.flash.locked: $(getprop ro.boot.flash.locked)"
