import os

base = "/home/huang/build/mpv-android"

# 1) main.cpp: add includes + LIBVA env injection in prepare_environment
p = base + "/app/src/main/jni/main.cpp"
s = open(p).read()
if "#include <dlfcn.h>" not in s:
    s = s.replace('#include "event.h"',
                  '#include "event.h"\n#include <dlfcn.h>\n#include <libgen.h>\n#include <cstring>')
old = '    init_methods_cache(env);\n}'
inject = '''    init_methods_cache(env);

#ifdef __ANDROID__
    // VA-API POC: point libva at the bundled Intel iHD driver in this app's native lib dir
    {
        Dl_info info;
        if (dladdr((void*)prepare_environment, &info) && info.dli_fname) {
            char path[4096];
            strncpy(path, info.dli_fname, sizeof(path) - 1);
            path[sizeof(path) - 1] = 0;
            setenv("LIBVA_DRIVERS_PATH", dirname(path), 1);
        }
        setenv("LIBVA_DRIVER_NAME", "iHD", 1);
    }
#endif'''
if old not in s:
    raise SystemExit("prepare_environment tail not found in main.cpp")
s = s.replace(old, inject + '\n}', 1)
open(p, "w").write(s)
print("main.cpp patched")

# 2) MPVView.kt: add vaapi to HWDECS
p2 = base + "/app/src/main/java/is/xyz/mpv/MPVView.kt"
s2 = open(p2).read()
old2 = 'private const val HWDECS = "mediacodec,mediacodec-copy"'
new2 = 'private const val HWDECS = "vaapi-copy,vaapi,mediacodec,mediacodec-copy"'
if old2 not in s2:
    raise SystemExit("HWDECS not found in MPVView.kt")
s2 = s2.replace(old2, new2)
open(p2, "w").write(s2)
print("MPVView.kt patched")

# 3) Android.mk: add PREBUILT entries for vaapi libs + ref from libmpv
p3 = base + "/app/src/main/jni/Android.mk"
s3 = open(p3).read()
libmpv_block = """include $(CLEAR_VARS)
LOCAL_MODULE := libmpv
LOCAL_SRC_FILES := $(PREFIX)/lib/libmpv.so
LOCAL_EXPORT_C_INCLUDES := $(PREFIX)/include
include $(PREBUILT_SHARED_LIBRARY)"""
new_block = libmpv_block + """

include $(CLEAR_VARS)
LOCAL_MODULE := libva
LOCAL_SRC_FILES := $(PREFIX)/lib/libva.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libva-drm
LOCAL_SRC_FILES := $(PREFIX)/lib/libva-drm.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libdrm
LOCAL_SRC_FILES := $(PREFIX)/lib/libdrm.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libdrm_intel
LOCAL_SRC_FILES := $(PREFIX)/lib/libdrm_intel.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := iHD_drv_video
LOCAL_SRC_FILES := $(PREFIX)/lib/iHD_drv_video.so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := igdgmm
LOCAL_SRC_FILES := $(PREFIX)/lib/libigdgmm.so
include $(PREBUILT_SHARED_LIBRARY)"""
if libmpv_block not in s3:
    raise SystemExit("libmpv block not found in Android.mk")
s3 = s3.replace(libmpv_block, new_block)
# add LOCAL_SHARED_LIBRARIES to libmpv so ndk-build packages them
needle = "LOCAL_MODULE := libmpv\nLOCAL_SRC_FILES := $(PREFIX)/lib/libmpv.so\nLOCAL_EXPORT_C_INCLUDES := $(PREFIX)/include"
repl = needle + "\nLOCAL_SHARED_LIBRARIES := libva libva-drm libdrm libdrm_intel iHD_drv_video igdgmm"
if needle not in s3:
    raise SystemExit("libmpv header needle not found in Android.mk")
s3 = s3.replace(needle, repl)
open(p3, "w").write(s3)
print("Android.mk patched")
print("ALL PATCHES DONE")
