package `is`.xyz.mpv.archive

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.util.Log
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MpvApp
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.fileoperation.FileOperationService
import `is`.xyz.mpv.fileoperation.TaskState
import `is`.xyz.mpv.smb.SmbConfigRuntimeGate
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.text.TextNativeWire
import `is`.xyz.mpv.text.TextPresence
import `is`.xyz.mpv.text.TextVersion
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.UUID

/**
 * 需要真实 SMB 夹具和受控故障注入能力；没有安全注入条件时不得把 Host 结果冒充设备结果。
 */
@RunWith(AndroidJUnit4::class)
class ArchiveFaultInjectionInstrumentedTest {
    private lateinit var ownedDirectory: String
    /** 外部维护态证据必须在安装/启动前完成；参数只防误运行，不证明维护态。 */
    @Test
    fun productionTypedJniContract(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        assertEquals("缺少外部 5556 维护态执行锁", "5556-idle-registry-empty",
            InstrumentationRegistry.getArguments().getString("deliveryJniPreflight"))
        val context = instrumentation.targetContext
        val dao = ManualSmbRootDao(context)
        val roots = dao.getAll().filter { it.displayName == "172" }
        assertEquals("172 配置必须唯一", 1, roots.size)
        val rootId = roots.single().id
        val repo = SmbRepository(dao, KeystoreCrypto, SmbNative.Default)
        val registry = requireNotNull(MpvApp.recoveryRegistryOrNull()) { "恢复服务尚未就绪" }
        val recovery = registry.load()
        assertEquals("Registry 不可读", SmbErrorCode.OK, recovery.code)
        assertTrue("有待恢复记录", recovery.records.isEmpty())
        assertTrue("有活动用户任务", FileOperationService.getManager(context).snapshot().none {
            it.state in setOf(TaskState.QUEUED, TaskState.RUNNING, TaskState.AWAITING_CONFLICT)
        })
        // 先走真实配置 Gate 注入，再读取 Native 播放状态；不停止任何用户任务。
        assertTrue("授权基目录须由独立准备步确认后创建", requireNotNull(repo.stat(rootId, BASE)).isDirectory)
        assertTrue("仍有活动播放", SmbNative.Default.smbGetActivePlayPath().isNullOrEmpty())
        // 根快照仍是 "/"；其余路径统一无前导斜杠，避免同一父目录出现两个身份别名。
        val run = "${BASE.trim('/')}/jni-${UUID.randomUUID()}"
        ownedDirectory = run.trim('/')
        createDirectory(repo, rootId, run)
        Log.i(TAG, "本轮隔离目录=$run rootId=$rootId")

        // 不使用 FakeNative 或 QA 注入；夹具失败即抛错，后面的主矩阵没有运行。
        for (mode in listOf("create", "overwrite", "rename", "skip")) {
            val fixture = fixture(repo, rootId, "$run/repo-$mode")
            if (mode == "overwrite") {
                assertFalse(OLD.contentEquals(SEED_A))
                assertFalse(OLD.contentEquals(SEED_B))
                fixture.inspection.entries.forEach { createText(repo, rootId, it.relativePath, OLD) }
            }
            val plans = fixture.inspection.entries.map {
                ArchiveEntryPlan(it.nativeIndex,
                    if (mode == "rename") "${fixture.directory.trim('/')}/renamed-${it.rawPath}" else it.relativePath,
                    when (mode) {
                        "overwrite" -> ArchiveConflictMode.OVERWRITE
                        "skip" -> ArchiveConflictMode.SKIP
                        else -> ArchiveConflictMode.CREATE
                    })
            }
            val scope = capture(repo, rootId, fixture.directory, plans)
            val before = tree(repo, rootId, fixture.directory)
            val result = repo.extractArchive(fixture.inspection, plans, scope, null, token())
            assertEquals("Repo $mode 返回码", SmbErrorCode.OK, result.code)
            assertEquals("Repo $mode 提交数", if (mode == "skip") 0 else 2, result.committedItems)
            assertEquals("Repo $mode 提交字节", if (mode == "skip") 0L else fixture.bytes, result.committedBytes)
            assertTrue("Repo $mode 有残留", result.residualPaths.isEmpty())
            if (mode == "skip") assertEquals("全 SKIP 改变了目录", before, tree(repo, rootId, fixture.directory))
            else plans.forEach { assertFile(repo, rootId, it.outputPath, seed(it.outputPath.substringAfterLast('/').removePrefix("renamed-"))) }
            Log.i(TAG, "Repo 模式=$mode 通过")
        }

        val control = fixture(repo, rootId, "$run/jni-control")
        val controlPlans = control.inspection.entries.map { ArchiveEntryPlan(it.nativeIndex, it.relativePath, ArchiveConflictMode.CREATE) }
        val controlWire = wire(control.inspection, controlPlans, capture(repo, rootId, control.directory, controlPlans))
        val controlResult = invokeWire(controlWire)
        assertResult("JNI 合法控制", controlResult, SmbErrorCode.OK, 2, control.bytes)
        controlPlans.forEach { assertFile(repo, rootId, it.outputPath, seed(it.outputPath.substringAfterLast('/'))) }

        val negative = fixture(repo, rootId, "$run/jni-negative")
        val entries = negative.inspection.entries
        val existing = entries.first().relativePath
        createText(repo, rootId, existing, OLD)
        val plans = entries.mapIndexed { index, entry ->
            ArchiveEntryPlan(entry.nativeIndex, entry.relativePath,
                if (index == 0) ArchiveConflictMode.OVERWRITE else ArchiveConflictMode.CREATE)
        }
        val request = wire(negative.inspection, plans, capture(repo, rootId, negative.directory, plans))
        val mutations = linkedMapOf<String, Pair<String, Any>>()
        // 每个长度负例只替换一组数组中的一个字段，其余数组保持合法控制值。
        request.forEach { (name, value) ->
            val shortened: Any? = when (value) {
                is IntArray -> value.copyOf(value.size - 1)
                is LongArray -> value.copyOf(value.size - 1)
                is Array<*> -> value.dropLast(1).map { it as String }.toTypedArray()
                else -> null
            }
            if (shortened != null) mutations["length-$name"] = name to shortened
        }
        fun ints(label: String, field: String, value: Int) {
            val changed = (request.getValue(field) as IntArray).copyOf()
            changed[0] = value
            mutations[label] = field to changed
        }
        fun strings(label: String, field: String, value: String) {
            @Suppress("UNCHECKED_CAST")
            val changed = (request.getValue(field) as Array<String>).copyOf()
            changed[0] = value
            mutations[label] = field to changed
        }
        ints("mode", "targetModes", 3)
        ints("presence-target", "targetPresences", 2)
        ints("presence-directory", "directoryPresences", 2)
        ints("source-type", "sourceTypes", 3)
        ints("source-encrypted", "sourceEncryptedFlags", 2)
        ints("volume-type", "volumeTypes", 2)
        ints("volume-mtime-flag", "volumeMtimeFlags", 2)
        ints("volume-change-flag", "volumeChangeTimeFlags", 2)
        ints("target-mtime-flag", "targetMtimeFlags", 2)
        ints("target-change-flag", "targetChangeTimeFlags", 2)
        ints("duplicate-source-index", "sourceIndices", (request.getValue("sourceIndices") as IntArray)[1])
        ints("duplicate-target-index", "targetIndices", (request.getValue("targetIndices") as IntArray)[1])
        ints("unknown-target-index", "targetIndices", Int.MAX_VALUE)
        strings("duplicate-target-path", "targetPaths", entries[1].relativePath)
        strings("mismatched-source-path", "sourceRelativePaths", "${negative.directory.trim('/')}/mismatched.txt")
        strings("mismatched-overwrite-path", "targetPaths", "${negative.directory.trim('/')}/mismatched.txt")
        for (field in listOf("sourceRawPaths", "sourceRelativePaths", "volumePaths", "directoryPaths", "targetPaths")) {
            // 即使错误实现忽略非法字符，路径仍尽量落在本轮隔离目录内。
            val prefix = if (field == "sourceRawPaths") "input" else negative.directory.trim('/')
            strings("nul-$field", field, "$prefix/bad\u0000path")
            strings("dot-segment-$field", field, "$prefix/./bad")
        }
        for ((name, mutation) in mutations) {
            val before = tree(repo, rootId, negative.directory)
            val altered = request.toMutableMap().apply { this[mutation.first] = mutation.second }
            assertResult(name, invokeWire(altered), 106, 0, 0L)
            assertEquals("$name 改变了字节或新增残留", before, tree(repo, rootId, negative.directory))
            assertFile(repo, rootId, existing, OLD)
            assertAbsent(repo, rootId, entries[1].relativePath)
            Log.i(TAG, "JNI 负例=$name 通过")
        }
        // 实际目标保持不动，只替换一个合法非零身份字段，独立排除大小和时间差异的解释。
        @Suppress("UNCHECKED_CAST")
        val forgedIdentities = (request.getValue("targetFileIdentities") as Array<String>).copyOf()
        forgedIdentities[0] = if (forgedIdentities[0] == "0000000000000001") "0000000000000002" else "0000000000000001"
        val identityOnly = request.toMutableMap().apply { this["targetFileIdentities"] = forgedIdentities }
        val identityBefore = tree(repo, rootId, negative.directory)
        assertResult("仅目标身份字段不符", invokeWire(identityOnly), SmbErrorCode.REMOTE_CHANGED, 0, 0L)
        assertEquals("仅身份字段负例改变了目录", identityBefore, tree(repo, rootId, negative.directory))
        assertFile(repo, rootId, existing, OLD)
        assertAbsent(repo, rootId, entries[1].relativePath)
        // 额外确认：真实替换对象也会改变大小、时间等字段，不作为仅身份变化的独立证据。
        assertEquals(SmbErrorCode.OK, repo.rename(rootId, existing, "${negative.directory}/saved-original.txt"))
        createText(repo, rootId, existing, CHANGED)
        val staleBefore = tree(repo, rootId, negative.directory)
        assertResult("真实目标替换后确认", invokeWire(request), SmbErrorCode.REMOTE_CHANGED, 0, 0L)
        assertEquals("身份变化负例改变了目录", staleBefore, tree(repo, rootId, negative.directory))
        assertFile(repo, rootId, existing, CHANGED)
        assertAbsent(repo, rootId, entries[1].relativePath)
        Log.i(TAG, "JNI 主矩阵通过，边界拒绝及补充确认数=${mutations.size + 2}；不证明各校验器独立覆盖，原 19 项故障用例仍未完成")
        // 不自动删除夹具；失败现场与成功输出都留在唯一目录，由单独授权的清理步骤处理。
    }

    private data class Fixture(val directory: String, val inspection: ArchiveInspection, val bytes: Long)

    private suspend fun fixture(repo: SmbRepository, rootId: Long, directory: String): Fixture {
        createDirectory(repo, rootId, directory)
        val input = "$directory/input"
        createDirectory(repo, rootId, input)
        val sources = listOf("alpha.txt", "beta.txt").map { name ->
            val path = "$input/$name"
            createText(repo, rootId, path, seed(name))
            ArchiveCompressionSource(rootId, path, requireNotNull(repo.stat(rootId, path)))
        }
        val parent = repo.captureDirectoryIdentity(rootId, input)
        assertEquals(SmbErrorCode.OK, parent.code)
        val payload = ArchiveCompressionPayload(
            ArchiveCompressionOptions(input, "bundle.7z", ArchiveCompressionMethod.COPY),
            rootId, sources, null, parent.index, parent.storageIdentity)
        val compressed = payload.use { repo.compressArchive(it, token()) { false } }
        assertEquals("夹具压缩失败，主矩阵未运行", SmbErrorCode.OK, compressed.code)
        assertTrue("夹具未提交", compressed.committed)
        assertTrue("夹具有残留", compressed.residualPaths.isEmpty())
        assertEquals(1, compressed.outputPaths.size)
        val original = compressed.outputPaths.single()
        assertEquals("压缩输出越过 owned input", "$input/bundle.7z".trim('/'), original.trim('/'))
        val archiveHash = requireNotNull(repo.sha256(rootId, original))
        val archiveSize = requireNotNull(repo.stat(rootId, original)).size
        assertTrue("夹具归档为空", archiveSize > 0L)
        val archive = "$directory/bundle.7z"
        assertEquals(SmbErrorCode.OK, repo.rename(rootId, original, archive))
        assertEquals(archiveHash, repo.sha256(rootId, archive))
        assertEquals(archiveSize, requireNotNull(repo.stat(rootId, archive)).size)
        val inspection = success(repo.inspectArchive(rootId, archive, listOf(archive), null, token()))
        assertEquals(2, inspection.entries.size)
        assertEquals(setOf("alpha.txt", "beta.txt"), inspection.entries.map { it.rawPath }.toSet())
        assertTrue(inspection.entries.none { it.isDirectory })
        assertEquals(archiveSize, inspection.volumeSnapshots.single().size)
        assertEquals(SEED_A.size.toLong() + SEED_B.size, inspection.totalUnpackedBytes)
        Log.i(TAG, "夹具就绪 size=$archiveSize sha256=$archiveHash")
        return Fixture(directory, inspection, SEED_A.size.toLong() + SEED_B.size)
    }

    private suspend fun createText(repo: SmbRepository, rootId: Long, path: String, bytes: ByteArray) {
        owned(path)
        assertAbsent(repo, rootId, path)
        val parent = repo.captureDirectoryIdentity(rootId, path.substringBeforeLast('/'))
        assertEquals(SmbErrorCode.OK, parent.code)
        // 此 Native ABSENT 首次创建只用于 tiny fixture，不能当作 Repo TXT/F-03 验证。
        val result = SmbConfigRuntimeGate.withExclusive {
            TextNativeWire.decodeSave(SmbNative.Default.smbSaveText(rootId, path, bytes,
                TextNativeWire.encodeVersion(TextVersion(TextPresence.ABSENT, null)), null,
                0L, 0L, "", parent.index.indexHex, parent.storageIdentity))
        }
        assertEquals("seed 创建失败，主矩阵未运行", SmbErrorCode.OK, result.code)
        assertTrue(result.committed)
        assertTrue(result.residualPaths.isEmpty())
        assertFile(repo, rootId, path, bytes)
    }

    private suspend fun createDirectory(repo: SmbRepository, rootId: Long, path: String) {
        owned(path)
        assertAbsent(repo, rootId, path)
        assertEquals("不能创建唯一新目录", SmbErrorCode.OK, repo.mkdir(rootId, path))
        assertTrue(requireNotNull(repo.stat(rootId, path)).isDirectory)
    }

    private suspend fun capture(repo: SmbRepository, rootId: Long, directory: String,
        plans: List<ArchiveEntryPlan>): ArchiveTargetScope {
        owned(directory)
        plans.forEach { owned(it.outputPath) }
        val targets = plans.filter { it.conflictMode != ArchiveConflictMode.SKIP }.map { plan ->
            val result = repo.statWithResult(rootId, plan.outputPath)
            val snapshot = when (result.code) {
                SmbErrorCode.OK -> ArchivePathSnapshot(plan.outputPath, ArchivePathPresence.PRESENT, requireNotNull(result.entry))
                SmbErrorCode.NOT_FOUND -> ArchivePathSnapshot(plan.outputPath, ArchivePathPresence.ABSENT, null)
                else -> error("目标查询失败，不能当作缺失")
            }
            ArchiveTargetSnapshot(plan.nativeIndex, plan.outputPath, snapshot)
        }
        val scope = success(repo.captureArchiveTargetScope(rootId, directory, plans, targets))
        assertTrue("父目录必须统一为 root-relative", scope.parents.all { !it.path.startsWith('/') })
        assertEquals("同一父目录不能重复授权", scope.parents.size, scope.parents.map { it.path.trim('/') }.distinct().size)
        return scope
    }

    private suspend fun tree(repo: SmbRepository, rootId: Long, directory: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        suspend fun visit(path: String) {
            owned(path)
            val listed = repo.listDir(rootId, path)
            check(listed is SmbRepository.ListResult.Success) { "不能完整读取隔离目录" }
            for (entry in listed.entries) {
                check(entry.name !in setOf(".", "..") && '/' !in entry.name && '\\' !in entry.name)
                val child = "${path.trimEnd('/')}/${entry.name}"
                result[child] = if (entry.isDirectory) "directory" else "${entry.size}:${requireNotNull(repo.sha256(rootId, child))}"
                if (entry.isDirectory) visit(child)
            }
        }
        visit(directory)
        return result
    }

    private suspend fun assertAbsent(repo: SmbRepository, rootId: Long, path: String) {
        val result = repo.statWithResult(rootId, path)
        assertEquals("必须是明确缺失", SmbErrorCode.NOT_FOUND, result.code)
        assertNull(result.entry)
    }

    private suspend fun assertFile(repo: SmbRepository, rootId: Long, path: String, bytes: ByteArray) {
        val result = repo.statWithResult(rootId, path)
        assertEquals(SmbErrorCode.OK, result.code)
        assertEquals(bytes.size.toLong(), requireNotNull(result.entry).size)
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        assertEquals("远端实际 SHA 不符", sha, repo.sha256(rootId, path)?.lowercase())
    }

    private fun assertResult(name: String, result: JSONObject, code: Int, items: Int, bytes: Long) {
        assertEquals("$name 返回码", code, if (result.has("errorCode")) result.getInt("errorCode") else result.getInt("code"))
        if (code == SmbErrorCode.OK) {
            assertEquals("$name 提交数", items, result.getInt("committedItems"))
            assertEquals("$name 提交字节", bytes, result.getLong("committedBytes"))
            assertEquals("$name 残留数", 0, result.getJSONArray("residualPaths").length())
        } else {
            // 生产 JNI 错误响应只有 errorCode；不得把缺失字段默认值当成真实计数。
            if (result.has("committedItems")) assertEquals(items, result.getInt("committedItems"))
            if (result.has("committedBytes")) assertEquals(bytes, result.getLong("committedBytes"))
            if (result.has("residualPaths")) assertEquals(0, result.getJSONArray("residualPaths").length())
            Log.i(TAG, "$name 精确拒绝；提交计数是否由 JNI 返回=${result.has("committedItems")}")
        }
    }

    private fun <T> success(result: ArchiveContractResult<T>): T {
        check(result is ArchiveContractResult.Success) { "真实契约调用失败，主矩阵未运行" }
        return result.value
    }

    private fun owned(path: String) {
        val normalized = path.trim('/')
        require(normalized == ownedDirectory || normalized.startsWith("$ownedDirectory/")) { "写入必须在本轮隔离目录内" }
        require(path.split('/').none { it == ".." || it == "." })
    }

    private fun token(): Long = (System.nanoTime() and Long.MAX_VALUE).coerceAtLeast(1L)
    private fun seed(name: String): ByteArray = when (name) {
        "alpha.txt" -> SEED_A
        "beta.txt" -> SEED_B
        else -> error("未知 seed")
    }

    @Test @Ignore(REASON) fun authorizedMarkerMissingIsRejected() = blocked()
    @Test @Ignore(REASON) fun committedBeforeCleanupReady() = blocked()
    @Test @Ignore(REASON) fun directoryRebindBeforeMarkerIsRejected() = blocked()
    @Test @Ignore(REASON) fun firstVolumeBeforeCommitReady() = blocked()
    @Test @Ignore(REASON) fun guardAtBackupRenameRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtFinalRenameRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtFirstMarkerRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtRecoveryRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtTempCreateRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun markerCopyIsRejected() = blocked()
    @Test @Ignore(REASON) fun markerReplayIsRejected() = blocked()
    @Test
    fun markerTamperIsRejected(): Unit = runBlocking {
        assertEquals("缺少设备维护态执行锁", "5556-idle-registry-empty",
            InstrumentationRegistry.getArguments().getString("deliveryJniPreflight"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = ManualSmbRootDao(context)
        val roots = dao.getAll().filter { it.displayName == "172" }
        assertEquals(1, roots.size)
        val rootId = roots.single().id
        val registry = requireNotNull(MpvApp.recoveryRegistryOrNull())
        val initialRegistry = registry.load()
        assertEquals(SmbErrorCode.OK, initialRegistry.code)
        assertTrue("不得接触旧恢复任务", initialRegistry.records.isEmpty())
        assertTrue(FileOperationService.getManager(context).snapshot().none {
            it.state in setOf(TaskState.QUEUED, TaskState.RUNNING, TaskState.AWAITING_CONFLICT)
        })
        assertTrue(SmbNative.Default.smbGetActivePlayPath().isNullOrEmpty())
        val baseRepo = SmbRepository(dao, KeystoreCrypto, SmbNative.Default)
        assertTrue(requireNotNull(baseRepo.stat(rootId, BASE)).isDirectory)
        ownedDirectory = "${BASE.trim('/')}/marker-g1-${UUID.randomUUID()}"
        createDirectory(baseRepo, rootId, ownedDirectory)
        var observations = 0
        for (tamper in listOf(false, true)) {
            val directory = "$ownedDirectory/${if (tamper) "tamper" else "control"}"
            createDirectory(baseRepo, rootId, directory)
            val source = "$directory/source.txt"
            createText(baseRepo, rootId, source, SEED_A)
            lateinit var observedRepo: SmbRepository
            val native = object : SmbNative by SmbNative.Default {
                override fun smbCreateArchive(rootId: Long,
        sourcePaths: Array<String>,
        archivePaths: Array<String>,
        typeValues: IntArray,
        sizes: LongArray,
        mtimeTicks: LongArray,
        changeTimeTicks: LongArray,
        fileIdentities: Array<String>,
        storageIdentities: Array<String>,
        parentDirectoryIndex: String,
        parentStorageIdentity: String?,
        outputPaths: Array<String>,
        method: Int,
        volumeSize: Long,
        encryptHeaders: Boolean,
        overwrite: Boolean,
        password: CharArray?,
        recoverySessionEpoch: Long,
        recoveryGeneration: Long,
        recoveryToken: String,
        token: Long): String? {
                    val loaded = registry.load()
                    assertEquals(SmbErrorCode.OK, loaded.code)
                    val record = loaded.records.single { it.token == recoveryToken }
                    assertEquals(`is`.xyz.mpv.smb.SmbRecoveryPhase.WRITING, record.phase)
                    assertEquals(directory, record.directory)
                    assertEquals(recoverySessionEpoch, record.sessionEpoch)
                    assertEquals(recoveryGeneration, record.generation)
                    val markerPathMethod = registry.javaClass.getDeclaredMethod("markerPath",
                        String::class.java, String::class.java, `is`.xyz.mpv.smb.SmbRecoveryPhase::class.java)
                        .apply { isAccessible = true }
                    val markerPath = markerPathMethod.invoke(registry, record.directory, record.token, record.phase) as String
                    owned(markerPath)
                    val before = g1NativeTree(observedRepo, rootId, directory)
                    val marker = before.getValue(markerPath).first
                    val original = TextNativeWire.decodeRead(SmbNative.Default.smbReadText(rootId, markerPath,
                        record.targetIndexHex, record.storageIdentity))
                    assertEquals(SmbErrorCode.OK, original.code)
                    assertTrue(original.bytes.isNotEmpty())
                    var capability: String? = null
                    var session: java.io.Closeable? = null
                    try {
                        if (tamper) {
                            val type = Class.forName("is.xyz.mpv.archive.ArchiveQaControl")
                            session = type.getMethod("openSession", String::class.java)
                                .invoke(type.getField("INSTANCE").get(null), directory) as java.io.Closeable
                            capability = session.javaClass.getMethod("armMarkerTamper",
                                record.javaClass, marker.javaClass, Long::class.javaPrimitiveType)
                                .invoke(session, record, marker, 2000L) as String
                            assertTrue(session.javaClass.getMethod("isArmed", String::class.java)
                                .invoke(session, capability) as Boolean)
                        }
                        val raw = requireNotNull(SmbNative.Default.smbRecoverRecovery(rootId, directory,
                            record.token, record.sessionEpoch, record.generation, record.kind.wireValue,
                            record.phase.wireValue, record.storageIdentity, record.markerSha256,
                            record.targetIndexHex, record.storageIdentity))
                        val outcome = JSONObject(raw)
                        assertEquals(if (tamper) SmbErrorCode.RECOVERY_UNTRUSTED else SmbErrorCode.OK,
                            outcome.getInt("code"))
                        assertEquals(0, outcome.getJSONArray("residualPaths").length())
                        val retained = registry.load()
                        assertEquals(SmbErrorCode.OK, retained.code)
                        assertEquals("recover 本身不得伪造或重签可信记录", loaded.records, retained.records)
                        val after = g1NativeTree(observedRepo, rootId, directory)
                        if (tamper) {
                            assertEquals(before.keys, after.keys)
                            assertEquals(before - markerPath, after - markerPath)
                            val changed = TextNativeWire.decodeRead(SmbNative.Default.smbReadText(rootId,
                                markerPath, record.targetIndexHex, record.storageIdentity))
                            assertEquals(SmbErrorCode.OK, changed.code)
                            val expected = original.bytes.copyOf()
                            expected[expected.lastIndex] = (expected.last().toInt() xor 1).toByte()
                            assertArrayEquals("仅 marker 最末字节发生固定 XOR", expected, changed.bytes)
                            assertEquals(marker.size, after.getValue(markerPath).first.size)
                            assertEquals(marker.fileIdentity, after.getValue(markerPath).first.fileIdentity)
                            assertEquals(marker.storageIdentity, after.getValue(markerPath).first.storageIdentity)
                            assertFalse(session!!.javaClass.getMethod("isArmed", String::class.java)
                                .invoke(session, capability) as Boolean)
                            val repeated = JSONObject(requireNotNull(SmbNative.Default.smbRecoverRecovery(rootId,
                                directory, record.token, record.sessionEpoch, record.generation,
                                record.kind.wireValue, record.phase.wireValue, record.storageIdentity,
                                record.markerSha256, record.targetIndexHex, record.storageIdentity)))
                            assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, repeated.getInt("code"))
                            assertEquals(after, g1NativeTree(observedRepo, rootId, directory))
                            assertEquals(loaded.records, registry.load().records)
                        } else {
                            assertEquals(before - markerPath - directory, after - directory)
                            assertEquals(before.getValue(directory).first.fileIdentity, after.getValue(directory).first.fileIdentity)
                            assertEquals(before.getValue(directory).first.storageIdentity, after.getValue(directory).first.storageIdentity)
                        }
                        observations++
                        Log.i(TAG, "G1_RECOVER tamper=$tamper code=${outcome.getInt("code")} registryUnchanged=true")
                    } finally { session?.close() }
                    // 恢复观察窗口已结束；原参数和真实 Creator 结果必须继续，不能伪造或截断。
                    return SmbNative.Default.smbCreateArchive(rootId, sourcePaths, archivePaths, typeValues, sizes, mtimeTicks, changeTimeTicks, fileIdentities, storageIdentities, parentDirectoryIndex, parentStorageIdentity, outputPaths, method, volumeSize, encryptHeaders, overwrite, password, recoverySessionEpoch, recoveryGeneration, recoveryToken, token)
                }
            }
            observedRepo = SmbRepository(dao, KeystoreCrypto, native, registry)
            val parent = observedRepo.captureDirectoryIdentity(rootId, directory)
            assertEquals(SmbErrorCode.OK, parent.code)
            val entry = requireNotNull(observedRepo.stat(rootId, source))
            val payload = ArchiveCompressionPayload(ArchiveCompressionOptions(directory, "continued.7z",
                ArchiveCompressionMethod.COPY), rootId, listOf(ArchiveCompressionSource(rootId, source, entry)),
                null, parent.index, parent.storageIdentity)
            val result = payload.use { observedRepo.compressArchive(it, token()) { false } }
            assertEquals("后续原业务真实推进", SmbErrorCode.OK, result.code)
            assertTrue(result.committed)
            assertTrue(result.residualPaths.isEmpty())
            assertEquals(listOf("$directory/continued.7z"), result.outputPaths)
            val finalRegistry = registry.load()
            assertEquals(SmbErrorCode.OK, finalRegistry.code)
            assertTrue("正常完成后的原清理单列", finalRegistry.records.isEmpty())
            val finalTree = tree(observedRepo, rootId, directory)
            assertEquals(setOf(source, "$directory/continued.7z"), finalTree.keys)
            Log.i(TAG, "G1_CONTINUATION tamper=$tamper committed=true cleanup=true")
        }
        assertEquals("合法恢复与篡改恢复都必须实际执行", 2, observations)
    }

    private fun g1NativeTree(repo: SmbRepository, rootId: Long, directory: String): Map<String, Pair<`is`.xyz.mpv.smb.SmbEntry, String>> {
        val parse = SmbRepository::class.java.getDeclaredMethod("parseEntry", JSONObject::class.java,
            Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val result = linkedMapOf<String, Pair<`is`.xyz.mpv.smb.SmbEntry, String>>()
        fun visit(path: String) {
            owned(path)
            val directoryEntry = parse.invoke(repo, JSONObject(requireNotNull(SmbNative.Default.smbStat(rootId, path))), false) as `is`.xyz.mpv.smb.SmbEntry
            require(directoryEntry.isDirectory && directoryEntry.fileIdentity.available && directoryEntry.storageIdentity != null)
            result[path] = directoryEntry to "directory"
            val raw = org.json.JSONArray(requireNotNull(SmbNative.Default.smbListDir(rootId, path)))
            for (index in 0 until raw.length()) {
                val name = raw.getJSONObject(index).getString("name")
                require(name !in setOf(".", "..") && '/' !in name && '\\' !in name)
                val child = "$path/$name"
                owned(child)
                val entry = parse.invoke(repo, JSONObject(requireNotNull(SmbNative.Default.smbStat(rootId, child))), false) as `is`.xyz.mpv.smb.SmbEntry
                require(entry.fileIdentity.available && entry.storageIdentity != null)
                result[child] = entry to if (entry.isDirectory) "directory" else requireNotNull(SmbNative.Default.smbSha256(rootId, child))
                if (entry.isDirectory) visit(child)
            }
        }
        visit(directory)
        return result
    }
    @Test @Ignore(REASON) fun partialBackupReady() = blocked()
    @Test @Ignore(REASON) fun preparedForCandidateReady() = blocked()
    @Test @Ignore(REASON) fun registryUnavailableIsRejected() = blocked()
    @Test @Ignore(REASON) fun remoteCleanupBeforeRegistryRemovalReady() = blocked()
    @Test @Ignore(REASON) fun tailVolumesBeforeFirstReady() = blocked()
    @Test @Ignore(REASON) fun tempBeforeIdentityReady() = blocked()
    @Test @Ignore(REASON) fun tempPartialWriteReady() = blocked()

    /** 复制已冻结生产契约的展开字段；合法控制先证实真实 JNI 能提交。 */
    private fun wire(inspection: ArchiveInspection, plans: List<ArchiveEntryPlan>, scope: ArchiveTargetScope): Map<String, Any> {
        val frozen = ArchiveExecutionPayload(inspection, plans, scope, null)
        val source = frozen.inspection.entries
        val volumes = frozen.inspection.volumeSnapshots
        val directories = listOf(frozen.targetScope.root) + frozen.targetScope.parents
        val targets = frozen.targetScope.targets
        val plansByIndex = frozen.plans.associateBy { it.nativeIndex }
        return linkedMapOf(
            "rootId" to frozen.targetScope.rootId,
            "archivePath" to frozen.inspection.canonicalArchivePath,
            "dstDirectory" to frozen.targetScope.destinationDirectory,
            "sourceIndices" to source.map { it.nativeIndex }.toIntArray(),
            "sourceRawPaths" to source.map { it.rawPath }.toTypedArray(),
            "sourceRelativePaths" to source.map { it.relativePath }.toTypedArray(),
            "sourceTypes" to source.map { if (it.isDirectory) 2 else 1 }.toIntArray(),
            "sourceEncryptedFlags" to source.map { if (it.encrypted) 1 else 0 }.toIntArray(),
            "sourceUnpackedSizes" to source.map { it.unpackedBytes }.toLongArray(),
            "sourcePackedSizes" to source.map { it.packedBytes }.toLongArray(),
            "volumePaths" to volumes.map { it.path }.toTypedArray(),
            "volumeTypes" to volumes.map { it.wireType.wireValue }.toIntArray(),
            "volumeSizes" to volumes.map { it.size }.toLongArray(),
            "volumeFileIdentities" to volumes.map { it.fileIdentity.indexHex }.toTypedArray(),
            "volumeStorageIdentities" to volumes.map { it.storageIdentity }.toTypedArray(),
            "volumeMtimeFlags" to volumes.map { if (it.mtime.available) 1 else 0 }.toIntArray(),
            "volumeMtimeTicks" to volumes.map { it.mtime.ticksSince1601 }.toLongArray(),
            "volumeChangeTimeFlags" to volumes.map { if (it.changeTime.available) 1 else 0 }.toIntArray(),
            "volumeChangeTimeTicks" to volumes.map { it.changeTime.ticksSince1601 }.toLongArray(),
            "directoryPaths" to directories.map { it.path }.toTypedArray(),
            "directoryPresences" to directories.map { it.presence.nativeValue }.toIntArray(),
            "directoryTypes" to directories.map { it.entry?.wireType?.wireValue ?: 0 }.toIntArray(),
            "directoryFileIdentities" to directories.map { it.entry?.fileIdentity?.indexHex.orEmpty() }.toTypedArray(),
            "directoryStorageIdentities" to directories.map { it.entry?.storageIdentity.orEmpty() }.toTypedArray(),
            "targetIndices" to targets.map { it.nativeIndex }.toIntArray(),
            "targetPaths" to targets.map { it.outputPath }.toTypedArray(),
            "targetModes" to targets.map { plansByIndex.getValue(it.nativeIndex).conflictMode.nativeValue }.toIntArray(),
            "targetPresences" to targets.map { it.expected.presence.nativeValue }.toIntArray(),
            "targetTypes" to targets.map { it.expected.entry?.wireType?.wireValue ?: 0 }.toIntArray(),
            "targetSizes" to targets.map { it.expected.entry?.size ?: 0L }.toLongArray(),
            "targetFileIdentities" to targets.map { it.expected.entry?.fileIdentity?.indexHex.orEmpty() }.toTypedArray(),
            "targetStorageIdentities" to targets.map { it.expected.entry?.storageIdentity.orEmpty() }.toTypedArray(),
            "targetMtimeFlags" to targets.map { if (it.expected.entry?.mtimeTicks?.available == true) 1 else 0 }.toIntArray(),
            "targetMtimeTicks" to targets.map { it.expected.entry?.mtimeTicks?.ticksSince1601 ?: 0L }.toLongArray(),
            "targetChangeTimeFlags" to targets.map { if (it.expected.entry?.changeTimeTicks?.available == true) 1 else 0 }.toIntArray(),
            "targetChangeTimeTicks" to targets.map { it.expected.entry?.changeTimeTicks?.ticksSince1601 ?: 0L }.toLongArray(),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun invokeWire(request: Map<String, Any>): JSONObject = SmbConfigRuntimeGate.withExclusive {
        JSONObject(requireNotNull(MPVLib.smbExtractArchive(
            rootId = request.getValue("rootId") as Long,
            archivePath = request.getValue("archivePath") as String,
            dstDirectory = request.getValue("dstDirectory") as String,
            sourceIndices = request.getValue("sourceIndices") as IntArray,
            sourceRawPaths = request.getValue("sourceRawPaths") as Array<String>,
            sourceRelativePaths = request.getValue("sourceRelativePaths") as Array<String>,
            sourceTypes = request.getValue("sourceTypes") as IntArray,
            sourceEncryptedFlags = request.getValue("sourceEncryptedFlags") as IntArray,
            sourceUnpackedSizes = request.getValue("sourceUnpackedSizes") as LongArray,
            sourcePackedSizes = request.getValue("sourcePackedSizes") as LongArray,
            volumePaths = request.getValue("volumePaths") as Array<String>,
            volumeTypes = request.getValue("volumeTypes") as IntArray,
            volumeSizes = request.getValue("volumeSizes") as LongArray,
            volumeFileIdentities = request.getValue("volumeFileIdentities") as Array<String>,
            volumeStorageIdentities = request.getValue("volumeStorageIdentities") as Array<String>,
            volumeMtimeFlags = request.getValue("volumeMtimeFlags") as IntArray,
            volumeMtimeTicks = request.getValue("volumeMtimeTicks") as LongArray,
            volumeChangeTimeFlags = request.getValue("volumeChangeTimeFlags") as IntArray,
            volumeChangeTimeTicks = request.getValue("volumeChangeTimeTicks") as LongArray,
            directoryPaths = request.getValue("directoryPaths") as Array<String>,
            directoryPresences = request.getValue("directoryPresences") as IntArray,
            directoryTypes = request.getValue("directoryTypes") as IntArray,
            directoryFileIdentities = request.getValue("directoryFileIdentities") as Array<String>,
            directoryStorageIdentities = request.getValue("directoryStorageIdentities") as Array<String>,
            targetIndices = request.getValue("targetIndices") as IntArray,
            targetPaths = request.getValue("targetPaths") as Array<String>,
            targetModes = request.getValue("targetModes") as IntArray,
            targetPresences = request.getValue("targetPresences") as IntArray,
            targetTypes = request.getValue("targetTypes") as IntArray,
            targetSizes = request.getValue("targetSizes") as LongArray,
            targetFileIdentities = request.getValue("targetFileIdentities") as Array<String>,
            targetStorageIdentities = request.getValue("targetStorageIdentities") as Array<String>,
            targetMtimeFlags = request.getValue("targetMtimeFlags") as IntArray,
            targetMtimeTicks = request.getValue("targetMtimeTicks") as LongArray,
            targetChangeTimeFlags = request.getValue("targetChangeTimeFlags") as IntArray,
            targetChangeTimeTicks = request.getValue("targetChangeTimeTicks") as LongArray,
            password = null,
            token = token(),
        )) { "真实 JNI 未返回结构化结果" })
    }
    private fun blocked() = Unit

    private companion object {
        const val TAG = "ArchiveTypedJniTest"
        const val BASE = "/codex-delivery-20261013"
        val SEED_A = "typed JNI alpha seed\n".toByteArray(Charsets.US_ASCII)
        val SEED_B = "typed JNI beta seed\n".toByteArray(Charsets.US_ASCII)
        val OLD = "old fixture bytes\n".toByteArray(Charsets.US_ASCII)
        val CHANGED = "replacement fixture bytes\n".toByteArray(Charsets.US_ASCII)
        const val REASON = "需要安全 5556 SMB 夹具、第二客户端或专用 QA 注入能力"
    }
}
