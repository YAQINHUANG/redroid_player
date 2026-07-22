package `is`.xyz.mpv.settings

import android.os.Build
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R0-8: effectiveHwdec() ABI 检测回归测试。
 *
 * 背景：DecodeModePanel.applyMode 原先直接用 mode.hwdec，未做 ABI 检测，
 * 导致 x86_64 设备上切换回 AUTO 时设置 mediacodec 而非 vaapi-copy 回退链。
 * 修复后 effectiveHwdec() 统一供 MPVView 初始化和 DecodeModePanel 切换共用。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DecodeModeEffectiveHwdecTest {

    private val originalAbis = Build.SUPPORTED_ABIS

    @After
    fun restoreAbis() {
        // 恢复原始 ABI 避免影响其他测试
        setSupportedAbis(originalAbis)
    }

    @Test
    fun auto_onX86_64_injectsVaapiFallbackChain() {
        setSupportedAbis(arrayOf("x86_64", "x86"))
        assertEquals(
            "vaapi-copy,vaapi,mediacodec,mediacodec-copy",
            DecodeMode.AUTO.effectiveHwdec()
        )
    }

    @Test
    fun auto_onArm64_keepsOriginalMediacodec() {
        setSupportedAbis(arrayOf("arm64-v8a", "armeabi-v7a"))
        assertEquals(
            "mediacodec,mediacodec-copy",
            DecodeMode.AUTO.effectiveHwdec()
        )
    }

    @Test
    fun nonAuto_modes_returnOwnHwdec_regardlessOfAbi() {
        setSupportedAbis(arrayOf("x86_64", "x86"))
        // 非 AUTO 模式不注入 VAAPI，返回各自 hwdec
        assertEquals("mediacodec", DecodeMode.MEDIACODEC.effectiveHwdec())
        assertEquals("mediacodec-copy", DecodeMode.MEDIACODEC_COPY.effectiveHwdec())
        assertEquals("vaapi", DecodeMode.VAAPI.effectiveHwdec())
        assertEquals("vaapi-copy", DecodeMode.VAAPI_COPY.effectiveHwdec())
        assertEquals("no", DecodeMode.SOFTWARE.effectiveHwdec())
    }

    /** 通过反射设置 Build.SUPPORTED_ABIS，模拟不同设备 ABI */
    private fun setSupportedAbis(abis: Array<String>) {
        val field = Build::class.java.getDeclaredField("SUPPORTED_ABIS")
        field.isAccessible = true
        // Robolectric 环境下 Build 字段非 final，可直接设置
        field.set(null, abis)
    }
}
