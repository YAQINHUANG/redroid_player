#!/usr/bin/env python3
"""
Directly replace the dmabuf_interop_gl_init function body to:
1. Skip eglGetCurrentContext() check (decoder thread)
2. Always use ra_get_native_resource for EGLDisplay
3. Add verbose debug logging at each step
"""
import os

f = os.path.expanduser("~/build/mpv-android/buildscripts/deps/mpv/video/out/hwdec/dmabuf_interop_gl.c")
with open(f) as fh:
    src = fh.read()

old_func = '''bool dmabuf_interop_gl_init(const struct ra_hwdec *hw,
                            struct dmabuf_interop *dmabuf_interop)
{
    if (!ra_is_gl(hw->ra_ctx->ra)) {
        // This is not an OpenGL RA.
        return false;
    }

    if (!eglGetCurrentContext()) {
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
    }

    dmabuf_interop->use_modifiers =
        gl_check_extension(exts, "EGL_EXT_image_dma_buf_import_modifiers");

    MP_VERBOSE(hw, "Using EGL dmabuf interop via %s\\n", imageext);

    dmabuf_interop->interop_init = vaapi_gl_mapper_init;
    dmabuf_interop->interop_uninit = vaapi_gl_mapper_uninit;
    dmabuf_interop->interop_map = vaapi_gl_map;
    dmabuf_interop->interop_unmap = vaapi_gl_unmap;

    return true;
}'''

new_func = '''bool dmabuf_interop_gl_init(const struct ra_hwdec *hw,
                            struct dmabuf_interop *dmabuf_interop)
{
    MP_VERBOSE(hw, "dmabuf_interop_gl_init called\\n");

    if (!ra_is_gl(hw->ra_ctx->ra)) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: ra_is_gl FAILED\\n");
        return false;
    }
    MP_VERBOSE(hw, "dmabuf_interop_gl: ra_is_gl OK\\n");

    // On Android the hwdec init runs on a decoder thread where EGL context is
    // not current. Always use the native resource to get the EGLDisplay.
    EGLDisplay _egl_display = (EGLDisplay)ra_get_native_resource(
        hw->ra_ctx->ra, "EGLDisplay");
    if (_egl_display == EGL_NO_DISPLAY) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: ra_get_native_resource EGLDisplay FAILED\\n");
        return false;
    }
    MP_VERBOSE(hw, "dmabuf_interop_gl: got EGLDisplay via native resource\\n");

    const char *exts = eglQueryString(_egl_display, EGL_EXTENSIONS);
    if (!exts) {
        MP_VERBOSE(hw, "dmabuf_interop_gl: eglQueryString returned NULL\\n");
        return false;
    }
    MP_VERBOSE(hw, "dmabuf_interop_gl: EGL extensions query OK\\n");

    GL *gl = ra_gl_get(hw->ra_ctx->ra);
    const char *imageext = gl->es ? "GL_OES_EGL_image" : "GL_EXT_EGL_image_storage";
    MP_VERBOSE(hw, "dmabuf_interop_gl: gl=%p imageext=%s "
        "exts_dma_buf=%d exts_khr_base=%d gl_ext=%d tex_rg=%d\\n",
        (void*)gl, imageext,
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
    }

    dmabuf_interop->use_modifiers =
        gl_check_extension(exts, "EGL_EXT_image_dma_buf_import_modifiers");

    MP_VERBOSE(hw, "Using EGL dmabuf interop via %s\\n", imageext);

    dmabuf_interop->interop_init = vaapi_gl_mapper_init;
    dmabuf_interop->interop_uninit = vaapi_gl_mapper_uninit;
    dmabuf_interop->interop_map = vaapi_gl_map;
    dmabuf_interop->interop_unmap = vaapi_gl_unmap;

    MP_VERBOSE(hw, "dmabuf_interop_gl_init: SUCCESS\\n");
    return true;
}'''

assert old_func in src, "Cannot find exact function text to replace!"
src = src.replace(old_func, new_func, 1)
with open(f, 'w') as fh:
    fh.write(src)
print("✓ Function replaced with debug logging")
