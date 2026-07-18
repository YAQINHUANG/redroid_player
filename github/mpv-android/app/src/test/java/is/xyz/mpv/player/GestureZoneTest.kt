package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureZoneTest {
    @Test
    fun equalThirds() {
        assertEquals(GestureZone.Zone.LEFT, GestureZone.resolve(0f, 900f))
        assertEquals(GestureZone.Zone.LEFT, GestureZone.resolve(299f, 900f))
        assertEquals(GestureZone.Zone.CENTER, GestureZone.resolve(300f, 900f))
        assertEquals(GestureZone.Zone.CENTER, GestureZone.resolve(599f, 900f))
        assertEquals(GestureZone.Zone.RIGHT, GestureZone.resolve(600f, 900f))
        assertEquals(GestureZone.Zone.RIGHT, GestureZone.resolve(899f, 900f))
    }
}
