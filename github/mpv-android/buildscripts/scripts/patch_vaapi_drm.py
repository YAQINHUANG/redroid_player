import sys, re

# R0-8: 幂等 patch 脚本。找不到锚点时 sys.exit(1)（MF-3 修复），避免 mpv 版本升级后
# hwdec_vaapi.c 结构变化导致 patch 静默失败、VAAPI 符号缺失却无报错。
# 幂等性：已 patch 的文件再次运行时不修改也不报错。

p = sys.argv[1]
s = open(p).read()
changed = False

# 1) ensure includes for open()/snprintf()
for inc in ['#include <fcntl.h>', '#include <stdio.h>']:
    if inc not in s:
        anchor = '#include <va/va_drm.h>'
        if anchor not in s:
            print(f"ERROR: anchor '{anchor}' not found in {p}", file=sys.stderr)
            sys.exit(1)
        s = s.replace(anchor, anchor + '\n' + inc, 1)
        changed = True

# 2) inject helper that opens the standard Intel DRM render node directly
# (Android EGL gpu VO does not provide drm_params_v2, so mpv cannot get a render fd otherwise)
helper = r'''
static int mpv_android_open_render_node(void)
{
    // On Android the gpu (EGL) VO does not provide drm_params_v2, so open the
    // standard Intel render node ourselves. /dev/dri/renderD128 is world-readable
    // (0666) inside the Redroid container.
    for (int i = 128; i < 144; i++) {
        char dev[32];
        snprintf(dev, sizeof(dev), "/dev/dri/renderD%d", i);
        int fd = open(dev, O_RDWR);
        if (fd >= 0)
            return fd;
    }
    return -1;
}
'''
if 'mpv_android_open_render_node' not in s:
    anchor = 'static VADisplay *create_drm_va_display(struct ra *ra)'
    if anchor not in s:
        print(f"ERROR: anchor '{anchor}' not found in {p}", file=sys.stderr)
        sys.exit(1)
    s = s.replace(anchor, helper + '\n' + anchor, 1)
    changed = True

# 3) replace create_drm_va_display body
old_body = '''    mpv_opengl_drm_params_v2 *params = ra_get_native_resource(ra, "drm_params_v2");
    if (!params || params->render_fd == -1)
        return NULL;

    return vaGetDisplayDRM(params->render_fd);'''
new_body = '''    int render_fd = -1;
    mpv_opengl_drm_params_v2 *params = ra_get_native_resource(ra, "drm_params_v2");
    if (params && params->render_fd >= 0)
        render_fd = params->render_fd;
    else
        render_fd = mpv_android_open_render_node();

    if (render_fd < 0)
        return NULL;

    return vaGetDisplayDRM(render_fd);'''

if new_body in s:
    pass  # 已 patch，幂等跳过
elif old_body in s:
    s = s.replace(old_body, new_body, 1)
    changed = True
    print("patched hwdec_vaapi.c (exact)")
else:
    pat = re.compile(r'(static VADisplay \*create_drm_va_display\(struct ra \*ra\)\s*\{).*?(\n\})', re.DOTALL)
    if pat.search(s):
        s = pat.sub(lambda m: m.group(1) + '\n' + new_body + '\n}', s, 1)
        changed = True
        print("patched hwdec_vaapi.c (regex)")
    else:
        print(f"ERROR: create_drm_va_display body not found in {p}", file=sys.stderr)
        sys.exit(1)

open(p, 'w').write(s)
if not changed:
    print("hwdec_vaapi.c already patched (idempotent)")
