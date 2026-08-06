package `is`.xyz.mpv.security

import android.view.Window
import android.view.WindowManager
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class SecureWindowLeaseTest {
    @Test
    fun `nested leases retain secure flag until the last lease closes`() {
        val window = mock<Window>()
        val attributes = WindowManager.LayoutParams()
        whenever(window.attributes).thenReturn(attributes)
        doAnswer {
            attributes.flags = attributes.flags or WindowManager.LayoutParams.FLAG_SECURE
            null
        }.whenever(window).addFlags(any())
        doAnswer {
            attributes.flags = attributes.flags and WindowManager.LayoutParams.FLAG_SECURE.inv()
            null
        }.whenever(window).clearFlags(any())

        val first = SecureWindowLease.acquire(window)
        val second = SecureWindowLease.acquire(window)
        assertTrue(attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        first.close()
        assertTrue(attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        second.close()
        assertFalse(attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
    }

    @Test
    fun `preexisting secure flag survives lease`() {
        val window = mock<Window>()
        val attributes = WindowManager.LayoutParams()
        attributes.flags = WindowManager.LayoutParams.FLAG_SECURE
        whenever(window.attributes).thenReturn(attributes)
        doAnswer { null }.whenever(window).addFlags(any())
        doAnswer { null }.whenever(window).clearFlags(any())

        SecureWindowLease.acquire(window).close()
        assertTrue(attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
    }
}
