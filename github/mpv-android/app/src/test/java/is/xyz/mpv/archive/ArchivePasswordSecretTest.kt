package `is`.xyz.mpv.archive

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ArchivePasswordSecretTest {
    @Test
    fun `close clears internal password and copies are transient`() {
        val secret = ArchivePasswordSecret(charArrayOf('a', 'b', 'c'))
        val copy = secret.copyForNative()
        assertArrayEquals(charArrayOf('a', 'b', 'c'), copy)
        copy.fill('\u0000')
        assertFalse(secret.isCleared())

        secret.close()
        assertTrue(secret.isCleared())
        assertArrayEquals(charArrayOf('\u0000', '\u0000', '\u0000'), secret.copyForNative())
    }

    @Test
    fun `clear is idempotent and does not expose text`() {
        val secret = ArchivePasswordSecret(charArrayOf('s', 'e', 'c', 'r', 'e', 't'))
        assertFalse(secret.toString().contains("secret"))
        secret.clear()
        secret.clear()
        assertTrue(secret.isCleared())
    }

    @Test
    fun `password length above shared limit is rejected`() {
        try {
            ArchivePasswordSecret(CharArray(1025) { 'x' })
            fail("密码长度超过 1024 个 UTF-16 码元必须拒绝")
        } catch (_: IllegalArgumentException) {
            // 预期失败。
        }
    }
}
