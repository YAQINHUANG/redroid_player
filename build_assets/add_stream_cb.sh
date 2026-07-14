#!/bin/bash
# 在WSL mpv-android构建目录中添加本地文件stream_cb实现
set -e

BUILD_DIR=~/build/mpv-android
JNI_DIR=$BUILD_DIR/app/src/main/jni

cd $JNI_DIR

# 创建smb_stream.h
cat > smb_stream.h << 'HEADER_EOF'
#ifndef SMB_STREAM_H
#define SMB_STREAM_H

#include <mpv/client.h>
#include <mpv/stream_cb.h>

#ifdef __cplusplus
extern "C" {
#endif

int smb_stream_register(mpv_handle *mpv);

#ifdef __cplusplus
}
#endif

#endif
HEADER_EOF

# 创建smb_stream.cpp（先用本地文件fopen实现验证stream_cb机制）
cat > smb_stream.cpp << 'CPP_EOF'
#include "smb_stream.h"
#include "log.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <atomic>
#include <pthread.h>

struct LocalFileCookie {
    FILE *fp;
    int64_t file_size;
    std::atomic<bool> cancelled;
    pthread_mutex_t mutex;
};

static int64_t local_read_cb(void *cookie, char *buf, uint64_t nbytes) {
    LocalFileCookie *c = (LocalFileCookie*)cookie;
    if (c->cancelled.load()) return -1;

    pthread_mutex_lock(&c->mutex);
    if (!c->fp) {
        pthread_mutex_unlock(&c->mutex);
        return -1;
    }
    FILE *fp = c->fp;
    pthread_mutex_unlock(&c->mutex);

    size_t n = fread(buf, 1, (size_t)nbytes, fp);
    if (c->cancelled.load()) return -1;

    if (n == 0) {
        if (feof(fp)) return 0;
        return -1;
    }
    return (int64_t)n;
}

static int64_t local_seek_cb(void *cookie, int64_t offset) {
    LocalFileCookie *c = (LocalFileCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (!c->fp) {
        pthread_mutex_unlock(&c->mutex);
        return MPV_ERROR_UNSUPPORTED;
    }
    if (fseeko(c->fp, (off_t)offset, SEEK_SET) != 0) {
        pthread_mutex_unlock(&c->mutex);
        return MPV_ERROR_GENERIC;
    }
    pthread_mutex_unlock(&c->mutex);
    return offset;
}

static int64_t local_size_cb(void *cookie) {
    LocalFileCookie *c = (LocalFileCookie*)cookie;
    return c->file_size;
}

static void local_close_cb(void *cookie) {
    LocalFileCookie *c = (LocalFileCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (c->fp) {
        fclose(c->fp);
        c->fp = nullptr;
    }
    pthread_mutex_unlock(&c->mutex);
    pthread_mutex_destroy(&c->mutex);
    delete c;
}

static void local_cancel_cb(void *cookie) {
    LocalFileCookie *c = (LocalFileCookie*)cookie;
    c->cancelled.store(true);
}

static int local_open_cb(void *user_data, char *uri, mpv_stream_cb_info *info) {
    ALOGV("smb_stream: open request for uri=%s", uri);

    const char *path = uri;
    if (strncmp(uri, "nassmb://local", 14) == 0) {
        path = uri + 14;
        if (*path != '/') {
            ALOGE("smb_stream: invalid nassmb uri (expected / after local): %s", uri);
            return MPV_ERROR_LOADING_FAILED;
        }
    } else {
        ALOGE("smb_stream: unsupported uri prefix: %s", uri);
        return MPV_ERROR_LOADING_FAILED;
    }

    ALOGV("smb_stream: opening local file: %s", path);

    FILE *fp = fopen(path, "rb");
    if (!fp) {
        ALOGE("smb_stream: failed to open %s", path);
        return MPV_ERROR_LOADING_FAILED;
    }

    if (fseeko(fp, 0, SEEK_END) != 0) {
        fclose(fp);
        return MPV_ERROR_LOADING_FAILED;
    }
    int64_t size = (int64_t)ftello(fp);
    fseeko(fp, 0, SEEK_SET);

    LocalFileCookie *c = new LocalFileCookie();
    c->fp = fp;
    c->file_size = size;
    c->cancelled.store(false);
    pthread_mutex_init(&c->mutex, nullptr);

    info->cookie = c;
    info->read_fn = local_read_cb;
    info->seek_fn = local_seek_cb;
    info->size_fn = local_size_cb;
    info->close_fn = local_close_cb;
    info->cancel_fn = local_cancel_cb;

    ALOGV("smb_stream: opened %s size=%lld", path, (long long)size);
    return 0;
}

int smb_stream_register(mpv_handle *mpv) {
    int ret = mpv_stream_cb_add_ro(mpv, "nassmb", nullptr, local_open_cb);
    if (ret < 0) {
        ALOGE("smb_stream: failed to register nassmb protocol: %d", ret);
        return ret;
    }
    ALOGV("smb_stream: nassmb protocol registered OK");
    return 0;
}
CPP_EOF

echo "smb_stream.cpp/h created in $JNI_DIR"

# 用Python修改main.cpp和Android.mk（避免sed的TAB/空格问题）
python3 << 'PYEOF'
import os

jni_dir = os.path.expanduser("~/build/mpv-android/app/src/main/jni")

# 修改main.cpp
main_cpp = os.path.join(jni_dir, "main.cpp")
with open(main_cpp, "r") as f:
    content = f.read()

if "smb_stream_register" not in content:
    # 添加include
    old_inc = '#include "event.h"'
    new_inc = '#include "event.h"\n#include "smb_stream.h"'
    content = content.replace(old_inc, new_inc, 1)

    # 在mpv_request_log_messages之前插入注册调用
    old_reg = "mpv_request_log_messages(g_mpv,"
    new_reg = """    // 注册nassmb自定义流协议
    if (smb_stream_register(g_mpv) < 0) {
        ALOGE("Failed to register nassmb stream_cb");
    }
    mpv_request_log_messages(g_mpv,"""
    content = content.replace(old_reg, new_reg, 1)

    with open(main_cpp, "w") as f:
        f.write(content)
    print("main.cpp patched")
else:
    print("main.cpp already patched, skipping")

# 修改Android.mk
android_mk = os.path.join(jni_dir, "Android.mk")
with open(android_mk, "r") as f:
    lines = f.readlines()

has_smb = any("smb_stream.cpp" in l for l in lines)
if not has_smb:
    new_lines = []
    for i, line in enumerate(lines):
        new_lines.append(line)
        if "thumbnail.cpp" in line:
            # 确保当前行结尾有续行反斜杠
            if not line.rstrip().endswith("\\"):
                new_lines[-1] = line.rstrip() + " \\\n"
            # 添加smb_stream.cpp（TAB缩进，最后一项无反斜杠）
            new_lines.append("\tsmb_stream.cpp\n")
    with open(android_mk, "w") as f:
        f.writelines(new_lines)
    print("Android.mk patched")
else:
    print("Android.mk already patched, skipping")
PYEOF

echo "=== Done. Files modified ==="
ls -la $JNI_DIR/smb_stream.*
grep -n "smb_stream" $MAIN_CPP 2>/dev/null || grep -n "smb_stream" $JNI_DIR/main.cpp
echo "--- Android.mk smb_stream section ---"
grep -n -B1 -A1 "smb_stream" $JNI_DIR/Android.mk
