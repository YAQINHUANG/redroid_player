#!/bin/bash
set -e

JNI_DIR=~/build/mpv-android/app/src/main/jni

cat > "$JNI_DIR/smb_stream.cpp" << 'EOF'
#include "smb_stream.h"
#include "log.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <cctype>
#include <atomic>
#include <pthread.h>
#include <string>

// POC阶段：真实SMB功能暂时禁用，等待用户提供NAS凭证后启用
// #include <smb2/libsmb2.h>

#define SMB_MAX_READ_SIZE (1024 * 1024)

#ifndef ALOGW
#define ALOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#endif
#ifndef ALOGI
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#endif

struct SmbCookie {
    bool is_local;
    FILE *local_fp;
    // POC阶段：SMB相关成员暂时保留，后续启用
    // smb2_context *smb2;
    // smb2fh *smb2_fh;
    int64_t file_size;
    std::atomic<bool> cancelled;
    pthread_mutex_t mutex;
};

static void url_decode(char *dst, const char *src) {
    char a, b;
    while (*src) {
        if (*src == '%' && ((a = src[1]) && (b = src[2])) && isxdigit(a) && isxdigit(b)) {
            if (a >= 'a') a -= 'a'-'A';
            if (a >= 'A') a -= ('A' - 10);
            else a -= '0';
            if (b >= 'a') b -= 'a'-'A';
            if (b >= 'A') b -= ('A' - 10);
            else b -= '0';
            *dst++ = 16*a+b;
            src+=3;
        } else if (*src == '+') {
            *dst++ = ' ';
            src++;
        } else {
            *dst++ = *src++;
        }
    }
    *dst++ = '\0';
}

static int64_t smb_read_cb(void *cookie, char *buf, uint64_t nbytes) {
    SmbCookie *c = (SmbCookie*)cookie;
    if (c->cancelled.load()) return -1;

    pthread_mutex_lock(&c->mutex);
    if (c->is_local) {
        if (!c->local_fp) {
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }
        FILE *fp = c->local_fp;
        pthread_mutex_unlock(&c->mutex);

        size_t to_read = (size_t)nbytes;
        if (to_read > SMB_MAX_READ_SIZE) to_read = SMB_MAX_READ_SIZE;
        size_t n = fread(buf, 1, to_read, fp);
        if (c->cancelled.load()) return -1;

        if (n == 0) {
            if (feof(fp)) return 0;
            return -1;
        }
        return (int64_t)n;
    } else {
        // POC阶段：SMB读暂未实现
        pthread_mutex_unlock(&c->mutex);
        return -1;
    }
}

static int64_t smb_seek_cb(void *cookie, int64_t offset) {
    SmbCookie *c = (SmbCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (c->is_local) {
        if (!c->local_fp) {
            pthread_mutex_unlock(&c->mutex);
            return MPV_ERROR_UNSUPPORTED;
        }
        if (fseeko(c->local_fp, (off_t)offset, SEEK_SET) != 0) {
            pthread_mutex_unlock(&c->mutex);
            return MPV_ERROR_GENERIC;
        }
        pthread_mutex_unlock(&c->mutex);
        return offset;
    } else {
        // POC阶段：SMB seek暂未实现
        pthread_mutex_unlock(&c->mutex);
        return MPV_ERROR_UNSUPPORTED;
    }
}

static int64_t smb_size_cb(void *cookie) {
    SmbCookie *c = (SmbCookie*)cookie;
    return c->file_size;
}

static void smb_close_cb(void *cookie) {
    SmbCookie *c = (SmbCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (c->is_local) {
        if (c->local_fp) {
            fclose(c->local_fp);
            c->local_fp = nullptr;
        }
    } else {
        // POC阶段：SMB关闭暂未实现
    }
    pthread_mutex_unlock(&c->mutex);
    pthread_mutex_destroy(&c->mutex);
    delete c;
}

static void smb_cancel_cb(void *cookie) {
    SmbCookie *c = (SmbCookie*)cookie;
    c->cancelled.store(true);
}

static int local_open(SmbCookie *c, const char *path) {
    ALOGV("smb_stream: opening local file: %s", path);

    FILE *fp = fopen(path, "rb");
    if (!fp) {
        ALOGE("smb_stream: failed to open local file %s", path);
        return MPV_ERROR_LOADING_FAILED;
    }

    if (fseeko(fp, 0, SEEK_END) != 0) {
        fclose(fp);
        return MPV_ERROR_LOADING_FAILED;
    }
    int64_t size = (int64_t)ftello(fp);
    fseeko(fp, 0, SEEK_SET);

    c->is_local = true;
    c->local_fp = fp;
    c->file_size = size;
    return 0;
}

static int smb_open(SmbCookie *c, const char *uri) {
    // POC阶段：真实SMB支持等待用户提供飞牛NAS SMB凭证后实现
    ALOGW("smb_stream: real SMB support not yet configured - please provide NAS credentials");
    ALOGW("smb_stream: SMB URI requested: %s", uri);
    return MPV_ERROR_UNSUPPORTED;
}

static int smb_open_cb(void *user_data, char *uri, mpv_stream_cb_info *info) {
    ALOGV("smb_stream: open request for uri=%s", uri);

    char decoded_uri[4096];
    url_decode(decoded_uri, uri);
    ALOGV("smb_stream: decoded uri=%s", decoded_uri);

    SmbCookie *c = new SmbCookie();
    memset(c, 0, sizeof(*c));
    c->cancelled.store(false);
    pthread_mutex_init(&c->mutex, nullptr);
    int ret;

    if (strncmp(decoded_uri, "nassmb://local", 14) == 0) {
        const char *path = decoded_uri + 14;
        if (*path != '/') {
            ALOGE("smb_stream: invalid nassmb uri (expected / after local): %s", decoded_uri);
            pthread_mutex_destroy(&c->mutex);
            delete c;
            return MPV_ERROR_LOADING_FAILED;
        }
        ret = local_open(c, path);
    } else if (strncmp(decoded_uri, "nassmb://", 9) == 0) {
        ret = smb_open(c, decoded_uri);
    } else {
        ALOGE("smb_stream: unsupported uri prefix: %s", decoded_uri);
        pthread_mutex_destroy(&c->mutex);
        delete c;
        return MPV_ERROR_LOADING_FAILED;
    }

    if (ret != 0) {
        pthread_mutex_destroy(&c->mutex);
        delete c;
        return ret;
    }

    info->cookie = c;
    info->read_fn = smb_read_cb;
    info->seek_fn = smb_seek_cb;
    info->size_fn = smb_size_cb;
    info->close_fn = smb_close_cb;
    info->cancel_fn = smb_cancel_cb;

    ALOGI("smb_stream: opened uri=%s size=%lld is_local=%d", decoded_uri, (long long)c->file_size, c->is_local ? 1 : 0);
    return 0;
}

int smb_stream_register(mpv_handle *mpv) {
    int ret = mpv_stream_cb_add_ro(mpv, "nassmb", nullptr, smb_open_cb);
    if (ret < 0) {
        ALOGE("smb_stream: failed to register nassmb protocol: %d", ret);
        return ret;
    }
    ALOGI("smb_stream: nassmb protocol registered OK (local file enabled, SMB pending credentials)");
    return 0;
}
EOF

echo "=== smb_stream.cpp 更新完成 ==="

echo "=== 重新构建 ==="
cd ~/build/mpv-android
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export NDK_ROOT=$PWD/buildscripts/sdk/android-ndk-r29
export PATH=$JAVA_HOME/bin:$NDK_ROOT:$NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH
DONT_BUILD_RELEASE=1 ./buildscripts/scripts/mpv-android.sh build 2>&1 | tail -60
echo "=== 构建结果 ==="
ls -lh app/build/outputs/apk/default/debug/*x86_64*.apk
cp app/build/outputs/apk/default/debug/*x86_64*.apk /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk
ls -lh /mnt/e/Qin/ai/redroid_player/build_output/mpv-android-x86_64-libsmb2-debug.apk
