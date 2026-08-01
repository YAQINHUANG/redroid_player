package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCheckpointControllerTest {
    @Test
    fun `有效历史只输出一次精确续播`() {
        val controller = PlaybackCheckpointController()
        val generation = controller.startMedia("nassmb://smb/r1/a.mkv", startedAtMs = 0L)

        val first = controller.onLoaded(generation, savedPositionMs = 60_000L, durationMs = 200_000L)
        val second = controller.onLoaded(generation, savedPositionMs = 60_000L, durationMs = 200_000L)

        assertEquals(
            PlaybackCheckpointController.Action.ResumeAt(generation, 60_000L),
            first,
        )
        assertNull(second)
    }

    @Test
    fun `播放中每5秒最多写一次且位置不变不重复写`() {
        val controller = PlaybackCheckpointController()
        val generation = controller.startMedia("nassmb://smb/r1/a.mkv", startedAtMs = 0L)

        assertNull(controller.onPosition(generation, 4_999L, 1_000L, 100_000L))
        assertEquals(
            PlaybackCheckpointController.Action.Write(generation, 1_000L, 100_000L),
            controller.onPosition(generation, 5_000L, 1_000L, 100_000L),
        )
        assertNull(controller.onPosition(generation, 9_000L, 1_000L, 100_000L))
        assertNull(controller.onPosition(generation, 10_000L, 1_000L, 100_000L))
        assertEquals(
            PlaybackCheckpointController.Action.Write(generation, 2_000L, 100_000L),
            controller.onPosition(generation, 10_000L, 2_000L, 100_000L),
        )
    }

    @Test
    fun `暂停时补写且同位置不重复`() {
        val controller = PlaybackCheckpointController()
        val generation = controller.startMedia("nassmb://smb/r1/a.mkv", startedAtMs = 0L)

        assertEquals(
            PlaybackCheckpointController.Action.Write(generation, 1_000L, 100_000L),
            controller.onPaused(generation, 1_000L, 1_000L, 100_000L),
        )
        assertNull(controller.onPaused(generation, 1_100L, 1_000L, 100_000L))
    }

    @Test
    fun `媒体代次切换后丢弃旧媒体动作`() {
        val controller = PlaybackCheckpointController()
        val oldGeneration = controller.startMedia("nassmb://smb/r1/old.mkv", startedAtMs = 0L)
        val newGeneration = controller.startMedia("nassmb://smb/r1/new.mkv", startedAtMs = 1L)

        assertNull(controller.onLoaded(oldGeneration, 60_000L, 200_000L))
        assertNull(controller.onPosition(oldGeneration, 5_000L, 5_000L, 200_000L))
        assertTrue(newGeneration > oldGeneration)
    }

    @Test
    fun `EOF输出完成动作后停止调度`() {
        val controller = PlaybackCheckpointController()
        val generation = controller.startMedia("nassmb://smb/r1/a.mkv", startedAtMs = 0L)

        assertEquals(
            PlaybackCheckpointController.Action.Completed(generation, 100_000L),
            controller.onEnded(
                generation,
                PlaybackCheckpointController.EndReason.EOF,
                positionMs = 100_000L,
                durationMs = 100_000L,
                nowMs = 1_000L,
            ),
        )
        assertNull(controller.onPosition(generation, 105_000L, 2_000L, 100_000L))
    }

    @Test
    fun `删除和销毁后不再调度`() {
        val controller = PlaybackCheckpointController()
        val generation = controller.startMedia("nassmb://smb/r1/a.mkv", startedAtMs = 0L)

        controller.onDeleteStarted(generation)
        assertNull(controller.onPosition(generation, 5_000L, 5_000L, 100_000L))

        val nextGeneration = controller.startMedia("nassmb://smb/r1/b.mkv", startedAtMs = 0L)
        controller.destroy()
        assertNull(controller.onPosition(nextGeneration, 5_000L, 5_000L, 100_000L))
    }
}
