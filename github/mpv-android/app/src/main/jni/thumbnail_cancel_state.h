#ifndef MPV_ANDROID_THUMBNAIL_CANCEL_STATE_H
#define MPV_ANDROID_THUMBNAIL_CANCEL_STATE_H

#include <atomic>

namespace thumbnail {

class CancelState final {
public:
    void reset() {
        canceled_.store(false, std::memory_order_release);
    }

    void cancel() {
        canceled_.store(true, std::memory_order_release);
    }

    bool is_canceled() const {
        return canceled_.load(std::memory_order_acquire);
    }

private:
    std::atomic<bool> canceled_{false};
};

}  // 命名空间 thumbnail

#endif
