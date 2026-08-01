package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackResumePolicyTest {
    @Test
    fun `位置不足10秒时从头播放`() {
        assertEquals(
            PlaybackResumePolicy.Decision.StartFromBeginning,
            PlaybackResumePolicy.decide(9_999L, 100_000L),
        )
    }

    @Test
    fun `位置达到10秒且未接近片尾时精确续播`() {
        assertEquals(
            PlaybackResumePolicy.Decision.ResumeAt(10_000L),
            PlaybackResumePolicy.decide(10_000L, 100_000L),
        )
    }

    @Test
    fun `未知时长从头播放`() {
        assertEquals(
            PlaybackResumePolicy.Decision.StartFromBeginning,
            PlaybackResumePolicy.decide(20_000L, 0L),
        )
    }

    @Test
    fun `剩余30秒时视为已看完`() {
        assertEquals(
            PlaybackResumePolicy.Decision.StartFromBeginning,
            PlaybackResumePolicy.decide(70_000L, 100_000L),
        )
    }

    @Test
    fun `进度达到95%时视为已看完`() {
        assertEquals(
            PlaybackResumePolicy.Decision.StartFromBeginning,
            PlaybackResumePolicy.decide(95_000L, 100_000L),
        )
    }
}
