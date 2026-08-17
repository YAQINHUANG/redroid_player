#include "smb_stream.h"

#include <atomic>
#include <cassert>
#include <chrono>
#include <iostream>
#include <thread>

extern "C" int mpv_stream_cb_add_ro(
        mpv_handle *, const char *, void *, mpv_stream_cb_open_ro_fn) {
    return 0;
}

namespace {

void require(bool condition, const char *message) {
    if (!condition) {
        std::cerr << "FAIL: " << message << std::endl;
        std::abort();
    }
}

void wait_for_invalidation_probe() {
    for (int attempt = 0; attempt < 200; ++attempt) {
        if (smb_host_test_invalidation_probe_entered()) return;
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    require(false, "changed config did not enter session invalidation");
}

}  // namespace

int main() {
    smb_clear_roots();
    require(smb_add_root(91, "old-host", 445, "user", "pass", "share", "media") == 0,
            "initial root configuration succeeds");

    unsigned long long first_generation = 0;
    require(smb_host_test_get_root_generation(91, &first_generation) == 0,
            "initial generation is observable");
    require(smb_host_test_prepare_session(91) == 0,
            "old session can be prepared for the in-flight harness");

    SmbHostTestSessionSnapshot snapshot{};
    require(smb_host_test_get_session_snapshot(91, &snapshot) == 0 &&
                snapshot.session_exists && snapshot.connected && snapshot.has_context &&
                snapshot.session_generation == first_generation,
            "prepared session owns the initial generation");

    smb_host_test_reset_invalidation_probe();
    require(smb_add_root(91, "old-host", 445, "user", "pass", "share", "media") == 0,
            "same configuration succeeds");
    unsigned long long same_generation = 0;
    require(smb_host_test_get_root_generation(91, &same_generation) == 0 &&
                same_generation == first_generation,
            "same configuration keeps generation");
    require(!smb_host_test_invalidation_probe_entered(),
            "same configuration does not invalidate session");

    require(smb_host_test_lock_session(91) == 0,
            "in-flight session lock can be held");
    smb_host_test_reset_invalidation_probe();
    std::atomic<bool> apply_started(false);
    std::atomic<bool> apply_finished(false);
    int apply_result = -1;
    std::thread apply([&]() {
        apply_started.store(true, std::memory_order_release);
        apply_result = smb_add_root(
            91, "new-host", 445, "user", "pass", "share", "media");
        apply_finished.store(true, std::memory_order_release);
    });

    while (!apply_started.load(std::memory_order_acquire)) {
        std::this_thread::yield();
    }
    wait_for_invalidation_probe();
    std::this_thread::sleep_for(std::chrono::milliseconds(10));
    require(!apply_finished.load(std::memory_order_acquire),
            "changed configuration waits for in-flight session quiescence");

    require(smb_host_test_unlock_session(91) == 0,
            "in-flight session lock can be released");
    apply.join();
    require(apply_result == 0, "changed configuration succeeds after quiescence");

    unsigned long long changed_generation = 0;
    require(smb_host_test_get_root_generation(91, &changed_generation) == 0 &&
                changed_generation > first_generation,
            "changed configuration advances generation");
    require(smb_host_test_get_session_snapshot(91, &snapshot) == 0 &&
                snapshot.session_exists && !snapshot.connected && !snapshot.has_context &&
                snapshot.session_generation == changed_generation,
            "changed configuration drops old session and records new generation");

    smb_clear_roots();
    return 0;
}
