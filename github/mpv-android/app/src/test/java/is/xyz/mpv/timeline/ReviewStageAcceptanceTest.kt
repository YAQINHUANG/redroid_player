package `is`.xyz.mpv.timeline

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewStageAcceptanceTest {
    class Host(var pausedState: Boolean, var length: Double) : TimelineController.Host {
        var reported = 1.0
        var live: Double? = 1.0
        var detailVisible = true
        var opens = 0
        val strip = TimelineStripView(RuntimeEnvironment.getApplication())
        val mini = TimelineStripView(RuntimeEnvironment.getApplication())
        val commits = mutableListOf<Double>()
        val previews = mutableListOf<Double>()
        val exact = mutableListOf<Pair<Double, Long>>()
        val lock = TimelineGestureLock()
        override fun context(): android.content.Context = RuntimeEnvironment.getApplication()
        override fun isPaused() = pausedState
        override fun setPaused(paused: Boolean) { pausedState = paused }
        override fun isMuted() = false
        override fun setMuted(muted: Boolean) {}
        override fun playbackSpeed() = 1.0
        override fun setPlaybackSpeed(speed: Double) {}
        override fun durationSec() = length
        override fun timePosSec() = reported
        override fun currentSeekPositionSec() = live
        override fun showDetail(show: Boolean) { detailVisible=show; if (show) opens++ }
        override fun isDetailVisible() = detailVisible
        override fun miniStrip() = mini
        override fun detailStrip() = strip
        override fun onTimelineSeekCommitted(t: Double) { commits+=t }
        override fun gestureLock() = lock
        override fun setUserOperatingTimeline(active: Boolean) {}
        override fun setDetailHud(text: String) {}
    }

    class Harness(val host: Host, failSubmit: Boolean = false) {
        val c = TimelineController(host, commandExecutor = { host.previews += it[1].toDouble() }, exactSeekExecutor = { args, id ->
            host.exact += args[1].toDouble() to id
            if (failSubmit) -1 else 0
        })
        val main = shadowOf(Looper.getMainLooper())
        var downTime = 0L
        var x = 700f
        init {
            c.attachStripListeners()
            c.onDurationOrViewport(host.length,800f)
            c.onPlaybackTime(host.reported)
            host.strip.layout(0,0,800,100)
            host.strip.bindModel(c.model)
            host.mini.layout(0,0,800,100)
            host.mini.bindModel(c.model)
            c.model.setDensityPxPerSec(10f)
        }
        fun touch(action: Int, newX: Float = x) {
            if (action == MotionEvent.ACTION_DOWN) downTime=SystemClock.uptimeMillis()
            val e=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),action,newX,50f,0)
            try { assertTrue((if (host.detailVisible) host.strip else host.mini).dispatchTouchEvent(e)) } finally {e.recycle()}
            x=newX
        }
        fun moveTo(t: Double) = touch(MotionEvent.ACTION_MOVE, x-((t-c.model.playheadT)*c.model.densityPxPerSec).toFloat())
        fun drain(){assertTrue(MpvCommandGate.awaitIdle(3000))}
        fun settle(){repeat(2){drain();main.idle()}}
        fun endDirect(target: Double){assertTrue(host.strip.listener!!.captureScrubStart(c.model.playheadT).invoke());host.strip.listener!!.onScrubEnd(target);drain()}
        fun reply(){c.onMpvCommandReply(host.exact.last().second,0)}
        fun restart(position: Double?, currentSeek: Boolean = true){host.live=position;if(currentSeek)c.onMpvSeekStarted();c.onMpvPlaybackRestart();settle()}
        fun report(position: Double){host.reported=position; host.live=position; c.onPlaybackTime(position);settle()}
    }
    private inline fun session(paused: Boolean = false, length: Double = 120.0, body: Harness.()->Unit){
        val h=Harness(Host(paused,length));try{h.body()}finally{h.c.release();h.settle()}
    }
    @Test fun playingHonorsMatchingReplyAndTarget(){session{endDirect(30.0);reply();restart(30.0);assertEquals(listOf(30.0),host.commits);assertFalse(host.pausedState)}}
    @Test fun pausedHonorsMatchingReplyAndTarget(){session(true){endDirect(30.0);reply();restart(30.0);assertEquals(listOf(30.0),host.commits);assertTrue(host.pausedState)}}
    @Test fun staleRestartAtOldPositionDoesNotCommit(){session{endDirect(30.0);reply();restart(1.0, currentSeek=false);assertTrue(host.commits.isEmpty());assertTrue(host.pausedState);restart(30.0);assertEquals(listOf(30.0),host.commits)}}
    @Test fun positionAloneBeforeAnyRestartMustNotCommit(){session{endDirect(30.0);reply();report(30.0);assertTrue(host.commits.isEmpty());restart(30.0);assertEquals(listOf(30.0),host.commits)}}
    @Test fun replyForReplacedCommandHasNoEffect(){session{endDirect(20.0);val old=host.exact.last().second;endDirect(30.0);c.onMpvCommandReply(old,-1);restart(20.0, currentSeek=false);assertTrue(host.commits.isEmpty());reply();restart(30.0);assertEquals(listOf(30.0),host.commits)}}
    @Test fun noMatchingRestartIssuesExactlyOneRealTimeout(){session{endDirect(30.0);reply();restart(4.0, currentSeek=false);main.idleFor(Duration.ofMillis(5001));settle();assertTrue(host.commits.isEmpty());assertNotNull(ShadowToast.getLatestToast());assertFalse(host.pausedState)}}
    @Test fun seekWithUnknownDurationMayStillReachAConfirmedPosition(){session(length=0.0){endDirect(6.0);reply();restart(6.0);main.idleFor(Duration.ofMillis(5001));settle();assertEquals("Position reached with reply and restart",listOf(6.0),host.commits);assertNull(ShadowToast.getLatestToast())}}
    @Test fun livePositionBecomesAvailableAfterTheSingleRestart(){session{endDirect(30.0);reply();restart(null);assertTrue(host.commits.isEmpty());report(30.0);main.idleFor(Duration.ofMillis(5001));settle();assertEquals("Position eventually reported after restart",listOf(30.0),host.commits);assertNull(ShadowToast.getLatestToast())}}
    @Test fun durationMetadataBecomesAvailableAfterTheSingleRestart(){session(length=0.0){endDirect(6.0);reply();restart(6.0);host.length=40.0;c.onDurationOrViewport(40.0,800f);report(6.0);main.idleFor(Duration.ofMillis(5001));settle();assertEquals(listOf(6.0),host.commits);assertNull(ShadowToast.getLatestToast())}}
    @Test fun validSparseVideoFrameCanHavePtsAfterTheRequestedTime(){session{endDirect(2.8);reply();restart(4.0);main.idleFor(Duration.ofMillis(5001));settle();assertEquals("Valid restart at the first available frame",1,host.commits.size);assertNull(ShadowToast.getLatestToast())}}
    @Test fun shortMovieMustNeverReportACommittedPositionPastItsEnd(){session(length=5.0){touch(MotionEvent.ACTION_DOWN);moveTo(9.0);touch(MotionEvent.ACTION_UP);drain();restart(4.96);reply();restart(4.96);assertTrue("Expected a target within the 5-second media. Preview, final command and UI = "+listOf(host.previews,host.exact.map{it.first},host.commits),host.previews.all{it in 0.0..5.0} && host.exact.all{it.first in 0.0..5.0} && host.commits.single() in 4.95..5.0)}}
    @Test fun cancelReturnsToDisplayedExtrapolatedTimeOnPress(){session{
        var now=1000L;c.installPlayheadClockForTest{now};host.reported=10.0;c.onPlaybackTime(10.0);now+=900;c.tickPlayheadFrameForTest()
        val displayed=c.model.playheadT;host.live=10.9;assertEquals(10.9,displayed,.0001)
        touch(MotionEvent.ACTION_DOWN);moveTo(45.0);touch(MotionEvent.ACTION_CANCEL);drain();restart(45.0);reply();restart(host.exact.last().first)
        assertEquals("cancel command and commit = "+listOf(host.exact,host.commits),displayed,host.commits.last(),0.001)
    }}
    @Test fun changingMediaAfterDownBeforeDragRejectsThatPress(){session{
        touch(MotionEvent.ACTION_DOWN);c.setPlaybackUri("file:///next.mp4");report(5.0);moveTo(30.0);touch(MotionEvent.ACTION_UP);settle()
        assertTrue(host.exact.isEmpty() && host.previews.isEmpty()); assertEquals(5.0,c.model.playheadT,0.001)
    }}
    @Test fun activeDragCannotMoveNextMoviesCursorAfterSwitch(){session(paused=true){
        touch(MotionEvent.ACTION_DOWN);moveTo(20.0);drain();c.setPlaybackUri("file:///next.mp4");report(5.0)
        val previewsBefore=host.previews.size; val before=c.model.playheadT;moveTo(35.0);touch(MotionEvent.ACTION_UP);settle()
        assertTrue(host.exact.isEmpty());assertEquals(previewsBefore,host.previews.size);assertEquals("Retired drag moved the new movie display",before,c.model.playheadT,0.001)
    }}
    @Test fun freshDragAfterMediaSwitchWorks(){session(paused=true){c.setPlaybackUri("file:///next.mp4");report(5.0);touch(MotionEvent.ACTION_DOWN);moveTo(35.0);touch(MotionEvent.ACTION_UP);drain();restart(35.0);reply();restart(35.0);assertEquals(listOf(35.0),host.commits)}}
    @Test fun explicitControlBeforeDragRejectsThatPress(){session{touch(MotionEvent.ACTION_DOWN);c.onHostPlaybackRequested();moveTo(30.0);touch(MotionEvent.ACTION_UP);settle();assertTrue(host.exact.isEmpty() && host.previews.isEmpty())}}
    @Test fun backgroundBeforeDragRejectsThatPressEvenAfterForeground(){session{touch(MotionEvent.ACTION_DOWN);c.onHostPresentationPaused();c.onHostPresentationResumed();moveTo(30.0);touch(MotionEvent.ACTION_UP);settle();assertTrue(host.exact.isEmpty() && host.previews.isEmpty())}}
    @Test fun tapOnMiniStripOpensDetailWithoutPausing(){session{host.detailVisible=false;touch(MotionEvent.ACTION_DOWN);touch(MotionEvent.ACTION_UP);settle();assertEquals(1,host.opens);assertFalse(host.pausedState);assertTrue(host.previews.isEmpty() && host.exact.isEmpty())}}
    @Test fun delayedMiniTapFromPreviousMovieShouldNotOpenNextMovie(){session{host.detailVisible=false;touch(MotionEvent.ACTION_DOWN);c.setPlaybackUri("file:///next.mp4");touch(MotionEvent.ACTION_UP);settle();assertEquals(0,host.opens);assertTrue(host.exact.isEmpty())}}
}
