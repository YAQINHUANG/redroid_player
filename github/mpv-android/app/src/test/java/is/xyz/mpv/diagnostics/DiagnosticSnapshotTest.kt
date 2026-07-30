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
        assertEquals(6, lines.size)
        assertEquals(
            context.getString(R.string.diag_decode) to "自动 → vaapi-copy",
            lines[0]
        )
        assertEquals(context.getString(R.string.diag_fps) to "源=— / 输出=—", lines[1])
        assertEquals(context.getString(R.string.diag_dropped) to "0", lines[2])
        assertEquals(context.getString(R.string.diag_cache) to "86%", lines[3])
        assertEquals(context.getString(R.string.diag_speed) to "312 Mbps", lines[4])
        assertEquals(context.getString(R.string.diag_smb) to "192.168.3.65:445", lines[5])
    }

    @Test
    fun toHudLines_exposesFpsAndSeparateDropCounters() {
        val s = DiagnosticSnapshot(
            preferredLabel = "自动",
            actualDecoder = "vaapi-copy",
            droppedFrames = 3,
            cacheText = "86%",
            speedText = "312 Mbps",
            smbText = "192.168.3.65:445",
            containerFps = 24.0,
            outputFps = 23.98,
            decoderDroppedFrames = 2,
            voDroppedFrames = 1
        )

        val lines = s.toHudLines(context)
        assertEquals(6, lines.size)
        assertEquals(
            context.getString(R.string.diag_fps) to "源=24.00 / 输出=23.98",
            lines[1]
        )
        assertEquals(
            context.getString(R.string.diag_dropped) to "解码=2, 输出=1",
            lines[2]
        )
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
