package `is`.xyz.mpv.text

import android.content.Intent
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TextEditorSaveWarningTest {
    @Test
    fun `unconfirmed save shows paths to verify and keeps edits open`() {
        assertSaveWarning(SmbErrorCode.UNKNOWN)
    }

    @Test
    fun `failure with paths to verify does not offer forced overwrite`() {
        assertSaveWarning(SmbErrorCode.REMOTE_CHANGED, TextVersion(TextPresence.ABSENT, null))
    }

    private fun assertSaveWarning(code: Int, actualVersion: TextVersion? = null) {
        val session = TextEditorSession(1, "/docs/note.txt", null, SmbFileIdentity.unavailable())
        session.acceptAbsent()
        val intent = Intent()
            .putExtra(TextEditorActivity.EXTRA_ROOT_ID, session.rootId)
            .putExtra(TextEditorActivity.EXTRA_PATH, session.path)
        val controller = Robolectric.buildActivity(TextEditorActivity::class.java, intent)
        val activity = controller.get()
        ReflectionHelpers.setField(activity, "session", session)
        val retained = activity.onRetainNonConfigurationInstance()
        assertNotNull(retained)
        assertTrue(session.edit("unsaved draft"))
        shadowOf(activity).setLastNonConfigurationInstance(retained)
        controller.setup()
        try {
            assertFalse(activity.isFinishing)
            val original = session.path
            val backup = "/docs/.note.backup"
            val failed = TextSaveOutcome.Failed(
                code = code,
                actualVersion = actualVersion,
                residualPaths = listOf(original, backup)
            )
            ReflectionHelpers.callInstanceMethod<Unit>(
                activity, "handleSaveOutcome", ClassParameter.from(TextSaveOutcome::class.java, failed)
            )
            val warning = ShadowDialog.getLatestDialog() as? AlertDialog
            val message = warning?.findViewById<TextView>(android.R.id.message)?.text.toString()
            assertTrue(message.contains(original))
            assertTrue(message.contains(backup))
            assertTrue(message.contains("重试前"))
            val acknowledge = requireNotNull(warning?.getButton(AlertDialog.BUTTON_POSITIVE))
            assertEquals(activity.getText(android.R.string.ok), acknowledge.text)
            acknowledge.performClick()
            assertTrue(session.dirty)
            assertEquals("unsaved draft", session.text)
            assertFalse(activity.isFinishing)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
