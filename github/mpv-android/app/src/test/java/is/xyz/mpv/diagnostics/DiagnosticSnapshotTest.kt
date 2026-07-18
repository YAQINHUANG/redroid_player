package `is`.xyz.mpv.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiagnosticSnapshotTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun toHudLines_withFallbackNote() {
        val s = DiagnosticSnapshot(
            preferredLabel = "自动",
            actualDecoder = "no",
            droppedFrames = 1,
            cacheText = "—",
            speedText = "0 bps",
            smbText = "本地",
            fallbackNote = "回退"
        )
        assertEquals(
            context.getString(R.string.diag_note) to "回退",
            s.toHudLines(context).last()
        )
    }

    @Test
    fun toHudLines_orderAndLabels() {
        val s = DiagnosticSnapshot(
            preferredLabel = "自动",
            actualDecoder = "vaapi-copy",
            droppedFrames = 0,
            cacheText = "86%",
            speedText = "312 Mbps",
            smbText = "192.168.3.65:445"
        )
        val lines = s.toHudLines(context)
        assertEquals(5, lines.size)
        assertEquals(
            context.getString(R.string.diag_decode) to "自动 → vaapi-copy",
            lines[0]
        )
        assertEquals(context.getString(R.string.diag_dropped) to "0", lines[1])
        assertEquals(context.getString(R.string.diag_cache) to "86%", lines[2])
        assertEquals(context.getString(R.string.diag_speed) to "312 Mbps", lines[3])
        assertEquals(context.getString(R.string.diag_smb) to "192.168.3.65:445", lines[4])
    }

    @Test
    fun formatSpeed_mbps() {
        assertEquals("0 bps", DiagnosticFormat.formatSpeed(0))
        assertEquals("8.0 Mbps", DiagnosticFormat.formatSpeed(1_000_000))
    }

    @Test
    fun smbStatusFromPath_stripsSecrets() {
        val t = DiagnosticFormat.smbStatusFromPath("smb://u:pass@host:445/share")
        assertFalse(t.contains("pass"))
        assertTrue(t.contains("host"))
    }

    @Test
    fun smbStatusFromPath_local() {
        assertEquals("local", DiagnosticFormat.smbStatusFromPath("/sdcard/a.mkv"))
        assertEquals("local", DiagnosticFormat.smbStatusFromPath(null))
    }
}
