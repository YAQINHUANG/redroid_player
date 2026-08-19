package `is`.xyz.mpv

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MPVActivityCustomIntentIngressTest {

    private fun parseCustomFilepath(path: String): String? {
        val activity = Robolectric.buildActivity(MPVActivity::class.java).get()
        val method = MPVActivity::class.java.getDeclaredMethod("parsePathFromIntent", Intent::class.java)
        method.isAccessible = true
        return method.invoke(activity, Intent().putExtra("filepath", path)) as String?
    }

    @Test
    fun `custom filepath rejects rootless nassmb URI`() {
        assertNull(parseCustomFilepath("nassmb://smb/Movies/a.mkv"))
    }

    @Test
    fun `custom filepath rejects malformed nassmb root identity`() {
        listOf(
            "nassmb://smb/rXYZ/Movies/a.mkv",
            "nassmb://smb/r1",
        ).forEach { path ->
            assertNull(path, parseCustomFilepath(path))
        }
    }

    @Test
    fun `custom filepath rejects nassmb URI with embedded credentials`() {
        assertNull(parseCustomFilepath("nassmb://user:secret@smb/r7/Movies/a.mkv"))
    }

    @Test
    fun `custom filepath keeps valid V1 nassmb URI`() {
        val uri = "nassmb://smb/r7/Movies/a.mkv"
        assertEquals(uri, parseCustomFilepath(uri))
    }
}
