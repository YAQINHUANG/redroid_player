package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerDeleteWiringTest {
    private fun source(path: String): String = sequenceOf(
        File(path),
        File("app/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `播放器顶栏使用删除图标且底部五列仍存在`() {
        val layout = source("src/main/res/layout/player.xml")

        assertTrue(layout.contains("@+id/deleteBtn"))
        assertTrue(layout.contains("@drawable/ic_delete_24dp"))
        assertTrue(layout.contains("@+id/botRow5"))
        assertTrue(layout.contains("@+id/timelineMiniStrip"))
    }

    @Test
    fun `删除接线必须经过协调器和现有删除管线`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")

        assertTrue(source.contains("CurrentMediaDeleteCoordinator"))
        assertTrue(source.contains("RecycleBinManager"))
        assertTrue(source.contains("SmbRepository"))
        assertTrue(source.contains("DeletePlan"))
        assertTrue(source.contains("recycleBinManager.execute(plan)"))
        assertTrue(source.contains("EXTRA_MEDIA_DELETED"))
        assertTrue(source.contains("arrayOf(\"stop\")"))
        assertFalse(source.contains("smbUnlink"))
        assertFalse(source.contains("native.smbUnlink"))
    }

    @Test
    fun `可删除视频解析成功后必须展示顶栏以便触发删除`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val capabilityBlock = source.substringAfter("private fun refreshDeleteCapability")
            .substringBefore("private suspend fun resolveDeleteTarget")

        assertTrue(capabilityBlock.contains("showControls()"))
    }

    @Test
    fun `删除确认优先复用当前媒体已验证的删除能力`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val dialogBlock = source.substringAfter("private fun showDeleteConfirmDialog()")
            .substringBefore("private fun beginCurrentDelete")

        assertTrue(dialogBlock.contains("cachedTarget"))
        assertTrue(dialogBlock.contains("presentDeleteConfirmDialog"))
    }

    @Test
    fun `播放器SMB删除必须冻结DeletePlan并复用统一策略执行`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")

        assertTrue(source.contains("val smbDeletePlan: DeletePlan?"))
        assertTrue(source.contains("smbDeletePlan = RecycleBinManager(repo).planDelete"))
        assertTrue(source.contains("recycleBinManager.execute(plan)"))
        assertFalse(source.contains("val smbMode: TrashDeleteMode?"))
    }

    @Test
    fun `删除必须读回Native活动路径确认释放`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val endFileBlock = source.substringAfter("private fun onDeleteEndFile()")
            .substringBefore("private fun startDeleteRecovery")

        assertTrue(endFileBlock.contains("smbGetActivePlayPath()"))
        assertTrue(endFileBlock.contains("activePathReleased"))
    }

    @Test
    fun `删除成功必须使用已固定的返回目标且不得再次异步清理历史`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val successBlock = source.substringAfter("private fun completeDeleteSuccess")
            .substringBefore("private fun recordHistoryPosition")

        val targetCapture = successBlock.indexOf("val target = deleteTarget")
        val browserReturn = successBlock.indexOf("EXTRA_RETURN_TO_BROWSER")

        assertTrue(targetCapture >= 0)
        assertTrue(browserReturn >= 0)
        assertTrue(targetCapture < browserReturn)
        assertFalse(successBlock.contains("lifecycleScope.launch"))
        assertTrue(successBlock.contains("else if (target?.origin?.kind == PlaybackOrigin.Kind.SMB"))
    }

    @Test
    fun `删除会话期间END_FILE不得清空删除目标`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val endFileBlock = source.substringAfter("override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int)")
            .substringBefore("override fun event(eventId: Int)")

        assertTrue(endFileBlock.contains("if (!deleteBusy)"))
        val guardedCleanup = endFileBlock.substringAfter("if (!deleteBusy)")
        assertTrue(guardedCleanup.contains("deleteTarget = null"))
    }

    @Test
    fun `END_FILE必须先读回活动路径再清除Native保护`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val endFileBlock = source.substringAfter("override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int)")
            .substringBefore("override fun event(eventId: Int)")
        val deleteCheck = endFileBlock.indexOf("onDeleteEndFile()")
        val clearActivePath = endFileBlock.indexOf(
            "MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)"
        )

        assertTrue(deleteCheck >= 0)
        assertTrue(clearActivePath > deleteCheck)
    }

    @Test
    fun `END_FILE清除Native保护后必须唤醒等待释放的删除会话`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val endFileBlock = source.substringAfter("override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int)")
            .substringBefore("override fun event(eventId: Int)")
        val clearActivePath = endFileBlock.indexOf(
            "MPVLib.smbSetActivePlayPath(activePlaybackOwnerId, null)"
        )
        val notifyRelease = endFileBlock.indexOf(
            "deleteCoordinator.onActivePathReleased(deleteSessionId)"
        )

        assertTrue(clearActivePath >= 0)
        assertTrue(notifyRelease > clearActivePath)
    }

    @Test
    fun `删除停止前必须保持播放器存活并等待时间线媒体访问退出`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val prepareBlock = source.substringAfter("private suspend fun preparePlayerForDelete()")
            .substringBefore("private fun abortDeletePreparation")
        val stopBlock = source.substringAfter("is CurrentMediaDeleteCoordinator.Effect.Stop ->")
            .substringBefore("is CurrentMediaDeleteCoordinator.Effect.Delete ->")

        assertTrue(prepareBlock.contains("setPropertyString(\"idle\", \"yes\")"))
        assertTrue(prepareBlock.contains("quiesceMediaAccess()"))
        assertTrue(prepareBlock.contains("awaitMediaAccessQuiesced"))
        assertTrue(stopBlock.contains("executeMpvCommand"))
        assertTrue(stopBlock.contains("arrayOf(\"stop\")"))
    }

    @Test
    fun `删除期间必须禁用时间线交互且恢复后还原idle`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val busyBlock = source.substringAfter("private fun setDeleteBusy(busy: Boolean)")
            .substringBefore("private fun scheduleDeleteTimeout()")
        val restoreBlock = source.substringAfter("private fun restorePlayerAfterDelete()")
            .substringBefore("private fun scheduleDeleteTimeout()")

        assertTrue(busyBlock.contains("timelineMiniStrip.isEnabled = enabled"))
        assertTrue(busyBlock.contains("timelineDetailStrip.isEnabled = enabled"))
        assertTrue(restoreBlock.contains("setPropertyString(\"idle\", \"once\")"))
    }

    @Test
    fun `删除失败恢复完成精确定位前不得重启时间线媒体访问`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val startFileBlock = source.substringAfter("private fun startCurrentFileSession")
            .substringBefore("override fun event")
        val restoreBlock = source.substringAfter("private fun restoreDeleteSnapshot")
            .substringBefore("private fun failDeleteRecovery")

        assertTrue(startFileBlock.contains("if (!deleteBusy)"))
        assertTrue(startFileBlock.substringAfter("if (!deleteBusy)")
            .contains("timelineController?.setPlaybackUri(uri)"))
        assertTrue(restoreBlock.contains("eventUiHandler.post"))
        assertTrue(restoreBlock.substringAfter("eventUiHandler.post")
            .contains("timelineController?.setPlaybackUri(snapshot.uri)"))
        assertTrue(restoreBlock.indexOf("deleteRecoverySessionId = 0L") >
            restoreBlock.indexOf("eventUiHandler.post"))
    }

    @Test
    fun `删除失败恢复成功后必须重新启用历史检查点`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val restoreBlock = source.substringAfter("private fun restoreDeleteSnapshot")
            .substringBefore("private fun failDeleteRecovery")

        assertTrue(restoreBlock.contains("historyDeleteRequested = false"))
    }

    @Test
    fun `删除恢复FILE_LOADED必须匹配当前媒体`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val fileLoadedBlock = source.substringAfter("if (eventId == MpvEvent.MPV_EVENT_FILE_LOADED)")
            .substringBefore("postActivityUi { eventUi(eventId) }")

        val snapshotCapture = fileLoadedBlock.indexOf("val recoverySnapshot = deleteRecoverySnapshot")
        val uriCheck = fileLoadedBlock.indexOf(
            "checkpointController.currentUri(generation) != recoverySnapshot.uri",
        )
        val recoveryLoaded = fileLoadedBlock.indexOf("deleteCoordinator.onRecoveryLoaded")

        assertTrue(snapshotCapture >= 0)
        assertTrue(uriCheck > snapshotCapture)
        assertTrue(fileLoadedBlock.contains("failDeleteRecovery(deleteRecoverySessionId)"))
        assertTrue(uriCheck < recoveryLoaded)
    }

    @Test
    fun `恢复错配后必须保留当前媒体的历史查询`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val historyBlock = source.substringAfter("private fun beginHistorySession")
            .substringBefore("private fun isHistoryCurrent")
        val fileLoadedBlock = source.substringAfter("if (eventId == MpvEvent.MPV_EVENT_FILE_LOADED)")
            .substringBefore("postActivityUi { eventUi(eventId) }")
        val mismatchBlock = fileLoadedBlock
            .substringAfter("checkpointController.currentUri(generation) != recoverySnapshot.uri")
            .substringBefore("val effect = deleteCoordinator.onRecoveryLoaded")
        val failureBlock = source.substringAfter("private fun failDeleteRecovery")
            .substringBefore("private fun completeDeleteSuccess")

        assertTrue(historyBlock.contains("historyGeneration != generation"))
        assertTrue(historyBlock.contains("checkpointController.currentUri(generation) != uri"))
        assertTrue(mismatchBlock.contains("failDeleteRecovery(deleteRecoverySessionId)"))
        assertTrue(failureBlock.contains("applyHistoryResumeIfReady()"))
    }

    @Test
    fun `恢复命令和收尾必须绑定恢复媒体代次`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val restoreBlock = source.substringAfter("private fun restoreDeleteSnapshot")
            .substringBefore("private fun failDeleteRecovery")
        val commandGuard = restoreBlock.substringAfter("val restored = try {")
            .substringBefore("MPVLib.command(arrayOf(\"seek\"")
        val completionGuard = restoreBlock.substringAfter("eventUiHandler.post")
            .substringBefore("historyQueryJob?.cancel()")

        assertTrue(commandGuard.contains("historyGeneration != generation"))
        assertTrue(commandGuard.contains("checkpointController.currentUri(generation) != snapshot.uri"))
        assertTrue(completionGuard.contains("historyGeneration != generation"))
        assertTrue(completionGuard.contains("checkpointController.currentUri(generation) != snapshot.uri"))
        assertTrue(completionGuard.contains("failDeleteRecovery(effect.sessionId)"))
    }

    @Test
    fun `播放器销毁必须终止删除状态机以拒绝晚到回调`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val destroyBlock = source.substringAfter("override fun onDestroy()")
            .substringBefore("override fun onNewIntent")

        assertTrue(destroyBlock.contains("deleteCoordinator.destroy()"))
    }

    @Test
    fun `确认删除时必须重新校验目标仍是当前媒体`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val beginBlock = source.substringAfter("private fun beginCurrentDelete")
            .substringBefore("private suspend fun preparePlayerForDelete")

        val identityGuard = beginBlock.indexOf("currentFilepath != target.playbackUri")
        assertTrue(identityGuard >= 0)
        assertTrue(identityGuard < beginBlock.indexOf("deleteCoordinator.confirm(snapshot)"))
        assertTrue(beginBlock.contains("uri = target.playbackUri"))
    }

    @Test
    fun `删除准备必须先封锁输入再在后台等待媒体释放`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val beginBlock = source.substringAfter("private fun beginCurrentDelete")
            .substringBefore("private suspend fun preparePlayerForDelete")
        val prepareBlock = source.substringAfter("private suspend fun preparePlayerForDelete")
            .substringBefore("private fun abortDeletePreparation")

        assertTrue(beginBlock.indexOf("deleteBusy = true") < beginBlock.indexOf("preparePlayerForDelete"))
        assertTrue(beginBlock.contains("lifecycleScope.launch"))
        assertTrue(beginBlock.contains("onPreparationCompleted"))
        assertTrue(beginBlock.indexOf("preparePlayerForDelete") < beginBlock.indexOf("onPreparationCompleted"))
        assertTrue(beginBlock.contains("applyDeleteEffect(preparedEffect)"))
        assertTrue(prepareBlock.contains("withContext(Dispatchers.IO)"))
        assertTrue(prepareBlock.contains("awaitMediaAccessQuiesced"))
    }

    @Test
    fun `删除静默期必须拦截时间线遥控和媒体会话命令`() {
        val activity = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val timeline = source("src/main/java/is/xyz/mpv/timeline/TimelineController.kt")
        val strip = source("src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt")
        val keyBlock = activity.substringAfter("override fun dispatchKeyEvent")
            .substringBefore("override fun dispatchGenericMotionEvent")
        val mediaBlock = activity.substringAfter("private val mediaSessionCallback")
            .substringBefore("private fun initMediaSession")
        val seekBarBlock = activity.substringAfter("override fun onStopTrackingTouch")
            .substringBefore("private val seekRunnable")
        val videoSeekBlock = activity.substringAfter("视频区横滑与时间线共用 Gate")
            .substringBefore("TouchGesturesObserver.Gesture.SeekEnd")

        assertTrue(keyBlock.contains("if (deleteBusy) return true"))
        assertTrue(mediaBlock.contains("if (deleteBusy) return"))
        assertTrue(seekBarBlock.contains("if (deleteBusy) return@execute"))
        assertTrue(videoSeekBlock.contains("if (deleteBusy) return@execute"))
        assertTrue(strip.substringAfter("override fun onTouchEvent")
            .substringBefore("override fun onDraw")
            .contains("if (!isEnabled) return false"))
        assertTrue(timeline.contains("mediaAccessSuspended || generation != previewSeekGeneration"))
        assertTrue(timeline.contains("released || mediaAccessSuspended"))
    }

    @Test
    fun `删除成功后的媒体与历史提交必须不可被Activity销毁打断`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val deleteBlock = source.substringAfter("is CurrentMediaDeleteCoordinator.Effect.Delete ->")
            .substringBefore("is CurrentMediaDeleteCoordinator.Effect.Recover ->")

        assertTrue(deleteBlock.contains("NonCancellable"))
        assertTrue(deleteBlock.contains("recentPlaybackRecorder.deleteByUri"))
    }

    @Test
    fun `删除历史前必须等待已有历史写入完成`() {
        val source = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val deleteBlock = source.substringAfter("is CurrentMediaDeleteCoordinator.Effect.Delete ->")
            .substringBefore("is CurrentMediaDeleteCoordinator.Effect.Recover ->")

        val waitForHistoryWrite = deleteBlock.indexOf("historyWriteJob?.join()")
        val deleteHistory = deleteBlock.indexOf("recentPlaybackRecorder.deleteByUri")

        assertTrue(waitForHistoryWrite >= 0)
        assertTrue(deleteHistory > waitForHistoryWrite)
        assertTrue(source.contains("private var historyWriteJob"))
    }
}
