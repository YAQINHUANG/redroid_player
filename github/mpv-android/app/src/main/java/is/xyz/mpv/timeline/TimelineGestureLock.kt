package `is`.xyz.mpv.timeline

enum class GestureLockOwner {
    NONE, VIDEO, TIMELINE, SEEKBAR
}

/**
 * 手势区互斥：进入一手势锁到抬指；TIMELINE/SEEKBAR 时屏蔽视频区横滑 Seek。
 */
class TimelineGestureLock {
    var owner: GestureLockOwner = GestureLockOwner.NONE
        private set

    fun tryAcquire(who: GestureLockOwner): Boolean {
        if (who == GestureLockOwner.NONE) return false
        if (owner == GestureLockOwner.NONE || owner == who) {
            owner = who
            return true
        }
        return false
    }

    fun release(who: GestureLockOwner) {
        if (owner == who) {
            owner = GestureLockOwner.NONE
        }
    }

    fun allowsVideoGestures(): Boolean =
        owner == GestureLockOwner.NONE || owner == GestureLockOwner.VIDEO

    fun allowsSeekBar(): Boolean =
        owner == GestureLockOwner.NONE || owner == GestureLockOwner.SEEKBAR

    fun allowsTimeline(): Boolean =
        owner == GestureLockOwner.NONE || owner == GestureLockOwner.TIMELINE
}
