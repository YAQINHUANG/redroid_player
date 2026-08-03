#include <jni.h>
#include <stdlib.h>
#include <stdio.h>
#include <time.h>
#include <locale.h>
#include <atomic>
#include <string>
#include <vector>

#include <mpv/client.h>

#include <pthread.h>

extern "C" {
    #include <libavcodec/jni.h>
}

#include "log.h"
#include "jni_utils.h"
#include "event.h"
#include "smb_stream.h"
#include "smb_error_mapping.h"
#include "smb_text_codec.h"

#define ARRAYLEN(a) (sizeof(a)/sizeof(a[0]))

static jstring new_string_from_utf8(JNIEnv *env, const char *text) {
    if (!env || !text) return nullptr;
    std::vector<uint16_t> utf16;
    if (!smb_utf8_to_utf16(text, utf16)) return nullptr;
    return env->NewString(
        reinterpret_cast<const jchar *>(utf16.data()),
        static_cast<jsize>(utf16.size())
    );
}

/* GetStringUTFChars 返回 modified UTF-8；SMB/MPV 输入必须是标准 UTF-8。 */
static bool jstring_to_utf8(JNIEnv *env, jstring value, std::string &out) {
    out.clear();
    if (!value) return true;

    const jsize length = env->GetStringLength(value);
    const jchar *chars = env->GetStringChars(value, NULL);
    if (!chars) return false;
    const bool valid = smb_utf16_to_utf8(
        reinterpret_cast<const uint16_t *>(chars),
        static_cast<size_t>(length),
        out
    );
    env->ReleaseStringChars(value, chars);
    return valid;
}

static jstring smb_error_result(JNIEnv *env, int error_code) {
    char json[48];
    snprintf(json, sizeof(json), "{\"errorCode\":%d}", error_code);
    return new_string_from_utf8(env, json);
}

extern "C" {
    jni_func(void, create, jobject appctx);
    jni_func(void, init);
    jni_func(void, destroy);

    jni_func(void, command, jobjectArray jarray);
    jni_func(void, smbSetConfig, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare);
    jni_func(jboolean, smbTestConnection, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare);
    jni_func(jstring, smbGetLastError);
    /* V1 多根管理 + 目录枚举 + B7 防护 */
    jni_func(jint, smbAddRoot, jlong jrootId, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare, jstring jsubpath);
    jni_func(void, smbRemoveRoot, jlong jrootId);
    jni_func(jstring, smbListDir, jlong jrootId, jstring jpath);
    jni_func(jstring, smbStat, jlong jrootId, jstring jpath);
    jni_func(jstring, smbSha256, jlong jrootId, jstring jpath);
    jni_func(jstring, smbGetActivePlayPath);
    jni_func(void, smbSetActivePlayPath, jlong jownerId, jstring juri);
    /* V1 文件操作 */
    jni_func(jint, smbRename, jlong jrootId, jstring joldPath, jstring jnewPath);
    jni_func(jint, smbUnlink, jlong jrootId, jstring jpath);
    jni_func(jint, smbRmdir, jlong jrootId, jstring jpath);
    jni_func(jint, smbMkdir, jlong jrootId, jstring jpath);
    jni_func(jint, smbMoveToTrash, jlong jrootId, jstring jpath, jstring jtrashRelPath);
    jni_func(jint, smbRestoreFromTrash, jlong jrootId, jstring jtrashPath, jstring jorigPath);
    jni_func(jint, smbPurgeFromTrash, jlong jrootId, jstring jtrashPath);
    jni_func(jint, smbVerifyTrash, jlong jrootId, jstring jtrashRelPath);
    /* V1.5 文件复制 */
    jni_func(jstring, smbCopyFileResult, jlong jsrcRootId, jstring jsrcPath, jlong jdstRootId, jstring jdstPath, jint joverwrite, jlong jcopyToken);
    jni_func(void, smbCancelCopy, jlong jcopyToken);
    jni_func(jlong, smbGetCopyProgress);
    jni_func(jlong, smbGetCopyTotal);
};

JavaVM *g_vm;
mpv_handle *g_mpv;
std::atomic<bool> g_event_thread_request_exit(false);

static pthread_t event_thread_id;

static void prepare_environment(JNIEnv *env, jobject appctx) {
    setlocale(LC_NUMERIC, "C");

    if (!env->GetJavaVM(&g_vm) && g_vm)
        av_jni_set_java_vm(g_vm, NULL);

    jobject global_appctx = env->NewGlobalRef(appctx);
    if (global_appctx)
        av_jni_set_android_app_ctx(global_appctx, NULL);

    init_methods_cache(env);

    /* R0-8: 设置 LIBVA_DRIVERS_PATH 供 libva 查找 iHD_drv_video.so */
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
                setenv("LIBVA_DRIVERS_PATH", native_lib_dir, 1);
                setenv("LIBVA_DRIVER_NAME", "iHD", 1);
                ALOGV("prepare_environment: LIBVA_DRIVERS_PATH=%s", native_lib_dir);
                env->ReleaseStringUTFChars(native_lib_dir_str, native_lib_dir);
            }
        }
    }
}

jni_func(void, create, jobject appctx) {
    prepare_environment(env, appctx);

    if (g_mpv)
        die("mpv is already initialized");

    g_mpv = mpv_create();
    if (!g_mpv)
        die("context init failed");

    // use terminal log level but request verbose messages
    // this way --msg-level can be used to adjust later
    mpv_request_log_messages(g_mpv, "terminal-default");
    mpv_set_option_string(g_mpv, "msg-level", "all=v");
}

jni_func(void, init) {
    if (!g_mpv)
        die("mpv is not created");

    if (mpv_initialize(g_mpv) < 0)
        die("mpv init failed");

    smb_stream_register(g_mpv);

    g_event_thread_request_exit = false;
    if (pthread_create(&event_thread_id, NULL, event_thread, NULL) != 0)
        die("thread create failed");
    pthread_setname_np(event_thread_id, "event_thread");
}

jni_func(void, destroy) {
    if (!g_mpv) {
        ALOGV("mpv destroy called but it's already destroyed");
        return;
    }

    // poke event thread and wait for it to exit
    g_event_thread_request_exit = true;
    mpv_wakeup(g_mpv);
    pthread_join(event_thread_id, NULL);

    mpv_terminate_destroy(g_mpv);
    g_mpv = NULL;
}

jni_func(void, command, jobjectArray jarray) {
    CHECK_MPV_INIT();

    const char *arguments[128] = {0};
    int len = env->GetArrayLength(jarray);
    if (len >= ARRAYLEN(arguments))
        die("too many command arguments");

    std::vector<std::string> argument_storage(static_cast<size_t>(len));

    for (int i = 0; i < len; ++i) {
        jstring value = (jstring)env->GetObjectArrayElement(jarray, i);
        if (!value || !jstring_to_utf8(env, value, argument_storage[i])) {
            if (value) env->DeleteLocalRef(value);
            return;
        }
        arguments[i] = argument_storage[i].c_str();
        env->DeleteLocalRef(value);
    }

    mpv_command(g_mpv, arguments);
}

jni_func(void, smbSetConfig, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare) {
    std::string host_utf8;
    std::string user_utf8;
    std::string pass_utf8;
    std::string share_utf8;
    if (!jstring_to_utf8(env, jhost, host_utf8) ||
        !jstring_to_utf8(env, juser, user_utf8) ||
        !jstring_to_utf8(env, jpass, pass_utf8) ||
        !jstring_to_utf8(env, jshare, share_utf8)) {
        return;
    }
    const char *host = jhost ? host_utf8.c_str() : NULL;
    int port = jport;
    const char *user = juser ? user_utf8.c_str() : NULL;
    const char *pass = jpass ? pass_utf8.c_str() : NULL;
    const char *share = jshare ? share_utf8.c_str() : NULL;

    smb_set_config(host, port, user, pass, share);
}

jni_func(jboolean, smbTestConnection, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare) {
    std::string host_utf8;
    std::string user_utf8;
    std::string pass_utf8;
    std::string share_utf8;
    if (!jstring_to_utf8(env, jhost, host_utf8) ||
        !jstring_to_utf8(env, juser, user_utf8) ||
        !jstring_to_utf8(env, jpass, pass_utf8) ||
        !jstring_to_utf8(env, jshare, share_utf8)) {
        return JNI_FALSE;
    }
    const char *host = jhost ? host_utf8.c_str() : NULL;
    int port = jport;
    const char *user = juser ? user_utf8.c_str() : NULL;
    const char *pass = jpass ? pass_utf8.c_str() : NULL;
    const char *share = jshare ? share_utf8.c_str() : NULL;

    int ret = smb_test_connection(host, port, user, pass, share);

    return ret ? JNI_TRUE : JNI_FALSE;
}

jni_func(jstring, smbGetLastError) {
    const char *err = smb_get_last_error();
    if (!err || !err[0]) {
        return NULL;
    }
    return new_string_from_utf8(env, err);
}

/* ============ V1 多根管理 + 目录枚举 + B7 防护 ============ */

jni_func(jint, smbAddRoot, jlong jrootId, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare, jstring jsubpath) {
    long rootId = (long)jrootId;
    std::string host_utf8;
    std::string user_utf8;
    std::string pass_utf8;
    std::string share_utf8;
    std::string subpath_utf8;
    if (!jstring_to_utf8(env, jhost, host_utf8) ||
        !jstring_to_utf8(env, juser, user_utf8) ||
        !jstring_to_utf8(env, jpass, pass_utf8) ||
        !jstring_to_utf8(env, jshare, share_utf8) ||
        !jstring_to_utf8(env, jsubpath, subpath_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *host = jhost ? host_utf8.c_str() : NULL;
    int port = jport;
    const char *user = juser ? user_utf8.c_str() : NULL;
    const char *pass = jpass ? pass_utf8.c_str() : NULL;
    const char *share = jshare ? share_utf8.c_str() : NULL;
    const char *subpath = jsubpath ? subpath_utf8.c_str() : NULL;

    int ret = smb_add_root(rootId, host, port, user, pass, share, subpath);

    return ret;
}

jni_func(void, smbRemoveRoot, jlong jrootId) {
    long rootId = (long)jrootId;
    smb_remove_root(rootId);
}

jni_func(jstring, smbListDir, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) {
        return smb_error_result(env, SMB_ERROR_PROTOCOL);
    }
    const char *path = jpath ? path_utf8.c_str() : NULL;

    int error_code = SMB_ERROR_UNKNOWN;
    char *json = smb_list_dir(rootId, path, &error_code);

    if (!json) {
        return smb_error_result(env, error_code);
    }
    jstring result = new_string_from_utf8(env, json);
    smb_free_string(json);
    return result;
}

jni_func(jstring, smbStat, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) {
        return smb_error_result(env, SMB_ERROR_PROTOCOL);
    }
    const char *path = jpath ? path_utf8.c_str() : NULL;

    int error_code = SMB_ERROR_UNKNOWN;
    char *json = smb_stat(rootId, path, &error_code);

    if (!json) {
        return smb_error_result(env, error_code);
    }
    jstring result = new_string_from_utf8(env, json);
    smb_free_string(json);
    return result;
}

jni_func(jstring, smbSha256, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return NULL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    char *hash = smb_sha256(rootId, path);
    if (!hash) return NULL;
    jstring result = new_string_from_utf8(env, hash);
    smb_free_string(hash);
    return result;
}

jni_func(jstring, smbGetActivePlayPath) {
    const char *path = smb_get_active_play_path();
    if (!path || !path[0]) {
        return NULL;
    }
    return new_string_from_utf8(env, path);
}

jni_func(void, smbSetActivePlayPath, jlong jownerId, jstring juri) {
    std::string uri_utf8;
    if (!jstring_to_utf8(env, juri, uri_utf8)) return;
    const char *uri = juri ? uri_utf8.c_str() : NULL;
    smb_set_active_play_path((long long)jownerId, uri);
}

/* ============ V1 文件操作 JNI 桥接 ============ */

jni_func(jint, smbRename, jlong jrootId, jstring joldPath, jstring jnewPath) {
    long rootId = (long)jrootId;
    std::string old_path_utf8;
    std::string new_path_utf8;
    if (!jstring_to_utf8(env, joldPath, old_path_utf8) ||
        !jstring_to_utf8(env, jnewPath, new_path_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *oldPath = joldPath ? old_path_utf8.c_str() : NULL;
    const char *newPath = jnewPath ? new_path_utf8.c_str() : NULL;
    int ret = smb_rename(rootId, oldPath, newPath);
    return ret;
}

jni_func(jint, smbUnlink, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    int ret = smb_unlink(rootId, path);
    return ret;
}

jni_func(jint, smbRmdir, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    int ret = smb_rmdir(rootId, path);
    return ret;
}

jni_func(jint, smbMkdir, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    int ret = smb_mkdir(rootId, path);
    return ret;
}

jni_func(jint, smbMoveToTrash, jlong jrootId, jstring jpath, jstring jtrashRelPath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    std::string trash_path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8) ||
        !jstring_to_utf8(env, jtrashRelPath, trash_path_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *path = jpath ? path_utf8.c_str() : NULL;
    const char *trashRelPath = jtrashRelPath ? trash_path_utf8.c_str() : NULL;
    int ret = smb_move_to_trash(rootId, path, trashRelPath);
    return ret;
}

jni_func(jint, smbRestoreFromTrash, jlong jrootId, jstring jtrashPath, jstring jorigPath) {
    long rootId = (long)jrootId;
    std::string trash_path_utf8;
    std::string orig_path_utf8;
    if (!jstring_to_utf8(env, jtrashPath, trash_path_utf8) ||
        !jstring_to_utf8(env, jorigPath, orig_path_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *trashPath = jtrashPath ? trash_path_utf8.c_str() : NULL;
    const char *origPath = jorigPath ? orig_path_utf8.c_str() : NULL;
    int ret = smb_restore_from_trash(rootId, trashPath, origPath);
    return ret;
}

jni_func(jint, smbPurgeFromTrash, jlong jrootId, jstring jtrashPath) {
    long rootId = (long)jrootId;
    std::string trash_path_utf8;
    if (!jstring_to_utf8(env, jtrashPath, trash_path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *trashPath = jtrashPath ? trash_path_utf8.c_str() : NULL;
    int ret = smb_purge_from_trash(rootId, trashPath);
    return ret;
}

jni_func(jint, smbVerifyTrash, jlong jrootId, jstring jtrashRelPath) {
    long rootId = (long)jrootId;
    std::string trash_path_utf8;
    if (!jstring_to_utf8(env, jtrashRelPath, trash_path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *trashRelPath = jtrashRelPath ? trash_path_utf8.c_str() : NULL;
    int ret = smb_verify_trash(rootId, trashRelPath);
    return ret;
}

/* ============ V1.5 文件复制 JNI 桥接 ============ */

jni_func(jstring, smbCopyFileResult, jlong jsrcRootId, jstring jsrcPath, jlong jdstRootId, jstring jdstPath, jint joverwrite, jlong jcopyToken) {
    std::string src_path_utf8;
    std::string dst_path_utf8;
    if (!jstring_to_utf8(env, jsrcPath, src_path_utf8) ||
        !jstring_to_utf8(env, jdstPath, dst_path_utf8)) {
        return NULL;
    }
    const char *srcPath = jsrcPath ? src_path_utf8.c_str() : NULL;
    const char *dstPath = jdstPath ? dst_path_utf8.c_str() : NULL;
    char *result = smb_copy_file_result(
        (long)jsrcRootId,
        srcPath,
        (long)jdstRootId,
        dstPath,
        (int)joverwrite,
        (unsigned long long)jcopyToken
    );
    if (!result) return NULL;
    jstring ret = new_string_from_utf8(env, result);
    smb_free_string(result);
    return ret;
}

jni_func(void, smbCancelCopy, jlong jcopyToken) {
    smb_cancel_copy((unsigned long long)jcopyToken);
}

jni_func(jlong, smbGetCopyProgress) {
    return (jlong)smb_get_copy_progress();
}

jni_func(jlong, smbGetCopyTotal) {
    return (jlong)smb_get_copy_total();
}
