import sys, re

p = sys.argv[1]
s = open(p).read()

# ensure includes for open()/snprintf()
for inc in ['#include <fcntl.h>', '#include <stdio.h>']:
    if inc not in s:
        s = s.replace('#include <va/va_drm.h>',
                      '#include <va/va_drm.h>\n#include <fcntl.h>\n#include <stdio.h>', 1)

# helper: open the standard Intel DRM render node directly (Android EGL gpu VO
# does not provide drm_params_v2, so mpv cannot get a render fd otherwise)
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
    s = s.replace('static VADisplay *create_drm_va_display(struct ra *ra)',
                  helper + '\nstatic VADisplay *create_drm_va_display(struct ra *ra)', 1)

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
if old_body in s:
    s = s.replace(old_body, new_body, 1)
    print("patched hwdec_vaapi.c (exact)")
else:
    pat = re.compile(r'(static VADisplay \*create_drm_va_display\(struct ra \*ra\)\s*\{).*?(\n\})', re.DOTALL)
    if pat.search(s):
        s = pat.sub(lambda m: m.group(1) + '\n' + new_body + '\n}', s, 1)
        print("patched hwdec_vaapi.c (regex)")
    else:
        print("WARN: create_drm_va_display not found")

open(p, 'w').write(s)
