package `is`.xyz.mpv.settings

import org.junit.Assert.*
import org.junit.Test

class PathRedactorTest {
    @Test
    fun containsCredentials_detectsUserPass() {
        assertTrue(PathRedactor.containsCredentials("http://u:p@host/a"))
        assertFalse(PathRedactor.containsCredentials("nassmb://smb/Movies/a.mkv"))
    }

    @Test
    fun stripsUserPassFromAuthority() {
        val out = PathRedactor.redact("smb://alice:s3cret@192.168.1.1/share/movie.mkv")
        assertFalse(out.contains("s3cret"))
        assertTrue(out.contains("192.168.1.1"))
        assertTrue(out.contains("alice@") || out.contains("://alice@"))
    }

    @Test
    fun redactsPasswordQueryParam() {
        val out = PathRedactor.redact("nassmb://smb/foo?password=hunter2&x=1")
        assertFalse(out.contains("hunter2"))
        assertTrue(out.contains("password=***"))
        assertFalse(PathRedactor.containsCredentials(out))
    }

    @Test
    fun leavesSafeNassmbUnchanged() {
        assertEquals("nassmb://smb/Movies/a.mkv", PathRedactor.redact("nassmb://smb/Movies/a.mkv"))
    }

    @Test
    fun nullOrBlank() {
        assertEquals("", PathRedactor.redact(null))
        assertEquals("", PathRedactor.redact("  "))
    }
}
