#!/system/bin/sh
FP="google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys"
DESC="panther-user 13 TQ3A.230901.001 10750268 release-keys"
DISPLAY="TQ3A.230901.001"
DPI=420

# Fix ALL fingerprint properties
for prop in $(resetprop 2>/dev/null | grep -i 'build\.fingerprint' | grep -v "$FP" | sed 's/:.*//'); do
    resetprop -n "$prop" "$FP"
    echo "Fixed $prop"
done

# Fix ALL build.description properties
for prop in $(resetprop 2>/dev/null | grep -i 'build\.description' | grep -v "$DESC" | sed 's/:.*//'); do
    resetprop -n "$prop" "$DESC"
    echo "Fixed $prop"
done

# Fix display.id
for prop in $(resetprop 2>/dev/null | grep -i 'build\.display\.id' | sed 's/:.*//'); do
    resetprop -n "$prop" "$DISPLAY"
    echo "Fixed $prop"
done

# Fix vendor_dlkm product properties
for p in brand device manufacturer model name; do
    val=""; case "$p" in
        brand) val="google" ;;
        device) val="panther" ;;
        manufacturer) val="Google" ;;
        model) val="Pixel 7" ;;
        name) val="panther" ;;
    esac
    for prop in $(resetprop 2>/dev/null | grep "ro\..*\.$p" | grep -i 'redroid\|generic\|unknown' | sed 's/:.*//'); do
        resetprop -n "$prop" "$val"
        echo "Fixed $prop -> $val"
    done
done

# Fix ro.build.display.id (exact redroid one)
resetprop -n ro.build.display.id "$DISPLAY"

# Remove/hide redroid-specific boot props
for prop in ro.boot.redroid_dpi ro.boot.redroid_enable_input_subsys ro.boot.redroid_fps ro.boot.redroid_gpu_mode ro.boot.redroid_height ro.boot.redroid_width; do
    resetprop -n --delete "$prop" 2>/dev/null && echo "Deleted $prop"
done

# Fix DPI to match Pixel 7 (411dpi)
resetprop -n ro.sf.lcd_density $DPI

echo "=== Verification ==="
echo "Remaining redroid props:"
resetprop 2>/dev/null | grep -i redroid | grep -v '^#'
echo ""
echo "Key props:"
echo "model: $(getprop ro.product.model)"
echo "fingerprint: $(getprop ro.build.fingerprint)"
echo "display.id: $(getprop ro.build.display.id)"
echo "hardware: $(getprop ro.hardware)"
echo "debuggable: $(getprop ro.debuggable)"
echo "tags: $(getprop ro.build.tags)"
echo "type: $(getprop ro.build.type)"
echo "dpi: $(getprop ro.sf.lcd_density)"
