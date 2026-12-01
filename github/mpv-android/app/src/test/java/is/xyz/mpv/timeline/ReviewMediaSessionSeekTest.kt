package `is`.xyz.mpv.timeline

import android.support.v4.media.session.MediaSessionCompat
import android.view.LayoutInflater
import android.view.MotionEvent
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.MPVView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.databinding.PlayerBinding
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [HomeLaunchMpvShadow::class])
class ReviewMediaSessionSeekTest {
    private inline fun withMediaSession(body: (ReviewStageAcceptanceTest.Harness, MediaSessionCompat.Callback, MPVView) -> Unit) {
        val h=ReviewStageAcceptanceTest.Harness(ReviewStageAcceptanceTest.Host(false,120.0))
        val activity=Robolectric.buildActivity(MPVActivity::class.java).get()
        activity.setTheme(R.style.AppTheme_Player)
        val binding=PlayerBinding.inflate(LayoutInflater.from(activity))
        val player=Mockito.mock(MPVView::class.java)
        PlayerBinding::class.java.getDeclaredField("player").apply{isAccessible=true}.set(binding,player)
        MPVActivity::class.java.getDeclaredField("binding").apply{isAccessible=true}.set(activity,binding)
        MPVActivity::class.java.getDeclaredField("timelineController").apply{isAccessible=true}.set(activity,h.c)
        HomeLaunchMpvShadow.reset()
        val playback = ReflectionHelpers.getField<PlaybackRequestLifecycle>(activity, "playbackRequests")
        val request = PlaybackRequestLifecycle.Request(null, null)
        assertTrue(playback.select(request))
        assertEquals(PlaybackRequestLifecycle.Submission.ACCEPTED, playback.submit(request, false) { 1L })
        assertTrue(playback.admit(checkNotNull(playback.start(1L))))
        val media=MPVActivity::class.java.getDeclaredField("mediaSessionCallback").apply{isAccessible=true}.get(activity) as MediaSessionCompat.Callback
        try{body(h,media,player)}finally{h.c.release();h.settle()}
    }
    @Test fun mediaSeekWithNoOutstandingGestureReachesPlayer() = withMediaSession{h,media,player->
        media.onSeekTo(90000L);h.settle();Mockito.verify(player).timePos=90.0
        h.restart(90.0);assertTrue(h.host.exact.isEmpty())
    }
    @Test fun seekFromNotificationCanSupersedeReleasedScrubWithPendingPreview() = withMediaSession{h,media,player->
        h.touch(MotionEvent.ACTION_DOWN);h.moveTo(30.0);h.touch(MotionEvent.ACTION_UP);h.drain()
        assertEquals(listOf(30.0),h.host.previews);assertTrue(h.host.exact.isEmpty())
        media.onSeekTo(90000L);h.settle();Mockito.verify(player).timePos=90.0
        h.restart(90.0)
        assertTrue("Prior timeline dispatched after newer media seek to 90: "+h.host.exact,h.host.exact.isEmpty())
    }
}
