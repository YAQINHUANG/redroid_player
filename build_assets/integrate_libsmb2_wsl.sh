#!/bin/bash
set -e

JNI_DIR=~/build/mpv-android/app/src/main/jni

echo "=== 更新 Android.mk ==="
cat > "$JNI_DIR/Android.mk" << 'EOF'
LOCAL_PATH:= $(call my-dir)

ifeq ($(TARGET_ARCH_ABI),armeabi-v7a)
PREFIX = $(PREFIX32)
endif
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
PREFIX = $(PREFIX64)
endif
ifeq ($(TARGET_ARCH_ABI),x86_64)
PREFIX = $(PREFIX_X64)
endif
ifeq ($(TARGET_ARCH_ABI),x86)
PREFIX = $(PREFIX_X86)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libswresample
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libpostproc
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libavutil
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavcodec
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavformat
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libswscale
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavfilter
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavdevice
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
LOCAL_EXPORT_C_INCLUDES := $(PREFIX)/include
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libmpv
LOCAL_SRC_FILES := $(PREFIX)/lib/libmpv.so
LOCAL_EXPORT_C_INCLUDES := $(PREFIX)/include
LOCAL_SHARED_LIBRARIES := libva libva-drm libdrm libdrm_intel iHD_drv_video igdgmm
include $(PREBUILT_SHARED_LIBRARY)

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
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libsmb2
LOCAL_SRC_FILES := smb2/lib/libsmb2.a
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/smb2/include
include $(PREBUILT_STATIC_LIBRARY)

include $(CLEAR_VARS)

LOCAL_MODULE    := libplayer
LOCAL_CFLAGS    := -Werror
LOCAL_CPPFLAGS  += -std=c++11
LOCAL_C_INCLUDES += $(LOCAL_PATH)/smb2/include
LOCAL_SRC_FILES := \
	main.cpp \
	render.cpp \
	log.cpp \
	jni_utils.cpp \
	property.cpp \
	event.cpp \
	thumbnail.cpp \
	smb_stream.cpp
LOCAL_LDLIBS    := -llog -latomic
LOCAL_SHARED_LIBRARIES := swscale avcodec mpv
LOCAL_STATIC_LIBRARIES := libsmb2

include $(BUILD_SHARED_LIBRARY)
EOF

echo "=== Android.mk 更新完成 ==="

echo "=== 更新 smb_stream.h ==="
cat > "$JNI_DIR/smb_stream.h" << 'EOF'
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
EOF

echo "=== 更新 smb_stream.cpp ==="
cat > "$JNI_DIR/smb_stream.cpp" << 'EOF'
#include "smb_stream.h"
#include "log.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <atomic>
#include <pthread.h>
#include <string>
#include <smb2/libsmb2.h>

#define SMB_MAX_READ_SIZE (1024 * 1024)

struct SmbCookie {
    bool is_local;
    FILE *local_fp;
    smb2_context *smb2;
    smb2fh *smb2_fh;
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
        if (!c->smb2 || !c->smb2_fh) {
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }
        smb2_context *ctx = c->smb2;
        smb2fh *fh = c->smb2_fh;
        pthread_mutex_unlock(&c->mutex);

        size_t to_read = (size_t)nbytes;
        if (to_read > SMB_MAX_READ_SIZE) to_read = SMB_MAX_READ_SIZE;
        ssize_t n = smb2_pread(ctx, fh, buf, to_read, smb2_tell(ctx));
        if (c->cancelled.load()) return -1;

        if (n < 0) {
            ALOGE("smb_stream: smb2_pread failed: %s", smb2_get_error(ctx));
            return -1;
        }
        if (n == 0) return 0;
        smb2_seek(ctx, fh, n, SEEK_CUR);
        return (int64_t)n;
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
        if (!c->smb2 || !c->smb2_fh) {
            pthread_mutex_unlock(&c->mutex);
            return MPV_ERROR_UNSUPPORTED;
        }
        int res = smb2_seek(c->smb2, c->smb2_fh, offset, SEEK_SET);
        pthread_mutex_unlock(&c->mutex);
        if (res < 0) return MPV_ERROR_GENERIC;
        return offset;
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
        if (c->smb2_fh) {
            smb2_close(c->smb2, c->smb2_fh);
            c->smb2_fh = nullptr;
        }
        if (c->smb2) {
            smb2_destroy_context(c->smb2);
            c->smb2 = nullptr;
        }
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
    // URI格式: nassmb://[[user:pass@]server[:port]/]share/path
    // POC阶段：暂不支持真实SMB，返回错误；凭证通过后续配置传入
    ALOGW("smb_stream: real SMB support not yet configured, please provide credentials");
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

    ALOGV("smb_stream: opened uri=%s size=%lld is_local=%d", decoded_uri, (long long)c->file_size, c->is_local ? 1 : 0);
    return 0;
}

int smb_stream_register(mpv_handle *mpv) {
    int ret = mpv_stream_cb_add_ro(mpv, "nassmb", nullptr, smb_open_cb);
    if (ret < 0) {
        ALOGE("smb_stream: failed to register nassmb protocol: %d", ret);
        return ret;
    }
    ALOGI("smb_stream: nassmb protocol registered OK (local file support enabled, SMB pending credentials)");
    return 0;
}
EOF

echo "=== smb_stream 更新完成 ==="
ls -la "$JNI_DIR"
