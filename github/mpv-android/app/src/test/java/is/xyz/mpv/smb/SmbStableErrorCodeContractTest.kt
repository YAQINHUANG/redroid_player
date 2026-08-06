package `is`.xyz.mpv.smb

import org.junit.Assert.assertEquals
import org.junit.Test

class SmbStableErrorCodeContractTest {
    @Test
    fun `shared stable error codes keep their wire values`() {
        assertEquals(13, SmbErrorCode.NO_SPACE)
        assertEquals(14, SmbErrorCode.TOO_LARGE)
        assertEquals(15, SmbErrorCode.REMOTE_CHANGED)
        assertEquals(16, SmbErrorCode.UNSUPPORTED_TYPE)
        assertEquals(17, SmbErrorCode.UNSUPPORTED_ENCODING)
        assertEquals(18, SmbErrorCode.BINARY_CONTENT)
        assertEquals(19, SmbErrorCode.TOO_MANY_VOLUMES)
        assertEquals(20, SmbErrorCode.RECOVERY_UNTRUSTED)
        assertEquals(99, SmbErrorCode.UNKNOWN)
    }
}
