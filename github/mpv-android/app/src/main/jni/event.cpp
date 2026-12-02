#include <jni.h>

#include <mpv/client.h>

#include "event.h"
#include "globals.h"
#include "jni_utils.h"
#include "log.h"

static void sendPropertyUpdateToJava(JNIEnv *env, mpv_event_property *prop)
{
    jstring jprop = env->NewStringUTF(prop->name);
    jstring jvalue = NULL;
    switch (prop->format) {
    case MPV_FORMAT_NONE:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_S, jprop);
        break;
    case MPV_FORMAT_FLAG:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_Sb, jprop,
            (jboolean) (*(int*)prop->data != 0));
        break;
    case MPV_FORMAT_INT64:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_Sl, jprop,
            (jlong) *(int64_t*)prop->data);
        break;
    case MPV_FORMAT_DOUBLE:
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_Sd, jprop,
            (jdouble) *(double*)prop->data);
        break;
    case MPV_FORMAT_STRING:
        jvalue = env->NewStringUTF(*(const char**)prop->data);
        env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventProperty_SS, jprop, jvalue);
        break;
    default:
        ALOGV("sendPropertyUpdateToJava: Unknown property update format received in callback: %d!", prop->format);
        break;
    }
    if (jprop)
        env->DeleteLocalRef(jprop);
    if (jvalue)
        env->DeleteLocalRef(jvalue);
}

static void sendEventToJava(JNIEnv *env, int event)
{
    env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_event, event);
}

static void sendLogMessageToJava(JNIEnv *env, mpv_event_log_message *msg)
{
    // filter the most obvious cases of invalid utf-8, since Java would choke on it
    const auto invalid_utf8 = [] (unsigned char c) {
        return c == 0xc0 || c == 0xc1 || c >= 0xf5;
    };
    for (int i = 0; msg->text[i]; i++) {
        if (invalid_utf8(static_cast<unsigned char>(msg->text[i])))
            return;
    }

    jstring jprefix = env->NewStringUTF(msg->prefix);
    jstring jtext = env->NewStringUTF(msg->text);

    env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_logMessage_SiS,
        jprefix, (jint) msg->log_level, jtext);

    if (jprefix)
        env->DeleteLocalRef(jprefix);
    if (jtext)
        env->DeleteLocalRef(jtext);
}

void *event_thread(void *arg)
{
    const auto context = *static_cast<const MpvEventContext *>(arg);
    JNIEnv *env = NULL;
    acquire_jni_env(g_vm, &env);
    if (!env)
        die("failed to acquire java env");

    int64_t entry_id = 0;
    uint64_t entry_epoch = 0;
    while (1) {
        mpv_event *mp_event;
        mpv_event_property *mp_property = NULL;
        mpv_event_log_message *msg = NULL;

        mp_event = mpv_wait_event(context.handle, -1.0);

        if (g_event_thread_request_exit)
            break;

        if (mp_event->event_id == MPV_EVENT_NONE)
            continue;

        switch (mp_event->event_id) {
        case MPV_EVENT_HOOK: {
            // A new file cannot become seekable until the previous guarded submission finishes.
            const auto *hook = static_cast<const mpv_event_hook *>(mp_event->data);
            std::lock_guard<std::mutex> guard(g_seek_entry_mutex);
            entry_epoch = ++g_seek_entry_epoch;
            mpv_hook_continue(context.handle, hook->id);
            break;
        }
        case MPV_EVENT_LOG_MESSAGE:
            msg = (mpv_event_log_message*)mp_event->data;
            ALOGV("[%s:%s] %s", msg->prefix, msg->level, msg->text);
            sendLogMessageToJava(env, msg);
            break;
        case MPV_EVENT_PROPERTY_CHANGE:
            mp_property = (mpv_event_property*)mp_event->data;
            sendPropertyUpdateToJava(env, mp_property);
            break;
        case MPV_EVENT_COMMAND_REPLY:
            env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventCommandReply,
                                      static_cast<jlong>(mp_event->reply_userdata),
                                      static_cast<jint>(mp_event->error));
            break;
        case MPV_EVENT_START_FILE: {
            const auto *start_file = static_cast<const mpv_event_start_file *>(mp_event->data);
            if (start_file) {
                entry_id = start_file->playlist_entry_id;
                env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventStartFile,
                                          (jlong)entry_id, (jlong)entry_epoch);
            }
            break;
        }
        case MPV_EVENT_END_FILE: {
            const auto *end_file = static_cast<const mpv_event_end_file *>(mp_event->data);
            if (end_file)
                env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventEndFile,
                                          (jlong)end_file->playlist_entry_id, (jint)end_file->reason,
                                          (jlong)end_file->playlist_insert_id,
                                          (jint)end_file->playlist_insert_num_entries);
            break;
        }
        case MPV_EVENT_QUEUE_OVERFLOW:
            entry_id = 0;
            sendEventToJava(env, mp_event->event_id);
            break;
        case MPV_EVENT_SHUTDOWN:
            env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventShutdown,
                                      (jlong)context.instance_owner_id);
            break;
        case MPV_EVENT_FILE_LOADED:
        case MPV_EVENT_SEEK:
        case MPV_EVENT_PLAYBACK_RESTART:
            // These events carry no entry in their payload. The event stream supplies the
            // most recent START_FILE ID, including a START_FILE superseded at the UI layer.
            env->CallStaticVoidMethod(mpv_MPVLib, mpv_MPVLib_eventPlaybackEntry,
                                      (jlong)entry_id, (jint)mp_event->event_id);
            break;
        default:
            ALOGV("event: %s\n", mpv_event_name(mp_event->event_id));
            sendEventToJava(env, mp_event->event_id);
            break;
        }
    }

    g_vm->DetachCurrentThread();

    return NULL;
}
