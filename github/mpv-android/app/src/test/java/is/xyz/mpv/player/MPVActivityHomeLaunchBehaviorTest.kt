package `is`.xyz.mpv.player

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R
import `is`.xyz.mpv.browser.FileBrowserActivity
import `is`.xyz.mpv.browser.FileBrowserFragment
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbRoot
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.home.HomeLaunchFixture
import `is`.xyz.mpv.home.HomeActivity
import org.robolectric.Robolectric
import `is`.xyz.mpv.smb.SmbUriBuilder
import `is`.xyz.mpv.timeline.MpvCommandGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import android.media.AudioManager
import android.os.Bundle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.io.File
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
// 独立sandbox避免本Shadow污染同SDK下既有删除测试的MPVLib单例。
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"], shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class MPVActivityHomeLaunchBehaviorTest {
    @get:Rule val files = TemporaryFolder(File("tmp/data/delivery-20261025/home-launch-tests/fixtures").apply { mkdirs() })
    @Before fun resetBoundary() {
        HomeLaunchMpvShadow.reset()
    }

    @Test fun bothPickerCallbacks_replaceBackgroundAWithSpecialPathBInForeground() {
        val b = files.newFile("中文 空格+%23#?.mkv")
        for (entry in HomeLaunchFixture.Entry.values()) {
            HomeLaunchFixture().use { home ->
                home.openPicker(entry)
                val intent = home.deliverResult(Activity.RESULT_OK, Intent().putExtra("path", b.absolutePath))!!
                PlayerFixture().use { player ->
                    assertEquals("真实解析只解码一次", b.absolutePath, MPVActivity::class.java.getDeclaredMethod("parsePathFromIntent", Intent::class.java).apply { isAccessible = true }.invoke(player.h.activity, intent))
                    player.accept(intent)
                    player.assertForegroundReplacement(b.absolutePath)
                }
            }
        }
    }

    @Test fun actualQuickAndRecentClicks_replaceBackgroundAInForeground() {
        val localFile = Uri.fromFile(files.newFile("快速最近 +%#?.mkv")).toString()
        val content = "content://home-launch-owned/B.mkv"
        val smb = SmbUriBuilder.build(7, "/B.mkv")
        val quick = listOf(
            QuickAccessEntity(rootId = 7, path = "/B.mkv", displayName = "SMB B", type = "smb_video"),
            QuickAccessEntity(rootId = null, path = localFile, displayName = "本地 B", type = "local_video"),
            QuickAccessEntity(rootId = null, path = content, displayName = "内容 B", type = "local_video"))
        for (item in quick) {
            HomeLaunchFixture().use { home ->
                val actual = home.quick(item)!!
                PlayerFixture().use { player ->
                    val expected = if (item.type == "smb_video") smb else if (item.path == localFile) Uri.parse(localFile).path!! else content
                    player.accept(actual)
                    player.assertForegroundReplacement(expected)
                }
            }
        }
        for (uri in listOf(smb, localFile, content)) {
            HomeLaunchFixture().use { home ->
                val actual = home.recent(uri)!!
                PlayerFixture().use { player ->
                    player.accept(actual)
                    player.assertForegroundReplacement(if (uri == localFile) Uri.parse(uri).path!! else uri)
                }
            }
        }
    }

    @Test fun unmarkedExternalIntent_keepsAppendAndReplacePreferencesAndReturnsToBackground() {
        val b = files.newFile("外部 B.mkv")
        for (replace in listOf(false, true)) {
            PlayerFixture(replace).use { player ->
                player.accept(Intent(Intent.ACTION_VIEW, Uri.fromFile(b)))
                assertEquals(listOf(listOf("loadfile", b.absolutePath, if (replace) "replace" else "append")), HomeLaunchMpvShadow.events)
                assertTrue("外部请求仍退回后台", HomeLaunchActivityShadow.moveTaskToBackCalls > 0)
            }
        }
    }

    @Test fun deleteBusy_rejectsActualHomeIntentWithoutReplacingOriginalIntent() {
        HomeLaunchFixture().use { home ->
            val actual = home.recent(Uri.fromFile(files.newFile("忙 B.mkv")).toString())!!
            PlayerFixture().use { player ->
                val original = player.h.activity.intent
                player.h.set("deleteBusy", true)
                player.h.call("onNewIntent", actual)
                player.pump()
                assertSame(original, player.h.activity.intent)
                assertEquals(player.a, player.h.value<String>("currentFilepath"))
                assertTrue(HomeLaunchMpvShadow.events.isEmpty())
                assertFalse(HomeLaunchActivityShadow.moveTaskToBackCalls > 0)
            }
        }
    }

    @Test fun coldIntents_waitForReadinessInsteadOfLoadingIntoThePreviousOwner() {
        PlayerFixture().use { player ->
            player.h.call("onNewIntent", Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/a.mkv")))
            player.h.call("onNewIntent", Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/b.mkv")))
            repeat(10) {
                player.pump()
                Thread.sleep(10)
            }
            assertTrue(HomeLaunchMpvShadow.events.none { it.firstOrNull() == "loadfile" })

            player.h.set("playerReady", true)
            val surface = ReflectionHelpers.getField<Any>(player.h.binding.player, "surfaceLifecycle")
            ReflectionHelpers.setField(surface, "attached", true)
            player.h.call("consumePendingPlayback")
            player.pump()
            assertEquals(
                listOf(listOf("loadfile", "/synthetic/b.mkv")),
                HomeLaunchMpvShadow.events.filter { it.firstOrNull() == "loadfile" },
            )
        }
    }

    @Test fun savedStateCapturesTheQueueItemCurrentlyPlaying() {
        PlayerFixture().use { player ->
            player.h.set("currentFilepath", "/synthetic/queue-next.mkv")
            val state = android.os.Bundle()
            player.h.call("savePlaybackState", state)
            assertEquals("/synthetic/queue-next.mkv", state.getString("playback_item"))
        }
    }

    @Test fun delayedHistoryCannotSeekAfterTheUserTakesPlaybackControl() {
        PlayerFixture().use { player ->
            val activity = player.h.activity
            val history = RecentEntity(
                uri = player.a,
                title = "synthetic",
                position = 25_000L,
                duration = 120_000L,
                lastPlayed = 1L,
            )
            player.h.set("historyQueryFinished", true)
            player.h.set("pendingHistory", history)
            player.h.call("requestPlaybackPause", true)
            activity.event(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            player.pump()
            assertTrue(HomeLaunchMpvShadow.events.none { it.firstOrNull() == "seek" })
        }
    }

    @Test fun failedOpen_returnsCancelledWithTheEndFileReason() {
        PlayerFixture().use { player ->
            val activity = player.h.activity
            activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
            activity.eventEndFile(4)
            activity.event(MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN)
            player.pump()

            val shadow = shadowOf(activity)
            assertEquals(Activity.RESULT_CANCELED, shadow.resultCode)
            assertEquals(4, shadow.resultIntent.getIntExtra("mpv_end_file_reason", -1))
        }
    }

    @Test fun backAfterKnownOpeningError_preservesTheErrorResult() {
        PlayerFixture().use { player ->
            player.submitFailureRequest(Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/back")))
            val activity = player.h.activity
            player.h.gate.onResume()
            activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
            activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
            player.pump()
            assertEquals(activity.getString(R.string.playback_open_failed), ShadowToast.getTextOfLatestToast())
            player.h.call("onBackPressedImpl")

            val shadow = shadowOf(activity)
            assertEquals(Activity.RESULT_CANCELED, shadow.resultCode)
            assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR,
                shadow.resultIntent.getIntExtra("mpv_end_file_reason", -1))
        }
    }

    @Test fun exitingStoppedPipAfterOpeningError_preservesTheErrorResult() {
        PlayerFixture().use { player ->
            val activity = player.h.activity
            activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
            activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
            player.h.set("activityIsStopped", true)
            player.h.call("onPiPModeChangedImpl", false)

            val shadow = shadowOf(activity)
            assertEquals(Activity.RESULT_CANCELED, shadow.resultCode)
            assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR,
                shadow.resultIntent.getIntExtra("mpv_end_file_reason", -1))
        }
    }

    @Test fun savedStateIncludesTheEntireQueueAndSelectedPlaybackState() {
        PlayerFixture().use { player ->
            HomeLaunchMpvShadow.queue.addAll(listOf("/synthetic/A", "/synthetic/B", "/synthetic/C"))
            HomeLaunchMpvShadow.playingIndex = 1
            player.h.set("playerReady", true)
            player.h.set("currentFilepath", "/synthetic/B")
            val state = android.os.Bundle()
            player.h.call("savePlaybackState", state)
            assertEquals(listOf("/synthetic/A", "/synthetic/B", "/synthetic/C"),
                state.getStringArrayList("playback_queue"))
            assertEquals(1, state.getInt("playback_index", -1))
            assertEquals(12000L, state.getLong("playback_position_ms"))
            assertFalse(state.getBoolean("playback_paused", true))
        }
    }

    @Test fun restoredQueueStartsPausedAtBAndItsNextButtonPlaysC() {
        PlayerFixture().use { player ->
            val state = savedQueue()
            player.h.set("pendingPlayback", player.h.call("readSavedPlayback", state))
            player.attachSurfaceAndConsume()

            assertEquals(listOf(
                listOf("pause", "true"),
                listOf("loadfile", "/synthetic/A", "append"),
                listOf("loadfile", "/synthetic/B", "append", "-1", "start=25.5"),
                listOf("loadfile", "/synthetic/C", "append"),
                listOf("playlist-play-index", "1"),
            ), HomeLaunchMpvShadow.events.toList())
            assertTrue(HomeLaunchMpvShadow.paused)
            player.h.call("playlistNext")
            player.awaitNativeCommand(listOf("playlist-play-index", "2"))
            assertEquals("/synthetic/C", HomeLaunchMpvShadow.queue[HomeLaunchMpvShadow.playingIndex])
        }
    }

    @Test fun explicitIntentReplacesAQueueWaitingForItsSurface() {
        PlayerFixture().use { player ->
            player.h.set("pendingPlayback", player.h.call("readSavedPlayback", savedQueue()))
            player.h.call("onNewIntent", Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/explicit")))
            player.attachSurfaceAndConsume()
            assertEquals(listOf(listOf("loadfile", "/synthetic/explicit")),
                HomeLaunchMpvShadow.events.filter { it.firstOrNull() == "loadfile" })
        }
    }

    @Test fun closingTheNormalPlaylistDialogWaitsForAdmittedMediaWork() {
        PlayerFixture(realVideo = true).use { player ->
            player.h.gate.onResume()
            player.h.call("initListeners")
            player.h.value<`is`.xyz.mpv.timeline.TimelineController>("timelineController").release()
            player.h.set("timelineController", player.h.controller)
            assertTrue(player.h.binding.playlistBtn.performClick())
            player.pump()
            assertTrue(HomeLaunchMpvShadow.paused)
            player.verifyResumeWaitsForQueue {
                checkNotNull(ShadowDialog.getLatestDialog()).dismiss()
                shadowOf(Looper.getMainLooper()).idle()
            }
        }
    }

    @Test fun audioFocusGainWaitsForAdmittedMediaWork() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            player.pump()
            assertTrue(HomeLaunchMpvShadow.paused)
            player.verifyResumeWaitsForQueue {
                player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            }
        }
    }

    @Test fun dismissingPlaylistWhileFocusIsLostWaitsForFocusGain() {
        verifyOverlappingInterruptions(dialogFirst = true, userPauses = false)
    }

    @Test fun gainingFocusWhilePlaylistIsOpenWaitsForDismissal() {
        verifyOverlappingInterruptions(dialogFirst = false, userPauses = false)
    }

    @Test fun explicitPauseWinsWhenBothInterruptionsEnd() {
        verifyOverlappingInterruptions(dialogFirst = true, userPauses = true)
        verifyOverlappingInterruptions(dialogFirst = false, userPauses = true)
    }

    private fun verifyOverlappingInterruptions(dialogFirst: Boolean, userPauses: Boolean) {
        HomeLaunchMpvShadow.reset()
        PlayerFixture(realVideo = true).use { player ->
            if (dialogFirst) {
                player.openNormalPlaylist()
                player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            } else {
                player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                player.pump()
                player.openNormalPlaylist()
            }
            player.pump()
            assertTrue(HomeLaunchMpvShadow.paused)
            if (userPauses) player.h.call("requestPlaybackPause", true)

            val dialog = checkNotNull(ShadowDialog.getLatestDialog())
            if (dialogFirst) dialog.dismiss() else player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            repeat(3) { player.pump() }
            assertTrue("The remaining interruption still owns the pause", HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)

            if (dialogFirst) player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN) else dialog.dismiss()
            if (userPauses) {
                repeat(3) { player.pump() }
                assertTrue(HomeLaunchMpvShadow.paused)
                assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
            } else {
                player.awaitNativeCommand(listOf("pause", "false"))
                assertFalse(HomeLaunchMpvShadow.paused)
            }
        }
    }

    @Test fun playlistStillOwnsPauseAfterGoingHomeAndRegainingFocus() {
        PlayerFixture(realVideo = true).use { player ->
            player.openNormalPlaylist()
            val dialog = checkNotNull(ShadowDialog.getLatestDialog())
            assertTrue(dialog.isShowing)
            player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            player.attachFragmentHost()
            player.h.call("onPause")
            player.h.call("onResume")
            player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
            repeat(3) { player.pump() }
            assertTrue(dialog.isShowing)
            assertFalse("The visible dialog must still own the pause",
                listOf("pause", "false") in HomeLaunchMpvShadow.events)
            assertTrue(HomeLaunchMpvShadow.paused)
            dialog.dismiss()
            player.awaitNativeCommand(listOf("pause", "false"))
        }
    }

    @Test fun dismissingThePlaylistAfterGoingHomeStillWaitsForFocusGain() {
        PlayerFixture(realVideo = true).use { player ->
            player.openNormalPlaylist()
            player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
            player.attachFragmentHost()
            player.h.call("onPause")
            player.h.call("onResume")
            checkNotNull(ShadowDialog.getLatestDialog()).dismiss()
            repeat(3) { player.pump() }
            assertTrue(HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
            player.verifyResumeWaitsForQueue { player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
        }
    }

    @Test fun queuedPlayBeforeGoingHomeRunsOnlyAfterQuiescenceWhenBackgroundIsAllowed() {
        PlayerFixture(realVideo = true).use { player ->
            player.preparePausedForHome()
            player.verifyResumeWaitsForQueue {
                assertTrue(player.h.binding.playBtn.performClick())
                player.h.call("onPause")
            }
            assertTrue(player.h.gate.isBackground())
        }
    }

    @Test fun queuedPlayBeforeGoingHomeCannotRunWhenBackgroundPlaybackIsDisabled() {
        PlayerFixture(realVideo = true).use { player ->
            player.preparePausedForHome()
            player.h.set("backgroundPlayMode", "never")
            player.withBusyCommandQueue {
                assertTrue(player.h.binding.playBtn.performClick())
                player.h.call("onPause")
            }
            repeat(3) { player.pump() }
            assertTrue(HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
        }
    }

    @Test fun queuedPlayBeforeGoingHomeWaitsForFocusEvenWithBackgroundPlaybackAllowed() {
        PlayerFixture(realVideo = true).use { player ->
            player.preparePausedForHome()
            player.withBusyCommandQueue {
                assertTrue(player.h.binding.playBtn.performClick())
                player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                player.h.call("onPause")
            }
            repeat(3) { player.pump() }
            assertTrue(HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
            player.verifyResumeWaitsForQueue { player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN) }
        }
    }

    @Test fun newerExplicitPauseSupersedesQueuedPlayBeforeGoingHome() {
        PlayerFixture(realVideo = true).use { player ->
            player.preparePausedForHome()
            player.withBusyCommandQueue {
                assertTrue(player.h.binding.playBtn.performClick())
                assertTrue(player.h.binding.playBtn.performClick())
                player.h.call("onPause")
            }
            repeat(3) { player.pump() }
            assertTrue(HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
        }
    }

    @Test fun queuedBackgroundPlayDoesNotCarryOverFromAToExplicitB() {
        PlayerFixture(realVideo = true).use { player ->
            player.preparePausedForHome()
            player.h.set("hasSubmittedPlayback", true)
            player.withBusyCommandQueue {
                assertTrue(player.h.binding.playBtn.performClick())
                player.h.call("onPause")
                player.h.call("onNewIntent", Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/B.mkv"))
                    .putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true))
                player.h.activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
            }
            repeat(3) { player.pump() }
            assertTrue(HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
            assertTrue(listOf("loadfile", "/synthetic/B.mkv", "replace") in HomeLaunchMpvShadow.events)
        }
    }

    @Test fun fileBrowserReturnShowsTheOpeningErrorOnce() {
        val browser = Robolectric.buildActivity(FileBrowserActivity::class.java).create().start().resume()
        val unrelatedHome = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                val launch = clickBrowserVideo(browser.get())
                browser.pause()
                player.submitFailureRequest(launch)
                val before = ShadowToast.shownToastCount()
                val activity = player.h.activity
                activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
                activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                activity.event(MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN)
                player.pump()
                val result = shadowOf(activity)
                assertEquals(Activity.RESULT_CANCELED, result.resultCode)
                assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR,
                    result.resultIntent.getIntExtra("mpv_end_file_reason", -1))
                assertFalse(result.resultIntent.getBooleanExtra(MPVActivity.EXTRA_MEDIA_DELETED, false))
                val returnIntent = result.nextStartedActivity
                assertEquals(FileBrowserActivity::class.java.name, returnIntent.component?.className)
                assertEquals(7L, returnIntent.getLongExtra(FileBrowserActivity.EXTRA_ROOT_ID, -1))
                assertEquals("synthetic", returnIntent.getStringExtra(FileBrowserActivity.EXTRA_INITIAL_PATH))
                assertEquals("An unrelated visible Home must not consume this error", before, ShadowToast.shownToastCount())
                browser.newIntent(returnIntent).resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                assertEquals(activity.getString(R.string.playback_open_failed), ShadowToast.getTextOfLatestToast())
                browser.pause().resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
            }
        } finally {
            unrelatedHome.pause().stop().destroy()
            browser.pause().stop().destroy()
        }
    }

    @Test fun backgroundOpeningErrorIsShownOnceByHomeAndKeepsCancelledResult() {
        val home = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                val activity = player.h.activity
                val launch = startFromHome(home.get(), "home-opening-error")
                home.pause()
                player.submitFailureRequest(launch)
                val before = ShadowToast.shownToastCount()
                activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
                activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                player.pump()
                assertEquals(before, ShadowToast.shownToastCount())

                home.resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                assertEquals(activity.getString(R.string.playback_open_failed), ShadowToast.getTextOfLatestToast())
                home.pause().resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                activity.event(MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN)
                player.pump()
                val shadow = shadowOf(activity)
                assertEquals(Activity.RESULT_CANCELED, shadow.resultCode)
                assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR,
                    shadow.resultIntent.getIntExtra("mpv_end_file_reason", -1))
                assertEquals(before + 1, ShadowToast.shownToastCount())
            }
        } finally {
            home.pause().stop().destroy()
        }
    }

    @Test fun backgroundRuntimeErrorWaitsForThePlayerAndSurvivesAnExtraStopEvent() {
        PlayerFixture().use { player ->
            player.submitFailureRequest(Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/runtime")))
            val activity = player.h.activity
            val before = ShadowToast.shownToastCount()
            activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
            activity.event(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            activity.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
            activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
            activity.eventEndFile(2) // MPV_END_FILE_REASON_STOP
            player.pump()
            assertEquals(before, ShadowToast.shownToastCount())

            player.attachFragmentHost()
            player.h.call("onResume")
            assertEquals(before + 1, ShadowToast.shownToastCount())
            assertEquals(activity.getString(R.string.playback_interrupted_error),
                ShadowToast.getTextOfLatestToast())
            player.h.call("onResume")
            assertEquals(before + 1, ShadowToast.shownToastCount())

            activity.event(MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN)
            player.pump()
            val shadow = shadowOf(activity)
            assertEquals(Activity.RESULT_CANCELED, shadow.resultCode)
            assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR,
                shadow.resultIntent.getIntExtra("mpv_end_file_reason", -1))
        }
    }

    @Test fun HomeAlreadyVisibleShowsTheNextBackgroundErrorImmediately() {
        val home = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                player.submitFailureRequest(startFromHome(home.get(), "visible-home-error"))
                val before = ShadowToast.shownToastCount()
                player.h.activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
                player.h.activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                player.pump()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                assertEquals(home.get().getString(R.string.playback_open_failed),
                    ShadowToast.getTextOfLatestToast())
            }
        } finally {
            home.pause().stop().destroy()
        }
    }

    @Test fun lateErrorFromTheOldMediaDoesNotReachTheNewLaunchingScreen() {
        val browser = Robolectric.buildActivity(FileBrowserActivity::class.java).create().start().resume()
        val home = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                val activity = player.h.activity
                player.submitFailureRequest(clickBrowserVideo(browser.get()))
                activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
                player.h.call("onNewIntent", startFromHome(home.get(), "replacement"))
                player.attachSurfaceAndConsume()
                val before = ShadowToast.shownToastCount()
                activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                player.pump()
                assertEquals(before, ShadowToast.shownToastCount())

                activity.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
                activity.eventEndFile(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                player.pump()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                assertEquals(home.get().getString(R.string.playback_open_failed), ShadowToast.getTextOfLatestToast())
                browser.pause().resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
            }
        } finally {
            home.pause().stop().destroy()
            browser.pause().stop().destroy()
        }
    }

    private fun clickBrowserVideo(browser: FileBrowserActivity): Intent {
        browser.supportFragmentManager.executePendingTransactions()
        val fragment = browser.supportFragmentManager.fragments.single() as FileBrowserFragment
        val entry = SmbEntry("synthetic.mkv", isDirectory = false, size = 1, mtime = 0)
        ReflectionHelpers.setField(fragment, "currentRoot",
            SmbRoot(7L, "Synthetic", "unused.invalid", 445, "", "unused", "", null, false, 0))
        ReflectionHelpers.setField(fragment, "currentEntries", listOf(entry))
        ReflectionHelpers.getField<MutableList<String>>(fragment, "pathSegments").add("synthetic")
        ReflectionHelpers.callInstanceMethod<Unit>(fragment, "onEntryClick",
            ReflectionHelpers.ClassParameter.from(SmbEntry::class.java, entry),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 0))
        return checkNotNull(shadowOf(browser).nextStartedActivityForResult).intent
    }

    private fun startFromHome(home: HomeActivity, filename: String): Intent {
        val platform = shadowOf(home)
        assertTrue(home.findViewById<android.view.View>(R.id.btnBrowseLocal).performClick())
        val picker = checkNotNull(platform.nextStartedActivityForResult).intent
        assertEquals(picker.component, platform.nextStartedActivity.component)
        platform.receiveResult(picker, Activity.RESULT_OK,
            Intent().putExtra("path", "/synthetic/$filename.mkv"))
        return checkNotNull(platform.nextStartedActivity)
    }

    @Test fun queuedExplicitPauseSurvivesReturningHomeAndRebuildingBThenSelectingC() {
        val state = Bundle()
        PlayerFixture(realVideo = true).use { player ->
            HomeLaunchMpvShadow.queue.addAll(listOf("/synthetic/A", "/synthetic/B", "/synthetic/C"))
            HomeLaunchMpvShadow.playingIndex = 1
            player.h.set("playerReady", true)
            player.h.set("currentFilepath", "/synthetic/B")
            player.h.gate.onResume()
            player.h.call("initListeners")
            val admitted = CountDownLatch(1)
            val release = CountDownLatch(1)
            MpvCommandGate.executeForCurrentMedia {
                admitted.countDown()
                release.await(3, TimeUnit.SECONDS)
            }
            assertTrue(admitted.await(2, TimeUnit.SECONDS))
            try {
                assertTrue(player.h.binding.playBtn.performClick())
                assertFalse(HomeLaunchMpvShadow.paused)
                player.attachFragmentHost()
                player.h.call("onPause")
                player.h.call("onSaveInstanceState", state)
                assertTrue("Capture the requested pause, even while the native queue was still blocked",
                    state.getBoolean("playback_paused"))
            } finally {
                release.countDown()
            }
            player.pump()
        }

        HomeLaunchMpvShadow.reset()
        PlayerFixture().use { rebuilt ->
            rebuilt.h.set("pendingPlayback", rebuilt.h.call("readSavedPlayback", state))
            rebuilt.attachSurfaceAndConsume()
            assertTrue(HomeLaunchMpvShadow.paused)
            assertEquals("/synthetic/B", HomeLaunchMpvShadow.queue[HomeLaunchMpvShadow.playingIndex])
            rebuilt.h.call("playlistNext")
            rebuilt.awaitNativeCommand(listOf("playlist-play-index", "2"))
            assertEquals("/synthetic/C", HomeLaunchMpvShadow.queue[HomeLaunchMpvShadow.playingIndex])
        }
    }

    private fun savedQueue() = Bundle().apply {
        putString("playback_item", "/synthetic/B")
        putInt("playback_index", 1)
        putStringArrayList("playback_queue", arrayListOf("/synthetic/A", "/synthetic/B", "/synthetic/C"))
        putBoolean("playback_paused", true)
        putLong("playback_position_ms", 25_500)
    }

    /** 已有后台A、真实历史切换和真实onNewIntent；Native命令仅在边界记录。 */
    private class PlayerFixture(replace: Boolean = false, realVideo: Boolean = false) : AutoCloseable {
        val h = PlayerControlHarness(realVideo = realVideo)
        val a = Uri.fromFile(File("tmp/data/delivery-20261025/home-launch-tests/fixtures/background-A.mkv").absoluteFile).toString()
        init {
            HomeLaunchActivityShadow.moveTaskToBackCalls = 0
            val dao = MemoryRecentDao()
            h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(dao) { 1L }))
            h.activity.intent = Intent(Intent.ACTION_VIEW, Uri.parse(a))
            h.set("currentFilepath", a)
            h.set("didResumeBackgroundPlayback", true)
            h.set("newIntentReplace", replace)
            val cache = h.value<Utils.PlaybackStateCache>("psc")
            for ((name, value) in mapOf("position" to 12000L, "duration" to 120000L, "pause" to false)) {
                cache.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(cache, value)
            }
            h.call("beginHistorySession", a)
            h.gate.onPause()
            assertTrue("后台条件正控制", h.gate.isBackground())
            HomeLaunchMpvShadow.events.clear()
        }
        fun accept(intent: Intent) {
            h.set("playerReady", true)
            h.set("hasSubmittedPlayback", true)
            h.call("onNewIntent", intent)
            val deadline = System.nanoTime() + 3_000_000_000L
            while (HomeLaunchMpvShadow.events.none { it.firstOrNull() == "loadfile" } && System.nanoTime() < deadline) {
                pump()
                Thread.sleep(5)
            }
            pump()
            assertTrue("真实历史切换后必须发出loadfile；未调度worker不计产品RED", HomeLaunchMpvShadow.events.any { it.firstOrNull() == "loadfile" })
        }
        fun pump() {
            h.executor.runAll()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(MpvCommandGate.awaitIdle(1000))
            shadowOf(Looper.getMainLooper()).idle()
        }
        fun openNormalPlaylist() {
            h.gate.onResume()
            h.call("initListeners")
            h.value<`is`.xyz.mpv.timeline.TimelineController>("timelineController").release()
            h.set("timelineController", h.controller)
            assertTrue(h.binding.playlistBtn.performClick())
            pump()
        }

        fun submitFailureRequest(intent: Intent) {
            h.call("onNewIntent", intent)
            attachSurfaceAndConsume()
            h.set("playerReady", false)
        }

        fun preparePausedForHome() {
            HomeLaunchMpvShadow.paused = true
            h.set("playerReady", true)
            h.set("backgroundPlayMode", "always")
            h.gate.onResume()
            h.call("initListeners")
            h.value<`is`.xyz.mpv.timeline.TimelineController>("timelineController").release()
            h.set("timelineController", h.controller)
            attachFragmentHost()
        }

        fun attachFragmentHost() {
            // PlayerControlHarness constructs the Activity without starting its native engine.
            ReflectionHelpers.getField<androidx.savedstate.SavedStateRegistryController>(
                h.activity, "mSavedStateRegistryController",
            ).performRestore(null)
            ReflectionHelpers.getField<androidx.fragment.app.FragmentController>(h.activity, "mFragments")
                .attachHost(null)
        }

        fun audioFocusChange(type: Int) {
            MPVActivity::class.java.getDeclaredMethod(
                "onAudioFocusChange", Int::class.javaPrimitiveType, String::class.java,
            ).apply { isAccessible = true }.invoke(h.activity, type, "synthetic")
        }

        fun attachSurfaceAndConsume() {
            h.set("playerReady", true)
            val surface = ReflectionHelpers.getField<Any>(h.binding.player, "surfaceLifecycle")
            ReflectionHelpers.setField(surface, "attached", true)
            h.call("consumePendingPlayback")
            pump()
        }

        fun awaitNativeCommand(command: List<String>) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            do {
                pump()
                if (command in HomeLaunchMpvShadow.events) return
                Thread.sleep(5)
            } while (System.nanoTime() < deadline)
            fail("Expected native command: $command")
        }

        fun withBusyCommandQueue(action: () -> Unit) {
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            MpvCommandGate.executeForCurrentMedia {
                entered.countDown()
                release.await(3, TimeUnit.SECONDS)
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            try {
                action()
                assertTrue("尚未达到静默，不能恢复播放", HomeLaunchMpvShadow.paused)
                assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
            } finally {
                release.countDown()
            }
        }

        fun verifyResumeWaitsForQueue(requestResume: () -> Unit) {
            withBusyCommandQueue(requestResume)
            awaitNativeCommand(listOf("pause", "false"))
            assertFalse(HomeLaunchMpvShadow.paused)
        }

        fun assertForegroundReplacement(b: String) {
            assertEquals("应用内显式选播应清旧队列再替换，不能追加", listOf(
                listOf("playlist-clear"), listOf("set", "playlist-start", "auto"), listOf("loadfile", b, "replace")), HomeLaunchMpvShadow.events)
            assertFalse("应用内显式选播不能再次退后台", HomeLaunchActivityShadow.moveTaskToBackCalls > 0)
        }
        override fun close() {
            h.value<CoroutineScope>("historyScope").cancel()
            h.value<Handler>("eventUiHandler").removeCallbacksAndMessages(null)
            h.close()
        }
    }

    private class MemoryRecentDao : RecentDao {
        private val items = Collections.synchronizedMap(mutableMapOf<String, RecentEntity>())
        override suspend fun insert(item: RecentEntity): Long { items[item.uri] = item; return item.id }
        override suspend fun getByUri(uri: String): RecentEntity? = items[uri]
        override suspend fun getRecent(limit: Int): List<RecentEntity> = synchronized(items) { items.values.take(limit) }
        override suspend fun deleteByUri(uri: String): Int = if (items.remove(uri) == null) 0 else 1
    }
}

/** 独立于URI测试Shadow，支持playlist-start=auto且不替换生产控制流。 */
@Implements(MPVLib::class)
class HomeLaunchMpvShadow {
    @Implementation fun command(command: Array<out String>) {
        events.add(command.toList())
        if (command.firstOrNull() == "loadfile" && command.getOrNull(2) == "append") queue.add(command[1])
        if (command.firstOrNull() == "playlist-play-index") playingIndex = command[1].toInt()
    }
    @Implementation fun smbSetActivePlayPath(ownerId: Long, uri: String?) {}
    @Implementation fun setPropertyString(property: String, value: String) { events.add(listOf("set", property, value)) }
    @Implementation fun getPropertyString(property: String): String? =
        Regex("playlist/([0-9]+)/filename").matchEntire(property)?.groupValues?.get(1)
            ?.toInt()?.let(queue::getOrNull)
    @Implementation fun getPropertyBoolean(property: String): Boolean? = property == "pause" && paused
    @Implementation fun setPropertyBoolean(property: String, value: Boolean) {
        if (property == "pause") {
            paused = value
            events.add(listOf("pause", value.toString()))
        }
    }
    @Implementation fun getPropertyInt(property: String): Int? = when (property) {
        "playlist-count" -> queue.size
        "playlist-playing-pos", "playlist-pos" -> playingIndex
        else -> 0
    }
    @Implementation fun getPropertyDouble(property: String): Double? = when (property) {
        "time-pos", "time-pos/full" -> 12.0
        "duration" -> 120.0
        "speed" -> 1.0
        else -> 0.0
    }
    companion object {
        val events = Collections.synchronizedList(mutableListOf<List<String>>())
        val queue = mutableListOf<String>()
        var playingIndex = 0
        var paused = false
        fun reset() { events.clear(); queue.clear(); playingIndex = 0; paused = false }
        @JvmStatic @Implementation fun __staticInitializer__() {
            val instance = MPVLib::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            ReflectionHelpers.setStaticField(MPVLib::class.java, "INSTANCE", instance)
        }
    }
}

/** 只观察系统任务退后台边界；实际是否调用仍由MPVActivity.onNewIntent决定。 */
@Implements(Activity::class)
class HomeLaunchActivityShadow : ShadowActivity() {
    @Implementation
    override fun moveTaskToBack(nonRoot: Boolean): Boolean {
        moveTaskToBackCalls++
        return true
    }
    companion object { var moveTaskToBackCalls = 0 }
}
