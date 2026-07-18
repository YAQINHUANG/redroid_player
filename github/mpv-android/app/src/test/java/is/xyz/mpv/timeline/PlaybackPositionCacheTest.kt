package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.Utils
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 播放位置必须以 Double 保留小数秒，供时间线游标使用。
 *
 * Task 3：观察 time-pos/full → PlaybackStateCache.positionFullSec
 */
class PlaybackPositionCacheTest {

    @Test
    fun timePosFull_preservesFractionalSeconds() {
        val cache = Utils.PlaybackStateCache()
        cache.update("time-pos/full", 12.75)
        assertEquals(12.75, cache.positionFullSec!!, 0.0)
        // 旧整数秒字段仅供不支持小数的 UI，不得反向污染 Double
        assertEquals(12, cache.positionSec)
    }

    @Test
    fun integerTimePos_doesNotWipeFractionalFieldWhenUnset() {
        val cache = Utils.PlaybackStateCache()
        cache.update("time-pos/full", 12.75)
        cache.update("time-pos", 12L)
        // INT64 time-pos 更新毫秒位置，但 positionFullSec 仍应以 full 为准直到下次 full 事件
        assertEquals(12.75, cache.positionFullSec!!, 0.0)
    }
}
