package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityUiWiringTest {

    private val source: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/MPVActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/MPVActivity.kt"),
        ).first { it.isFile }.readText()
    }

    @Test
    fun `前台状态必须集中通过UI门管理`() {
        assertTrue(source.contains("private val activityUiGate = ActivityUiGate()"))
        assertTrue(source.contains("private fun postActivityUi"))
        assertTrue(source.contains("captureUiToken()"))
        assertTrue(source.contains("isCurrent(token)"))
        assertTrue(source.contains("activityUiGate.onPause()"))
        assertTrue(source.contains("activityUiGate.onResume()"))
        assertTrue(source.contains("activityUiGate.onDestroy()"))
        assertFalse(source.contains("activityIsForeground"))
    }

    @Test
    fun `事件和异步删除UI必须经过迟到任务复核`() {
        assertTrue(source.contains("postActivityUi { eventPropertyUi(property, null, metaUpdated) }"))
        assertTrue(source.contains("postActivityUi { eventPropertyUi(property, value) }"))
        assertTrue(source.contains("postActivityUi { eventUi(eventId) }"))
        val restoreStart = source.indexOf("private fun restoreDeleteSnapshot")
        val restoreUiPost = source.indexOf("postActivityUi {", restoreStart)
        val restoreDeleteUi = source.indexOf("deleteTarget?.let", restoreStart)
        assertTrue(restoreUiPost >= 0)
        assertTrue(restoreDeleteUi > restoreUiPost)
        assertTrue(source.contains("postActivityUi { timelineController?.setPlaybackUri(uri) }"))
        assertTrue(source.contains("timelineController?.setPlaybackUri(currentFilepath)"))
        assertTrue(source.contains("activityUiGate.isCurrent(animationToken)"))
    }

    @Test
    fun `长按手势必须使用同一前台门而后台播放器状态不被门拦截`() {
        assertTrue(source.contains("if (!activityUiGate.allowsGestures()) return"))
        assertTrue(source.contains("if (activityUiGate.allowsGestures()) gestures.checkLongPress()"))
        val eventPropertyStart = source.indexOf("override fun eventProperty(property: String, value: Boolean)")
        val eventPropertyEnd = source.indexOf("override fun eventProperty(property: String, value: Long)")
        val propertyBody = source.substring(eventPropertyStart, eventPropertyEnd)
        assertTrue(propertyBody.contains("recordHistoryPause()"))
        assertTrue(propertyBody.contains("updateMediaSession()"))
        assertTrue(propertyBody.contains("postActivityUi"))
    }

    @Test
    fun `恢复必须先打开UI门再从最新播放器状态刷新`() {
        val resumeStart = source.indexOf("override fun onResume()")
        val resumeEnd = source.indexOf("private fun savePosition()", resumeStart)
        val resumeBody = source.substring(resumeStart, resumeEnd)
        assertTrue(resumeBody.contains("activityUiGate.onResume()"))
        assertTrue(resumeBody.contains("refreshUi()"))
        assertTrue(resumeBody.indexOf("activityUiGate.onResume()") < resumeBody.indexOf("refreshUi()"))
        assertTrue(resumeBody.contains("if (deleteBusy)"))
        assertTrue(resumeBody.contains("if (currentFilepath == null)"))
        assertTrue(resumeBody.contains("binding.deleteBtn.visibility = View.GONE"))
        assertTrue(resumeBody.indexOf("if (deleteBusy)") < resumeBody.indexOf("refreshDeleteCapability"))
        val busyIndex = resumeBody.indexOf("if (deleteBusy)")
        val timelineIndex = resumeBody.indexOf("timelineController?.setPlaybackUri")
        val nonBusyIndex = resumeBody.indexOf("else", busyIndex)
        assertTrue("删除中不得提前恢复时间线媒体访问", timelineIndex > nonBusyIndex)
    }

    @Test
    fun `多窗口和画中画恢复必须刷新最新UI与时间线状态`() {
        val resumeStart = source.indexOf("override fun onResume()")
        val branchStart = source.indexOf("if (pausedForMultiWindow)", resumeStart)
        val branchEnd = source.indexOf("// If we weren't actually in the background", branchStart)
        val branch = source.substring(branchStart, branchEnd)

        assertTrue(branch.contains("activityUiGate.onResume()"))
        assertTrue(branch.contains("refreshUi()"))
        assertTrue(branch.contains("timelineController?.setPlaybackUri(currentFilepath)"))
        assertTrue(branch.contains("refreshDeleteCapability"))
        assertTrue(branch.indexOf("activityUiGate.onResume()") < branch.indexOf("refreshUi()"))
    }

    @Test
    fun `暂停不得清空承载历史删除和偏好状态任务的事件队列`() {
        val pauseStart = source.indexOf("private fun onPauseImpl(")
        val pauseEnd = source.indexOf("private fun readSettings()", pauseStart)
        val pauseBody = source.substring(pauseStart, pauseEnd)

        assertFalse(pauseBody.contains("eventUiHandler.removeCallbacksAndMessages(null)"))
        assertTrue(pauseBody.contains("fadeHandler.removeCallbacksAndMessages(null)"))
    }

    @Test
    fun `后台END_FILE必须先清理媒体状态再决定是否更新UI`() {
        val endStart = source.indexOf("override fun eventEndFile(entryId: Long, reason: Int, insertedId: Long, insertedCount: Int)")
        val endEnd = source.indexOf("override fun event(eventId: Int)", endStart)
        val endBody = source.substring(endStart, endEnd)
        val stateClear = endBody.indexOf("if (currentFilepath == endedUri)")
        val firstUiPost = endBody.indexOf("postActivityUi {")

        assertTrue(stateClear >= 0)
        assertTrue(firstUiPost > stateClear)
        assertTrue(endBody.contains("currentFilepath = null"))
        assertTrue(endBody.contains("deleteTarget = null"))
    }

    @Test
    fun `暂停必须退出已激活的长按倍速再关闭手势门`() {
        val pauseBody = source.substringAfter("override fun onPause()")
            .substringBefore("private fun tryStartForegroundService")
        val leaveBody = source.substringAfter("private fun leavePlaybackPresentation")
            .substringBefore("override fun onPause()")
        val finishIndex = pauseBody.indexOf("finishLongPressSpeed()")
        val leaveIndex = pauseBody.indexOf("leavePlaybackPresentation(shouldBackground)")

        assertTrue(source.contains("private var longPressSpeedActive = false"))
        assertTrue(finishIndex >= 0)
        assertTrue(leaveIndex > finishIndex)
        assertTrue(leaveBody.contains("activityUiGate.onPause()"))

        val helperStart = source.indexOf("private fun finishLongPressSpeed()")
        val helperEnd = source.indexOf("override fun onPropertyChange", helperStart)
        val helperBody = source.substring(helperStart, helperEnd)
        assertFalse(helperBody.contains("if (!longPressSpeedActive) return"))
        assertTrue(helperBody.contains("player.playbackSpeed = savedPlaybackSpeed"))
        assertTrue(helperBody.contains("timelineGestureLock.release(GestureLockOwner.VIDEO)"))
        assertTrue(helperBody.contains("longPressSpeedActive = false"))
    }

    @Test
    fun `删除进行中恢复前台不得清空删除目标`() {
        val capabilityStart = source.indexOf("private fun refreshDeleteCapability")
        val capabilityEnd = source.indexOf("private suspend fun resolveDeleteTarget", capabilityStart)
        val capabilityBody = source.substring(capabilityStart, capabilityEnd)
        val busyGuard = capabilityBody.indexOf("deleteBusy")
        val clearTarget = capabilityBody.indexOf("deleteTarget = null")

        assertTrue(busyGuard >= 0)
        assertTrue(clearTarget > busyGuard)
    }

    @Test
    fun `销毁后历史切换写入不得再执行播放器命令`() {
        val flushStart = source.indexOf("private fun flushHistoryForSwitch")
        val flushEnd = source.indexOf("private fun refreshDeleteCapability", flushStart)
        val flushBody = source.substring(flushStart, flushEnd)

        assertTrue(flushBody.contains("!activityUiGate.isDestroyed()"))
        assertTrue(flushBody.contains("historyGeneration == generation"))
        assertTrue(flushBody.contains("checkpointController.currentUri(generation) == uri"))
    }

    @Test
    fun `所有排队播放器命令必须带销毁token并在销毁播放器前排空`() {
        assertTrue(source.contains("private fun executeMpvCommand"))
        assertTrue(source.contains("submitMpvCommand"))
        assertTrue(source.contains("captureCommandToken()"))
        assertTrue(source.contains("isCommandCurrent(token)"))

        val destroyBody = source.substringAfter("private fun destroyPlayerAfterMpvCommandsDrain")
            .substringBefore("override fun onDestroy()")
        val drainIndex = destroyBody.indexOf("MpvCommandGate.awaitIdle")
        val playerDestroyIndex = destroyBody.indexOf("player.destroy()")
        assertTrue(drainIndex >= 0)
        assertTrue(playerDestroyIndex > drainIndex)
        assertTrue(destroyBody.indexOf("playerActivityOwner.release") > playerDestroyIndex)
    }

    @Test
    fun `销毁屏障未排空不得与运行中命令并发销毁播放器`() {
        val destroyBody = source.substringAfter("override fun onDestroy()")
            .substringBefore("override fun onNewIntent")
        assertTrue(destroyBody.contains("destroyPlayerAfterMpvCommandsDrain(timelineToRelease)"))
        val deferredBody = source.substringAfter("private fun destroyPlayerAfterMpvCommandsDrain")
            .substringBefore("override fun onDestroy()")
        assertTrue(deferredBody.contains("awaitIdle(Long.MAX_VALUE)"))
        assertTrue(deferredBody.indexOf("return@launch") in 0 until deferredBody.indexOf("player.destroy()"))
        assertTrue(deferredBody.indexOf("initialization?.join()") < deferredBody.indexOf("player.destroy()"))
    }

    @Test
    fun `排队播放器命令必须绑定当前媒体代次`() {
        val commandStart = source.indexOf("private fun executeMpvCommand")
        val commandEnd = source.indexOf("private fun <T> submitMpvCommand", commandStart)
        val commandBody = source.substring(commandStart, commandEnd)

        assertTrue(source.contains("playbackCommandGeneration"))
        assertTrue(commandBody.contains("mediaGeneration"))
        assertTrue(source.contains("mediaGeneration != playbackCommandGeneration.get()"))

        val startFile = source.indexOf("private fun startCurrentFileSession")
        val startFileEnd = source.indexOf("override fun event", startFile)
        assertTrue(source.substring(startFile, startFileEnd).contains("invalidateMpvMediaGeneration()"))
    }

    @Test
    fun `异步删除UI和后台导航必须服从前台门`() {
        val dialogStart = source.indexOf("private fun showDeleteConfirmDialog")
        val dialogEnd = source.indexOf("private fun beginCurrentDelete", dialogStart)
        val dialogBody = source.substring(dialogStart, dialogEnd)
        assertTrue(dialogBody.contains("postActivityUi"))
        assertTrue(dialogBody.contains("if (!activityUiGate.allowsUi()) return"))

        val failureStart = source.indexOf("private fun failDeleteRecovery")
        val failureEnd = source.indexOf("private fun completeDeleteSuccess", failureStart)
        assertTrue(source.substring(failureStart, failureEnd).contains("activityUiGate.isDestroyed()"))

        val successStart = failureEnd
        val successEnd = source.indexOf("private fun recordHistoryPosition", successStart)
        val successBody = source.substring(successStart, successEnd)
        val foregroundGuard = successBody.indexOf("activityUiGate.allowsUi()")
        val navigation = successBody.indexOf("startActivity(")
        assertTrue(foregroundGuard >= 0)
        assertTrue(navigation > foregroundGuard)

        val toastStart = source.indexOf("private fun showToast")
        assertTrue(source.substring(toastStart).contains("if (!activityUiGate.allowsUi()) return"))
    }

    @Test
    fun `多窗口和画中画暂停也必须先结束长按倍速`() {
        val pauseStart = source.indexOf("override fun onPause()")
        val pauseEnd = source.indexOf("private fun tryStartForegroundService", pauseStart)
        val pauseBody = source.substring(pauseStart, pauseEnd)
        val branchIndex = pauseBody.indexOf("isInMultiWindowMode || isInPictureInPictureMode")
        val finishIndex = pauseBody.indexOf("finishLongPressSpeed()", branchIndex)
        val superIndex = pauseBody.indexOf("super.onPause()", branchIndex)
        assertTrue(finishIndex > branchIndex)
        assertTrue(superIndex > finishIndex)
    }

    @Test
    fun `动画结束必须校验启动代次而非只看当前前台状态`() {
        val fadeStart = source.indexOf("private val fadeRunnable")
        val fadeEnd = source.indexOf("private val stopServiceRunnable", fadeStart)
        val fadeBody = source.substring(fadeStart, fadeEnd)

        assertTrue(fadeBody.contains("captureUiToken()"))
        assertTrue(fadeBody.contains("isCurrent(animationToken)"))
    }

    @Test
    fun `异步收藏不得越过生命周期和UI门显示结果`() {
        val favoriteStart = source.indexOf("private fun addCurrentFavorite")
        val favoriteEnd = source.indexOf("companion object", favoriteStart)
        val favoriteBody = source.substring(favoriteStart, favoriteEnd)

        assertFalse(favoriteBody.contains("GlobalScope"))
        assertTrue(favoriteBody.contains("lifecycleScope.launch"))
        assertTrue(favoriteBody.contains("postActivityUi"))
        assertTrue(favoriteBody.contains("showToast(getString(msgRes))"))
    }

    @Test
    fun `异步收藏完成不得把旧媒体结果显示到新媒体`() {
        val favoriteStart = source.indexOf("private fun addCurrentFavorite")
        val favoriteEnd = source.indexOf("companion object", favoriteStart)
        val favoriteBody = source.substring(favoriteStart, favoriteEnd)

        assertTrue(favoriteBody.contains("val favoritePath = path"))
        assertTrue(favoriteBody.contains("currentFilepath == favoritePath"))
    }

    @Test
    fun `播放列表选择必须先失效旧媒体命令代次`() {
        val pickedStart = source.indexOf("override fun onItemPicked(item: MPVView.PlaylistItem)")
        val pickedEnd = source.indexOf("override fun onResumePicked", pickedStart)
        val pickedBody = source.substring(pickedStart, pickedEnd)

        val invalidateIndex = pickedBody.indexOf("invalidateMpvMediaGeneration()")
        val playlistIndex = pickedBody.indexOf("MPVLib.setPropertyInt(\"playlist-pos\", item.index)")
        assertTrue(invalidateIndex >= 0)
        assertTrue(playlistIndex > invalidateIndex)
    }
}
