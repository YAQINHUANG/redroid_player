package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbFileIdentity
import org.junit.Assert.*
import org.junit.Test

class ArchiveCompressionSubmissionGateTest {
    private val options = ArchiveCompressionOptions("/dir", "out.7z", ArchiveCompressionMethod.LZMA2,
        volumeMiB = 10, encryptHeaders = true, overwrite = true)
    private val index = SmbFileIdentity(true, "0000000000000001")
    private val storage = "b".repeat(64)
    private fun source() = ArchiveCompressionSource(1L, "/dir/a.txt", SmbEntry("a.txt", false, 4, 1))
    private fun buffer(owner: Any): CharArray? = owner.javaClass.getDeclaredField("passwordBuffer").let {
        it.isAccessible = true
        it.get(owner) as CharArray?
    }
    private fun validSecret(payload: ArchiveCompressionPayload): Boolean {
        val copy = payload.copyPasswordForNative()
        return try { copy?.let { it.size == 2 && it[0] == 'p' && it[1] == 'w' } == true }
        finally { copy?.fill('\u0000') }
    }

    @Test
    fun `确认快照独立复制列表和密码且接收只发生一次`() {
        val sources = mutableListOf(source())
        val password = charArrayOf('p', 'w')
        val gate = ArchiveCompressionSubmissionGate(1, options, sources, password)
        val retained = checkNotNull(buffer(gate))
        password.fill('x')
        sources.clear()
        var calls = 0
        var accepted: ArchiveCompressionPayload? = null
        try {
            assertTrue(gate.tryAccept(index, storage) { payload ->
                calls++
                accepted = payload
                assertEquals(options, payload.options)
                assertEquals(1L, payload.rootId)
                assertEquals(listOf(source()), payload.sources)
                assertEquals(index, payload.parentDirectoryIndex)
                assertEquals(storage, payload.parentStorageIdentity)
                assertTrue("载荷必须持有确认时秘密", validSecret(payload))
                true
            })
            gate.invalidate()
            gate.close()
            assertFalse(gate.tryAccept(index, storage) { calls++; true })
            assertEquals(1, calls)
            assertTrue("Gate原副本必须清零", retained.all { it == '\u0000' })
            assertNull(buffer(gate))
            assertTrue("清理Gate不能清理已接收载荷", validSecret(checkNotNull(accepted)))
        } finally { accepted?.close(); gate.close(); password.fill('\u0000') }
    }

    @Test
    fun `失效及重复关闭清零原副本并拒绝迟到接收`() {
        val gate = ArchiveCompressionSubmissionGate(1, options, listOf(source()), charArrayOf('p', 'w'))
        val retained = checkNotNull(buffer(gate))
        gate.invalidate()
        gate.close()
        assertTrue(retained.all { it == '\u0000' })
        assertNull(buffer(gate))
        var calls = 0
        assertFalse(gate.tryAccept(index, storage) { calls++; true })
        assertEquals(0, calls)
    }

    @Test
    fun `拒收关闭未接收载荷和快照且不能再次接收`() {
        val gate = ArchiveCompressionSubmissionGate(1, options, listOf(source()), charArrayOf('p', 'w'))
        val snapshot = checkNotNull(buffer(gate))
        var payload: ArchiveCompressionPayload? = null
        var payloadBuffer: CharArray? = null
        assertFalse(gate.tryAccept(index, storage) {
            payload = it
            payloadBuffer = buffer(it)
            assertTrue(validSecret(it))
            false
        })
        assertTrue(snapshot.all { it == '\u0000' })
        assertTrue(checkNotNull(payloadBuffer).all { it == '\u0000' })
        assertNull(checkNotNull(payload).copyPasswordForNative())
        assertFalse(gate.tryAccept(index, storage) { error("重复回调不得调用接收器") })
    }

    @Test
    fun `接收器异常仍清零未交接载荷和快照`() {
        val gate = ArchiveCompressionSubmissionGate(1, options, listOf(source()), charArrayOf('p', 'w'))
        val snapshot = checkNotNull(buffer(gate))
        var payload: ArchiveCompressionPayload? = null
        val failure = IllegalStateException("注入接收异常")
        val thrown = runCatching { gate.tryAccept(index, storage) { payload = it; throw failure } }
        assertSame(failure, thrown.exceptionOrNull())
        assertTrue(snapshot.all { it == '\u0000' })
        assertNull(checkNotNull(payload).copyPasswordForNative())
        assertFalse(gate.tryAccept(index, storage) { true })
    }

    @Test
    fun `空密码控制组仍能正常接收一次`() {
        val gate = ArchiveCompressionSubmissionGate(1, options.copy(encryptHeaders = false), listOf(source()), null)
        assertTrue(gate.tryAccept(index, storage) {
            assertNull(it.copyPasswordForNative())
            assertFalse(it.options.encryptHeaders)
            it.close()
            true
        })
    }
}
