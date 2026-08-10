package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentMediaDeleteCoordinatorTest {
    private val snapshot = CurrentMediaDeleteCoordinator.Snapshot(
        uri = "nassmb://smb/r7/Movies/a.mkv",
        positionMs = 42_000L,
        durationMs = 120_000L,
        wasPlaying = true,
    )

    @Test
    fun `确认前零副作用且重复确认只产生一次停止`() {
        val coordinator = CurrentMediaDeleteCoordinator()

        assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, coordinator.state)
        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Prepare(1L),
            coordinator.confirm(snapshot),
        )
        assertNull(coordinator.confirm(snapshot))
        assertEquals(CurrentMediaDeleteCoordinator.State.PREPARING, coordinator.state)
        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Stop(1L),
            coordinator.onPreparationCompleted(1L),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.STOPPING, coordinator.state)
    }

    @Test
    fun `删除会话期间禁止 shutdown 提前结束播放器`() {
        val coordinator = CurrentMediaDeleteCoordinator()

        assertTrue(!coordinator.shouldHoldShutdown)
        coordinator.confirm(snapshot)
        assertTrue(coordinator.shouldHoldShutdown)
    }

    @Test
    fun `准备完成前迟到END_FILE不得启动删除`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare

        assertNull(coordinator.onEndFile(prepare.sessionId, activePathReleased = true))
        assertEquals(CurrentMediaDeleteCoordinator.State.PREPARING, coordinator.state)
        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Delete(prepare.sessionId, snapshot),
            coordinator.onPreparationCompleted(prepare.sessionId),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.DELETING, coordinator.state)
    }

    @Test
    fun `迟到END_FILE后准备失败仍必须回到空闲`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare

        assertNull(coordinator.onEndFile(prepare.sessionId, activePathReleased = true))
        assertTrue(coordinator.onPreparationFailed(prepare.sessionId))
        assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, coordinator.state)
        assertNull(coordinator.onPreparationCompleted(prepare.sessionId))
    }

    @Test
    fun `END_FILE后等待活动路径释放再执行删除`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        val stop = coordinator.onPreparationCompleted(prepare.sessionId) as
            CurrentMediaDeleteCoordinator.Effect.Stop

        assertNull(coordinator.onEndFile(stop.sessionId, activePathReleased = false))
        assertEquals(CurrentMediaDeleteCoordinator.State.WAITING_FOR_RELEASE, coordinator.state)
        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Delete(stop.sessionId, snapshot),
            coordinator.onActivePathReleased(stop.sessionId),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.DELETING, coordinator.state)
        assertNull(coordinator.onEndFile(stop.sessionId, activePathReleased = true))
    }

    @Test
    fun `停止超时进入恢复并保留原播放快照`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        val stop = coordinator.onPreparationCompleted(prepare.sessionId) as
            CurrentMediaDeleteCoordinator.Effect.Stop

        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Recover(stop.sessionId, snapshot),
            coordinator.onStopTimeout(stop.sessionId),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.RECOVERING, coordinator.state)
        assertNull(coordinator.onEndFile(stop.sessionId, activePathReleased = true))
    }

    @Test
    fun `停止前准备失败必须回到空闲且拒绝迟到回调`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare

        assertTrue(coordinator.onPreparationFailed(prepare.sessionId))
        assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, coordinator.state)
        assertTrue(!coordinator.shouldHoldShutdown)
        assertNull(coordinator.onEndFile(prepare.sessionId, activePathReleased = true))
    }

    @Test
    fun `删除成功只产生一次成功结果并删除历史`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        val stop = coordinator.onPreparationCompleted(prepare.sessionId) as
            CurrentMediaDeleteCoordinator.Effect.Stop
        coordinator.onEndFile(stop.sessionId, activePathReleased = true)

        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Success(stop.sessionId, snapshot.uri),
            coordinator.onDeleteFinished(stop.sessionId, success = true),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.SUCCEEDED, coordinator.state)
        assertNull(coordinator.onDeleteFinished(stop.sessionId, success = true))
        assertTrue(coordinator.shouldSuppressHistoryWrite)
    }

    @Test
    fun `删除成功安排续播或返回后才释放删除会话`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        val stop = coordinator.onPreparationCompleted(prepare.sessionId) as
            CurrentMediaDeleteCoordinator.Effect.Stop
        coordinator.onEndFile(stop.sessionId, activePathReleased = true)
        coordinator.onDeleteFinished(stop.sessionId, success = true)

        assertTrue(coordinator.onSuccessHandled(stop.sessionId))
        assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, coordinator.state)
        assertTrue(!coordinator.shouldHoldShutdown)
        assertTrue(!coordinator.onSuccessHandled(stop.sessionId))
    }

    @Test
    fun `删除失败恢复定位完成前必须保持删除会话`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        val stop = coordinator.onPreparationCompleted(prepare.sessionId) as
            CurrentMediaDeleteCoordinator.Effect.Stop
        coordinator.onEndFile(stop.sessionId, activePathReleased = true)

        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Recover(stop.sessionId, snapshot),
            coordinator.onDeleteFinished(stop.sessionId, success = false),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.RECOVERING, coordinator.state)
        assertEquals(
            CurrentMediaDeleteCoordinator.Effect.Restore(stop.sessionId, snapshot),
            coordinator.onRecoveryLoaded(stop.sessionId),
        )
        assertEquals(CurrentMediaDeleteCoordinator.State.RESTORING, coordinator.state)
        assertTrue(coordinator.shouldHoldShutdown)
        assertTrue(coordinator.shouldSuppressHistoryWrite)
        assertTrue(coordinator.onRecoveryRestored(stop.sessionId))
        assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, coordinator.state)
        assertTrue(!coordinator.shouldSuppressHistoryWrite)
    }

    @Test
    fun `恢复加载失败后回到空闲状态`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        val stop = coordinator.onPreparationCompleted(prepare.sessionId) as
            CurrentMediaDeleteCoordinator.Effect.Stop
        coordinator.onEndFile(stop.sessionId, activePathReleased = true)
        coordinator.onDeleteFinished(stop.sessionId, success = false)

        assertTrue(coordinator.onRecoveryFailed(stop.sessionId))
        assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, coordinator.state)
    }

    @Test
    fun `销毁和迟到回调均无副作用`() {
        val coordinator = CurrentMediaDeleteCoordinator()
        val prepare = coordinator.confirm(snapshot) as CurrentMediaDeleteCoordinator.Effect.Prepare
        coordinator.destroy()

        assertEquals(CurrentMediaDeleteCoordinator.State.DESTROYED, coordinator.state)
        assertNull(coordinator.onEndFile(prepare.sessionId, activePathReleased = true))
        assertNull(coordinator.onStopTimeout(prepare.sessionId))
        assertNull(coordinator.onDeleteFinished(prepare.sessionId, success = true))
    }
}
