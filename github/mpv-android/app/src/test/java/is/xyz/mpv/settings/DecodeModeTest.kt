package `is`.xyz.mpv.settings

import org.junit.Assert.*
import org.junit.Test

class DecodeModeTest {
    @Test
    fun fromPref_knownValues() {
        assertEquals(DecodeMode.AUTO, DecodeMode.fromPref("auto"))
        assertEquals(DecodeMode.MEDIACODEC, DecodeMode.fromPref("mediacodec"))
        assertEquals(DecodeMode.MEDIACODEC_COPY, DecodeMode.fromPref("mediacodec-copy"))
        assertEquals(DecodeMode.SOFTWARE, DecodeMode.fromPref("no"))
    }

    @Test
    fun fromPref_nullOrUnknown_defaultsAuto() {
        assertEquals(DecodeMode.AUTO, DecodeMode.fromPref(null))
        assertEquals(DecodeMode.AUTO, DecodeMode.fromPref("bogus"))
    }

    @Test
    fun fromLegacyHardwareDecoding() {
        assertEquals(DecodeMode.AUTO, DecodeMode.fromLegacyHardwareDecoding(true))
        assertEquals(DecodeMode.SOFTWARE, DecodeMode.fromLegacyHardwareDecoding(false))
    }

    @Test
    fun hwdecMapping() {
        assertEquals("mediacodec,mediacodec-copy", DecodeMode.AUTO.hwdec)
        assertEquals("mediacodec", DecodeMode.MEDIACODEC.hwdec)
        assertEquals("mediacodec-copy", DecodeMode.MEDIACODEC_COPY.hwdec)
        assertEquals("no", DecodeMode.SOFTWARE.hwdec)
    }
}
