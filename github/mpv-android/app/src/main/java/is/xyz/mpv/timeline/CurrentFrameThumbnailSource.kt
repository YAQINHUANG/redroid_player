package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import `is`.xyz.mpv.MPVLib

/**
 * 抓取主播放器**当前已解码帧**；调用方必须已在 [MpvCommandGate] 线程，且不得 seek。
 * 本实现内部不再嵌套 Gate，避免单线程 Executor 死锁。
 */
fun interface CurrentFrameThumbnailSource {
    fun grabCurrentFrame(dimension: Int): Bitmap?
}

object MpvCurrentFrameThumbnailSource : CurrentFrameThumbnailSource {
    override fun grabCurrentFrame(dimension: Int): Bitmap? {
        if (TimelineController.operatingTimeline) return null
        return try {
            val fmt = MPVLib.getPropertyString("video-format")
            if (fmt.isNullOrEmpty()) null else MPVLib.grabThumbnail(dimension)
        } catch (_: Throwable) {
            null
        }
    }
}

/** 将 Idle grab 派发到后台；生产走 Gate，单测可同步执行。 */
fun interface IdleGrabDispatcher {
    fun dispatch(block: () -> Unit)
}

object MpvIdleGrabDispatcher : IdleGrabDispatcher {
    override fun dispatch(block: () -> Unit) {
        MpvCommandGate.executeForCurrentMedia(block)
    }
}

/** 暂停相邻填槽的 seek 派发；生产走 Gate，单测可同步回调 restart。 */
fun interface PausedFillSeekDispatcher {
    fun dispatchSeek(tSec: Double)
}
