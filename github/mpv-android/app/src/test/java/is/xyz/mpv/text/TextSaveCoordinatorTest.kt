package `is`.xyz.mpv.text

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TextSaveCoordinatorTest {
    @Test
    fun `failed save preserves dirty session and duplicate save is busy`() = runTest {
        val gateway = RecordingGateway(TextSaveOutcome.Failed(15))
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        assertTrue(session.edit("changed"))
        val coordinator = TextSaveCoordinator(gateway)
        val outcome = coordinator.save(session)
        assertEquals(15, (outcome as TextSaveOutcome.Failed).code)
        assertTrue(session.dirty)
        assertEquals(1, gateway.calls)
    }

    @Test
    fun `saving sends no more than one gateway call`() = runTest {
        val gateway = RecordingGateway(TextSaveOutcome.Saved(fingerprint("b"), TextEncoding.UTF8, false))
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        session.edit("changed")
        val coordinator = TextSaveCoordinator(gateway)
        val outcome = coordinator.save(session)
        assertTrue(outcome is TextSaveOutcome.Saved)
        assertEquals(1, gateway.calls)
        assertTrue(!session.dirty)
    }

    @Test
    fun `canceled save releases saving state and preserves dirty content`() = runTest {
        val gateway = object : TextSaveGateway {
            override suspend fun save(
                rootId: Long,
                path: String,
                bytes: ByteArray,
                expected: TextVersion,
                forceVersion: TextVersion?,
                parentDirectoryIndex: SmbFileIdentity,
                parentStorageIdentity: String?
            ): TextSaveOutcome {
                throw CancellationException("activity recreated")
            }
        }
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        session.edit("changed")

        try {
            TextSaveCoordinator(gateway).save(session)
            fail("保存取消后应继续抛出取消异常")
        } catch (_: CancellationException) {
            // 取消属于协程控制流，只验证会话状态已恢复。
        }

        assertFalse(session.saving)
        assertTrue(session.dirty)
    }

    @Test
    fun `committed warning clears dirty state to prevent duplicate overwrite`() {
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        session.edit("changed")
        assertTrue(session.beginSave())

        session.finishSave(TextSaveOutcome.CommittedWarning(SmbErrorCode.TIMEOUT))

        assertFalse(session.saving)
        assertFalse(session.dirty)
    }

    private fun session() = TextEditorSession(1L, "/docs/a.txt", null, SmbFileIdentity.unavailable())

    @Test
    fun confirmedAbsentIsTheOnlyEffectiveAuthorization() = runTest {
        val replacement = fingerprint("b")
        val gateway = RecordingGateway(TextSaveOutcome.Saved(replacement, TextEncoding.UTF8, false), false)
        val session = session()
        session.acceptRead(decoded(), fingerprint("a"))
        session.edit("更新后的中文")
        val outcome = TextSaveCoordinator(gateway).save(session, TextVersion(TextPresence.ABSENT, null))
        assertEquals(TextVersion(TextPresence.ABSENT, null), gateway.capturedExpected)
        assertNull(gateway.capturedForce)
        assertArrayEquals("更新后的中文".toByteArray(Charsets.UTF_8), gateway.capturedBytes)
        assertTrue(checkNotNull(gateway.receivedBytes).all { it == 0.toByte() })
        assertTrue(outcome is TextSaveOutcome.Saved)
        assertEquals(TextVersion(TextPresence.PRESENT, replacement), session.baselineVersion)
        assertFalse(session.dirty)
        assertFalse(session.saving)
        assertEquals(1, gateway.calls)
    }

    @Test
    fun confirmedPresentNeverFallsBackToBaselineAcrossOutcomes() = runTest {
        val baseline = fingerprint("a")
        val confirmed = fingerprint("b").copy(fileIdentity = SmbFileIdentity(true, "0000000000000002"))
        val replacement = fingerprint("c")
        val responses = listOf(
            TextSaveOutcome.Saved(replacement, TextEncoding.UTF8, false),
            TextSaveOutcome.Failed(SmbErrorCode.REMOTE_CHANGED),
            TextSaveOutcome.Failed(SmbErrorCode.TIMEOUT, residualPaths = listOf("/docs/kept.tmp")),
            TextSaveOutcome.CommittedWarning(SmbErrorCode.TIMEOUT)
        )
        for (response in responses) {
            val gateway = RecordingGateway(response, false)
            val session = session()
            session.acceptRead(decoded(), baseline)
            session.edit("确认版本后保存")
            val coordinator = TextSaveCoordinator(gateway)
            coordinator.save(session, TextVersion(TextPresence.PRESENT, confirmed))
            assertEquals(TextVersion(TextPresence.PRESENT, confirmed), gateway.capturedExpected)
            assertNull(gateway.capturedForce)
            assertArrayEquals("确认版本后保存".toByteArray(Charsets.UTF_8), gateway.capturedBytes)
            assertTrue(checkNotNull(gateway.receivedBytes).all { it == 0.toByte() })
            assertEquals("确认版本后保存", session.text)
            assertFalse(session.saving)
            if (response is TextSaveOutcome.Failed) {
                assertTrue(session.dirty)
                assertEquals(TextVersion(TextPresence.PRESENT, baseline), session.baselineVersion)
            } else {
                assertFalse(session.dirty)
                coordinator.save(session)
                assertEquals(1, gateway.calls)
            }
        }
    }

    @Test
    fun ordinaryUpdateKeepsItsSingleBaselineAuthorization() = runTest {
        val baseline = fingerprint("a")
        val gateway = RecordingGateway(TextSaveOutcome.Failed(SmbErrorCode.TIMEOUT), false)
        val session = session()
        session.acceptRead(decoded(), baseline)
        session.edit("保留正文")
        TextSaveCoordinator(gateway).save(session)
        assertEquals(TextVersion(TextPresence.PRESENT, baseline), gateway.capturedExpected)
        assertNull(gateway.capturedForce)
        assertTrue(session.dirty)
        assertEquals("保留正文", session.text)
        assertFalse(session.saving)
        assertTrue(checkNotNull(gateway.receivedBytes).all { it == 0.toByte() })
    }

    private fun decoded() = DecodedText("old", TextEncoding.UTF8, false, TextLineEnding.NONE, true)

    private fun fingerprint(hash: String) = TextFileFingerprint(
        SmbWireFileType.REGULAR_FILE, 3L,
        SmbTimestamp(false, 0L), SmbTimestamp(false, 0L),
        SmbFileIdentity(true, "0000000000000001"), null, hash.padEnd(64, '0')
    )

    private class RecordingGateway(
        private val response: TextSaveOutcome,
        private val wipeBytes: Boolean = true
    ) : TextSaveGateway {
        var calls = 0
        var capturedExpected: TextVersion? = null
        var capturedForce: TextVersion? = null
        var capturedBytes: ByteArray? = null
        var receivedBytes: ByteArray? = null

        override suspend fun save(
            rootId: Long,
            path: String,
            bytes: ByteArray,
            expected: TextVersion,
            forceVersion: TextVersion?,
            parentDirectoryIndex: SmbFileIdentity,
            parentStorageIdentity: String?
        ): TextSaveOutcome {
            calls++
            capturedExpected = expected.copy(fingerprint = expected.fingerprint?.copy())
            capturedForce = forceVersion?.copy(fingerprint = forceVersion.fingerprint?.copy())
            capturedBytes = bytes.copyOf()
            receivedBytes = bytes
            if (wipeBytes) bytes.fill(0)
            return response
        }
    }
}
