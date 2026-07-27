package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

/** V1.6 TrackRow.external 字段传递测试。 */
class TrackRowExternalTest {
    @Test
    fun `external默认为false`() {
        val row = TrackRow(1, "a")
        assertFalse(row.external)
    }

    @Test
    fun `external可设为true`() {
        val row = TrackRow(2, "a.srt", external = true)
        assertTrue(row.external)
    }
}
