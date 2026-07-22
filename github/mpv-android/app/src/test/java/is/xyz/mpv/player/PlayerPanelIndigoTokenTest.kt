package `is`.xyz.mpv.player

import android.content.Context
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

/** DOC-SCRUB-1：速度/字幕/比例旋转面板选中态禁止 Indigo 硬编码，须走 ui_acc Token。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerPanelIndigoTokenTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun selectedColor_matchesUiAccToken() {
        val selected = ContextCompat.getColor(context, R.color.player_decode_selected)
        val uiAcc = ContextCompat.getColor(context, R.color.ui_acc)
        assertEquals(uiAcc, selected)
        assertNotEquals(0xFF3949AB.toInt(), selected)
        assertEquals(0xFF185FA5.toInt(), uiAcc)
    }

    @Test
    fun aspectAndSpeedSources_haveNoIndigoOrUnselectedHardcode() {
        for (name in listOf("AspectRotatePanel.kt", "SpeedPanelController.kt")) {
            val text = resolvePlayerSource(name).readText()
            assert(!text.contains("0xFF3949AB")) {
                "$name still contains Indigo hardcode 0xFF3949AB"
            }
            assert(!text.contains("0x33FFFFFF")) {
                "$name still contains unselected hardcode 0x33FFFFFF"
            }
        }
    }

    @Test
    fun subtitleSource_hasNoIndigoHardcode() {
        val text = resolvePlayerSource("SubtitlePanel.kt").readText()
        assert(!text.contains("0xFF3949AB")) {
            "SubtitlePanel.kt still contains Indigo hardcode 0xFF3949AB"
        }
    }

    private fun resolvePlayerSource(fileName: String): File {
        val candidates = listOf(
            File("src/main/java/is/xyz/mpv/player/$fileName"),
            File("app/src/main/java/is/xyz/mpv/player/$fileName"),
            File("../src/main/java/is/xyz/mpv/player/$fileName")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("$fileName not found for hardcode gate")
    }
}
