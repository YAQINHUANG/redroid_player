#include "thumbnail_cancel_state.h"

#include <assert.h>
#include <atomic>
#include <thread>

int main() {
    thumbnail::CancelState state;
    assert(!state.is_canceled());

    std::atomic<bool> observed{false};
    std::thread waiter([&]() {
        while (!state.is_canceled()) {
        }
        observed.store(true, std::memory_order_release);
    });

    state.cancel();
    waiter.join();
    assert(observed.load(std::memory_order_acquire));

    state.reset();
    assert(!state.is_canceled());
    return 0;
}
