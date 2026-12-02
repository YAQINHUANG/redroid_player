package `is`.xyz.mpv.timeline

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.preference.PreferenceManager
import android.support.v4.media.session.MediaSessionCompat
import android.widget.SeekBar
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.PropertyChange
import `is`.xyz.mpv.R
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.TouchGestures
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import `is`.xyz.mpv.player.PlayerControlHarness
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"],
    shadows = [HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewInputTransitionTest {
    @Test fun pickingAPlaylistRowKeepsTheOldQueuedSeekOffTheNewMovie() = screen(paused = true) {
        HomeLaunchMpvShadow.queue.addAll(listOf("first.mkv", "second.mkv"))
        HomeLaunchMpvShadow.playlistEntryIds.putAll(mapOf(0 to 1L, 1 to 2L))
        val onClose: () -> Unit = {}
        h.call("openPlaylistMenu", onClose)
        val dialog = checkNotNull(ShadowDialog.getLatestDialog())
        val list = checkNotNull(dialog.findViewById<RecyclerView>(R.id.list))
        list.measure(
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY),
        )
        list.layout(0, 0, 800, 700)
        val second = checkNotNull(list.findViewHolderForAdapterPosition(1))

        busy {
            media.onSeekTo(90_000)
            assertTrue(second.itemView.performClick())
            assertEquals(1, HomeLaunchMpvShadow.playingIndex)
            HomeLaunchMpvShadow.position = 5.0
        }

        assertFalse(dialog.isShowing)
        positionIs(5.0)
    }

    @Test fun deletingMediaBlocksRemoteAndTimelineInput() = screen(paused = true, realVideo = true) {
        busy {
            swipeStart(false)
            swipeMove(48f)
            swipeEnd()
            beginBar(75)
            endBar()
            h.set("deleteBusy", true)
            h.call("setDeleteBusy", true)
            c.quiesceMediaAccess()
            media.onSeekTo(90_000)
            media.onPlay()
            media.onSkipToNext()
            assertTrue(h.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS)))
            val down = SystemClock.uptimeMillis()
            val press = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 100f, 30f, 0)
            try {
                assertFalse(h.binding.timelineDetailStrip.onTouchEvent(press))
            } finally {
                press.recycle()
            }
        }
        positionIs(12.0)
        pausedIs(true)
        assertTrue(events().none { it.first().startsWith("playlist-") })
        assertTrue(HomeLaunchMpvShadow.exactSeeks.isEmpty())
    }

    internal class Screen(val h: PlayerControlHarness, val c: TimelineController) {
        val media = h.value<MediaSessionCompat.Callback>("mediaSessionCallback")
        val cache = h.value<Utils.PlaybackStateCache>("psc")
        val files = h.value<PlaybackRequestLifecycle>("playbackRequests")
        val bar = h.binding.playbackSeekbar
        val barInput = h.value<SeekBar.OnSeekBarChangeListener>("seekBarChangeListener")
        val strip get() = h.binding.timelineDetailStrip.listener!!
        val main = shadowOf(Looper.getMainLooper())

        fun drain() {
            repeat(4) {
                assertTrue("Command queue did not drain", MpvCommandGate.awaitIdle(3_000))
                main.idle()
            }
        }
        fun busy(action: () -> Unit) {
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            MpvCommandGate.execute {
                entered.countDown()
                release.await(30, TimeUnit.SECONDS)
            }
            try {
                assertTrue(entered.await(3, TimeUnit.SECONDS))
                action()
            } finally {
                release.countDown()
            }
            drain()
        }
        fun events() = synchronized(HomeLaunchMpvShadow.events) { HomeLaunchMpvShadow.events.toList() }
        fun positionIs(t: Double) = assertEquals("mpv events=" + events(), t, HomeLaunchMpvShadow.position, .001)
        fun pausedIs(paused: Boolean) = assertEquals("mpv events=" + events(), paused, HomeLaunchMpvShadow.paused)
        fun beginBar(seconds: Int) {
            bar.max = 240
            barInput.onStartTrackingTouch(bar)
            barInput.onProgressChanged(bar, seconds * 2, true)
        }
        fun endBar() = barInput.onStopTrackingTouch(bar)
        fun swipeStart(smooth: Boolean) {
            h.set("smoothSeekGesture", smooth)
            h.activity.onPropertyChange(PropertyChange.Init, 0f)
        }
        fun swipeMove(delta: Float) = h.activity.onPropertyChange(PropertyChange.Seek, delta)
        fun swipeEnd() = h.activity.onPropertyChange(PropertyChange.Finalize, 0f)
        fun fixed(steps: Int) = h.activity.onPropertyChange(PropertyChange.SeekFixed, steps.toFloat())
        fun beginScrub() = c.beginScrubForTest()
        fun finishScrub(at: Double) {
            c.endScrubForTest(at)
            drain()
            val id = HomeLaunchMpvShadow.exactSeeks.last().second
            c.onMpvCommandReply(id, 0)
            c.onMpvSeekStarted()
            HomeLaunchMpvShadow.position = at
            c.onMpvPlaybackRestart()
            drain()
        }
        fun touchVideo(down: Long, offset: Long, action: Int, x: Float) {
            val event = MotionEvent.obtain(down, down + offset, action, x, 180f, 0)
            try { h.binding.player.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        fun playlistStartsWhileIncomplete() {
            HomeLaunchMpvShadow.queue.add("first.mkv")
            h.call("beginPendingPlaylistStart", 1)
            request(2, true)
            h.activity.eventStartFile(2)
            assertFalse(checkNotNull(files.playing()).admitted)
        }
        fun requireSelectedPlaylistEntry() {
            repeat(4) { main.idleFor(Duration.ofMillis(61)); drain() }
            assertTrue("Native events=" + events() + " admitted=" + files.playing()?.admitted,
                listOf("playlist-play-index", "1") in events() && files.playing()?.admitted == true)
        }
        fun request(entry: Long, replacing: Boolean) {
            val req = PlaybackRequestLifecycle.Request(Intent(Intent.ACTION_VIEW), null)
            assertTrue(files.select(req))
            assertEquals(PlaybackRequestLifecycle.Submission.ACCEPTED, files.submit(req, replacing) { entry })
            HomeLaunchMpvShadow.currentEntryId = entry
        }
        fun switchFile(entry: Long = 2L, pos: Double = 5.0) {
            request(entry, true)
            h.activity.eventStartFile(entry)
            main.idle()
            assertEquals(entry, files.playing()?.entryId)
            assertTrue(checkNotNull(files.playing()).admitted)
            c.setPlaybackUri("file:///review-movie-" + entry + ".mkv")
            HomeLaunchMpvShadow.position = pos
            cache.update("time-pos/full", pos)
            c.onPlaybackTime(pos)
        }
    }

    internal fun screen(
        paused: Boolean = false,
        position: Double = 12.0,
        realVideo: Boolean = false,
        synchronousThumbnails: Boolean = false,
        body: Screen.() -> Unit,
    ) {
        val previousReplySink = HomeLaunchMpvShadow.onUserSeekSucceeded
        HomeLaunchMpvShadow.reset()
        PlayerControlHarness(realVideo = realVideo).use { h ->
            h.gate.onResume()
            h.set("playerReady", true)
            h.call("initTrackPreference")
            h.set("audioManager", h.activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            if (realVideo) {
                val prefs = PreferenceManager.getDefaultSharedPreferences(h.activity)
                prefs.edit().putString("gesture_horiz", "seek").commit()
                h.set("gestures", TouchGestures(h.activity).apply {
                    syncSettings(prefs, h.activity.resources)
                    setMetrics(800f, 400f)
                })
            }
            h.controller.release()
            h.call("setupTimeline")
            val wired = h.value<TimelineController>("timelineController")
            val hostField = TimelineController::class.java.getDeclaredField("host").apply { isAccessible = true }
            val realHost = hostField.get(wired) as TimelineController.Host
            wired.release()
            // The notification-order matrix controls when the independent thumbnail worker finishes.
            val thumbnails = if (synchronousThumbnails) object : FilmstripFrameSource {
                override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): android.graphics.Bitmap? = null
            } else null
            val c = TimelineController(
                realHost,
                idleGrabDispatcher = IdleGrabDispatcher { },
                filmstripFrameSource = thumbnails,
                filmstripWorkerExecutor = if (synchronousThumbnails) java.util.concurrent.Executor { it.run() } else null,
            )
            h.set("timelineController", c)
            c.setPlaybackUri("file:///review-movie-1.mkv")
            c.attachStripListeners()
            val s = Screen(h, c)
            HomeLaunchMpvShadow.onUserSeekSucceeded = { h.activity.eventCommandReply(it, 0) }
            try {
                s.request(1, false)
                assertTrue(s.files.admit(checkNotNull(s.files.start(1))))
                s.cache.update("pause", paused)
                s.cache.update("duration/full", 120.0)
                s.cache.update("time-pos/full", position)
                HomeLaunchMpvShadow.paused = paused
                HomeLaunchMpvShadow.position = position
                HomeLaunchMpvShadow.trackSeekPosition = true
                c.onDurationOrViewport(120.0, 800f)
                c.onPlaybackTime(position)
                h.binding.timelineDetailStrip.bindModel(c.model)
                h.binding.timelineMiniStrip.bindModel(c.model)
                s.drain()
                HomeLaunchMpvShadow.events.clear()
                s.body()
            } finally {
                HomeLaunchMpvShadow.onUserSeekSucceeded = previousReplySink
                c.release()
                s.drain()
            }
        }
    }

    @Test fun queuedKeyframeSwipeThenRelativeStepUsesTheSwipeTarget() = screen(paused = true) {
        busy { swipeStart(false); swipeMove(48f); swipeEnd(); fixed(1) }
        positionIs(70.0)
    }
    @Test fun queuedSmoothSwipeThenRelativeStepUsesTheSwipeTarget() = screen(paused = true) {
        busy { swipeStart(true); swipeMove(48f); swipeEnd(); fixed(1) }
        positionIs(70.0)
    }
    @Test fun queuedKeyframeSwipeThenPausePreservesItsPosition() = screen {
        busy { swipeStart(false); swipeMove(48f); swipeEnd(); media.onPause() }
        pausedIs(true)
        positionIs(60.0)
    }
    @Test fun smoothSwipeCompletesEvenWhenLiftPrecedesDrain() = screen {
        busy { swipeStart(true); swipeMove(48f); swipeEnd() }
        pausedIs(false)
        positionIs(60.0)
    }
    @Test fun smoothSwipeWithIdleQueueLandsAndResumes() = screen {
        swipeStart(true); swipeMove(48f); drain(); swipeEnd(); drain()
        positionIs(60.0)
        pausedIs(false)
    }
    @Test fun keyframeSwipeAndRelativeStepWithIdleQueueUseCorrectBase() = screen(paused = true) {
        swipeStart(false); swipeMove(48f); swipeEnd(); drain(); fixed(1); drain()
        positionIs(70.0)
    }
    @Test fun explicitPauseDuringSmoothSwipeSurvivesFingerLift() = screen {
        swipeStart(true); swipeMove(48f); drain()
        media.onPause(); drain(); pausedIs(true)
        swipeEnd(); drain()
        pausedIs(true)
    }
    @Test fun explicitPlayBeforeNewScrubDoesNotStartPlaybackUnderFinger() = screen(paused = true) {
        busy { media.onPlay(); beginScrub(); assertTrue(c.isScrubbingForTest) }
        assertTrue(c.isScrubbingForTest)
        pausedIs(true)
        finishScrub(45.0)
        pausedIs(false)
    }
    @Test fun queuedPauseBeforeNewScrubSurvivesCommit() = screen {
        busy { media.onPause(); beginScrub() }
        pausedIs(true)
        finishScrub(45.0)
        pausedIs(true)
    }
    @Test fun seekBarStartedOnOldMovieCannotSeekNewMovieOnLift() = screen(paused = true) {
        beginBar(90)
        switchFile()
        endBar(); drain()
        positionIs(5.0)
    }
    @Test fun retiredVideoHorizontalSwipeCannotSeekTheNextMovie() = screen(paused = true) {
        swipeStart(false); swipeMove(8f); drain(); positionIs(20.0)
        switchFile()
        swipeMove(48f); swipeEnd(); drain()
        positionIs(5.0)
    }
    @Test fun freshSeekBarOnReplacementMovieWorks() = screen(paused = true) {
        switchFile()
        beginBar(90); endBar(); drain()
        positionIs(90.0)
    }
    @Test fun oldQueuedSeekCannotCrossMovieSwitch() = screen(paused = true) {
        busy { media.onSeekTo(90_000); switchFile() }
        positionIs(5.0)
    }
    @Test fun replacingMovieDuringPinchDiscardsDeferredSeek() = screen(paused = true) {
        strip.onDensityGestureStart(); drain()
        media.onSeekTo(90_000); drain(); positionIs(12.0)
        switchFile()
        strip.onDensityGestureEnd(); drain()
        positionIs(5.0)
    }
    @Test fun destroyedActivityDropsDeferredSameMovieSeek() = screen(paused = true) {
        strip.onDensityGestureStart(); drain()
        media.onSeekTo(90_000); drain()
        h.gate.onDestroy(); c.release(); drain()
        positionIs(12.0)
    }
    @Test fun densityWithTimelyAckStartsOnlyAfterPlaybackPaused() = screen {
        strip.onDensityGestureStart(); drain()
        assertTrue(strip.canApplyDensityGesture())
        pausedIs(true)
        strip.onDensityGestureEnd(); drain()
        pausedIs(false)
    }
    @Test fun latePinchAcknowledgementCannotEnableZoomOnAPlayingMovie() = screen {
        busy {
            strip.onDensityGestureStart()
            main.idleFor(Duration.ofMillis(1_105))
            assertFalse(strip.canApplyDensityGesture())
        }
        assertFalse("canApply=" + strip.canApplyDensityGesture() + " paused=" + HomeLaunchMpvShadow.paused,
            strip.canApplyDensityGesture() && !HomeLaunchMpvShadow.paused)
        strip.onDensityGestureEnd(); drain()
    }
    @Test fun cancelledPinchReleasesEarlierExplicitSeeksInOrder() = screen(paused = true) {
        strip.onDensityGestureStart(); drain()
        media.onSeekTo(90_000); fixed(1); drain()
        positionIs(12.0)
        strip.onDensityGestureCancel(); drain()
        positionIs(100.0)
    }
    @Test fun deferredSeekStaysFencedAcrossSecondPinch() = screen(paused = true) {
        strip.onDensityGestureStart(); drain()
        media.onSeekTo(90_000); drain()
        busy { strip.onDensityGestureEnd(); strip.onDensityGestureStart() }
        positionIs(12.0)
        strip.onDensityGestureEnd(); drain()
        positionIs(90.0)
    }
    @Test fun playQueuedBeforePinchRestoresPlayingOnLift() = screen(paused = true) {
        busy { media.onPlay(); strip.onDensityGestureStart() }
        assertTrue(strip.canApplyDensityGesture()); pausedIs(true)
        strip.onDensityGestureEnd(); drain()
        pausedIs(false)
    }
    @Test fun pauseQueuedBeforePinchPersistsAfterLift() = screen {
        busy { media.onPause(); strip.onDensityGestureStart() }
        strip.onDensityGestureEnd(); drain()
        pausedIs(true)
    }
    @Test fun mediaSeekIssuedInBackgroundStillWorksForCurrentMovie() = screen(paused = true) {
        h.gate.onPause(); c.onHostPresentationPaused()
        media.onSeekTo(90_000); drain()
        positionIs(90.0)
    }
    @Test fun normalPlaybackRestoresAfterMatchingScrubCommit() = screen {
        beginScrub(); pausedIs(true)
        finishScrub(45.0)
        pausedIs(false)
    }
    @Test fun newMovieIgnoresPhysicalHorizontalSwipeThatStartedOnOldMovie() = screen(paused = true, realVideo = true) {
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, 140f)
        touchVideo(down, 16, MotionEvent.ACTION_MOVE, 240f)
        touchVideo(down, 32, MotionEvent.ACTION_MOVE, 400f)
        drain()
        assertTrue("The production touch listener must deliver a seek: " + events(), events().any { it.first() == "seek" })
        switchFile()
        touchVideo(down, 48, MotionEvent.ACTION_MOVE, 650f)
        touchVideo(down, 65, MotionEvent.ACTION_UP, 650f)
        drain()
        positionIs(5.0)
    }
    @Test fun regularPhysicalHorizontalSwipeFeedsPlayer() = screen(paused = true, realVideo = true) {
        val down = SystemClock.uptimeMillis()
        touchVideo(down, 0, MotionEvent.ACTION_DOWN, 140f)
        touchVideo(down, 16, MotionEvent.ACTION_MOVE, 240f)
        touchVideo(down, 32, MotionEvent.ACTION_MOVE, 400f)
        touchVideo(down, 48, MotionEvent.ACTION_UP, 400f)
        drain()
        assertTrue("The production touch listener must deliver a seek: " + events(), events().any { it.first() == "seek" })
        assertTrue(HomeLaunchMpvShadow.position > 12.0)
    }
    @Test fun playlistStartAcceptsTheChosenItemWhenItsCountArrivesLate() = screen {
        playlistStartsWhileIncomplete()
        busy {
            main.idleFor(Duration.ofMillis(51))
            HomeLaunchMpvShadow.queue.add("second.mkv")
        }
        requireSelectedPlaylistEntry()
    }
    @Test fun progressBarSeekCannotCancelPendingPlaylistStartRetry() = screen {
        playlistStartsWhileIncomplete()
        busy {
            main.idleFor(Duration.ofMillis(51))
            HomeLaunchMpvShadow.queue.add("second.mkv")
            beginBar(90); endBar()
        }
        requireSelectedPlaylistEntry()
    }
    @Test fun notificationSeekCannotCancelPendingPlaylistStartRetry() = screen {
        playlistStartsWhileIncomplete()
        busy {
            main.idleFor(Duration.ofMillis(51))
            HomeLaunchMpvShadow.queue.add("second.mkv")
            media.onSeekTo(90_000)
        }
        requireSelectedPlaylistEntry()
    }
    @Test fun deleteFenceRejectsAnEarlierUserSeek() = screen(paused = true) {
        busy { media.onSeekTo(90_000); h.set("deleteBusy", true); c.quiesceMediaAccess() }
        positionIs(12.0)
    }
    @Test fun newGestureAfterMovieSwitchUsesNewPosition() = screen(paused = true) {
        switchFile()
        swipeStart(false); swipeMove(10f); swipeEnd(); drain()
        positionIs(15.0)
    }
    @Test fun pendingExplicitPlayIsRespectedAfterPauseAndFinalScrubCommit() = screen(paused = true) {
        busy { media.onPlay(); beginScrub() }
        finishScrub(45.0)
        pausedIs(false)
    }
    @Test fun backgroundMediaControlCanRetireWithoutSeekingAfterDestroy() = screen(paused = true) {
        busy {
            h.gate.onPause(); c.onHostPresentationPaused()
            media.onSeekTo(90_000); h.gate.onDestroy(); c.release()
        }
        positionIs(12.0)
    }

    @Test fun oldSmoothSwipeCannotResumeANewlyPausedMovie() = screen {
        swipeStart(true); swipeMove(8f); drain()
        switchFile()
        media.onPause(); drain(); pausedIs(true)
        swipeEnd(); drain()
        pausedIs(true)
    }
    @Test fun playRequestedWhileAlreadyScrubbingCanTakeOver() = screen(paused = true) {
        beginScrub()
        assertTrue(c.isScrubbingForTest)
        media.onPlay(); drain()
        assertFalse(c.isScrubbingForTest)
        pausedIs(false)
    }
    @Test fun playPendingBeforePhysicalTimelineDragDoesNotRunUnderFinger() = screen(paused = true) {
        val view = h.binding.timelineDetailStrip
        view.layout(0, 0, 800, 100)
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int, offset: Long, x: Float) {
            val e = MotionEvent.obtain(down, down + offset, action, x, 50f, 0)
            try { assertTrue(view.dispatchTouchEvent(e)) } finally { e.recycle() }
        }
        busy {
            media.onPlay()
            touch(MotionEvent.ACTION_DOWN, 0, 650f)
            touch(MotionEvent.ACTION_MOVE, 20, 400f)
            assertTrue(c.isScrubbingForTest)
        }
        assertTrue(c.isScrubbingForTest)
        pausedIs(true)
        touch(MotionEvent.ACTION_UP, 40, 400f)
    }
    private fun physicalBarAcrossSwitch(replace: Boolean) = screen(paused = true, realVideo = true) {
        val down = SystemClock.uptimeMillis()
        bar.layout(0, 0, 800, 64)
        bar.max = 240
        fun touch(action: Int, dt: Long, x: Float) {
            val e = MotionEvent.obtain(down, down + dt, action, x, 30f, 0)
            try { assertTrue(bar.dispatchTouchEvent(e)) } finally { e.recycle() }
        }
        touch(MotionEvent.ACTION_DOWN, 0, 150f)
        touch(MotionEvent.ACTION_MOVE, 20, 600f)
        assertTrue("SeekBar tracking started", h.value<TimelineGestureLock>("timelineGestureLock").owner == GestureLockOwner.SEEKBAR)
        if (replace) switchFile()
        touch(MotionEvent.ACTION_UP, 40, 600f)
        drain()
        if (replace) positionIs(5.0) else assertTrue("Native events=" + events(), HomeLaunchMpvShadow.position > 60.0)
    }
    @Test fun physicalSeekBarFromOldMovieCannotCommitOnNewMovie() = physicalBarAcrossSwitch(true)
    @Test fun ordinaryPhysicalSeekBarCommits() = physicalBarAcrossSwitch(false)
    @Test fun physicalSmoothSwipeDuringQueueDelayStillMovesPlayback() = screen(realVideo = true) {
        h.set("smoothSeekGesture", true)
        val down = SystemClock.uptimeMillis()
        busy {
            touchVideo(down, 0, MotionEvent.ACTION_DOWN, 140f)
            touchVideo(down, 16, MotionEvent.ACTION_MOVE, 240f)
            touchVideo(down, 32, MotionEvent.ACTION_MOVE, 400f)
            touchVideo(down, 48, MotionEvent.ACTION_UP, 400f)
        }
        assertTrue("Native events=" + events(), HomeLaunchMpvShadow.position > 12.0)
        pausedIs(false)
    }

    private enum class Control { NOTIFICATION90, BAR60, ADD10, SUB10, PAUSE, PLAY, FRAME50, SMOOTH50 }

    private fun Screen.perform(control: Control, idle: Boolean) {
        when (control) {
            Control.NOTIFICATION90 -> media.onSeekTo(90_000)
            Control.BAR60 -> { beginBar(60); endBar() }
            Control.ADD10 -> fixed(1)
            Control.SUB10 -> fixed(-1)
            Control.PAUSE -> media.onPause()
            Control.PLAY -> media.onPlay()
            Control.FRAME50, Control.SMOOTH50 -> {
                swipeStart(control == Control.SMOOTH50)
                swipeMove(50f - cache.position / 1000f)
                if (idle) drain()
                swipeEnd()
            }
        }
        if (idle) {
            drain()
            cache.update("time-pos/full", HomeLaunchMpvShadow.position)
            cache.update("pause", HomeLaunchMpvShadow.paused)
        }
    }

    private fun orderedPairs(pausedAtStart: Boolean, busyQueue: Boolean, prefix: Control? = null) {
        val failures = mutableListOf<String>()
        var cases = 0
        for (first in Control.values()) for (second in Control.values()) {
            var pos = 35.0
            var paused = pausedAtStart
            val sequence = listOfNotNull(prefix, first, second)
            for (operation in sequence) {
                when (operation) {
                    Control.NOTIFICATION90 -> pos = 90.0
                    Control.BAR60 -> pos = 60.0
                    Control.ADD10 -> pos += 10.0
                    Control.SUB10 -> pos -= 10.0
                    Control.PAUSE -> paused = true
                    Control.PLAY -> paused = false
                    Control.FRAME50, Control.SMOOTH50 -> pos = 50.0
                }
            }
            screen(pausedAtStart, 35.0) {
                val action = { sequence.forEach { perform(it, idle = !busyQueue) } }
                if (busyQueue) busy(action) else action()
                val actual = HomeLaunchMpvShadow.position
                val actualPaused = HomeLaunchMpvShadow.paused
                if (kotlin.math.abs(actual - pos) > 0.001 || actualPaused != paused) {
                    failures += sequence.joinToString(">") { it.name } + " expected=" + pos + "/" + paused +
                        " actual=" + actual + "/" + actualPaused + " commands=" + events()
                }
            }
            cases++
        }
        println("MATRIX initialPaused=" + pausedAtStart + " busy=" + busyQueue + " prefix=" + (prefix?.name ?: "-") + " cases=" + cases + " failed=" + failures.size)
        failures.forEach { println("MATRIX_MISMATCH " + it) }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun allOrderedPairsPlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false)
    @Test fun allOrderedPairsPausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false)
    @Test fun allOrderedPairsPlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true)
    @Test fun allOrderedPairsPausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true)

    @Test fun triplesFromNotification90PlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.NOTIFICATION90)
    @Test fun triplesFromNotification90PlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.NOTIFICATION90)
    @Test fun triplesFromNotification90PausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.NOTIFICATION90)
    @Test fun triplesFromNotification90PausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.NOTIFICATION90)
    @Test fun triplesFromBar60PlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.BAR60)
    @Test fun triplesFromBar60PlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.BAR60)
    @Test fun triplesFromBar60PausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.BAR60)
    @Test fun triplesFromBar60PausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.BAR60)
    @Test fun triplesFromAdd10PlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.ADD10)
    @Test fun triplesFromAdd10PlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.ADD10)
    @Test fun triplesFromAdd10PausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.ADD10)
    @Test fun triplesFromAdd10PausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.ADD10)
    @Test fun triplesFromSub10PlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.SUB10)
    @Test fun triplesFromSub10PlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.SUB10)
    @Test fun triplesFromSub10PausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.SUB10)
    @Test fun triplesFromSub10PausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.SUB10)
    @Test fun triplesFromPausePlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.PAUSE)
    @Test fun triplesFromPausePlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.PAUSE)
    @Test fun triplesFromPausePausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.PAUSE)
    @Test fun triplesFromPausePausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.PAUSE)
    @Test fun triplesFromPlayPlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.PLAY)
    @Test fun triplesFromPlayPlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.PLAY)
    @Test fun triplesFromPlayPausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.PLAY)
    @Test fun triplesFromPlayPausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.PLAY)
    @Test fun triplesFromFrame50PlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.FRAME50)
    @Test fun triplesFromFrame50PlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.FRAME50)
    @Test fun triplesFromFrame50PausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.FRAME50)
    @Test fun triplesFromFrame50PausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.FRAME50)
    @Test fun triplesFromSmooth50PlayingIdle() = orderedPairs(pausedAtStart = false, busyQueue = false, prefix = Control.SMOOTH50)
    @Test fun triplesFromSmooth50PlayingBusy() = orderedPairs(pausedAtStart = false, busyQueue = true, prefix = Control.SMOOTH50)
    @Test fun triplesFromSmooth50PausedIdle() = orderedPairs(pausedAtStart = true, busyQueue = false, prefix = Control.SMOOTH50)
    @Test fun triplesFromSmooth50PausedBusy() = orderedPairs(pausedAtStart = true, busyQueue = true, prefix = Control.SMOOTH50)
}
