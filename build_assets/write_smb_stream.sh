#!/bin/bash
set -e
JNI_DIR=~/build/mpv-android/app/src/main/jni
cd $JNI_DIR

# 写入正确的smb_stream.h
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

# 写入正确的smb_stream.cpp（本地文件验证版）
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
        if (*path == '/') path++;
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

echo "=== smb_stream files written ==="
ls -la smb_stream.*

echo ""
echo "=== Checking main.cpp for smb_stream_register ==="
grep -n "smb_stream" main.cpp || echo "WARNING: smb_stream not found in main.cpp"

echo ""
echo "=== Checking Android.mk for smb_stream.cpp ==="
grep -n -B1 -A1 "smb_stream" Android.mk || echo "WARNING: smb_stream.cpp not found in Android.mk"

echo ""
echo "=== Verifying Android.mk indentation (TAB check) ==="
sed -n '108,112p' Android.mk | od -c
