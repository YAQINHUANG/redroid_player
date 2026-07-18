package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

class SpeedPresetsTest {
    @Test
    fun all_hasEightPresets() {
        assertArrayEquals(
            doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0),
            SpeedPresets.ALL,
            0.0
        )
    }

    @Test
    fun nearestIndex_exactAndBetween() {
        assertEquals(2, SpeedPresets.nearestIndex(1.0))
        assertEquals(5, SpeedPresets.nearestIndex(2.0))
        assertEquals(2, SpeedPresets.nearestIndex(1.05))
        assertEquals(0, SpeedPresets.nearestIndex(0.4))
    }

    @Test
    fun formatLabel_usesOneDecimalAndMultiplySign() {
        assertEquals("1.0×", SpeedPresets.formatLabel(1.0))
        assertEquals("0.5×", SpeedPresets.formatLabel(0.5))
        assertEquals("4.0×", SpeedPresets.formatLabel(4.0))
    }

    @Test
    fun nextAfter_cycles() {
        assertEquals(1.25, SpeedPresets.nextAfter(1.0), 0.0)
        assertEquals(0.5, SpeedPresets.nextAfter(4.0), 0.0)
    }
}
