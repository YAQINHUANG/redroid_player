package `is`.xyz.mpv.timeline

import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.player.HomeLaunchActivityShadow
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],instrumentedPackages=["is.xyz.mpv.home"],shadows=[HomeLaunchMpvShadow::class, HomeLaunchActivityShadow::class])
class ReviewNativeCommandWindowTest {
    private val fixture = ReviewInputTransitionTest()
    private fun navigation(previous: Boolean, input: String, accepted: Boolean, notified: Boolean) =
        fixture.screen(paused=true,realVideo=true,synchronousThumbnails=true) {
            HomeLaunchMpvShadow.queue.add("A.mkv")
            if (accepted) HomeLaunchMpvShadow.queue.add("B.mkv")
            val oldIndex=if (previous && accepted) 1 else 0
            HomeLaunchMpvShadow.playingIndex=oldIndex
            val newIndex=if(!accepted) oldIndex else 1-oldIndex
            HomeLaunchMpvShadow.playlistEntryIds[oldIndex] = 1L
            if (accepted) HomeLaunchMpvShadow.playlistEntryIds[newIndex] = 2L
            val request=files.selected()!!
            assertEquals(PlaybackRequestLifecycle.Submission.ACCEPTED,files.submit(request,false){2L})
            val down=SystemClock.uptimeMillis()
            bar.layout(0,0,800,64)
            bar.max=240
            fun send(action:Int,offset:Long,x:Float){
                val e=MotionEvent.obtain(down,down+offset,action,x,32f,0)
                try { assertTrue(bar.dispatchTouchEvent(e)) } finally { e.recycle() }
            }
            busy {
                when(input) {
                    "media" -> media.onSeekTo(75_000)
                    "bar" -> { send(MotionEvent.ACTION_DOWN,0,160f);send(MotionEvent.ACTION_MOVE,25,610f) }
                    "relative" -> fixed(1)
                }
                if(previous) media.onSkipToPrevious() else media.onSkipToNext()
                assertEquals("Native navigation must have executed first: "+events(),newIndex,HomeLaunchMpvShadow.playingIndex)
                if(accepted) {
                    assertTrue(listOf("playlist-play-index",newIndex.toString()) in events())
                    HomeLaunchMpvShadow.position=5.0
                    if(notified) {
                        h.activity.eventEndFile(1,MpvEvent.MPV_END_FILE_REASON_STOP,0,0)
                        h.activity.eventStartFile(2)
                    }
                }
                if(input=="bar") send(MotionEvent.ACTION_UP,48,610f)
            }
            val native=HomeLaunchMpvShadow.position
            println("NAV_WINDOW previous=$previous input=$input accepted=$accepted notified=$notified native=$native events="+events())
            if(accepted) assertEquals("A's input must not seek B before its START callback",5.0,native,.001)
            else if(input=="bar") assertTrue(native>70.0) else positionIs(if(input=="relative") 22.0 else 75.0)
        }
    @Test fun queuedSeekCannotCrossAcceptedNextBeforeStart()=navigation(false,"media",true,false)
    @Test fun queuedSeekCannotCrossAcceptedPreviousBeforeStart()=navigation(true,"media",true,false)
    @Test fun pendingRelativeSeekCannotCrossAcceptedNextBeforeStart()=navigation(false,"relative",true,false)
    @Test fun oldBarLiftCannotSeekNativeNextBeforeStart()=navigation(false,"bar",true,false)
    @Test fun oldBarLiftCannotSeekNativePreviousBeforeStart()=navigation(true,"bar",true,false)
    @Test fun observedNextDropsOldQueuedSeek()=navigation(false,"media",true,true)
    @Test fun observedPreviousDropsOldBar()=navigation(true,"bar",true,true)
    @Test fun rejectedNextKeepsCurrentSeek()=navigation(false,"media",false,false)
    @Test fun rejectedPreviousKeepsCurrentBar()=navigation(true,"bar",false,false)

    private fun duration(input: String, deliver: Boolean, queued: Boolean) =
        fixture.screen(paused=true,realVideo=true,synchronousThumbnails=true) {
            bar.layout(0,0,800,64); bar.max=240;bar.progress=24
            fun update() {
                HomeLaunchMpvShadow.duration=40.0
                if(deliver) h.activity.eventProperty("duration/full",40.0)
            }
            fun finish() {
                if(input=="touch") {
                    beginBar(100)
                    if(!queued) update()
                    endBar()
                } else {
                    if(!queued) update()
                    val args=Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,200f) }
                    assertTrue(bar.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,args))
                }
            }
            if(queued) busy { finish(); update() } else { finish(); drain() }
            assertTrue("The input must issue a seek: "+events(),events().any{it.first()=="seek"})
            val sent=events().last{it.first()=="seek"}[1].toDouble()
            println("DURATION_WINDOW input=$input delivered=$deliver queued=$queued engineDuration=40 cached="+cache.duration+" sent=$sent")
            assertTrue("seek=$sent nativeDuration=40 cachedMs="+cache.duration,sent in 0.0..40.0)
        }
    @Test fun touchBoundsSeekByLiveShorterDuration()=duration("touch",false,false)
    @Test fun accessibleSeekBoundsByLiveShorterDuration()=duration("access",false,false)
    @Test fun queuedTouchRechecksLiveShorterDuration()=duration("touch",false,true)
    @Test fun queuedAccessibleSeekRechecksLiveShorterDuration()=duration("access",false,true)
    @Test fun touchWithDeliveredShorterDuration()=duration("touch",true,false)
    @Test fun accessibleSeekWithDeliveredShorterDuration()=duration("access",true,false)
    @Test fun queuedTouchWithDeliveredShorterDuration()=duration("touch",true,true)
    @Test fun queuedAccessibleSeekWithDeliveredShorterDuration()=duration("access",true,true)
}
