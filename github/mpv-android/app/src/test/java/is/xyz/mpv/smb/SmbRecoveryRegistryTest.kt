package `is`.xyz.mpv.smb

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmbRecoveryRegistryTest {
    private lateinit var directory: Path
    private lateinit var registry: SmbRecoveryRegistry

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("smb-registry-")
        registry = SmbRecoveryRegistry(directory.toFile())
    }

    @After
    fun tearDown() {
        Files.walk(directory).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    @Test
    fun `register and authorize round trip through HMAC protected binary registry`() {
        val record = record("a".repeat(32))
        assertEquals(SmbErrorCode.OK, registry.register(record))
        assertEquals(SmbErrorCode.OK, registry.authorize(record.token, "b".repeat(64), SmbRecoveryPhase.PREPARED))

        val loaded = registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertEquals(1, loaded.records.size)
        assertEquals(SmbRecoveryPhase.PREPARED, loaded.records.single().phase)
        assertEquals("b".repeat(64), loaded.records.single().markerSha256)
        assertTrue(Files.exists(directory.resolve("recovery-registry.lock")))
        assertTrue(Files.exists(directory.resolve("recovery-registry.key")))
    }

    @Test
    fun `tampering or truncating registry fails closed`() {
        val record = record("a".repeat(32))
        assertEquals(SmbErrorCode.OK, registry.register(record))
        val path = directory.resolve("recovery-registry.bin")
        val raw = Files.readAllBytes(path)
        raw[raw.lastIndex] = (raw.last().toInt() xor 0x01).toByte()
        Files.write(path, raw, StandardOpenOption.TRUNCATE_EXISTING)
        assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, registry.load().code)

        Files.write(path, raw.copyOf(raw.size - 1), StandardOpenOption.TRUNCATE_EXISTING)
        assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, registry.load().code)
    }

    @Test
    fun `registry rejects the 257th token before any remote work`() {
        repeat(256) { index ->
            val result = registry.register(record(SmbRecoveryRegistryTest.token(index)))
            assertEquals("第 $index 个 token 应成功", SmbErrorCode.OK, result)
        }
        assertEquals(SmbErrorCode.TOO_LARGE, registry.register(record("f".repeat(32))))
        assertEquals(256, registry.load().records.size)
    }

    @Test
    fun `begin allocates an atomic generation and marker digest without secrets`() {
        val started = registry.begin(
            rootId = 1L,
            storageIdentity = "a".repeat(64),
            directory = "Movies",
            targetIndexHex = "0000000000000001",
            kind = SmbRecoveryKind.TEXT,
            mappingCount = 1
        )
        assertEquals(SmbErrorCode.OK, started.code)
        val record = checkNotNull(started.record)
        val preparation = registry.prepareMarker(
            record,
            listOf(
                SmbRecoveryMapping(
                    temporaryPath = "Movies/.token.mpv-extract-note.tmp",
                    finalPath = "Movies/note.txt",
                    backupPath = "Movies/.token.mpv-extract-note.bak",
                    wireType = SmbWireFileType.REGULAR_FILE.wireValue,
                    complete = true,
                    size = 7L,
                    mtimeTicks = 8L,
                    changeTimeTicks = 9L,
                    fileIdentity = "0000000000000002",
                    sha256 = "b".repeat(64),
                    hadOriginal = true,
                    originalSize = 5L,
                    originalMtimeTicks = 6L,
                    originalChangeTimeTicks = 7L,
                    originalFileIdentity = "0000000000000003",
                    originalSha256 = "c".repeat(64)
                )
            )
        )
        assertTrue(preparation != null)
        assertEquals(64, checkNotNull(preparation).markerSha256.length)
        assertEquals(
            SmbErrorCode.OK,
            registry.authorize(record.token, preparation.markerSha256, SmbRecoveryPhase.WRITING, record.generation)
        )
        assertEquals(
            SmbErrorCode.RECOVERY_UNTRUSTED,
            registry.authorize(record.token, SmbRecoveryRecord.zeroMarkerSha256(), SmbRecoveryPhase.PREPARED)
        )
        assertEquals(
            SmbErrorCode.RECOVERY_UNTRUSTED,
            registry.authorize(record.token, "c".repeat(64), SmbRecoveryPhase.COMMITTED)
        )
        val next = registry.begin(
            rootId = 1L,
            storageIdentity = "a".repeat(64),
            directory = "Movies",
            targetIndexHex = "0000000000000001",
            kind = SmbRecoveryKind.TEXT,
            mappingCount = 1
        )
        assertEquals(record.generation + 1L, checkNotNull(next.record).generation)
    }

    private fun record(token: String): SmbRecoveryRecord = SmbRecoveryRecord(
        rootId = 1L,
        storageIdentity = "1".repeat(64),
        directory = "Movies",
        token = token,
        sessionEpoch = 1L,
        generation = 1L,
        phase = SmbRecoveryPhase.WRITING,
        kind = SmbRecoveryKind.COMPRESSION,
        markerSha256 = SmbRecoveryRecord.zeroMarkerSha256(),
        targetIndexHex = "0000000000000001",
        mappingCount = 1
    )

    companion object {
        fun token(index: Int): String = "%032x".format(index + 1)
    }
}
