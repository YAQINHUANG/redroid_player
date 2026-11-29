#include "smb_stream.h"

#include <ctime>
#include <jni.h>
#include <smb2/smb2.h>
#include <smb2/libsmb2.h>
#include <mpv/client.h>

#include <atomic>
#include <cassert>
#include <chrono>
#include <condition_variable>
#include <cstring>
#include <iostream>
#include <mutex>
#include <thread>

extern "C" {
int thumbnail_host_test_wait_request_and_event(
        mpv_handle *, unsigned long long, mpv_event_id, double);
void thumbnail_host_test_set_handle(mpv_handle *);
void thumbnail_host_test_reset_cancel(void);
int thumbnail_host_test_run_screenshot_raw(mpv_handle *);
int thumbnail_host_test_is_canceled(void);
int thumbnail_host_test_stop_and_wait(mpv_handle *, int timeout_ms);
void Java_is_xyz_mpv_MPVLib_thumbCancel(JNIEnv *, jobject);
}

namespace {

struct FakeMpv {
    std::mutex mutex;
    std::condition_variable condition;
    mpv_event event{};
    bool wake_requested = false;
    bool screenshot_started = false;
    int stop_result = 0;
    bool idle = false;
    bool path_available = false;
};

FakeMpv *fake_mpv(mpv_handle *handle) {
    return reinterpret_cast<FakeMpv *>(handle);
}

void require(bool condition, const char *message) {
    if (!condition) {
        std::cerr << "FAIL: " << message << std::endl;
        std::abort();
    }
}

}  // namespace

extern "C" mpv_event *mpv_wait_event(mpv_handle *handle, double timeout) {
    FakeMpv *fake = fake_mpv(handle);
    std::unique_lock<std::mutex> lock(fake->mutex);
    fake->condition.wait_for(
        lock,
        std::chrono::milliseconds(static_cast<int>(timeout * 1000.0)),
        [&]() { return fake->wake_requested; });
    fake->wake_requested = false;
    fake->event = {};
    fake->event.event_id = MPV_EVENT_NONE;
    return &fake->event;
}

extern "C" void mpv_wakeup(mpv_handle *handle) {
    FakeMpv *fake = fake_mpv(handle);
    {
        std::lock_guard<std::mutex> lock(fake->mutex);
        fake->wake_requested = true;
    }
    fake->condition.notify_all();
}

extern "C" int mpv_command_async(
        mpv_handle *handle, uint64_t, const char **args) {
    if (args && args[0] && std::strcmp(args[0], "stop") == 0) {
        smb_host_test_cancel_read();
    }
    mpv_wakeup(handle);
    return 0;
}

extern "C" int mpv_command(mpv_handle *handle, const char **args) {
    require(args && std::strcmp(args[0], "stop") == 0, "release sends stop");
    return fake_mpv(handle)->stop_result;
}

extern "C" int mpv_get_property(
        mpv_handle *handle, const char *name, mpv_format format, void *out) {
    FakeMpv *fake = fake_mpv(handle);
    if (std::strcmp(name, "idle-active") == 0 && format == MPV_FORMAT_FLAG) {
        *static_cast<int *>(out) = fake->idle;
        return 0;
    }
    if (std::strcmp(name, "path") == 0 && format == MPV_FORMAT_STRING) {
        if (!fake->path_available)
            return MPV_ERROR_PROPERTY_UNAVAILABLE;
        *static_cast<char **>(out) = strdup("/synthetic/loaded.mkv");
        return 0;
    }
    return MPV_ERROR_PROPERTY_NOT_FOUND;
}

extern "C" void mpv_free(void *value) { std::free(value); }

extern "C" int mpv_command_node(
        mpv_handle *handle, mpv_node *, mpv_node *) {
    FakeMpv *fake = fake_mpv(handle);
    {
        std::lock_guard<std::mutex> lock(fake->mutex);
        fake->screenshot_started = true;
    }
    fake->condition.notify_all();
    require(smb_host_test_start_blocking_read() == 0,
            "screenshot command starts the actual SMB read harness");
    require(smb_host_test_wait_read_started(1000) == 0,
            "SMB read enters while screenshot-raw is synchronous");
    require(smb_host_test_wait_read_finished(3000) == 0,
            "SMB read reaches quiescence after cancel");
    return MPV_ERROR_GENERIC;
}

extern "C" void mpv_free_node_contents(mpv_node *) {}

extern "C" int __wrap_smb2_pread(
        struct smb2_context *context, struct smb2fh *handle, uint8_t *buffer,
        uint32_t count, uint64_t offset) {
    return smb_host_test_fake_pread(context, handle, buffer, count, offset);
}

extern "C" const char *__wrap_smb2_get_error(struct smb2_context *) {
    return "host cancellation";
}

int main() {
    FakeMpv fake;
    mpv_handle *handle = reinterpret_cast<mpv_handle *>(&fake);
    thumbnail_host_test_set_handle(handle);

    thumbnail_host_test_reset_cancel();
    std::atomic<int> event_wait_result(-99);
    std::thread event_waiter([&]() {
        event_wait_result.store(
            thumbnail_host_test_wait_request_and_event(
                handle, 11, MPV_EVENT_PLAYBACK_RESTART, 5.0),
            std::memory_order_release);
    });
    std::this_thread::sleep_for(std::chrono::milliseconds(25));
    Java_is_xyz_mpv_MPVLib_thumbCancel(nullptr, nullptr);
    event_waiter.join();
    require(event_wait_result.load(std::memory_order_acquire) == -2,
            "cancel interrupts the real mpv_wait_event loop");

    thumbnail_host_test_reset_cancel();
    std::atomic<int> screenshot_result(-99);
    std::thread screenshot([&]() {
        screenshot_result.store(
            thumbnail_host_test_run_screenshot_raw(handle),
            std::memory_order_release);
    });
    {
        std::unique_lock<std::mutex> lock(fake.mutex);
        require(fake.condition.wait_for(
                    lock, std::chrono::seconds(1),
                    [&]() { return fake.screenshot_started; }),
                "real screenshot-raw command is entered");
    }
    require(smb_host_test_wait_read_started(1000) == 0,
            "SMB read is in flight during screenshot-raw");
    Java_is_xyz_mpv_MPVLib_thumbCancel(nullptr, nullptr);
    require(smb_host_test_wait_read_finished(3000) == 0,
            "cancel causes the in-flight SMB read to finish");
    screenshot.join();

    require(screenshot_result.load(std::memory_order_acquire) < 0,
            "canceled screenshot-raw does not return a frame");
    require(smb_host_test_read_result() < 0,
            "canceled SMB read returns an error to the native caller");
    require(smb_host_test_read_quiescent() == 1,
            "SMB read is quiescent before the host acknowledgement");
    require(thumbnail_host_test_is_canceled() == 1,
            "headless cancel state remains observable until the next request");
    smb_host_test_release_read();

    fake.idle = true;
    fake.path_available = false;
    fake.stop_result = MPV_ERROR_COMMAND;
    require(thumbnail_host_test_stop_and_wait(handle, 10) == MPV_ERROR_COMMAND,
            "a failed stop command is never reported as quiescence");

    fake.stop_result = 0;
    fake.path_available = true;
    require(thumbnail_host_test_stop_and_wait(handle, 30) < 0,
            "idle state does not acknowledge quiescence while a file is still unloading");

    fake.path_available = false;
    require(thumbnail_host_test_stop_and_wait(handle, 10) == 0,
            "successful stop with no active file confirms quiescence");
    std::cout << "PASS stop command error, delayed unload, confirmed unload" << std::endl;

    return 0;
}
