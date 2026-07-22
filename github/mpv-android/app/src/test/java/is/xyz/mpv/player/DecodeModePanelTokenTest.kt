package `is`.xyz.mpv.player

import android.content.Context
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** LOW-CLEANUP-1：解码模式面板选中态须走 ui_acc Token，禁止 Indigo 硬编码。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DecodeModePanelTokenTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun selectedColor_matchesUiAccToken() {
        val selected = ContextCompat.getColor(context, R.color.player_decode_selected)
        val uiAcc = ContextCompat.getColor(context, R.color.ui_acc)
        assertEquals(uiAcc, selected)
        assertNotEquals(0xFF3949AB.toInt(), selected)
    }

    @Test
    fun unselectedColor_isSemiTransparentWhite() {
        val unselected = ContextCompat.getColor(context, R.color.player_decode_unselected)
        assertEquals(Color.parseColor("#33FFFFFF"), unselected)
    }

    @Test
    fun productionSource_hasNoIndigoHardcode() {
        val src = File("../src/main/java/is/xyz/mpv/player/DecodeModePanel.kt")
        // Robolectric cwd 多为 app/；兼容从仓库根运行
        val candidates = listOf(
            File("src/main/java/is/xyz/mpv/player/DecodeModePanel.kt"),
            File("app/src/main/java/is/xyz/mpv/player/DecodeModePanel.kt"),
            src
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("DecodeModePanel.kt not found for hardcode gate")
        val text = file.readText()
        assert(!text.contains("0xFF3949AB")) { "Indigo hardcode still present" }
        assert(!text.contains("0x33FFFFFF")) { "unselected hardcode still present" }
    }
}
