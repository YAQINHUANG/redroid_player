package `is`.xyz.mpv.diagnostics

import `is`.xyz.mpv.settings.DecodeMode
import org.junit.Assert.*
import org.junit.Test

/**
 * R0-8: HUD fallback 纯函数单测。
 *
 * 覆盖 VAAPI/VAAPI_COPY 新增枚举的 fallback 判定，确保：
 * - VAAPI 模式下 actual="vaapi-copy"（mpv 自动降级）视为成功，不显示 fallback
 * - VAAPI_COPY 模式下 actual="vaapi"（mpv 升级到零拷贝）视为回退，显示 fallback
 * - 既有 SOFTWARE/MEDIACODEC/AUTO 分支行为不变
 */
class DiagnosticsHudControllerFallbackTest {

    @Test
    fun softwareMode_neverShowsFallback() {
        // SOFTWARE 模式无论 actual 是什么都不显示 fallback
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.SOFTWARE, "no"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.SOFTWARE, "mediacodec"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.SOFTWARE, "vaapi"))
    }

    @Test
    fun autoMode_actualNo_showsFallback() {
        // AUTO 模式期望硬解，actual="no" 表示失败 → fallback
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.AUTO, "no"))
    }

    @Test
    fun autoMode_actualMediacodec_noFallback() {
        // AUTO 模式 actual="mediacodec" 或 "mediacodec-copy" 表示成功 → 不显示 fallback
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.AUTO, "mediacodec"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.AUTO, "mediacodec-copy"))
    }

    @Test
    fun autoMode_actualVaapi_noFallback() {
        // R0-8: x86_64 设备上 AUTO 实际走 VAAPI，actual="vaapi-copy" 视为成功
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.AUTO, "vaapi-copy"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.AUTO, "vaapi"))
    }

    @Test
    fun mediacodecMode_actualNo_showsFallback() {
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC, "no"))
    }

    @Test
    fun mediacodecMode_actualMediacodec_noFallback() {
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC, "mediacodec"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC, "mediacodec-copy"))
    }

    @Test
    fun mediacodecMode_actualVaapi_showsFallback() {
        // MEDIACODEC 模式期望 mediacodec，actual="vaapi" 表示意外回退 → fallback
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC, "vaapi"))
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC, "vaapi-copy"))
    }

    @Test
    fun mediacodecCopyMode_actualNo_showsFallback() {
        // R0-8 MF-5: MEDIACODEC_COPY 模式 actual="no" 表示完全失败 → fallback
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC_COPY, "no"))
    }

    @Test
    fun mediacodecCopyMode_actualMediacodecCopy_noFallback() {
        // MEDIACODEC_COPY 模式 actual="mediacodec-copy" 表示成功 → 不显示 fallback
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC_COPY, "mediacodec-copy"))
    }

    @Test
    fun mediacodecCopyMode_actualMediacodec_showsFallback() {
        // R0-8 MF-5: MEDIACODEC_COPY 模式下 actual="mediacodec"（mpv 升级到零拷贝）视为回退，显示 fallback
        // 原因："mediacodec".contains("mediacodec-copy") == false，MEDIACODEC_COPY 模式严格期望 "mediacodec-copy"
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC_COPY, "mediacodec"))
    }

    @Test
    fun mediacodecCopyMode_actualVaapi_showsFallback() {
        // R0-8 MF-5: MEDIACODEC_COPY 模式期望 mediacodec-copy，actual="vaapi" 表示意外回退 → fallback
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC_COPY, "vaapi"))
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC_COPY, "vaapi-copy"))
    }

    @Test
    fun vaapiMode_actualNo_showsFallback() {
        // VAAPI 模式 actual="no" 表示完全失败 → fallback
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "no"))
    }

    @Test
    fun vaapiMode_actualVaapi_noFallback() {
        // VAAPI 模式 actual="vaapi" 表示零拷贝成功 → 不显示 fallback
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "vaapi"))
    }

    @Test
    fun vaapiMode_actualVaapiCopy_noFallback() {
        // 设计决策：VAAPI 模式下 actual="vaapi-copy"（mpv 自动降级）视为成功，不显示 fallback
        // 原因："vaapi-copy".contains("vaapi") == true，VAAPI 模式接受任何含 "vaapi" 的 actual
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "vaapi-copy"))
    }

    @Test
    fun vaapiMode_actualMediacodec_showsFallback() {
        // VAAPI 模式期望 vaapi，actual="mediacodec" 表示回退到 MediaCodec → fallback
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "mediacodec"))
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "mediacodec-copy"))
    }

    @Test
    fun vaapiCopyMode_actualNo_showsFallback() {
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI_COPY, "no"))
    }

    @Test
    fun vaapiCopyMode_actualVaapiCopy_noFallback() {
        // VAAPI_COPY 模式 actual="vaapi-copy" 表示成功 → 不显示 fallback
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI_COPY, "vaapi-copy"))
    }

    @Test
    fun vaapiCopyMode_actualVaapi_showsFallback() {
        // 设计决策：VAAPI_COPY 模式下 actual="vaapi"（mpv 升级到零拷贝）视为回退，显示 fallback
        // 原因："vaapi".contains("vaapi-copy") == false，VAAPI_COPY 模式严格期望 "vaapi-copy"
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI_COPY, "vaapi"))
    }

    @Test
    fun vaapiCopyMode_actualMediacodec_showsFallback() {
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI_COPY, "mediacodec"))
        assertTrue(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI_COPY, "mediacodec-copy"))
    }

    @Test
    fun caseInsensitiveMatching() {
        // mpv hwdec-current 属性可能返回大小写不一致的值
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "VAAPI"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI, "VAAPI-COPY"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.VAAPI_COPY, "vaapi-copy"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC, "MEDIACODEC"))
        assertFalse(DiagnosticsHudController.shouldShowFallback(DecodeMode.MEDIACODEC_COPY, "MEDIACODEC-COPY"))
    }
}
