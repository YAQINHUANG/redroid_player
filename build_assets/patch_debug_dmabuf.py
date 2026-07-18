#!/usr/bin/env python3
"""
Patch dmabuf_interop_gl.c with verbose debug logging to find
exactly why init fails on the decoder thread.
"""
import os

MPV = os.path.expanduser("~/build/mpv-android/buildscripts/deps/mpv")
f = os.path.join(MPV, "video/out/hwdec/dmabuf_interop_gl.c")

with open(f) as fh:
    src = fh.read()

# Add logging to dmabuf_interop_gl_init
old = '''    if (!eglGetCurrentContext()) {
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
        return false;

    GL *gl = ra_gl_get(hw->ra_ctx->ra);
    const char *imageext = gl->es ? "GL_OES_EGL_image" : "GL_EXT_EGL_image_storage";
    if (!gl_check_extension(exts, "EGL_EXT_image_dma_buf_import") ||
        !gl_check_extension(exts, "EGL_KHR_image_base") ||
        !gl_check_extension(gl->extensions, imageext) ||
        !(gl->mpgl_caps & MPGL_CAP_TEX_RG)) {
        return false;
    }'''

new = '''    if (!eglGetCurrentContext()) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: eglGetCurrentContext() is NULL, trying native resource\n");
        EGLDisplay _disp = (EGLDisplay)ra_get_native_resource(
            hw->ra_ctx->ra, "EGLDisplay");
        if (!_disp) {
            MP_VERBOSE(hw, "dmabuf_interop_gl: ra_get_native_resource(\"EGLDisplay\") returned NULL\n");
            return false;
        }
        MP_VERBOSE(hw, "dmabuf_interop_gl: got EGLDisplay via native resource\n");
    }

    EGLDisplay _egl_display = eglGetCurrentDisplay();
    if (_egl_display == EGL_NO_DISPLAY) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: eglGetCurrentDisplay() failed, trying native resource\n");
        _egl_display = (EGLDisplay)ra_get_native_resource(
            hw->ra_ctx->ra, "EGLDisplay");
        if (_egl_display == EGL_NO_DISPLAY) {
            MP_VERBOSE(hw, "dmabuf_interop_gl: native resource EGLDisplay also NULL\n");
            return false;
        }
    }
    const char *exts = eglQueryString(_egl_display, EGL_EXTENSIONS);
    if (!exts) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: eglQueryString returned NULL\n");
        return false;
    }
    MP_VERBOSE(hw, "dmabuf_interop_gl: EGL extensions query OK\n");

    GL *gl = ra_gl_get(hw->ra_ctx->ra);
    const char *imageext = gl->es ? "GL_OES_EGL_image" : "GL_EXT_EGL_image_storage";
    MP_VERBOSE(hw, "dmabuf_interop_gl: imageext=%s exts_dma_buf=%d kmr_base=%d gl_ext=%d tex_rg=%d\\n",
        imageext,
        gl_check_extension(exts, "EGL_EXT_image_dma_buf_import"),
        gl_check_extension(exts, "EGL_KHR_image_base"),
        gl_check_extension(gl->extensions, imageext),
        (gl->mpgl_caps & MPGL_CAP_TEX_RG));
    if (!gl_check_extension(exts, "EGL_EXT_image_dma_buf_import") ||
        !gl_check_extension(exts, "EGL_KHR_image_base") ||
        !gl_check_extension(gl->extensions, imageext) ||
        !(gl->mpgl_caps & MPGL_CAP_TEX_RG)) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: extension check FAILED\\n");
        return false;
    }'''

assert old in src, "Cannot find the patched section!"
src = src.replace(old, new, 1)
with open(f, 'w') as fh:
    fh.write(src)
print("Patched with debug logging ✓")
