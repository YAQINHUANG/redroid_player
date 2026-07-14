#!/bin/bash
set -e
JNI_DIR=~/build/mpv-android/app/src/main/jni
cd $JNI_DIR

cat > smb_stream.cpp << 'CPP_EOF'
#include "smb_stream.h"
#include "log.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <cctype>
#include <atomic>
#include <pthread.h>

struct LocalFileCookie {
    FILE *fp;
    int64_t file_size;
    std::atomic<bool> cancelled;
    pthread_mutex_t mutex;
};

// 简单URL解码：将%XX转换为对应字节，+转换为空格
static void url_decode(char *dst, const char *src) {
    while (*src) {
        if (*src == '%' && isxdigit((unsigned char)src[1]) && isxdigit((unsigned char)src[2])) {
            char hex[3] = {src[1], src[2], 0};
            *dst++ = (char)strtol(hex, nullptr, 16);
            src += 3;
        } else if (*src == '+') {
            *dst++ = ' ';
            src++;
        } else {
            *dst++ = *src++;
        }
    }
    *dst = 0;
}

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

    const char *path_start = uri;
    if (strncmp(uri, "nassmb://local", 14) == 0) {
        path_start = uri + 14;
        if (*path_start != '/') {
            ALOGE("smb_stream: invalid nassmb uri (expected / after local): %s", uri);
            return MPV_ERROR_LOADING_FAILED;
        }
    } else {
        ALOGE("smb_stream: unsupported uri prefix: %s", uri);
        return MPV_ERROR_LOADING_FAILED;
    }

    // URL解码路径
    static thread_local char decoded_path[4096];
    url_decode(decoded_path, path_start);
    ALOGV("smb_stream: opening local file: %s", decoded_path);

    FILE *fp = fopen(decoded_path, "rb");
    if (!fp) {
        ALOGE("smb_stream: failed to open %s (decoded from %s)", decoded_path, path_start);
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

    ALOGV("smb_stream: opened %s size=%lld", decoded_path, (long long)size);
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

echo "smb_stream.cpp updated with URL decode"
