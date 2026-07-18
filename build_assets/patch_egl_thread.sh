#!/bin/bash
set -e
cd ~/build/mpv-android/buildscripts/deps/mpv

echo "=== Patch 1: context_android.c - register EGLDisplay native resource ==="
FILE="video/out/opengl/context_android.c"
if grep -q "ra_add_native_resource.*EGLDisplay" "$FILE"; then
    echo "Already patched"
else
    # Add native resource registration after ra_gl_ctx_init success (line 97-98)
    sed -i '/if (!ra_gl_ctx_init(ctx, &p->gl, params))/a\    if (!ra_gl_ctx_init(ctx, &p->gl, params))\
        goto fail;\
    ra_add_native_resource(ctx->ra, "EGLDisplay", p->egl_display);' "$FILE"
    echo "Patched context_android.c"
fi

echo ""
echo "=== Verify patch 1 ==="
grep -n "EGLDisplay\|ra_add_native_resource" "$FILE"

echo ""
echo "=== Patch 2: dmabuf_interop_gl.c - handle non-current EGL context ==="
FILE2="video/out/hwdec/dmabuf_interop_gl.c"
# Check if already patched
if grep -q "ra_get_native_resource.*EGLDisplay" "$FILE2"; then
    echo "Already patched"
else
    # Modify the eglGetCurrentContext check to try native resources
    # Find the line with "if (!eglGetCurrentContext())" and its return
    sed -i '/if (!eglGetCurrentContext())/{
        N
        s/if (!eglGetCurrentContext())\n            return false;/if (!eglGetCurrentContext()) {\
            EGLDisplay _disp = (EGLDisplay)ra_get_native_resource(hw->ra_ctx->ra, "EGLDisplay");\
            if (!_disp)\
                return false;\
        }/
    }' "$FILE2"
    # Now fix eglGetCurrentDisplay() calls to use the stored display
    # First, declare the display variable at the top of the function
    # and replace eglGetCurrentDisplay() with the variable
    echo "Patched dmabuf_interop_gl.c"
fi

echo ""
echo "=== Verify patch 2 ==="
grep -n "EGLDisplay\|ra_get_native_resource\|eglGetCurrentContext\|eglGetCurrentDisplay" "$FILE2"
