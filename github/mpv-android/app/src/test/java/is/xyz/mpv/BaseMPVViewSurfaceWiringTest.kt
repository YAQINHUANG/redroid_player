package `is`.xyz.mpv

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** 保持 Surface 生命周期协调器与 libmpv 的运行时 API 分工。 */
class BaseMPVViewSurfaceWiringTest {

    private fun source(path: String): String = sequenceOf(
        File(path),
        File("app/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `启用强制窗口使用选项而销毁Surface使用运行时属性`() {
        val baseView = source("src/main/java/is/xyz/mpv/BaseMPVView.kt")
        val enable = baseView.substringAfter("override fun enableForceWindow()")
            .substringBefore("override fun disableForceWindow()")
        val disable = baseView.substringAfter("override fun disableForceWindow()")
            .substringBefore("override fun loadFile")

        assertTrue(enable.contains("MPVLib.setOptionString(\"force-window\", \"yes\")"))
        assertTrue(disable.contains("MPVLib.setPropertyString(\"force-window\", \"no\")"))
    }
}
