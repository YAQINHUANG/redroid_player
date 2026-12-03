package `is`.xyz.mpv.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * TimelineSeekCoordinator 单元测试：验证最新目标优先、松手/取消只输出一次 Exact。
 *
 * 设计依据：docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md
 */
class TimelineSeekCoordinatorTest {

    // Task 1 Step 1：拖动期间新目标只覆盖待处理目标，不累积命令
    @Test
    fun movingWhileFastSeekRuns_replacesPendingTarget() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(10.0)
        // 第一次 move：无执行中的 fast seek，立即输出 Fast
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.move(20.0))
        // fast seek 在执行：后续 move 只覆盖待处理目标，返回 null
        assertNull(coordinator.move(30.0))
        assertNull(coordinator.move(40.0))
        // 当前 fast seek 完成：有待处理目标则继续 Fast（最新 40）
        assertEquals(TimelineSeekAction.Fast(40.0), coordinator.onFastSeekFinished())
    }

    // Task 1 Step 3：松手时 fast seek 在执行，丢弃待处理目标，等待完成后只输出一次 Exact(最终目标)
    @Test
    fun endWhileFastSeekRuns_discardsPendingAndThenSeeksExactFinalTarget() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(0.0)
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.move(20.0))
        assertNull(coordinator.move(30.0))
        // 松手：fast seek 仍在执行，不立即输出命令
        assertNull(coordinator.end(50.0))
        // fast seek 完成：输出唯一的 Exact(松手位置, 恢复播放)
        assertEquals(
            TimelineSeekAction.Exact(50.0, restorePlayback = true),
            coordinator.onFastSeekFinished()
        )
    }

    // Task 1 Step 3：取消时 fast seek 在执行，丢弃待处理目标，等待完成后只输出一次 Exact(起点)
    @Test
    fun cancelWhileFastSeekRuns_discardsPendingAndThenSeeksExactStartTarget() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(10.0)
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.move(20.0))
        assertNull(coordinator.move(30.0))
        // 取消：fast seek 仍在执行，不立即输出命令
        assertNull(coordinator.cancel())
        // fast seek 完成：输出唯一的 Exact(起点, 恢复播放)
        assertEquals(
            TimelineSeekAction.Exact(10.0, restorePlayback = true, cancelled = true),
            coordinator.onFastSeekFinished()
        )
    }

    @Test
    fun abortForDensityGesture_dropsInFlightFastWithoutExactAndAllowsNewScrub() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(10.0)
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.move(20.0))

        coordinator.abortForDensityGesture()

        assertEquals(false, coordinator.scrubbingActive)
        assertNull(coordinator.onFastSeekFinished())
        coordinator.begin(30.0)
        assertEquals(TimelineSeekAction.Fast(40.0), coordinator.move(40.0))
    }

    // Task 1 Step 3：松手时无执行中的 fast seek，立即输出 Exact
    @Test
    fun endWithoutFastSeek_startsExactSeekImmediately() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(50.0)
        // 未触发任何 move，无 fast seek 在执行
        assertEquals(
            TimelineSeekAction.Exact(50.0, restorePlayback = true),
            coordinator.end(50.0)
        )
    }

    // 补充：非 SCRUBBING 阶段的 move 应被忽略，避免越权派发命令
    @Test
    fun move_beforeBegin_isIgnored() {
        val coordinator = TimelineSeekCoordinator()
        assertNull(coordinator.move(5.0))
    }

    // 补充：onFastSeekFinished 在无执行命令时返回 null，避免误发 Exact
    @Test
    fun onFastSeekFinished_withoutInFlight_returnsNull() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(10.0)
        assertNull(coordinator.onFastSeekFinished())
    }

    // 补充：fast seek 完成且无待处理目标时返回 null，进入静默等待下一次 move
    @Test
    fun onFastSeekFinished_noPending_returnsNullAndAllowsNextFast() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(10.0)
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.move(20.0))
        assertNull(coordinator.onFastSeekFinished())
        // 下一帧 move：无执行中的 fast seek，可继续 Fast
        assertEquals(TimelineSeekAction.Fast(30.0), coordinator.move(30.0))
    }

    @Test
    fun moveAtSameClampedTarget_doesNotDispatchDuplicateFastSeek() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(10.0)
        assertEquals(TimelineSeekAction.Fast(100.0), coordinator.move(100.0))
        assertNull(coordinator.onFastSeekFinished())

        // 拖到媒体边界后，后续 MOVE 仍可能持续产生同一个 100.0 目标。
        assertNull(coordinator.move(100.0))
    }

    @Test
    fun previewInterval_keepsOnlyLatestTargetUntilHalfSecondHasElapsed() {
        var nowMs = 0L
        val coordinator = TimelineSeekCoordinator(
            previewIntervalMs = 500L,
            nowMs = { nowMs }
        )
        coordinator.begin(0.0)
        assertEquals(TimelineSeekAction.Fast(10.0), coordinator.move(10.0))

        nowMs = 80L
        assertNull(coordinator.move(20.0))
        assertNull(coordinator.onFastSeekFinished())

        nowMs = 499L
        assertNull(coordinator.onPreviewIntervalElapsed())
        nowMs = 500L
        assertEquals(TimelineSeekAction.Fast(20.0), coordinator.onPreviewIntervalElapsed())
    }

    // 补充：松手后重复调用 end/cancel 不再输出命令
    @Test
    fun end_afterEnd_isIgnored() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(0.0)
        coordinator.end(50.0)
        assertNull(coordinator.end(60.0))
        assertNull(coordinator.cancel())
    }

    @Test
    fun exactSeek_blocksNewScrubUntilItsPositionIsConfirmed() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(0.0)
        assertEquals(
            TimelineSeekAction.Exact(50.0, restorePlayback = true),
            coordinator.end(50.0)
        )

        // Exact 尚未确认时，不能覆盖上一轮的起点与恢复状态。
        assertEquals(true, coordinator.scrubbingActive)
        coordinator.begin(100.0)
        assertNull(coordinator.move(120.0))

        coordinator.onExactSeekFinished(keepTarget = true)
        coordinator.begin(100.0)
        assertEquals(TimelineSeekAction.Fast(120.0), coordinator.move(120.0))
    }

    // 补充：Exact 结束后可开始新一轮拖动
    @Test
    fun exactSeekFinished_resetsForNewScrub() {
        val coordinator = TimelineSeekCoordinator()
        coordinator.begin(0.0)
        coordinator.move(20.0)
        coordinator.end(50.0)
        coordinator.onExactSeekFinished(keepTarget = true)
        // 新一轮拖动应能正常输出 Fast
        coordinator.begin(100.0)
        assertEquals(TimelineSeekAction.Fast(120.0), coordinator.move(120.0))
    }
}
