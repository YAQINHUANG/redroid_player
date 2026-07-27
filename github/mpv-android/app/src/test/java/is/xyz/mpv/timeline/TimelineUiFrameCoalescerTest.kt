package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 同一显示帧内多次 UI 刷新请求只执行一次。
 * Task 3：rebindViews / refreshSlots / 缩放密度变更按帧合并。
 */
class TimelineUiFrameCoalescerTest {

    @Test
    fun multipleSchedule_runsActionOncePerFlush() {
        val posted = ArrayDeque<Runnable>()
        val coalescer = TimelineUiFrameCoalescer { posted.addLast(it) }
        var runs = 0
        coalescer.schedule { runs++ }
        coalescer.schedule { runs++ }
        coalescer.schedule { runs++ }
        assertEquals(1, posted.size)
        assertEquals(0, runs)
        posted.removeFirst().run()
        assertEquals(1, runs)
    }

    @Test
    fun cancel_dropsAlreadyPostedAction() {
        val posted = ArrayDeque<Runnable>()
        val coalescer = TimelineUiFrameCoalescer { posted.addLast(it) }
        var runs = 0
        coalescer.schedule { runs++ }

        coalescer.cancel()
        posted.removeFirst().run()

        assertEquals(0, runs)
    }
}
