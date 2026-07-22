package `is`.xyz.mpv.settings

import org.junit.Assert.*
import org.junit.Test

class DecodeModeTest {
    @Test
    fun fromPref_knownValues() {
        assertEquals(DecodeMode.AUTO, DecodeMode.fromPref("auto"))
        assertEquals(DecodeMode.MEDIACODEC, DecodeMode.fromPref("mediacodec"))
        assertEquals(DecodeMode.MEDIACODEC_COPY, DecodeMode.fromPref("mediacodec-copy"))
        assertEquals(DecodeMode.VAAPI, DecodeMode.fromPref("vaapi"))
        assertEquals(DecodeMode.VAAPI_COPY, DecodeMode.fromPref("vaapi-copy"))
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
        // AUTO 保持原值（向后兼容，非 x86_64 设备无启动延迟；VAAPI 优先由 MPVView 运行期注入）
        assertEquals("mediacodec,mediacodec-copy", DecodeMode.AUTO.hwdec)
        assertEquals("mediacodec", DecodeMode.MEDIACODEC.hwdec)
        assertEquals("mediacodec-copy", DecodeMode.MEDIACODEC_COPY.hwdec)
        assertEquals("vaapi", DecodeMode.VAAPI.hwdec)
        assertEquals("vaapi-copy", DecodeMode.VAAPI_COPY.hwdec)
        assertEquals("no", DecodeMode.SOFTWARE.hwdec)
    }

    @Test
    fun prefValues() {
        assertEquals("auto", DecodeMode.AUTO.prefValue)
        assertEquals("mediacodec", DecodeMode.MEDIACODEC.prefValue)
        assertEquals("mediacodec-copy", DecodeMode.MEDIACODEC_COPY.prefValue)
        assertEquals("vaapi", DecodeMode.VAAPI.prefValue)
        assertEquals("vaapi-copy", DecodeMode.VAAPI_COPY.prefValue)
        assertEquals("no", DecodeMode.SOFTWARE.prefValue)
    }

    @Test
    fun entries_countIsSix() {
        // R0-8: 新增 VAAPI/VAAPI_COPY 后枚举共 6 项
        assertEquals(6, DecodeMode.entries.size)
    }

    @Test
    fun entries_orderPreserved() {
        // 顺序：AUTO/MEDIACODEC/MEDIACODEC_COPY/VAAPI/VAAPI_COPY/SOFTWARE
        val order = listOf(
            DecodeMode.AUTO,
            DecodeMode.MEDIACODEC,
            DecodeMode.MEDIACODEC_COPY,
            DecodeMode.VAAPI,
            DecodeMode.VAAPI_COPY,
            DecodeMode.SOFTWARE
        )
        assertEquals(order, DecodeMode.entries)
    }
}
