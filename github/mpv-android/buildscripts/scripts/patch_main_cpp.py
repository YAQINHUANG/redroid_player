import sys

p = sys.argv[1]
s = open(p).read()

# 1) ensure headers needed for dladdr / dirname / PATH_MAX
for inc in ['#include <dlfcn.h>', '#include <libgen.h>', '#include <limits.h>']:
    if inc not in s:
        s = s.replace('#include <pthread.h>',
                      '#include <pthread.h>\n' + inc, 1)

# 2) inject helper that points libva at the bundled iHD driver
helper = r'''
// Point libva at the iHD driver bundled inside this app's native lib dir.
// mpv's VA-API DRM backend does not open /dev/dri itself; it relies on the
// (absent) drm VO to supply a render node fd. We inject LIBVA_DRIVERS_PATH so
// libva can locate iHD_drv_video.so regardless of the randomized install path.
static void setup_libva_env(void) {
    Dl_info info;
    if (dladdr((void*)&mpv_create, &info) && info.dli_fname) {
        char path[PATH_MAX];
        strncpy(path, info.dli_fname, sizeof(path) - 1);
        path[sizeof(path) - 1] = 0;
        const char *dir = dirname(path);
        setenv("LIBVA_DRIVERS_PATH", dir, 1);
        setenv("LIBVA_DRIVER_NAME", "iHD", 1);
    }
}
'''
if 'setup_libva_env' not in s:
    s = s.replace('static void prepare_environment(JNIEnv *env, jobject appctx) {',
                  helper + '\nstatic void prepare_environment(JNIEnv *env, jobject appctx) {', 1)

# 3) call it right after prepare_environment in create()
if 'setup_libva_env();' not in s:
    s = s.replace('    prepare_environment(env, appctx);\n',
                  '    prepare_environment(env, appctx);\n    setup_libva_env();\n', 1)

open(p, 'w').write(s)
print("patched main.cpp")
