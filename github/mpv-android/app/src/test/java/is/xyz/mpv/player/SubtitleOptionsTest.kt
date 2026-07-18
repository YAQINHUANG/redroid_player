package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

class SubtitleOptionsTest {
    @Test
    fun delay_roundTrip() {
        assertEquals(0.12, SubtitleOptions.msToSeconds(120), 1e-6)
        assertEquals(120, SubtitleOptions.secondsToMs(0.12))
    }

    @Test
    fun size_scales() {
        assertEquals(0.8, SubtitleOptions.Size.SMALL.scale, 0.0)
        assertEquals(1.0, SubtitleOptions.Size.MEDIUM.scale, 0.0)
        assertEquals(1.5, SubtitleOptions.Size.LARGE.scale, 0.0)
    }
}
