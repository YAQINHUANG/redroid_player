#!/usr/bin/env python3
"""
Patch context_android.c and dmabuf_interop_gl.c to fix EGL context
availability on the decoder thread during hwdec init.
"""
import os, re

MPV = os.path.expanduser("~/build/mpv-android/buildscripts/deps/mpv")

# === PATCH 1: context_android.c ===
f1 = os.path.join(MPV, "video/out/opengl/context_android.c")
with open(f1) as f:
    src = f.read()

# Check if already patched
if 'ra_add_native_resource(ctx->ra, "EGLDisplay",' in src:
    print("  context_android.c: already patched, skipping")
else:
    # Add native resource registration after ra_gl_ctx_init success
    # Find "if (!ra_gl_ctx_init(ctx, &p->gl, params))" block
    old = '''    if (!ra_gl_ctx_init(ctx, &p->gl, params))
        goto fail;

    return true;'''
    new = '''    if (!ra_gl_ctx_init(ctx, &p->gl, params))
        goto fail;

    ra_add_native_resource(ctx->ra, "EGLDisplay", p->egl_display);
    return true;'''
    assert old in src, f"Cannot find ra_gl_ctx_init block in {f1}"
    src = src.replace(old, new, 1)
    with open(f1, 'w') as f:
        f.write(src)
    print("  context_android.c: patched ✓")

# === PATCH 2: dmabuf_interop_gl.c ===
f2 = os.path.join(MPV, "video/out/hwdec/dmabuf_interop_gl.c")
with open(f2) as f:
    src2 = f.read()

if 'ra_get_native_resource' in src2:
    print("  dmabuf_interop_gl.c: already patched, skipping")
else:
    # 1. Replace the eglGetCurrentContext check
    old_ctx = '''    if (!eglGetCurrentContext())
        return false;

    const char *exts = eglQueryString(eglGetCurrentDisplay(), EGL_EXTENSIONS);
    if (!exts)
        return false;'''

    new_ctx = '''    if (!eglGetCurrentContext()) {
        EGLDisplay _disp = (EGLDisplay)ra_get_native_resource(
            hw->ra_ctx->ra, "EGLDisplay");
        if (!_disp)
            return false;
    }

    EGLDisplay _egl_display = eglGetCurrentDisplay();
    if (_egl_display == EGL_NO_DISPLAY)
        _egl_display = (EGLDisplay)ra_get_native_resource(
            hw->ra_ctx->ra, "EGLDisplay");
    const char *exts = eglQueryString(_egl_display, EGL_EXTENSIONS);
    if (!exts)
        return false;'''

    assert old_ctx in src2, f"Cannot find eglGetCurrentContext block in {f2}"
    src2 = src2.replace(old_ctx, new_ctx, 1)

    # 2. Replace the eglGetCurrentDisplay() in vaapi_gl_map (for runtime mapping on render thread)
    # The map function uses eglGetCurrentDisplay() which should work on render thread
    # No change needed there - it runs on the render thread where EGL context IS current

    with open(f2, 'w') as f:
        f.write(src2)
    print("  dmabuf_interop_gl.c: patched ✓")

# === VERIFY ===
print()
print("=== Verification ===")
with open(f1) as f:
    txt = f.read()
    m = re.search(r'ra_add_native_resource.*EGLDisplay', txt)
    print(f"  context_android.c ra_add_native_resource: {'✓' if m else '✗'}")

with open(f2) as f:
    txt = f.read()
    print(f"  dmabuf_interop_gl.c ra_get_native_resource: {'✓' if 'ra_get_native_resource' in txt else '✗'}")
    print(f"  dmabuf_interop_gl.c _egl_display fallback:  {'✓' if '_egl_display' in txt else '✗'}")
