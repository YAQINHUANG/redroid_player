import sys

# R0-8: 幂等 patch 脚本。找不到锚点时 sys.exit(1)（MF-4 修复），避免 main.cpp 结构变化后
# setup_libva_env() 注入静默失败、LIBVA_DRIVERS_PATH 未设置却无报错。
# 打印逻辑：只有实际修改了才打印 "patched"，未修改时打印 "already patched"（MF-4 修复无条件打印）。

p = sys.argv[1]
s = open(p).read()
changed = False

# 1) ensure headers needed for dladdr / dirname / PATH_MAX
for inc in ['#include <dlfcn.h>', '#include <libgen.h>', '#include <limits.h>']:
    if inc not in s:
        anchor = '#include <pthread.h>'
        if anchor not in s:
            print(f"ERROR: anchor '{anchor}' not found in {p}", file=sys.stderr)
            sys.exit(1)
        s = s.replace(anchor, anchor + '\n' + inc, 1)
        changed = True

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
    anchor = 'static void prepare_environment(JNIEnv *env, jobject appctx) {'
    if anchor not in s:
        print(f"ERROR: anchor '{anchor}' not found in {p}", file=sys.stderr)
        sys.exit(1)
    s = s.replace(anchor, helper + '\n' + anchor, 1)
    changed = True

# 3) call it right after prepare_environment in create()
if 'setup_libva_env();' not in s:
    anchor = '    prepare_environment(env, appctx);\n'
    if anchor not in s:
        print(f"ERROR: anchor 'prepare_environment(env, appctx);' not found in {p}", file=sys.stderr)
        sys.exit(1)
    s = s.replace(anchor, anchor + '    setup_libva_env();\n', 1)
    changed = True

open(p, 'w').write(s)
if changed:
    print("patched main.cpp")
else:
    print("main.cpp already patched (idempotent)")
