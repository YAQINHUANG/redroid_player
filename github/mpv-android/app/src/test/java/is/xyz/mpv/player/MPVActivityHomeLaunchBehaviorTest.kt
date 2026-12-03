package `is`.xyz.mpv.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.support.v4.media.session.MediaSessionCompat
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.PropertyChange
import `is`.xyz.mpv.R
import `is`.xyz.mpv.TouchGestures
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
import `is`.xyz.mpv.timeline.TimelineController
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
import java.time.Duration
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

    @Test fun seekBarWithUnknownDurationDoesNotJumpToZero() {
        PlayerFixture().use { player ->
            player.enableNativeControls()
            player.startReplacementForControls()
            HomeLaunchMpvShadow.position = 5.0
            HomeLaunchMpvShadow.duration = null
            HomeLaunchMpvShadow.trackSeekPosition = true
            val bar = player.h.binding.playbackSeekbar
            bar.max = 240
            bar.progress = 10
            player.dragSeekBar(MotionEvent.ACTION_UP)
            player.drainPlaybackCommands()

            assertEquals(5.0, HomeLaunchMpvShadow.position, 0.0)
            assertTrue(player.recordedPlaybackCommands().isEmpty())
        }
    }

    @Test fun cancelledSeekBarDragDoesNotCommitItsTarget() {
        PlayerFixture().use { player ->
            player.enableNativeControls()
            HomeLaunchMpvShadow.trackSeekPosition = true
            val bar = player.h.binding.playbackSeekbar
            bar.max = 240
            bar.progress = 24
            player.dragSeekBar(MotionEvent.ACTION_CANCEL)
            player.drainPlaybackCommands()

            assertEquals(12.0, HomeLaunchMpvShadow.position, 0.0)
            assertTrue(player.recordedPlaybackCommands().isEmpty())
        }
    }

    @Test fun seekBarOnReplacementUsesNativeDurationBeforeTheNotification() {
        PlayerFixture().use { player ->
            player.enableNativeControls()
            player.startReplacementForControls()
            HomeLaunchMpvShadow.position = 5.0
            HomeLaunchMpvShadow.trackSeekPosition = true
            assertEquals(0L, player.h.value<Utils.PlaybackStateCache>("psc").duration)

            player.dragSeekBar(MotionEvent.ACTION_UP)
            player.drainPlaybackCommands()

            assertTrue(HomeLaunchMpvShadow.position in 80.0..120.0)
        }
    }

    @Test fun acceptingSelectedPlaylistEntryKeepsItsObservedPositionAndDuration() =
        assertPendingEntryKeepsState(fallback = false, checkOutcome = false)

    @Test fun acceptingPlaylistFallbackKeepsItsObservedPositionAndDuration() =
        assertPendingEntryKeepsState(fallback = true, checkOutcome = false)

    @Test fun selectedPlaylistEntryThatPlayedBeforeAdmissionIsReportedAsPlayed() =
        assertPendingEntryKeepsState(fallback = false, checkOutcome = true)

    @Test fun playlistFallbackThatPlayedBeforeAdmissionIsReportedAsPlayed() =
        assertPendingEntryKeepsState(fallback = true, checkOutcome = true)

    private fun assertPendingEntryKeepsState(fallback: Boolean, checkOutcome: Boolean) {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            h.call("initTrackPreference")
            HomeLaunchMpvShadow.currentPath = "/synthetic/admitted-playlist-entry.mkv"
            HomeLaunchMpvShadow.queue.add("/synthetic/leading-0.mkv")
            val entry = player.startReplacementForControls(playlistIndex = 1)
            val requests = h.value<PlaybackRequestLifecycle>("playbackRequests")
            assertFalse(requests.playing()!!.admitted)
            HomeLaunchMpvShadow.position = 28.0
            MPVLib.eventProperty("duration/full", 120.0)
            MPVLib.eventProperty("time-pos/full", 28.0)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED, id = entry)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART, id = entry)
            player.drainPlaybackCommands()
            assertFalse(requests.result()!!.outcome.played)
            if (!fallback) {
                HomeLaunchMpvShadow.queue.add(HomeLaunchMpvShadow.currentPath!!)
                HomeLaunchMpvShadow.playingIndex = 1
            }
            repeat(21) {
                if (!requests.playing()!!.admitted) {
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
                    player.drainPlaybackCommands()
                }
            }
            assertTrue("The pending entry must be admitted by its native retry", requests.playing()!!.admitted)
            if (checkOutcome) {
                assertTrue(requests.result()!!.outcome.played)
            } else {
                assertEquals(240, h.binding.playbackSeekbar.max)
                assertEquals(56, h.binding.playbackSeekbar.progress)
                assertEquals(120000L, h.value<Utils.PlaybackStateCache>("psc").duration)
                assertEquals(28.0, h.value<Utils.PlaybackStateCache>("psc").positionFullSec)
            }
        }
    }

    @Test fun keyframeSwipeStartsAtTheLivePositionBeforeThePositionNotification() =
        assertSwipeStartsAtLivePosition(smooth = false)

    @Test fun smoothSwipeStartsAtTheLivePositionBeforeThePositionNotification() =
        assertSwipeStartsAtLivePosition(smooth = true)

    @Test fun swipeOnReplacementUsesNativeDurationBeforeTheNotification() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            player.h.set("playerReady", true)
            player.startReplacementForControls()
            HomeLaunchMpvShadow.position = 5.0
            HomeLaunchMpvShadow.trackSeekPosition = true
            assertEquals(0L, player.h.value<Utils.PlaybackStateCache>("psc").duration)

            player.beginVideoSwipe(smooth = false)
            player.moveVideoSwipe(10f)
            player.finishVideoSwipe()
            player.drainPlaybackCommands()

            assertEquals(15.0, HomeLaunchMpvShadow.position, 0.0)
        }
    }

    @Test fun heldSwipeCanRecoverWhenTheFirstNativePositionBecomesAvailable() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            player.startReplacementForControls()
            HomeLaunchMpvShadow.position = Double.NaN
            HomeLaunchMpvShadow.trackSeekPosition = true
            MPVLib.eventProperty("duration/full", 120.0)
            player.drainPlaybackCommands()
            player.beginVideoSwipe(smooth = false)
            player.moveVideoSwipe(15f)
            player.drainPlaybackCommands()
            assertTrue(player.recordedPlaybackCommands().isEmpty())

            HomeLaunchMpvShadow.position = 5.0
            player.moveVideoSwipe(30f)
            player.finishVideoSwipe()
            player.drainPlaybackCommands()

            assertEquals(35.0, HomeLaunchMpvShadow.position, 0.0)
        }
    }

    private fun assertSwipeStartsAtLivePosition(smooth: Boolean) {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.trackSeekPosition = true
            player.mediaControls().onSeekTo(75_000)
            player.drainPlaybackCommands()
            assertEquals(75.0, HomeLaunchMpvShadow.position, 0.0)
            assertEquals(12, player.h.value<Utils.PlaybackStateCache>("psc").positionSec)

            player.beginVideoSwipe(smooth)
            player.moveVideoSwipe(30f)
            player.finishVideoSwipe()
            player.drainPlaybackCommands()

            assertEquals(105.0, HomeLaunchMpvShadow.position, 0.0)
        }
    }

    @Test fun pinchRestoresPlayingBeforeThePausePropertyNotification() {
        PlayerFixture(useNativePause = true).use { player ->
            val h = player.h
            h.gate.onResume()
            HomeLaunchMpvShadow.paused = true
            MPVLib.eventProperty("pause", true)
            player.drainPlaybackCommands()
            player.mediaControls().onPlay()
            player.drainPlaybackCommands()
            assertFalse(HomeLaunchMpvShadow.paused)
            assertTrue(h.value<Utils.PlaybackStateCache>("psc").pause)

            h.controller.beginDensityGestureForTest()
            player.drainPlaybackCommands()
            assertTrue(HomeLaunchMpvShadow.paused)
            h.controller.endDensityGestureForTest()
            player.drainPlaybackCommands()

            assertFalse(HomeLaunchMpvShadow.paused)
        }
    }

    @Test fun firstTapFromPreviousMediaCannotTriggerASeekInTheNewMedia() =
        assertDoubleTapDoesNotEscapeItsTouch(x = 310f, switchMedia = true)

    @Test fun firstTapFromPreviousMediaCannotTogglePlaybackInTheNewMedia() =
        assertDoubleTapDoesNotEscapeItsTouch(x = 180f, switchMedia = true)

    @Test fun cancelledSecondTapCannotTriggerASeek() =
        assertDoubleTapDoesNotEscapeItsTouch(x = 310f, switchMedia = false)

    @Test fun cancelledSecondTapCannotTogglePlayback() =
        assertDoubleTapDoesNotEscapeItsTouch(x = 180f, switchMedia = false)

    private fun assertDoubleTapDoesNotEscapeItsTouch(x: Float, switchMedia: Boolean) {
        PlayerFixture().use { player ->
            player.enableNativeControls()
            HomeLaunchMpvShadow.trackSeekPosition = true
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            player.videoTouch(MotionEvent.ACTION_DOWN, x)
            player.videoTouch(MotionEvent.ACTION_UP, x)
            if (switchMedia) player.startReplacementForControls()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
            player.videoTouch(MotionEvent.ACTION_DOWN, x)
            player.videoTouch(if (switchMedia) MotionEvent.ACTION_UP else MotionEvent.ACTION_CANCEL, x)
            player.drainPlaybackCommands()

            assertTrue(player.recordedPlaybackCommands().toString(), player.recordedPlaybackCommands().isEmpty())
        }
    }

    @Test fun longPressTimerFromPreviousMediaCannotChangeTheNewMediaSpeed() {
        PlayerFixture().use { player ->
            player.enableNativeControls()
            player.videoTouch(MotionEvent.ACTION_DOWN)
            player.startReplacementForControls()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            player.videoTouch(MotionEvent.ACTION_UP)
            player.drainPlaybackCommands()

            assertTrue(HomeLaunchMpvShadow.events.none { it.first() in speedProperties })
        }
    }

    @Test fun longPressReleaseFromPreviousMediaCannotOverwriteTheNewMediaSpeed() {
        PlayerFixture().use { player ->
            player.enableNativeControls()
            player.videoTouch(MotionEvent.ACTION_DOWN)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            assertTrue(listOf("file-local-options/speed", "2.0") in HomeLaunchMpvShadow.events)
            player.startReplacementForControls()
            player.videoTouch(MotionEvent.ACTION_UP)
            player.drainPlaybackCommands()

            assertTrue(HomeLaunchMpvShadow.events.none { it.first() in speedProperties })
        }
    }

    private val speedProperties = setOf("speed", "file-local-options/speed")

    @Test fun seekBarReleaseFromPreviousMediaCannotSeekTheCurrentMedia() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.trackSeekPosition = true
            player.beginSeekBarTo90()

            player.startReplacementForControls()
            HomeLaunchMpvShadow.position = 5.0
            player.releaseSeekBar()
            player.drainPlaybackCommands()

            assertEquals(5.0, HomeLaunchMpvShadow.position, 0.0)
            assertTrue(player.recordedPlaybackCommands().isEmpty())
        }
    }

    @Test fun videoSwipeFromPreviousMediaCannotSeekAfterTheSwitch() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.trackSeekPosition = true
            player.beginVideoSwipe(smooth = false)
            player.moveVideoSwipe(48f)
            player.drainPlaybackCommands()
            assertEquals(60.0, HomeLaunchMpvShadow.position, 0.0)

            player.startReplacementForControls()
            HomeLaunchMpvShadow.position = 5.0
            player.moveVideoSwipe(68f)
            player.finishVideoSwipe()
            player.drainPlaybackCommands()

            assertEquals(5.0, HomeLaunchMpvShadow.position, 0.0)
            assertTrue(player.recordedPlaybackCommands().isEmpty())
        }
    }

    @Test fun busyVideoSwipeThenRelativeSeekStartsFromTheSwipeTarget() =
        assertQueuedVideoSwipe(followWithPause = false)

    @Test fun busyVideoSwipeThenPauseKeepsTheSelectedPosition() =
        assertQueuedVideoSwipe(followWithPause = true)

    private fun assertQueuedVideoSwipe(followWithPause: Boolean) {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.trackSeekPosition = true
            player.withBusyCommandQueue(assertPaused = false) {
                player.beginVideoSwipe(smooth = false)
                player.moveVideoSwipe(48f)
                player.finishVideoSwipe()
                if (followWithPause) player.mediaControls().onPause()
                else player.h.activity.onPropertyChange(PropertyChange.SeekFixed, 1f)
            }
            player.drainPlaybackCommands()

            assertEquals(if (followWithPause) 60.0 else 70.0, HomeLaunchMpvShadow.position, 0.0)
            assertEquals(followWithPause, HomeLaunchMpvShadow.paused)
        }
    }

    @Test fun notificationSeekDoesNotCancelPendingPlaylistStartup() =
        assertPlaylistStartupSurvivesSeek(seekBar = false)

    @Test fun seekBarDoesNotCancelPendingPlaylistStartup() =
        assertPlaylistStartupSurvivesSeek(seekBar = true)

    private fun assertPlaylistStartupSurvivesSeek(seekBar: Boolean) {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.queue.add("/synthetic/item-1.mp4")
            player.startReplacementForControls(playlistIndex = 1)
            assertFalse(player.h.value<PlaybackRequestLifecycle>("playbackRequests").playing()!!.admitted)
            player.withBusyCommandQueue(assertPaused = false) {
                HomeLaunchMpvShadow.queue.add("/synthetic/item-2.mp4")
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
                player.seekTo90(seekBar)
            }
            player.drainPlaybackCommands()

            assertTrue(listOf("playlist-play-index", "1") in HomeLaunchMpvShadow.events)
            assertEquals(1, HomeLaunchMpvShadow.playingIndex)
        }
    }

    @Test fun releasingSmoothVideoSwipeDoesNotOverrideNotificationPause() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            player.beginVideoSwipe(smooth = true)
            player.moveVideoSwipe(48f)
            player.drainPlaybackCommands()
            assertTrue(HomeLaunchMpvShadow.paused)

            player.mediaControls().onPause()
            player.drainPlaybackCommands()
            player.finishVideoSwipe()
            player.drainPlaybackCommands()

            assertTrue(HomeLaunchMpvShadow.paused)
            assertFalse(listOf("pause", "false") in player.recordedPlaybackCommands())
        }
    }

    @Test fun pendingUserSeeksCannotReachMpvOnceDeletionIsBusy() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            try {
                player.withBusyCommandQueue(assertPaused = false) {
                    player.beginVideoSwipe(smooth = false)
                    player.moveVideoSwipe(48f)
                    player.finishVideoSwipe()
                    player.seekTo90(seekBar = true)
                    player.seekTo90(seekBar = false)
                    player.h.activity.onPropertyChange(PropertyChange.SeekFixed, 1f)
                    player.h.set("deleteBusy", true)
                }
                player.drainPlaybackCommands()
                assertTrue(player.recordedPlaybackCommands().isEmpty())
            } finally {
                player.h.set("deleteBusy", false)
            }
        }
    }

    @Test fun delayedPlayRemainsPausedUntilTheTimelineDragCompletes() {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            HomeLaunchMpvShadow.paused = true
            h.paused = true
            player.withBusyCommandQueue {
                player.mediaControls().onPlay()
                assertTrue(h.controller.beginScrubForTest())
            }
            player.drainPlaybackCommands()
            assertTrue("A delayed play must wait while the drag is active", HomeLaunchMpvShadow.paused)

            h.controller.endScrubForTest(60.0)
            player.drainPlaybackCommands()
            val (_, replyId) = HomeLaunchMpvShadow.exactSeeks.single()
            h.controller.onMpvCommandReply(replyId, 0)
            h.controller.onMpvSeekStarted()
            h.set("playerReady", true)
            HomeLaunchMpvShadow.position = 60.0
            h.controller.onMpvPlaybackRestart()
            player.drainPlaybackCommands()
            assertFalse(HomeLaunchMpvShadow.paused)
        }
    }

    private enum class PlaybackOperation {
        PLAY, PAUSE, NOTIFICATION_SEEK, SEEK_BAR, VIDEO_SWIPE, SMOOTH_SWIPE, FORWARD, BACKWARD,
    }

    @Test fun playbackControlsComposeInPairsAndTriplesWithIdleAndBusyQueues() {
        val operations = PlaybackOperation.entries
        val pairs = operations.flatMap { first -> operations.map { second -> listOf(first, second) } }
        val cases = pairs + pairs.flatMap { prefix -> operations.map { prefix + it } }
        val sampleFailures = mutableListOf<String>()
        var mismatches = 0
        var checked = 0
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.trackSeekPosition = true
            val cache = player.h.value<Utils.PlaybackStateCache>("psc")
            for (busy in listOf(false, true)) for (initiallyPaused in listOf(false, true)) for (actions in cases) {
                if (initiallyPaused) player.mediaControls().onPause() else player.mediaControls().onPlay()
                player.drainPlaybackCommands()
                assertEquals(initiallyPaused, HomeLaunchMpvShadow.paused)
                HomeLaunchMpvShadow.events.clear()
                HomeLaunchMpvShadow.position = 40.0
                cache.update("time-pos/full", 40.0)
                cache.update("pause", initiallyPaused)
                var position = 40.0
                var paused = initiallyPaused

                fun performAll() {
                    for (action in actions) {
                        when (action) {
                            PlaybackOperation.PLAY -> { player.mediaControls().onPlay(); paused = false }
                            PlaybackOperation.PAUSE -> { player.mediaControls().onPause(); paused = true }
                            PlaybackOperation.NOTIFICATION_SEEK, PlaybackOperation.SEEK_BAR -> {
                                player.seekTo90(seekBar = action == PlaybackOperation.SEEK_BAR)
                                position = 90.0
                            }
                            PlaybackOperation.VIDEO_SWIPE, PlaybackOperation.SMOOTH_SWIPE -> {
                                player.beginVideoSwipe(smooth = action == PlaybackOperation.SMOOTH_SWIPE)
                                player.moveVideoSwipe(60f - cache.positionSec)
                                player.finishVideoSwipe()
                                position = 60.0
                            }
                            PlaybackOperation.FORWARD, PlaybackOperation.BACKWARD -> {
                                val direction = if (action == PlaybackOperation.FORWARD) 1 else -1
                                player.h.activity.onPropertyChange(PropertyChange.SeekFixed, direction.toFloat())
                                position += direction * 10.0
                            }
                        }
                        if (!busy) {
                            player.drainPlaybackCommands()
                            cache.update("time-pos/full", HomeLaunchMpvShadow.position)
                            cache.update("pause", HomeLaunchMpvShadow.paused)
                        }
                    }
                }
                if (busy) player.withBusyCommandQueue(assertPaused = false, action = ::performAll) else performAll()
                player.drainPlaybackCommands()
                checked++
                if (position != HomeLaunchMpvShadow.position || paused != HomeLaunchMpvShadow.paused) {
                    mismatches++
                    if (sampleFailures.size < 18) {
                        sampleFailures += "busy=$busy pausedAtStart=$initiallyPaused $actions: " +
                            "expected ($position, $paused), got (${HomeLaunchMpvShadow.position}, ${HomeLaunchMpvShadow.paused})"
                    }
                }
            }
        }
        assertEquals(2304, checked)
        assertEquals(sampleFailures.joinToString("\n"), 0, mismatches)
    }

    @Test fun queuedPauseThenNotificationSeekKeepsBothCommands() =
        assertQueuedPauseAndSeek(seekBar = false, pauseFirst = true)

    @Test fun queuedNotificationSeekThenPauseKeepsBothCommands() =
        assertQueuedPauseAndSeek(seekBar = false, pauseFirst = false)

    @Test fun queuedPauseThenSeekBarKeepsBothCommands() =
        assertQueuedPauseAndSeek(seekBar = true, pauseFirst = true)

    @Test fun queuedSeekBarThenPauseKeepsBothCommands() =
        assertQueuedPauseAndSeek(seekBar = true, pauseFirst = false)

    private fun assertQueuedPauseAndSeek(seekBar: Boolean, pauseFirst: Boolean) {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            player.withBusyCommandQueue(assertPaused = false) {
                if (pauseFirst) player.mediaControls().onPause()
                player.seekTo90(seekBar)
                if (!pauseFirst) player.mediaControls().onPause()
            }
            player.drainPlaybackCommands()

            val pause = listOf("pause", "true")
            val seek = if (seekBar) listOf("seek", "90.0", "absolute+exact") else listOf("time-pos", "90.0")
            val expected = if (pauseFirst) listOf(pause, seek) else listOf(seek, pause)
            assertEquals(expected, player.recordedPlaybackCommands())
        }
    }

    @Test fun twoQueuedTenSecondTapsBothReachMpv() {
        assertQueuedRelativeSeeks(absoluteSeekBar = null, relativeCount = 2, expectedPosition = 32.0)
    }

    @Test fun queuedNotificationSeekThenRelativeTapUsesTheAbsoluteTarget() {
        assertQueuedRelativeSeeks(absoluteSeekBar = false, relativeCount = 1, expectedPosition = 100.0)
    }

    @Test fun queuedSeekBarThenRelativeTapUsesTheAbsoluteTarget() {
        assertQueuedRelativeSeeks(absoluteSeekBar = true, relativeCount = 1, expectedPosition = 100.0)
    }

    private fun assertQueuedRelativeSeeks(absoluteSeekBar: Boolean?, relativeCount: Int, expectedPosition: Double) {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.trackSeekPosition = true
            player.withBusyCommandQueue(assertPaused = false) {
                if (absoluteSeekBar != null) player.seekTo90(absoluteSeekBar)
                repeat(relativeCount) { player.h.activity.onPropertyChange(PropertyChange.SeekFixed, 1f) }
            }
            player.drainPlaybackCommands()

            assertEquals(expectedPosition, HomeLaunchMpvShadow.position, 0.0)
            assertEquals(relativeCount, player.recordedPlaybackCommands().count {
                it == listOf("seek", "10.0", "relative")
            })
        }
    }

    @Test fun queuedPlayStillResumesWhenFollowedByNotificationSeek() {
        PlayerFixture().use { player ->
            player.h.gate.onResume()
            HomeLaunchMpvShadow.paused = true
            player.withBusyCommandQueue {
                player.mediaControls().onPlay()
                player.seekTo90(seekBar = false)
            }
            player.drainPlaybackCommands()

            assertTrue(listOf("time-pos", "90.0") in player.recordedPlaybackCommands())
            assertFalse(HomeLaunchMpvShadow.paused)
        }
    }

    @Test fun notificationSeekWaitsForPinchToEndWhenTheCommandQueueIsIdle() {
        assertNotificationSeekSurvivesPinch(queueBusy = false)
    }

    @Test fun notificationSeekSurvivesPinchEndingBeforeTheCommandQueueDrains() {
        assertNotificationSeekSurvivesPinch(queueBusy = true)
    }

    private fun assertNotificationSeekSurvivesPinch(queueBusy: Boolean) {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            try {
                if (queueBusy) {
                    player.withBusyCommandQueue(assertPaused = false) {
                        h.controller.beginDensityGestureForTest()
                        player.seekTo90(seekBar = false)
                        h.controller.endDensityGestureForTest()
                    }
                } else {
                    h.controller.beginDensityGestureForTest()
                    player.drainPlaybackCommands()
                    player.seekTo90(seekBar = false)
                    player.drainPlaybackCommands()
                    assertTrue("No notification seek while both fingers are down", player.recordedPlaybackCommands().isEmpty())
                    h.controller.endDensityGestureForTest()
                }
                player.drainPlaybackCommands()
                assertEquals(listOf(listOf("time-pos", "90.0")), player.recordedPlaybackCommands())
                assertFalse(h.paused)
            } finally {
                h.controller.endDensityGestureForTest()
            }
        }
    }

    @Test fun notificationSeekAlreadyQueuedWhenPinchBeginsRunsAfterPinchEnds() {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            try {
                player.withBusyCommandQueue(assertPaused = false) {
                    player.seekTo90(seekBar = false)
                    h.controller.beginDensityGestureForTest()
                }
                player.drainPlaybackCommands()
                assertTrue(player.recordedPlaybackCommands().isEmpty())
                h.controller.endDensityGestureForTest()
                player.drainPlaybackCommands()
                assertEquals(listOf(listOf("time-pos", "90.0")), player.recordedPlaybackCommands())
            } finally {
                h.controller.endDensityGestureForTest()
            }
        }
    }

    @Test fun pinchQuiescenceTimeoutDoesNotReleaseSeekWhileFingersStayDown() {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            try {
                player.withBusyCommandQueue(assertPaused = false) {
                    h.controller.beginDensityGestureForTest()
                    player.seekTo90(seekBar = false)
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
                }
                player.drainPlaybackCommands()
                assertTrue(player.recordedPlaybackCommands().isEmpty())
                h.controller.endDensityGestureForTest()
                player.drainPlaybackCommands()
                assertEquals(listOf(listOf("time-pos", "90.0")), player.recordedPlaybackCommands())
            } finally {
                h.controller.endDensityGestureForTest()
            }
        }
    }

    @Test fun mediaSessionSeekSupersedesTimelineDragWaitingForItsPreview() {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            h.call("initTrackPreference")
            h.controller.beginScrubForTest()
            h.controller.moveScrubForTest(30.0)
            h.controller.endScrubForTest(30.0)
            h.flush()
            assertEquals(listOf(listOf("seek", "30.0", "absolute+exact")), h.commands)

            h.value<MediaSessionCompat.Callback>("mediaSessionCallback").onSeekTo(90_000)
            h.flush()
            assertTrue(listOf("time-pos", "90.0") in HomeLaunchMpvShadow.events)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            h.flush()
            h.flush()

            assertTrue(HomeLaunchMpvShadow.exactSeeks.isEmpty())
            assertFalse(h.controller.isScrubbingForTest)
            assertFalse(h.paused)
        }
    }

    @Test fun sparseSeekCompletesAtTheFrameAfterItsOwnSeekEvent() {
        PlayerFixture().use { player ->
            val h = player.h
            h.gate.onResume()
            h.call("initTrackPreference")
            h.set("playerReady", true)
            h.controller.beginScrubForTest()
            h.controller.endScrubForTest(2.8)
            h.flush()
            val (command, replyId) = HomeLaunchMpvShadow.exactSeeks.single()
            assertEquals(2.8, command[1].toDouble(), 0.0)

            h.activity.eventCommandReply(replyId, 0)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            h.flush()
            assertTrue("An older restart must leave the seek pending", h.controller.isScrubbingForTest)

            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_SEEK)
            HomeLaunchMpvShadow.position = 4.0
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            h.flush()
            h.flush()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))

            assertEquals(4.0, h.controller.model.playheadT, 0.0)
            assertFalse(h.controller.isScrubbingForTest)
            assertFalse(h.paused)
            assertNull(ShadowToast.getLatestToast())
        }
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

    @Test fun delayedHistoryCannotSeekAfterTheUserChoosesAPosition() {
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
            HomeLaunchMpvShadow.trackSeekPosition = true
            player.mediaControls().onSeekTo(15_000L)
            player.drainPlaybackCommands()
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            player.pump()
            assertEquals(15.0, HomeLaunchMpvShadow.position, .001)
            assertTrue(HomeLaunchMpvShadow.events.none { it.firstOrNull() == "seek" })
        }
    }

    @Test fun failedOpen_returnsCancelledWithTheEndFileReason() {
        PlayerFixture().use { player ->
            val activity = player.h.activity
            player.startEntry()
            player.endEntry(4)
            player.shutdown()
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
            player.startEntry()
            player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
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
            player.startEntry()
            player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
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
            player.stageSavedQueue(state)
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
            player.stageSavedQueue(savedQueue())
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
                player.startEntry()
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
                player.startEntry()
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                player.shutdown()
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
                player.startEntry()
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                player.pump()
                assertEquals(before, ShadowToast.shownToastCount())

                home.resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                assertEquals(activity.getString(R.string.playback_open_failed), ShadowToast.getTextOfLatestToast())
                home.pause().resume()
                assertEquals(before + 1, ShadowToast.shownToastCount())
                player.shutdown()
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
            player.startEntry()
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
            player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
            player.endEntry(2) // MPV_END_FILE_REASON_STOP
            player.pump()
            assertEquals(before, ShadowToast.shownToastCount())

            player.attachFragmentHost()
            player.h.call("onResume")
            assertEquals(before + 1, ShadowToast.shownToastCount())
            assertEquals(activity.getString(R.string.playback_interrupted_error),
                ShadowToast.getTextOfLatestToast())
            player.h.call("onResume")
            assertEquals(before + 1, ShadowToast.shownToastCount())

            player.shutdown()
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
                player.startEntry()
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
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
                val oldEntry = player.entryId
                player.startEntry(oldEntry)
                player.h.call("onNewIntent", startFromHome(home.get(), "replacement"))
                player.attachSurfaceAndConsume()
                val before = ShadowToast.shownToastCount()
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR, oldEntry)
                player.pump()
                assertEquals(before, ShadowToast.shownToastCount())

                player.startEntry()
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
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

    @Test fun replacementRequestUsesItsOwnEntryForReadyFailureAndShutdown() {
        for (sameUri in listOf(false, true)) {
            for (oldStartsBeforeNewSubmission in listOf(false, true)) {
                for (oldEndsAfterNewStart in listOf(false, true)) {
                    verifyReplacementOrder(sameUri, oldStartsBeforeNewSubmission, oldEndsAfterNewStart)
                }
            }
        }
    }

    private fun verifyReplacementOrder(sameUri: Boolean, oldStartsFirst: Boolean, oldEndsLast: Boolean) {
        val browser = Robolectric.buildActivity(FileBrowserActivity::class.java).create().start().resume()
        val home = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                val first = clickBrowserVideo(browser.get())
                browser.pause()
                player.submitFailureRequest(first)
                val a = player.entryId
                if (oldStartsFirst) player.startEntry(a)
                val next = if (sameUri) startFromHomeRecent(home.get(), first.data.toString())
                    else startFromHome(home.get(), "replacement-matrix")
                player.submitFailureRequest(next)
                val b = player.entryId
                assertNotEquals(a, b)
                assertEquals(sameUri, first.data == next.data)
                val before = ShadowToast.shownToastCount()
                if (!oldStartsFirst) player.startEntry(a)
                if (oldEndsLast) player.startEntry(b)
                player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED, a)
                player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART, a)
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR, a)
                player.pump()
                assertEquals("Old START/END must not reach the new launcher", before, ShadowToast.shownToastCount())
                assertFalse(player.h.activity.isFinishing)

                if (!oldEndsLast) player.startEntry(b)
                val newEndReason = if (oldEndsLast) MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR else {
                    player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED, b)
                    player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART, b)
                    MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF
                }
                player.endEntry(newEndReason, b)
                player.shutdown()
                player.pump()
                val result = shadowOf(player.h.activity)
                assertEquals(newEndReason, result.resultIntent.getIntExtra("mpv_end_file_reason", -1))
                if (oldEndsLast) {
                    assertEquals(Activity.RESULT_CANCELED, result.resultCode)
                    assertEquals(before + 1, ShadowToast.shownToastCount())
                    assertEquals(home.get().getString(R.string.playback_open_failed), ShadowToast.getTextOfLatestToast())
                } else {
                    assertEquals(Activity.RESULT_OK, result.resultCode)
                    assertEquals(before, ShadowToast.shownToastCount())
                }
                browser.resume()
                assertEquals(before + if (oldEndsLast) 1 else 0, ShadowToast.shownToastCount())
            }
        } finally {
            home.pause().stop().destroy()
            browser.pause().stop().destroy()
        }
    }

    @Test fun oneShutdownClosesAcceptedReplacementThatHasNotStarted() {
        verifyShutdownBeforeReplacementStarts(reject = false)
    }

    @Test fun oneShutdownClosesRejectedReplacementThatHasNotStarted() {
        verifyShutdownBeforeReplacementStarts(reject = true)
    }

    private fun verifyShutdownBeforeReplacementStarts(reject: Boolean) {
        val home = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                val first = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/A.mkv"))
                player.submitFailureRequest(first)
                player.startEntry()
                player.simulateDeletionAndContinue()
                val a = player.entryId
                player.startEntry(a)
                player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED, a)
                player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART, a)
                player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF, a)
                val before = HomeLaunchMpvShadow.loadReceipts.size
                HomeLaunchMpvShadow.rejectNextLoad = reject
                val replacement = startFromHome(home.get(), "replacement-before-start")
                player.submitFailureRequest(replacement)
                assertEquals(replacement.data, player.h.activity.intent.data)
                assertEquals(before + if (reject) 0 else 1, HomeLaunchMpvShadow.loadReceipts.size)
                player.shutdown()
                player.pump()
                assertTrue("The sole shutdown from the instance must close the pending replacement",
                    player.h.activity.isFinishing)
                val result = shadowOf(player.h.activity)
                assertEquals(Activity.RESULT_CANCELED, result.resultCode)
                assertFalse(result.resultIntent.hasExtra("mpv_end_file_reason"))
                assertFalse(result.resultIntent.hasExtra(MPVActivity.EXTRA_MEDIA_DELETED))
            }
        } finally {
            home.pause().stop().destroy()
        }
    }

    @Test fun oneShutdownClosesReplacementWaitingForItsSurface() {
        PlayerFixture().use { player ->
            player.submitFailureRequest(Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/A.mkv")))
            player.startEntry()
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            val before = HomeLaunchMpvShadow.loadReceipts.size
            val replacement = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/B.mkv"))
                .putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
            player.h.call("onNewIntent", replacement)
            assertNotNull(player.h.value<Any?>("pendingPlayback"))
            player.shutdown()
            player.pump()
            assertNull(player.h.value<Any?>("pendingPlayback"))
            assertEquals(before, HomeLaunchMpvShadow.loadReceipts.size)
            assertEquals(replacement.data, player.h.activity.intent.data)
            val result = shadowOf(player.h.activity)
            assertEquals(Activity.RESULT_CANCELED, result.resultCode)
            assertFalse(result.resultIntent.hasExtra("mpv_end_file_reason"))
            assertFalse(result.resultIntent.hasExtra(MPVActivity.EXTRA_MEDIA_DELETED))
        }
    }

    @Test fun aShutdownFromAnOlderInstanceCannotCloseTheCurrentInstance() {
        val oldOwner = PlayerFixture().use { it.instanceOwnerId }
        PlayerFixture().use { player ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/current.mkv"))
            player.submitFailureRequest(intent)
            player.startEntry()
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            player.shutdown(oldOwner)
            player.pump()
            assertFalse(player.h.activity.isFinishing)
            player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF)
            player.shutdown()
            player.pump()
            val result = shadowOf(player.h.activity)
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF,
                result.resultIntent.getIntExtra("mpv_end_file_reason", -1))
        }
    }

    @Test fun oneShutdownWaitsForTheInFlightDeleteResult() {
        PlayerFixture().use { player ->
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/deleting.mkv"))
            player.submitFailureRequest(intent)
            player.startEntry()
            val success = player.confirmedSyntheticDeletion()
            player.shutdown()
            player.pump()
            assertFalse(player.h.activity.isFinishing)
            player.h.call("completeDeleteSuccess", success)
            player.pump()
            assertTrue(player.h.activity.isFinishing)
            val result = shadowOf(player.h.activity)
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertTrue(result.resultIntent.getBooleanExtra(MPVActivity.EXTRA_MEDIA_DELETED, false))
        }
    }

    @Test fun rejectedBackgroundAppendIsReportedWhenPlayerIsVisibleAndKeepsCurrentResult() {
        PlayerFixture().use { player ->
            val first = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/A.mkv"))
            player.submitFailureRequest(first)
            val a = player.entryId
            player.startEntry(a)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED, a)
            player.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART, a)
            player.pump()
            val beforeToast = ShadowToast.shownToastCount()
            val beforeLoads = HomeLaunchMpvShadow.loadReceipts.size
            HomeLaunchMpvShadow.rejectNextLoad = true
            val append = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/B.mkv"))
            player.accept(append)
            assertTrue(listOf("loadfile", "/synthetic/B.mkv", "append") in HomeLaunchMpvShadow.events)
            assertEquals(beforeLoads, HomeLaunchMpvShadow.loadReceipts.size)
            assertEquals(first.data, player.h.activity.intent.data)
            assertEquals(beforeToast, ShadowToast.shownToastCount())
            assertFalse(HomeLaunchMpvShadow.paused)
            assertFalse(player.h.activity.isFinishing)
            assertFalse(listOf("stop") in HomeLaunchMpvShadow.events)

            player.attachFragmentHost()
            player.h.call("onResume")
            assertEquals(beforeToast + 1, ShadowToast.shownToastCount())
            assertEquals(player.h.activity.getString(R.string.playback_append_failed), ShadowToast.getTextOfLatestToast())
            player.h.call("onResume")
            player.h.gate.onPause()
            player.h.call("onResume")
            assertEquals(beforeToast + 1, ShadowToast.shownToastCount())

            player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF, a)
            player.shutdown()
            player.pump()
            val result = shadowOf(player.h.activity)
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF,
                result.resultIntent.getIntExtra("mpv_end_file_reason", -1))
            assertFalse(result.resultIntent.hasExtra(MPVActivity.EXTRA_MEDIA_DELETED))
            assertEquals(beforeToast + 1, ShadowToast.shownToastCount())
        }
    }

    @Test fun anUnshownAppendFailureSurvivesActivityRecreation() {
        verifyAppendFailureAcrossRecreation(beforeSave = 1, afterSave = 0)
    }

    @Test fun multipleAppendFailuresIncludeRejectionsAfterTheSavedCheckpoint() {
        verifyAppendFailureAcrossRecreation(beforeSave = 1, afterSave = 2)
    }

    @Test fun anEmptyCheckpointStillAcceptsALaterFailureBeforeDestroy() {
        verifyAppendFailureAcrossRecreation(beforeSave = 0, afterSave = 1)
    }

    private fun verifyAppendFailureAcrossRecreation(beforeSave: Int, afterSave: Int) {
        val checkpoint = Bundle()
        val current = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/recreation-A.mkv"))
        val before = ShadowToast.shownToastCount()
        val oldOwner = PlayerFixture().use { old ->
            old.submitFailureRequest(current)
            old.startEntry()
            old.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            old.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            old.pump()
            HomeLaunchMpvShadow.queue.add("/synthetic/recreation-A.mkv")
            old.h.set("playerReady", true)
            repeat(beforeSave) { old.rejectAppend() }
            old.attachFragmentHost()
            old.h.call("onSaveInstanceState", checkpoint)
            assertEquals("/synthetic/recreation-A.mkv", checkpoint.getString("playback_item"))
            assertFalse(checkpoint.toString().contains("private-append-B"))
            repeat(afterSave) { old.rejectAppend() }
            assertEquals(before, ShadowToast.shownToastCount())
            assertFalse(HomeLaunchMpvShadow.paused)
            old.h.call("onDestroy")
            old.instanceOwnerId
        }
        HomeLaunchMpvShadow.queue.clear()

        val afterConsumption = Bundle()
        PlayerFixture().use { rebuilt ->
            rebuilt.h.activity.intent = current
            rebuilt.stageSavedQueue(checkpoint)
            rebuilt.shutdown(oldOwner)
            rebuilt.pump()
            assertFalse(rebuilt.h.activity.isFinishing)
            rebuilt.attachSurfaceAndConsume()
            assertEquals(listOf("/synthetic/recreation-A.mkv"), HomeLaunchMpvShadow.queue)
            rebuilt.startEntry()
            rebuilt.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            rebuilt.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            rebuilt.attachFragmentHost()
            rebuilt.h.call("onResume")
            assertEquals("Each rejected append must be offered after recreation",
                before + beforeSave + afterSave, ShadowToast.shownToastCount())
            assertEquals(rebuilt.h.activity.getString(R.string.playback_append_failed), ShadowToast.getTextOfLatestToast())
            rebuilt.h.call("onSaveInstanceState", afterConsumption)
            rebuilt.h.call("onDestroy")
        }
        HomeLaunchMpvShadow.queue.clear()

        PlayerFixture().use { rebuilt ->
            rebuilt.h.activity.intent = current
            // Exercise reuse of a prior checkpoint as well as a fresh save after consumption.
            rebuilt.stageSavedQueue(if (afterSave > 0) checkpoint else afterConsumption)
            rebuilt.attachSurfaceAndConsume()
            rebuilt.startEntry()
            rebuilt.entryEvent(MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            rebuilt.entryEvent(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
            rebuilt.attachFragmentHost()
            rebuilt.h.call("onResume")
            assertEquals(before + beforeSave + afterSave, ShadowToast.shownToastCount())
            assertFalse(HomeLaunchMpvShadow.paused)
            assertEquals(current.data, rebuilt.h.activity.intent.data)
            rebuilt.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF)
            rebuilt.shutdown()
            rebuilt.pump()
            val result = shadowOf(rebuilt.h.activity)
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_EOF, result.resultIntent.getIntExtra("mpv_end_file_reason", -1))
            assertFalse(result.resultIntent.hasExtra(MPVActivity.EXTRA_MEDIA_DELETED))
        }
    }

    @Test fun aNaturalQueueAdvanceKeepsTheTaskFailurePending() {
        PlayerFixture().use { player ->
            player.submitFailureRequest(Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/session-A.mkv")))
            player.startEntry()
            player.rejectAppend()
            val before = ShadowToast.shownToastCount()
            val next = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/queued-C.mkv"))
            player.accept(next)
            player.startEntry()
            player.pump()
            assertEquals(next.data, player.h.activity.intent.data)
            player.attachFragmentHost()
            player.h.call("onResume")
            assertEquals(before + 1, ShadowToast.shownToastCount())
            player.h.call("onResume")
            assertEquals(before + 1, ShadowToast.shownToastCount())
        }
    }

    @Test fun explicitNewPlaybackDoesNotInheritThePendingAppendFailure() {
        val home = Robolectric.buildActivity(HomeActivity::class.java).create().start().resume()
        try {
            PlayerFixture().use { player ->
                player.submitFailureRequest(Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/session-A.mkv")))
                player.startEntry()
                player.rejectAppend()
                val before = ShadowToast.shownToastCount()
                val next = startFromHome(home.get(), "explicit-new-session")
                player.submitFailureRequest(next)
                player.startEntry()
                player.attachFragmentHost()
                player.h.call("onResume")
                assertEquals(next.data, player.h.activity.intent.data)
                assertEquals(before, ShadowToast.shownToastCount())
            }
        } finally {
            home.pause().stop().destroy()
        }
    }

    @Test fun confirmedDeletionFollowsItsRequestAcrossContinuationAndReplacement() {
        for (deleteInNewRequest in listOf(false, true)) {
            for (sameUri in listOf(false, true)) {
                PlayerFixture().use { player ->
                    val a = Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/A.mkv"))
                    val b = if (sameUri) Intent(a) else Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/B.mkv"))
                    player.submitFailureRequest(a)
                    player.startEntry()
                    if (!deleteInNewRequest) player.simulateDeletionAndContinue()
                    player.submitFailureRequest(b.putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true))
                    player.startEntry()
                    if (deleteInNewRequest) player.simulateDeletionAndContinue()
                    player.h.gate.onPause()
                    player.startEntry()
                    player.endEntry(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR)
                    player.shutdown()
                    player.pump()
                    val result = shadowOf(player.h.activity)
                    assertEquals(Activity.RESULT_CANCELED, result.resultCode)
                    assertEquals(deleteInNewRequest,
                        result.resultIntent.getBooleanExtra(MPVActivity.EXTRA_MEDIA_DELETED, false))
                    assertEquals(MPVLib.MpvEvent.MPV_END_FILE_REASON_ERROR,
                        result.resultIntent.getIntExtra("mpv_end_file_reason", -1))
                }
            }
        }
    }

    @Test fun queuedExplicitPlayOrPauseSurvivesFocusAndHomeInEitherOrder() {
        for (userPauses in listOf(false, true)) {
            for (focusReturnsBeforeHome in listOf(false, true)) {
                for (backgroundAllowed in listOf(false, true)) {
                    PlayerFixture(realVideo = true).use { player ->
                        player.preparePausedForHome()
                        HomeLaunchMpvShadow.paused = !userPauses
                        player.h.set("backgroundPlayMode", if (backgroundAllowed) "always" else "never")
                        player.withBusyCommandQueue(assertPaused = !userPauses) {
                            assertTrue(player.h.binding.playBtn.performClick())
                            player.audioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                            if (focusReturnsBeforeHome) player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
                            player.h.call("onPause")
                        }
                        if (!focusReturnsBeforeHome) {
                            if (userPauses) player.awaitNativeCommand(listOf("pause", "true"))
                            assertTrue(HomeLaunchMpvShadow.paused)
                            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
                            player.audioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
                        }
                        if (!userPauses && backgroundAllowed) {
                            player.awaitNativeCommand(listOf("pause", "false"))
                        } else {
                            repeat(3) { player.pump() }
                            assertTrue(HomeLaunchMpvShadow.paused)
                            assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
                        }
                    }
                }
            }
        }
    }

    private fun startFromHomeRecent(home: HomeActivity, uri: String): Intent {
        val fragment = home.supportFragmentManager.fragments.single()
        val recent = RecentEntity(uri = uri, title = "Synthetic", lastPlayed = 1)
        ReflectionHelpers.callInstanceMethod<Unit>(fragment, "onRecentClick",
            ReflectionHelpers.ClassParameter.from(RecentEntity::class.java, recent))
        return checkNotNull(shadowOf(home).nextStartedActivity)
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
            rebuilt.stageSavedQueue(state)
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
    private class PlayerFixture(
        replace: Boolean = false,
        realVideo: Boolean = false,
        useNativePause: Boolean = false,
    ) : AutoCloseable {
        val h = PlayerControlHarness(realVideo = realVideo, useNativePause = useNativePause)
        private val initialEntry = 1L
        val entryId get() = HomeLaunchMpvShadow.loadReceipts.lastOrNull() ?: initialEntry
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
            val requests = h.value<PlaybackRequestLifecycle>("playbackRequests")
            val request = PlaybackRequestLifecycle.Request(h.activity.intent, null)
            requests.select(request)
            check(requests.submit(request, replacing = false) { initialEntry } ==
                PlaybackRequestLifecycle.Submission.ACCEPTED)
            check(requests.admit(checkNotNull(requests.start(initialEntry))))
            HomeLaunchMpvShadow.currentEntryId = initialEntry
            h.call("beginHistorySession", a)
            MPVLib.addObserver(h.activity)
            h.gate.onPause()
            assertTrue("后台条件正控制", h.gate.isBackground())
            HomeLaunchMpvShadow.events.clear()
            HomeLaunchMpvShadow.loadReceipts.clear()
        }

        fun startEntry(id: Long = entryId) {
            HomeLaunchMpvShadow.currentEntryId = id
            MPVLib.eventStartFile(id)
        }

        fun endEntry(reason: Int, id: Long = entryId, insertedId: Long = 0L, insertedCount: Int = 0) =
            MPVLib.eventEndFile(id, reason, insertedId, insertedCount)

        fun entryEvent(event: Int, id: Long = entryId) = MPVLib.eventPlaybackEntry(id, event)

        val instanceOwnerId get() = h.value<Long>("activePlaybackOwnerId")

        fun shutdown(ownerId: Long = instanceOwnerId) = MPVLib.eventShutdown(ownerId)

        fun stageSavedQueue(state: Bundle) {
            val pending = checkNotNull(h.call("readSavedPlayback", state))
            h.call("selectPlaybackRequest", ReflectionHelpers.getField<Any>(pending, "owner"), state)
            h.set("pendingPlayback", pending)
        }

        fun rejectAppend() {
            val accepted = HomeLaunchMpvShadow.loadReceipts.size
            HomeLaunchMpvShadow.rejectNextLoad = true
            accept(Intent(Intent.ACTION_VIEW, Uri.parse("file:///synthetic/private-append-B.mkv")))
            assertTrue(listOf("loadfile", "/synthetic/private-append-B.mkv", "append") in HomeLaunchMpvShadow.events)
            assertEquals(accepted, HomeLaunchMpvShadow.loadReceipts.size)
            assertFalse(HomeLaunchMpvShadow.rejectNextLoad)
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

        fun mediaControls() = h.value<MediaSessionCompat.Callback>("mediaSessionCallback")

        fun startReplacementForControls(playlistIndex: Int? = null): Long {
            val uri = "file:///synthetic/control-replacement.mp4"
            val lifecycle = h.value<PlaybackRequestLifecycle>("playbackRequests")
            val request = PlaybackRequestLifecycle.Request(Intent(Intent.ACTION_VIEW, Uri.parse(uri)), null)
            check(lifecycle.select(request))
            val entry = 2L
            check(lifecycle.submit(request, replacing = true) { entry } == PlaybackRequestLifecycle.Submission.ACCEPTED)
            if (playlistIndex != null) h.call("beginPendingPlaylistStart", playlistIndex)
            startEntry(entry)
            if (playlistIndex == null) {
                h.controller.setPlaybackUri(uri)
                drainPlaybackCommands()
                HomeLaunchMpvShadow.events.clear()
            }
            return entry
        }

        fun enableNativeControls() {
            h.gate.onResume()
            h.set("playerReady", true)
            h.set("audioManager", h.activity.getSystemService(AudioManager::class.java))
            h.call("initListeners")
            h.value<TimelineController>("timelineController").release()
            h.set("timelineController", h.controller)
            h.controller.attachStripListeners()
            h.value<TouchGestures>("gestures").apply {
                setMetrics(360f, 800f)
                val prefs = h.activity.getSharedPreferences("review-video-inputs", Context.MODE_PRIVATE)
                prefs.edit().putString("gesture_tap_right", "seek").putString("gesture_tap_center", "playpause").apply()
                syncSettings(prefs, h.activity.resources)
            }
            h.binding.player.layout(0, 0, 360, 800)
        }

        private fun sendTouch(view: View, time: Long, action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0)
            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
        }

        fun dragSeekBar(terminal: Int) {
            val bar = h.binding.playbackSeekbar
            bar.layout(0, 0, 360, 60)
            val downTime = SystemClock.uptimeMillis()
            sendTouch(bar, downTime, MotionEvent.ACTION_DOWN, 40f, 30f)
            sendTouch(bar, downTime, MotionEvent.ACTION_MOVE, 265f, 30f)
            sendTouch(bar, downTime, terminal, 265f, 30f)
        }

        private var videoDownTime = 0L

        fun videoTouch(action: Int, x: Float = 180f) {
            if (action == MotionEvent.ACTION_DOWN) videoDownTime = SystemClock.uptimeMillis()
            sendTouch(h.binding.player, videoDownTime, action, x, 400f)
        }

        fun beginVideoSwipe(smooth: Boolean) {
            h.set("smoothSeekGesture", smooth)
            h.set("audioManager", h.activity.getSystemService(AudioManager::class.java))
            h.activity.onPropertyChange(PropertyChange.Init, 0f)
        }

        fun moveVideoSwipe(delta: Float) = h.activity.onPropertyChange(PropertyChange.Seek, delta)

        fun finishVideoSwipe() = h.activity.onPropertyChange(PropertyChange.Finalize, 0f)

        fun beginSeekBarTo90() {
            val bar = h.binding.playbackSeekbar
            bar.max = 240
            bar.progress = 180
            h.value<SeekBar.OnSeekBarChangeListener>("seekBarChangeListener").onStartTrackingTouch(bar)
        }

        fun releaseSeekBar() {
            h.value<SeekBar.OnSeekBarChangeListener>("seekBarChangeListener")
                .onStopTrackingTouch(h.binding.playbackSeekbar)
        }

        fun seekTo90(seekBar: Boolean) {
            if (seekBar) {
                beginSeekBarTo90()
                releaseSeekBar()
            } else {
                mediaControls().onSeekTo(90_000)
            }
        }

        fun drainPlaybackCommands() = repeat(3) { h.flush() }

        fun recordedPlaybackCommands() = synchronized(HomeLaunchMpvShadow.events) {
            HomeLaunchMpvShadow.events.filter { it.firstOrNull() in setOf("pause", "time-pos", "seek") }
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

        fun confirmedSyntheticDeletion(): CurrentMediaDeleteCoordinator.Effect.Success {
            val coordinator = h.value<CurrentMediaDeleteCoordinator>("deleteCoordinator")
            val attempt = checkNotNull(h.value<PlaybackRequestLifecycle>("playbackRequests").playing())
            val uri = checkNotNull(attempt.request.source?.data).toString()
            val operation = coordinator.confirm(CurrentMediaDeleteCoordinator.Snapshot(uri, 10L, 120L, true))
                as CurrentMediaDeleteCoordinator.Effect.Prepare
            coordinator.onPreparationCompleted(operation.sessionId)
            coordinator.onEndFile(operation.sessionId, activePathReleased = true)
            h.set("deletingPlayback", PlaybackRequestLifecycle.Deletion(operation.sessionId, attempt))
            return coordinator.onDeleteFinished(operation.sessionId, success = true)
                as CurrentMediaDeleteCoordinator.Effect.Success
        }

        fun simulateDeletionAndContinue() {
            val success = confirmedSyntheticDeletion()
            h.gate.onResume()
            h.set("deletePlaylistPlan", CurrentMediaPlaylistPlan(listOf("/synthetic/remaining.mkv"),
                "/synthetic/remaining.mkv", 0))
            h.call("completeDeleteSuccess", success)
            pump()
            h.gate.onPause()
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

        fun withBusyCommandQueue(assertPaused: Boolean = true, action: () -> Unit) {
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            MpvCommandGate.executeForCurrentMedia {
                entered.countDown()
                release.await(3, TimeUnit.SECONDS)
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            try {
                action()
                if (assertPaused) assertTrue("尚未达到静默，不能恢复播放", HomeLaunchMpvShadow.paused)
                assertFalse(listOf("pause", "false") in HomeLaunchMpvShadow.events)
            } finally {
                release.countDown()
            }
        }

        fun verifyResumeWaitsForQueue(requestResume: () -> Unit) {
            withBusyCommandQueue(action = requestResume)
            awaitNativeCommand(listOf("pause", "false"))
            assertFalse(HomeLaunchMpvShadow.paused)
        }

        fun assertForegroundReplacement(b: String) {
            assertEquals("应用内显式选播应清旧队列再替换，不能追加", listOf(
                listOf("playlist-clear"), listOf("set", "playlist-start", "auto"), listOf("loadfile", b, "replace")), HomeLaunchMpvShadow.events)
            assertFalse("应用内显式选播不能再次退后台", HomeLaunchActivityShadow.moveTaskToBackCalls > 0)
        }
        override fun close() {
            MPVLib.removeObserver(h.activity)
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
    @Implementation fun loadFileWithEntryId(args: Array<out String>): Long {
        if (rejectNextLoad) {
            rejectNextLoad = false
            events.add(listOf("loadfile") + args)
            return 0L
        }
        command(arrayOf("loadfile", *args))
        return nextEntryId.incrementAndGet().toLong().also { loadReceipts.add(it) }
    }

    @Implementation fun command(command: Array<out String>) {
        events.add(command.toList())
        if (command.firstOrNull() == "loadfile" && command.getOrNull(2) == "append") queue.add(command[1])
        if (command.firstOrNull() == "playlist-play-index") playingIndex = command[1].toInt()
        if (trackSeekPosition && command.firstOrNull() == "seek") {
            val target = command[1].toDouble()
            position = if (command.getOrNull(2) == "relative") position + target else target
        }
    }
    @Implementation fun commandWithStatus(command: Array<out String>): Int {
        command(command)
        val delta = when (command.firstOrNull()) {
            "playlist-prev" -> -1
            "playlist-next" -> 1
            else -> return 0
        }
        val target = playingIndex + delta
        if (target !in queue.indices) return -12
        playingIndex = target
        return 0
    }
    @Implementation fun commandAsync(command: Array<out String>, replyId: Long): Int {
        exactSeeks.add(command.toList() to replyId)
        return 0
    }
    @Implementation fun seekForEntry(entryId: Long, entryEpoch: Long, command: Array<out String>, replyId: Long): Int {
        if (playingIndex < 0 || entryId != (playlistEntryIds[playingIndex] ?: currentEntryId)) return -10
        if (replyId in 1L..PlaybackPositionLedger.USER_SEEK_REPLY_BASE) return commandAsync(command, replyId)
        val status = if (command.take(2) == listOf("set", "pause")) {
            setPropertyBoolean("pause", command[2] == "yes")
            0
        } else if (command.take(2) == listOf("set", "time-pos")) {
            setPropertyDouble("time-pos", command[2].toDouble())
            0
        } else {
            commandWithStatus(command)
        }
        if (status >= 0 && trackSeekPosition && replyId > PlaybackPositionLedger.USER_SEEK_REPLY_BASE) {
            // Tests that control native delivery disable position tracking and supply their own reply.
            onUserSeekSucceeded?.let { deliver -> Handler(Looper.getMainLooper()).post { deliver(replyId) } }
        }
        return status
    }
    @Implementation fun playbackEntryEpoch(): Long = 0L
    @Implementation fun setPropertyDouble(property: String, value: Double) {
        events.add(listOf(property, value.toString()))
        if (trackSeekPosition && property == "time-pos") position = value
    }
    @Implementation fun smbSetActivePlayPath(ownerId: Long, uri: String?) {}
    @Implementation fun setPropertyString(property: String, value: String) { events.add(listOf("set", property, value)) }
    @Implementation fun getPropertyString(property: String): String? {
        if (property == "path") return currentPath
        val index = property.removePrefix("playlist/").substringBefore('/').toIntOrNull() ?: return null
        return when (property.substringAfterLast('/')) {
            "filename" -> queue.getOrNull(index)
            "id" -> (playlistEntryIds[index] ?: currentEntryId.takeIf { index == playingIndex })?.toString()
            else -> null
        }
    }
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
        "time-pos", "time-pos/full" -> position
        "duration" -> duration
        "speed" -> 1.0
        else -> 0.0
    }
    companion object {
        val events = Collections.synchronizedList(mutableListOf<List<String>>())
        val exactSeeks = Collections.synchronizedList(mutableListOf<Pair<List<String>, Long>>())
        val loadReceipts = Collections.synchronizedList(mutableListOf<Long>())
        private val nextEntryId = java.util.concurrent.atomic.AtomicInteger(100)
        val queue = mutableListOf<String>()
        var playingIndex = 0
        var currentEntryId = 1L
        val playlistEntryIds = mutableMapOf<Int, Long>()
        var paused = false
        var position = 12.0
        var duration: Double? = 120.0
        var currentPath: String? = null
        var trackSeekPosition = false
        var onUserSeekSucceeded: ((Long) -> Unit)? = null
        var rejectNextLoad = false
        fun reset() {
            events.clear()
            exactSeeks.clear()
            loadReceipts.clear()
            queue.clear()
            playingIndex = 0
            currentEntryId = 1L
            playlistEntryIds.clear()
            paused = false
            position = 12.0
            duration = 120.0
            currentPath = null
            trackSeekPosition = false
            onUserSeekSucceeded = null
            rejectNextLoad = false
        }
        @JvmStatic @Implementation fun __staticInitializer__() {
            val instance = MPVLib::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            ReflectionHelpers.setStaticField(MPVLib::class.java, "INSTANCE", instance)
            ReflectionHelpers.setStaticField(MPVLib::class.java, "observers", mutableListOf<MPVLib.EventObserver>())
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
