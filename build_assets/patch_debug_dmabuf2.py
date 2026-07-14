#!/usr/bin/env python3
"""
Inject verbose debug logging into dmabuf_interop_gl.c to find
why the init fails on the decoder thread.
"""
import os, re

f = os.path.expanduser("~/build/mpv-android/buildscripts/deps/mpv/video/out/hwdec/dmabuf_interop_gl.c")
with open(f) as fh:
    src = fh.read()

# Find the function boundary
func_start = src.find("bool dmabuf_interop_gl_init")
assert func_start >= 0, "cannot find dmabuf_interop_gl_init"

# Get just the function body
func_end = src.find("}\n\n", func_start) + 3
body = src[func_start:func_end]

# Add debug logging at key check points
line_ra_is_gl = body.replace(
    "if (!ra_is_gl(hw->ra_ctx->ra)) {\n        // This is not an OpenGL RA.\n        return false;\n    }",
    "if (!ra_is_gl(hw->ra_ctx->ra)) {\n        MP_VERBOSE(hw, \"dmabuf_interop_gl: ra_is_gl FAILED\\n\");\n        return false;\n    }\n    MP_VERBOSE(hw, \"dmabuf_interop_gl: ra_is_gl OK\\n\");"
)

line_egl_get_context = line_ra_is_gl.replace(
    "if (!eglGetCurrentContext()) {\n        EGLDisplay _disp = (EGLDisplay)ra_get_native_resource(\n            hw->ra_ctx->ra, \"EGLDisplay\");\n        MP_VERBOSE(hw, \"dmabuf_interop_gl: native EGLDisplay OK\\n\");\n        if (!_disp) { MP_VERBOSE(hw, \"dmabuf_interop_gl: native EGLDisplay NULL\\n\"); return false; }\n    }",
    "if (!eglGetCurrentContext()) {\n        MP_VERBOSE(hw, \"dmabuf_interop_gl: eglGetCurrentContext NULL, trying native EGLDisplay\\n\");\n        EGLDisplay _disp = (EGLDisplay)ra_get_native_resource(\n            hw->ra_ctx->ra, \"EGLDisplay\");\n        if (!_disp) {\n            MP_VERBOSE(hw, \"dmabuf_interop_gl: ra_get_native_resource EGLDisplay returned NULL\\n\");\n            return false;\n        }\n        MP_VERBOSE(hw, \"dmabuf_interop_gl: got EGLDisplay via native resource OK\\n\");\n    }"
)

# Replace body
new_src = src[:func_start] + line_egl_get_context + src[func_end:]
with open(f, 'w') as fh:
    fh.write(new_src)
print("DEBUG patch applied ✓")
