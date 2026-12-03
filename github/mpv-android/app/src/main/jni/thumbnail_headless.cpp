/**
 * thumbnail_headless.cpp — 第二 mpv 无头实例（缩略图抽帧专用）
 *
 * 独立于主播放器 g_mpv，vo=null + hwdec=vaapi-copy。
 * 用于 nassmb:// 时间线胶片填槽，零干扰主 Surface。
 */
#include <stdlib.h>
#include <string.h>
#include <atomic>
#include <chrono>
#include <string>
#include <unistd.h>

#include <jni.h>
#include <android/bitmap.h>
#include <mpv/client.h>

#include "jni_utils.h"
#include "log.h"
#include "smb_stream.h"
#include "thumbnail_cancel_state.h"
#include "thumbnail_rgba_copy.h"

extern "C" {
    jni_func(jint, thumbCreate, jobject appctx);
    jni_func(jint, thumbInit);
    jni_func(void, thumbDestroy);
    jni_func(void, thumbCancel);
    jni_func(jint, thumbLoadFile, jstring juri);
    jni_func(jobject, thumbSeekAndGrab, jdouble tSec, jint maxWidth, jint maxHeight);
}

/* 独立于 g_mpv 的第二实例 handle */
static mpv_handle *g_thumb = NULL;
static char g_native_lib_dir[512] = {0};
static thumbnail::CancelState g_thumb_cancel_state;
static std::atomic<uint64_t> g_thumb_request_id{1};

static int drain_events(mpv_handle *h) {
    while (true) {
        mpv_event *event = mpv_wait_event(h, 0);
        if (event->event_id == MPV_EVENT_NONE)
            return 0;
        if (event->event_id == MPV_EVENT_SHUTDOWN)
            return -1;
    }
}

/* 同时等待指定异步命令回执与目标事件，避免把上一请求的迟到事件错配给当前抽帧。 */
static int wait_request_and_event(
    mpv_handle *h,
    uint64_t request_id,
    mpv_event_id target_event,
    double timeout_sec
) {
    double elapsed = 0.0;
    const double step = 0.05;
    bool command_replied = false;
    bool target_seen = false;
    while (elapsed < timeout_sec) {
        if (g_thumb_cancel_state.is_canceled())
            return -2;
        mpv_event *ev = mpv_wait_event(h, step);
        elapsed += step;
        if (ev->event_id == MPV_EVENT_COMMAND_REPLY &&
            ev->reply_userdata == request_id) {
            if (ev->error < 0)
                return ev->error;
            command_replied = true;
        }
        if (ev->event_id == target_event)
            target_seen = true;
        if (command_replied && target_seen)
            return 0;
        if (ev->event_id == MPV_EVENT_SHUTDOWN)
            return -1;
    }
    return -1;
}

// "idle-active" alone can turn true as soon as stop is requested. The pinned
// core retains "path" through file teardown, including demuxer release.
static int stop_and_wait_until_unloaded(mpv_handle *handle, int timeout_ms) {
    const char *stop_cmd[] = {"stop", NULL};
    const int result = mpv_command(handle, stop_cmd);
    if (result < 0)
        return result;

    const auto deadline = std::chrono::steady_clock::now() +
        std::chrono::milliseconds(timeout_ms);
    while (std::chrono::steady_clock::now() < deadline) {
        int idle = 0;
        const int idle_result = mpv_get_property(handle, "idle-active", MPV_FORMAT_FLAG, &idle);
        if (idle_result < 0)
            return idle_result;
        char *path = NULL;
        const int path_result = mpv_get_property(handle, "path", MPV_FORMAT_STRING, &path);
        if (path_result == MPV_ERROR_PROPERTY_UNAVAILABLE && idle)
            return 0;
        if (path_result < 0 && path_result != MPV_ERROR_PROPERTY_UNAVAILABLE)
            return path_result;
        mpv_free(path);
        if (mpv_wait_event(handle, 0.02)->event_id == MPV_EVENT_SHUTDOWN)
            return MPV_ERROR_UNINITIALIZED;
    }
    return MPV_ERROR_GENERIC;
}

static inline mpv_node make_node_str(const char *s) {
    mpv_node r{};
    r.format = MPV_FORMAT_STRING;
    r.u.string = const_cast<char*>(s);
    return r;
}

/* screenshot-raw 是同步命令；取消后必须释放命令结果并向上返回取消/失败。 */
static int run_screenshot_raw(mpv_handle *h, mpv_node *result) {
    if (!h || !result) return MPV_ERROR_INVALID_PARAMETER;
    mpv_node c{}, c_args[3];
    mpv_node_list c_array{};
    c_args[0] = make_node_str("screenshot-raw");
    c_args[1] = make_node_str("video");
    c_args[2] = make_node_str("rgba");
    c_array.num = 3;
    c_array.values = c_args;
    c.format = MPV_FORMAT_NODE_ARRAY;
    c.u.list = &c_array;
    const int command_result = mpv_command_node(h, &c, result);
    if (command_result < 0) {
        ALOGE("thumbSeekAndGrab: screenshot-raw failed");
        return command_result;
    }
    if (g_thumb_cancel_state.is_canceled()) {
        mpv_free_node_contents(result);
        return -2;
    }
    return 0;
}

jni_func(jint, thumbCreate, jobject appctx) {
    if (g_thumb) {
        ALOGE("thumbCreate: already created");
        return -1;
    }

    /* 浏览器可能先于主播放器创建 headless，必须先初始化 Bitmap JNI 缓存。 */
    init_methods_cache(env);
    g_thumb_cancel_state.reset();

    /* 获取 native library 目录，设置 LIBVA_DRIVERS_PATH 供 libva 查找 iHD_drv_video.so */
    if (g_native_lib_dir[0] == '\0') {
        jclass context_class = env->GetObjectClass(appctx);
        jmethodID get_application_info = env->GetMethodID(context_class, "getApplicationInfo", "()Landroid/content/pm/ApplicationInfo;");
        jobject app_info = env->CallObjectMethod(appctx, get_application_info);
        if (app_info) {
            jclass app_info_class = env->GetObjectClass(app_info);
            jfieldID native_lib_dir_field = env->GetFieldID(app_info_class, "nativeLibraryDir", "Ljava/lang/String;");
            jstring native_lib_dir_str = (jstring)env->GetObjectField(app_info, native_lib_dir_field);
            if (native_lib_dir_str) {
                const char *native_lib_dir = env->GetStringUTFChars(native_lib_dir_str, NULL);
                if (native_lib_dir) {
                    strncpy(g_native_lib_dir, native_lib_dir, sizeof(g_native_lib_dir) - 1);
                    setenv("LIBVA_DRIVERS_PATH", g_native_lib_dir, 1);
                    setenv("LIBVA_DRIVER_NAME", "iHD", 1);
                    ALOGV("thumbCreate: LIBVA_DRIVERS_PATH=%s", g_native_lib_dir);
                    env->ReleaseStringUTFChars(native_lib_dir_str, native_lib_dir);
                }
            }
        }
    }

    g_thumb = mpv_create();
    if (!g_thumb) {
        ALOGE("thumbCreate: mpv_create failed");
        return -1;
    }

    /* 无头模式：无视频/音频输出 */
    mpv_set_option_string(g_thumb, "vo", "null");
    mpv_set_option_string(g_thumb, "ao", "null");
    mpv_set_option_string(g_thumb, "config", "no");
    mpv_set_option_string(g_thumb, "terminal", "no");
    mpv_set_option_string(g_thumb, "msg-level", "all=warn");

    /* 硬解：vaapi-copy 确保 CPU 可访问帧数据供 screenshot-raw */
    mpv_set_option_string(g_thumb, "hwdec", "vaapi-copy,mediacodec-copy,no");
    mpv_set_option_string(g_thumb, "hwdec-codecs", "h264,hevc,mpeg4,vp9,av1");

    /* 内存限制 */
    mpv_set_option_string(g_thumb, "demuxer-max-bytes", "16MiB");
    mpv_set_option_string(g_thumb, "demuxer-max-back-bytes", "4MiB");

    /* 保持打开、无时钟约束 */
    mpv_set_option_string(g_thumb, "keep-open", "yes");
    mpv_set_option_string(g_thumb, "idle", "yes");
    mpv_set_option_string(g_thumb, "video-sync", "no");
    mpv_set_option_string(g_thumb, "sws-scaler", "bilinear");
    mpv_set_option_string(g_thumb, "sws-fast", "yes");
    mpv_set_option_string(
        g_thumb,
        "vf",
        "lavfi-scale=w=160:h=90:force_original_aspect_ratio=decrease:force_divisible_by=2");

    /* 加速：跳过非关键帧环路滤波 */
    mpv_set_option_string(g_thumb, "vd-lavc-fast", "yes");
    mpv_set_option_string(g_thumb, "vd-lavc-skiploopfilter", "nonkey");

    ALOGV("thumbCreate: ok");
    return 0;
}

jni_func(jint, thumbInit) {
    if (!g_thumb) {
        ALOGE("thumbInit: not created");
        return -1;
    }

    if (mpv_initialize(g_thumb) < 0) {
        ALOGE("thumbInit: mpv_initialize failed");
        mpv_terminate_destroy(g_thumb);
        g_thumb = NULL;
        return -2;
    }

    /* 注册 nassmb:// 协议到第二实例 */
    smb_stream_register(g_thumb);

    ALOGV("thumbInit: ok");
    return 0;
}

jni_func(void, thumbDestroy) {
    if (!g_thumb)
        return;
    mpv_terminate_destroy(g_thumb);
    g_thumb = NULL;
    g_thumb_cancel_state.reset();
    ALOGV("thumbDestroy: ok");
}

jni_func(void, thumbCancel) {
    g_thumb_cancel_state.cancel();
    mpv_handle *thumb = g_thumb;
    if (!thumb)
        return;
    const char *stop_cmd[] = {"stop", NULL};
    mpv_command_async(thumb, 0, stop_cmd);
    mpv_wakeup(thumb);
}

jni_func(jint, thumbLoadFile, jstring juri) {
    if (!g_thumb)
        return -1;

    const char *uri = env->GetStringUTFChars(juri, NULL);
    if (!uri || uri[0] == '\0') {
        if (uri) env->ReleaseStringUTFChars(juri, uri);
        return stop_and_wait_until_unloaded(g_thumb, 2000);
    }
    g_thumb_cancel_state.reset();
    if (drain_events(g_thumb) < 0)
        return -1;

    const char *args[] = {"loadfile", uri, "replace", NULL};
    uint64_t request_id = g_thumb_request_id.fetch_add(1);
    int ret = mpv_command_async(g_thumb, request_id, args);
    env->ReleaseStringUTFChars(juri, uri);

    if (ret < 0) {
        ALOGE("thumbLoadFile: command failed %d", ret);
        return ret;
    }

    /* 等待文件加载完成（10s 超时） */
    if (wait_request_and_event(
            g_thumb,
            request_id,
            MPV_EVENT_FILE_LOADED,
            10.0
        ) < 0) {
        ALOGE("thumbLoadFile: FILE_LOADED timeout");
        return -2;
    }
    if (g_thumb_cancel_state.is_canceled())
        return -2;

    ALOGV("thumbLoadFile: ok");
    return 0;
}

jni_func(jobject, thumbSeekAndGrab, jdouble tSec, jint maxWidth, jint maxHeight) {
    if (!g_thumb || maxWidth <= 0 || maxHeight <= 0)
        return NULL;
    g_thumb_cancel_state.reset();
    if (drain_events(g_thumb) < 0)
        return NULL;

    /* seek 到目标时间 */
    char tbuf[32];
    snprintf(tbuf, sizeof(tbuf), "%.3f", (double)tSec);
    const char *seek_args[] = {"seek", tbuf, "absolute+keyframes", NULL};
    uint64_t request_id = g_thumb_request_id.fetch_add(1);
    if (mpv_command_async(g_thumb, request_id, seek_args) < 0) {
        ALOGE("thumbSeekAndGrab: seek command failed");
        return NULL;
    }

    /* 等待 seek 完成（5s 超时） */
    if (wait_request_and_event(
            g_thumb,
            request_id,
            MPV_EVENT_PLAYBACK_RESTART,
            5.0
        ) < 0) {
        ALOGE("thumbSeekAndGrab: PLAYBACK_RESTART timeout");
        return NULL;
    }
    if (g_thumb_cancel_state.is_canceled())
        return NULL;

    /* screenshot-raw 抓帧 */
    mpv_node result{};
    if (run_screenshot_raw(g_thumb, &result) < 0) return NULL;

    /* 解析帧数据（复用 thumbnail.cpp 模式） */
    int w = 0, h = 0, stride = 0;
    bool format_ok = false;
    struct mpv_byte_array *data = NULL;
    do {
        if (result.format != MPV_FORMAT_NODE_MAP)
            break;
        for (int i = 0; i < result.u.list->num; i++) {
            std::string key(result.u.list->keys[i]);
            const mpv_node *val = &result.u.list->values[i];
            if (key == "w" || key == "h" || key == "stride") {
                if (val->format != MPV_FORMAT_INT64)
                    break;
                if (key == "w")
                    w = (int)val->u.int64;
                else if (key == "h")
                    h = (int)val->u.int64;
                else
                    stride = (int)val->u.int64;
            } else if (key == "format") {
                if (val->format != MPV_FORMAT_STRING)
                    break;
                format_ok = !strcmp(val->u.string, "rgba");
            } else if (key == "data") {
                if (val->format != MPV_FORMAT_BYTE_ARRAY)
                    break;
                data = val->u.ba;
            }
        }
    } while (0);

    if (!w || !h || !stride || !format_ok || !data) {
        ALOGE("thumbSeekAndGrab: frame data extraction failed");
        mpv_free_node_contents(&result);
        return NULL;
    }

    if (w <= 0 || h <= 0 || w > maxWidth || h > maxHeight || stride <= 0) {
        ALOGE("thumbSeekAndGrab: frame exceeds output box or has invalid stride");
        mpv_free_node_contents(&result);
        return NULL;
    }

    jobject bitmap_config =
        env->GetStaticObjectField(android_graphics_Bitmap_Config, android_graphics_Bitmap_Config_ARGB_8888);
    if (env->ExceptionCheck() || !bitmap_config) {
        mpv_free_node_contents(&result);
        return NULL;
    }
    jobject bitmap =
        env->CallStaticObjectMethod(android_graphics_Bitmap, android_graphics_Bitmap_createBitmapSize,
            w, h, bitmap_config);
    env->DeleteLocalRef(bitmap_config);
    if (env->ExceptionCheck() || !bitmap) {
        mpv_free_node_contents(&result);
        return NULL;
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        info.width != static_cast<uint32_t>(w) ||
        info.height != static_cast<uint32_t>(h) ||
        info.stride < static_cast<uint32_t>(w) * 4) {
        env->DeleteLocalRef(bitmap);
        mpv_free_node_contents(&result);
        return NULL;
    }

    void *pixels = NULL;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS ||
        !pixels) {
        env->DeleteLocalRef(bitmap);
        mpv_free_node_contents(&result);
        return NULL;
    }

    bool copied = thumbnail::copy_rgba_rows(
        reinterpret_cast<uint8_t*>(pixels),
        static_cast<size_t>(info.stride) * static_cast<size_t>(info.height),
        info.stride,
        reinterpret_cast<const uint8_t*>(data->data),
        data->size,
        stride,
        w,
        h);
    int unlock_ret = AndroidBitmap_unlockPixels(env, bitmap);
    mpv_free_node_contents(&result);
    if (!copied || unlock_ret != ANDROID_BITMAP_RESULT_SUCCESS || env->ExceptionCheck()) {
        env->DeleteLocalRef(bitmap);
        return NULL;
    }

    ALOGV("thumbSeekAndGrab: ok t=%.1f %dx%d", (double)tSec, w, h);
    return bitmap;
}

#ifdef NASPLAYER_HOST_TEST
extern "C" int thumbnail_host_test_wait_request_and_event(
        mpv_handle *h,
        unsigned long long request_id,
        mpv_event_id target_event,
        double timeout_sec) {
    return wait_request_and_event(h, request_id, target_event, timeout_sec);
}

extern "C" void thumbnail_host_test_set_handle(mpv_handle *h) {
    g_thumb = h;
}

extern "C" void thumbnail_host_test_reset_cancel(void) {
    g_thumb_cancel_state.reset();
}

extern "C" int thumbnail_host_test_run_screenshot_raw(mpv_handle *h) {
    mpv_node result{};
    const int ret = run_screenshot_raw(h, &result);
    if (ret == 0) mpv_free_node_contents(&result);
    return ret;
}

extern "C" int thumbnail_host_test_stop_and_wait(mpv_handle *handle, int timeout_ms) {
    return stop_and_wait_until_unloaded(handle, timeout_ms);
}

extern "C" int thumbnail_host_test_is_canceled(void) {
    return g_thumb_cancel_state.is_canceled() ? 1 : 0;
}
#endif
