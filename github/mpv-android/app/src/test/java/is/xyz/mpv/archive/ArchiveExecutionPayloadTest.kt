package `is`.xyz.mpv.archive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveExecutionPayloadTest {
    @Test
    fun `close clears password and string does not contain secret`() {
        val secret = ArchivePasswordSecret(charArrayOf('p', 'a', 's', 's'))
        val inspection = ArchiveInspection(
            ArchiveFormat.ZIP, "/a.zip", listOf("/a.zip"), emptyList(), 0, 0
        )
        val payload = ArchiveExecutionPayload(inspection, emptyList(), secret)
        val copy = payload.copyPasswordForNative()
        assertTrue(copy!!.contentEquals(charArrayOf('p', 'a', 's', 's')))
        copy.fill('\u0000')
        assertFalse(secret.isCleared())
        assertFalse(payload.toString().contains("pass"))
        payload.close()
        assertTrue(secret.isCleared())
        assertTrue(payload.copyPasswordForNative() == null)
    }
}
