package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

class AspectOptionsTest {
    @Test
    fun fill_setsPanscan() {
        val p = AspectOptions.Mode.FILL.toMpvProps()
        assertEquals("-1", p.aspectOverride)
        assertEquals(1.0, p.panscan, 0.0)
    }

    @Test
    fun ratio16_9_setsOverride() {
        val p = AspectOptions.Mode.RATIO_16_9.toMpvProps()
        assertEquals("16:9", p.aspectOverride)
        assertEquals(0.0, p.panscan, 0.0)
    }

    @Test
    fun autoAndOriginal_sameProps() {
        val a = AspectOptions.Mode.AUTO.toMpvProps()
        val o = AspectOptions.Mode.ORIGINAL.toMpvProps()
        assertEquals(a, o)
        assertEquals("-1", a.aspectOverride)
        assertEquals(0.0, a.panscan, 0.0)
    }

    @Test
    fun toggleMirror_emptyEnable() {
        assertEquals("hflip", AspectOptions.toggleMirror(null, true))
        assertEquals("hflip", AspectOptions.toggleMirror("", true))
    }

    @Test
    fun toggleMirror_disableRemovesHflip() {
        assertEquals("", AspectOptions.toggleMirror("hflip", false))
    }

    @Test
    fun toggleMirror_preservesGradfun() {
        assertEquals(
            "gradfun=radius=12,hflip",
            AspectOptions.toggleMirror("gradfun=radius=12", true)
        )
        assertEquals(
            "gradfun=radius=12",
            AspectOptions.toggleMirror("gradfun=radius=12,hflip", false)
        )
    }
}
