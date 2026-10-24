package `is`.xyz.mpv.smb

import java.nio.channels.FileLock
import java.nio.file.Path
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import `is`.xyz.mpv.text.*
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.mockito.Mockito
import org.mockito.Answers
import org.mockito.stubbing.Answer
import org.mockito.kotlin.mock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmbRepositoryTextRecoveryTest {
    @Test
    fun confirmedAbsentCreatesWithNoOriginalAuthorization() = withFixture { fixture ->
        val outcome = fixture.save(present(1), TextVersion(TextPresence.ABSENT, null))
        fixture.assertCreate(outcome)
    }

    @Test
    fun firstAbsentCreatesWithNoOriginalAuthorization() = withFixture { fixture ->
        val outcome = fixture.save(TextVersion(TextPresence.ABSENT, null), null)
        fixture.assertCreate(outcome)
    }

    @Test
    fun confirmedPresentUsesOnlyConfirmedRecoveryFingerprint() = withFixture { fixture ->
        val confirmed = present(2)
        val outcome = fixture.save(present(1), confirmed)
        assertTrue(outcome is TextSaveOutcome.Saved)
        fixture.assertUpdate(checkNotNull(confirmed.fingerprint))
        assertArrayEquals(TextNativeWire.encodeVersion(confirmed), fixture.expectedWire)
        assertNull(fixture.forceWire)
    }

    @Test
    fun ordinaryUpdateRetainsItsRecoveryFingerprint() = withFixture { fixture ->
        val baseline = present(1)
        val outcome = fixture.save(baseline, null)
        assertTrue(outcome is TextSaveOutcome.Saved)
        fixture.assertUpdate(checkNotNull(baseline.fingerprint))
        assertArrayEquals(TextNativeWire.encodeVersion(baseline), fixture.expectedWire)
        assertNull(fixture.forceWire)
    }

    @Test
    fun invalidAuthorizationNeverWritesMarkerOrBody() = withFixture { fixture ->
        assertInvalidAuthorization(fixture)
    }

    @Test
    fun invalidAuthorizationWithRegistryDisabledNeverCallsNative() = withFixture(registryEnabled = false) { fixture ->
        assertInvalidAuthorization(fixture)
    }

    private suspend fun assertInvalidAuthorization(fixture: Fixture) {
        val valid = present(1)
        val fingerprint = checkNotNull(valid.fingerprint)
        val parent = SmbFileIdentity(true, PARENT)
        val inputs = listOf<Triple<TextVersion, SmbFileIdentity, String?>>(
            Triple(valid.copy(fingerprint = fingerprint.copy(storageIdentity = "b".repeat(64))), parent, STORAGE),
            Triple(valid.copy(fingerprint = fingerprint.copy(fileIdentity = SmbFileIdentity.unavailable())), parent, STORAGE),
            Triple(valid.copy(fingerprint = null), parent, STORAGE),
            Triple(valid.copy(fingerprint = fingerprint.copy(type = SmbWireFileType.DIRECTORY)), parent, STORAGE),
            Triple(valid.copy(fingerprint = fingerprint.copy(sha256 = "invalid")), parent, STORAGE),
            Triple(TextVersion(TextPresence.ABSENT, fingerprint), parent, STORAGE),
            Triple(valid, SmbFileIdentity.unavailable(), STORAGE),
            Triple(valid, parent, null),
            Triple(valid, parent, "0".repeat(64)),
            Triple(valid, parent, "invalid")
        )
        for ((version, identity, storage) in inputs) {
            val result = fixture.save(version, null, identity, storage)
            assertTrue(result is TextSaveOutcome.Failed)
            assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, (result as TextSaveOutcome.Failed).code)
            assertEquals(0, fixture.markerCalls)
            assertEquals(0, fixture.saveCalls)
            assertEquals(0, fixture.removeCalls)
            val loaded = fixture.registry.load()
            assertEquals(SmbErrorCode.OK, loaded.code)
            assertTrue(loaded.records.isEmpty())
        }
    }

    @Test
    fun remoteCleanupFailureRetainsCommittedWarning() = withFixture { fixture ->
        fixture.removeMarkerCode = SmbErrorCode.NETWORK
        assertCleanupWarning(fixture, SmbErrorCode.NETWORK, true)
    }

    @Test
    fun localCleanupLockRetainsCommittedWarning() = withFixture { fixture ->
        fixture.holdRegistryLockOnRemove = true
        assertCleanupWarning(fixture, SmbErrorCode.FILE_IN_USE, false)
    }

    @Test
    fun cleanupSuccessAndLocalNotFoundAreIdempotent() {
        for (alreadyRemoved in listOf(false, true)) withFixture { fixture ->
            fixture.removeLocalRecordFirst = alreadyRemoved
            val outcome = fixture.save(present(1), null)
            assertTrue(outcome is TextSaveOutcome.Saved)
            assertEquals(SmbErrorCode.OK, (outcome as TextSaveOutcome.Saved).warningCode)
            assertFalse(outcome.committedWithResidual)
            assertTrue(outcome.residualPaths.isEmpty())
            assertFalse(fixture.markerPresent)
            fixture.assertUpdate(checkNotNull(present(1).fingerprint))
        }
    }

    @Test
    fun markerFailureOrInvalidDigestNeverSavesBody() {
        for (invalidDigest in listOf(false, true)) withFixture { fixture ->
            fixture.markerCode = if (invalidDigest) SmbErrorCode.OK else SmbErrorCode.NETWORK
            fixture.markerDigestOverride = if (invalidDigest) "f".repeat(64) else null
            val outcome = fixture.save(present(1), null)
            assertTrue(outcome is TextSaveOutcome.Failed)
            assertEquals(if (invalidDigest) SmbErrorCode.RECOVERY_UNTRUSTED else SmbErrorCode.NETWORK,
                (outcome as TextSaveOutcome.Failed).code)
            assertEquals(1, fixture.markerCalls)
            assertEquals(0, fixture.saveCalls)
            assertEquals(if (invalidDigest) 1 else 0, fixture.removeCalls)
            val loaded = fixture.registry.load()
            assertEquals(SmbErrorCode.OK, loaded.code)
            assertTrue(loaded.records.isEmpty())
            assertFalse(fixture.markerPresent)
        }
    }

    @Test
    fun uncommittedBodyFailureRetainsRegistryAndDirtySession() = withFixture { fixture ->
        fixture.bodyCode = SmbErrorCode.TIMEOUT
        fixture.bodyCommitted = false
        val session = TextEditorSession(1L, "docs/note.txt", STORAGE, SmbFileIdentity(true, PARENT))
        session.acceptRead((TextCodec.decode("old".toByteArray()) as TextDecodeResult.Success).value,
            checkNotNull(present(1).fingerprint))
        assertTrue(session.edit("待保存中文"))
        val baseline = session.baselineVersion
        val outcome = TextSaveCoordinator(fixture.gateway).save(session)
        assertTrue(outcome is TextSaveOutcome.Failed)
        assertEquals(SmbErrorCode.TIMEOUT, (outcome as TextSaveOutcome.Failed).code)
        assertEquals("待保存中文", session.text)
        assertTrue(session.dirty)
        assertFalse(session.saving)
        assertEquals(baseline, session.baselineVersion)
        assertEquals(1, fixture.markerCalls)
        assertEquals(1, fixture.saveCalls)
        assertEquals(0, fixture.removeCalls)
        assertTrue(fixture.markerPresent)
        val loaded = fixture.registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertEquals(listOf(checkNotNull(fixture.markerToken)), loaded.records.map { it.token })
        assertEquals(SmbRecoveryPhase.WRITING, loaded.records.single().phase)
    }

    private suspend fun assertCleanupWarning(fixture: Fixture, expectedCode: Int, expectedMarker: Boolean) {
        val session = TextEditorSession(1L, "docs/note.txt", STORAGE, SmbFileIdentity(true, PARENT))
        session.acceptRead((TextCodec.decode("old".toByteArray()) as TextDecodeResult.Success).value, checkNotNull(present(1).fingerprint))
        assertTrue(session.edit("待保存中文"))
        val coordinator = TextSaveCoordinator(fixture.gateway)
        val outcome = try { coordinator.save(session) } finally { fixture.releaseCleanupLock() }
        val loaded = fixture.registry.load()
        println("S4_R03 expectedCode=$expectedCode actual=$outcome markerPresent=${fixture.markerPresent} registryCode=${loaded.code} records=${loaded.records.size} dirty=${session.dirty} saveCalls=${fixture.saveCalls} removeCalls=${fixture.removeCalls}")
        System.out.flush()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertEquals(1, loaded.records.size)
        assertEquals(listOf(checkNotNull(fixture.markerToken)), loaded.records.map { it.token })
        assertEquals(expectedMarker, fixture.markerPresent)
        assertEquals(1, fixture.removeCalls)
        assertEquals(1, fixture.saveCalls)
        assertEquals("待保存中文", session.text)
        assertFalse(session.dirty)
        assertFalse(session.saving)
        assertEquals(TextSaveOutcome.NotEditable, coordinator.save(session))
        assertEquals(1, fixture.saveCalls)
        assertTrue(outcome is TextSaveOutcome.Saved)
        val saved = outcome as TextSaveOutcome.Saved
        assertEquals(expectedCode, saved.warningCode)
        assertTrue(saved.committedWithResidual)
        assertTrue(saved.residualPaths.none { it.contains("recovery-registry") })
        if (!expectedMarker) assertTrue(saved.residualPaths.isEmpty())
    }

    private fun withFixture(registryEnabled: Boolean = true, block: suspend (Fixture) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("s4-text-repository-")
        val fixture = Fixture(SmbRecoveryRegistry(directory.toFile()), directory, registryEnabled)
        try {
            block(fixture)
        } finally {
            fixture.releaseCleanupLock()
            Files.walk(directory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private class Fixture(val registry: SmbRecoveryRegistry, private val directory: Path, registryEnabled: Boolean) {
        var markerCode = SmbErrorCode.OK
        var markerDigestOverride: String? = null
        var markerToken: String? = null
        var bodyCode = SmbErrorCode.OK
        var bodyCommitted = true
        var removeMarkerCode = SmbErrorCode.OK
        var holdRegistryLockOnRemove = false
        var removeLocalRecordFirst = false
        var markerPresent = false
        private var cleanupChannel: FileChannel? = null
        private var cleanupLock: FileLock? = null
        fun releaseCleanupLock() {
            cleanupLock?.release()
            cleanupLock = null
            cleanupChannel?.close()
            cleanupChannel = null
        }
        val mappings = mutableListOf<SmbRecoveryMapping>()
        var markerCalls = 0
        var saveCalls = 0
        var removeCalls = 0
        var expectedWire: ByteArray? = null
        var forceWire: ByteArray? = null
        var bodyBytes: ByteArray? = null
        private val native = Mockito.mock(SmbNative::class.java, Answer<Any?> { call ->
            when (call.method.name) {
                "smbWriteRecoveryMarker" -> {
                    markerCalls++
                    val read = registry.load()
                    assertEquals(SmbErrorCode.OK, read.code)
                    val record = read.records.single()
                    markerToken = record.token
                    assertEquals(record.token, call.getArgument<String>(2))
                    assertEquals(record.sessionEpoch, call.getArgument<Long>(3))
                    assertEquals(record.generation, call.getArgument<Long>(4))
                    val mapping = SmbRecoveryMapping(
                        temporaryPath = call.getArgument<Array<String>>(8).single(),
                        finalPath = call.getArgument<Array<String>>(9).single(),
                        backupPath = call.getArgument<Array<String>>(10).single(),
                        wireType = call.getArgument<IntArray>(11).single(),
                        complete = call.getArgument<IntArray>(12).single() != 0,
                        hadOriginal = call.getArgument<IntArray>(13).single() != 0,
                        size = call.getArgument<LongArray>(14).single(),
                        mtimeTicks = call.getArgument<LongArray>(15).single(),
                        changeTimeTicks = call.getArgument<LongArray>(16).single(),
                        fileIdentity = call.getArgument<Array<String>>(17).single(),
                        sha256 = call.getArgument<Array<String>>(18).single(),
                        originalSize = call.getArgument<LongArray>(19).single(),
                        originalMtimeTicks = call.getArgument<LongArray>(20).single(),
                        originalChangeTimeTicks = call.getArgument<LongArray>(21).single(),
                        originalFileIdentity = call.getArgument<Array<String>>(22).single(),
                        originalSha256 = call.getArgument<Array<String>>(23).single()
                    )
                    assertEquals(listOf(STORAGE), call.getArgument<Array<String>>(24).toList())
                    assertEquals(PARENT, call.getArgument<String>(25))
                    assertEquals(STORAGE, call.getArgument<String>(26))
                    mappings += mapping
                    val prepared = checkNotNull(registry.prepareMarker(record, listOf(mapping), SmbRecoveryPhase.WRITING))
                    markerPresent = markerCode == SmbErrorCode.OK
                    JSONObject().put("code", markerCode).put("markerSha256", markerDigestOverride ?: prepared.markerSha256).toString()
                }
                "smbSaveText" -> {
                    saveCalls++
                    val read = registry.load()
                    assertEquals(SmbErrorCode.OK, read.code)
                    val record = read.records.single()
                    assertEquals(SmbRecoveryPhase.WRITING, record.phase)
                    assertEquals(record.sessionEpoch, call.getArgument<Long>(5))
                    assertEquals(record.generation, call.getArgument<Long>(6))
                    assertEquals(record.token, call.getArgument<String>(7))
                    assertTrue(record.generation > 0 && record.sessionEpoch > 0)
                    assertTrue(record.markerSha256 != SmbRecoveryRecord.zeroMarkerSha256())
                    assertEquals(record.markerSha256, checkNotNull(registry.prepareMarker(record, mappings)).markerSha256)
                    expectedWire = call.getArgument<ByteArray>(3).copyOf()
                    forceWire = call.getArgument<ByteArray?>(4)?.copyOf()
                    bodyBytes = call.getArgument<ByteArray>(2).copyOf()
                    val bytes = checkNotNull(bodyBytes)
                    val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                        .joinToString("") { "%02x".format(it.toInt() and 255) }
                    val saved = checkNotNull(present(3).fingerprint).copy(size = bytes.size.toLong(), sha256 = hash)
                    ByteArray(171).also { raw ->
                        byteArrayOf(84, 88, 84, 49).copyInto(raw)
                        ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN).putInt(4, bodyCode)
                        raw[8] = if (bodyCommitted) 1 else 0
                        TextNativeWire.encodeVersion(TextVersion(TextPresence.PRESENT, saved)).copyOfRange(1, 163).copyInto(raw, 9)
                    }
                }
                "smbRemoveRecoveryMarker" -> {
                    removeCalls++
                    if (removeMarkerCode == SmbErrorCode.OK || removeMarkerCode == SmbErrorCode.NOT_FOUND) {
                        markerPresent = false
                        if (removeLocalRecordFirst) {
                            assertEquals(SmbErrorCode.OK, registry.remove(call.getArgument<String>(2)))
                        }
                        if (holdRegistryLockOnRemove) {
                            cleanupChannel = FileChannel.open(directory.resolve("recovery-registry.lock"),
                                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)
                            cleanupLock = checkNotNull(cleanupChannel).lock()
                        }
                    }
                    removeMarkerCode
                }
                else -> Answers.RETURNS_DEFAULTS.answer(call)
            }
        })
        private val repository = SmbRepository(mock(), mock(), native, if (registryEnabled) registry else null)
        val gateway = repository.textSaveGateway()

        suspend fun save(
            expected: TextVersion,
            force: TextVersion?,
            parentIdentity: SmbFileIdentity = SmbFileIdentity(true, PARENT),
            parentStorage: String? = STORAGE
        ) = repository.textSaveGateway().save(
            1L, "docs/note.txt", "待保存中文".toByteArray(Charsets.UTF_8), expected, force,
            parentIdentity, parentStorage
        )

        fun assertCreate(outcome: TextSaveOutcome) {
            assertTrue("重新创建必须完成保存，实际=$outcome", outcome is TextSaveOutcome.Saved)
            val mapping = mappings.single()
            assertFalse(mapping.hadOriginal)
            assertEquals(0L, mapping.originalSize)
            assertEquals(0L, mapping.originalMtimeTicks)
            assertEquals(0L, mapping.originalChangeTimeTicks)
            assertEquals("0000000000000000", mapping.originalFileIdentity)
            assertEquals("0".repeat(64), mapping.originalSha256)
            assertArrayEquals(ByteArray(163), expectedWire)
            assertNull(forceWire)
            assertCompleted()
        }

        fun assertUpdate(expected: TextFileFingerprint) {
            val mapping = mappings.single()
            assertTrue(mapping.hadOriginal)
            assertEquals(expected.size, mapping.originalSize)
            assertEquals(expected.mtime.ticksSince1601, mapping.originalMtimeTicks)
            assertEquals(expected.changeTime.ticksSince1601, mapping.originalChangeTimeTicks)
            assertEquals(expected.fileIdentity.indexHex, mapping.originalFileIdentity)
            assertEquals(expected.sha256, mapping.originalSha256)
            assertCompleted()
        }

        private fun assertCompleted() {
            assertEquals(1, markerCalls)
            assertEquals(1, saveCalls)
            assertEquals(1, removeCalls)
            assertArrayEquals("待保存中文".toByteArray(Charsets.UTF_8), bodyBytes)
            val loaded = registry.load()
            assertEquals(SmbErrorCode.OK, loaded.code)
            assertTrue(loaded.records.isEmpty())
        }
    }

    companion object {
        private val STORAGE = "a".repeat(64)
        private const val PARENT = "0000000000000007"
        private fun present(index: Int) = TextVersion(TextPresence.PRESENT, TextFileFingerprint(
            SmbWireFileType.REGULAR_FILE, 3L,
            SmbTimestamp(true, 100L + index), SmbTimestamp(true, 200L + index),
            SmbFileIdentity(true, "%016x".format(index)), STORAGE,
            ('a'.code + index - 1).toChar().toString().repeat(64)
        ))
    }

    @Test
    fun registrySidecarLockStage0() {
        val directory = Files.createTempDirectory("s4-text-registry-")
        try {
            val registry = SmbRecoveryRegistry(directory.toFile())
            val started = registry.begin(
                rootId = 1L,
                storageIdentity = "a".repeat(64),
                directory = "docs",
                targetIndexHex = "0000000000000007",
                kind = SmbRecoveryKind.TEXT,
                mappingCount = 1
            )
            assertEquals(SmbErrorCode.OK, started.code)
            val record = checkNotNull(started.record)
            val before = registry.load()
            assertEquals(SmbErrorCode.OK, before.code)
            assertEquals(listOf(record), before.records)

            // 独立 sidecar 持锁不持有 Registry monitor，验证真实重叠锁错误。
            FileChannel.open(
                directory.resolve("recovery-registry.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE
            ).use { channel ->
                channel.lock().use {
                    assertEquals(SmbErrorCode.FILE_IN_USE, registry.remove(record.token))
                }
            }

            val retained = registry.load()
            assertEquals(SmbErrorCode.OK, retained.code)
            assertEquals(before.records, retained.records)
            assertEquals(SmbErrorCode.OK, registry.remove(record.token))
            val removed = registry.load()
            assertEquals(SmbErrorCode.OK, removed.code)
            assertTrue(removed.records.isEmpty())
            assertEquals(SmbErrorCode.NOT_FOUND, registry.remove(record.token))
        } finally {
            Files.walk(directory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
