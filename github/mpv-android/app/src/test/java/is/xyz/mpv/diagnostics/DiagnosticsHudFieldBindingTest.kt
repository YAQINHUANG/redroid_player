package `is`.xyz.mpv.diagnostics

import android.content.Context
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** LOW-CLEANUP-1：诊断 HUD 字段化——5 独立 TextView + diag_speed=读取。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiagnosticsHudFieldBindingTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun layout_hasFiveFieldIds_andNoLegacyBody() {
        val host = FrameLayout(context)
        val root = android.view.LayoutInflater.from(context)
            .inflate(R.layout.view_diagnostics_hud, host, false)
        val legacyBodyId = context.resources.getIdentifier(
            "diagnosticsHudBody", "id", context.packageName
        )
        assertEquals(0, legacyBodyId)
        assertNotNull(root.findViewById(R.id.diagnosticsHudDecode))
        assertNotNull(root.findViewById(R.id.diagnosticsHudSpeed))
        assertNotNull(root.findViewById(R.id.diagnosticsHudDropped))
        assertNotNull(root.findViewById(R.id.diagnosticsHudCache))
        assertNotNull(root.findViewById(R.id.diagnosticsHudSmb))
        assertNotNull(root.findViewById(R.id.diagnosticsHudNote))
        assertNotNull(root.findViewById(R.id.diagnosticsHudDetails))
    }

    @Test
    fun diagSpeed_labelIsReadNotVelocity() {
        assertEquals("读取", context.getString(R.string.diag_speed))
    }
}
