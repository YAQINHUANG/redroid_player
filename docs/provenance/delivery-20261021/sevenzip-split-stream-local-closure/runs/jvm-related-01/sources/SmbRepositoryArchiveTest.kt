package `is`.xyz.mpv.smb

import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveContractResult
import `is`.xyz.mpv.archive.ArchiveErrorCode
import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchivePathPresence
import `is`.xyz.mpv.archive.ArchivePathSnapshot
import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot
import `is`.xyz.mpv.archive.ArchiveEntryInfo
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveFormat
import `is`.xyz.mpv.archive.ArchiveVolumeSnapshot
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.archive.ArchivePathPolicy
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmbRepositoryArchiveTest {

    private fun makeRepo(native: SmbNative, rootDao: SmbRootDao? = null): SmbRepository {
        val dao = rootDao ?: mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn SmbRootEntity(
                id = 1L,
                displayName = "archive",
                host = "192.168.1.50",
                port = 445,
                user = "user",
                encryptedPass = "enc",
                share = "Media",
                subpath = ""
            )
        }
        val encryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "secret123"
        }
        return SmbRepository(dao, encryptor, native)
    }

    @Test
    fun `inspectArchive rejects unsafe path before JNI`() = runBlocking {
        val native = FakeNative(archiveInspectResult = "[]")
        val result = makeRepo(native).inspectArchive(
            rootId = 1L,
            archivePath = "/Movies/../escape.zip",
            volumePaths = listOf("/Movies/../escape.zip"),
            password = null,
            token = 7L
        )
        assertEquals(ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH), result)
        assertTrue(native.archiveInspectCalls.isEmpty())
    }

    @Test
    fun `inspectArchive parses manifest and keeps password out of task data`() = runBlocking {
        val native = FakeNative(
            archiveInspectResult = """{
                "format":"ZIP",
                "canonicalArchivePath":"/Movies/movie.zip",
                "volumePaths":["/Movies/movie.zip"],
                "volumeSnapshots":[{"path":"/Movies/movie.zip","type":1,"size":2,
                    "fileIdentity":"0000000000000001",
                    "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "mtimeTicksAvailable":false,"mtimeTicks":0,
                    "changeTimeTicksAvailable":false,"changeTimeTicks":0}],
                "packedBytes":2,
                "totalUnpackedBytes":2,
                "entries":[{"index":0,"path":"movie.mkv","directory":false,"unpackedBytes":2,"packedBytes":2,"encrypted":true}]
            }""".trimIndent()
        )
        val password = charArrayOf('s', 'e', 'c', 'r', 'e', 't')
        val result = makeRepo(native).inspectArchive(
            1L, "/Movies/movie.zip", listOf("/Movies/movie.zip"), password, 8L
        )
        assertTrue(result is ArchiveContractResult.Success)
        assertEquals(listOf(1L to "/Movies/movie.zip"), native.archiveInspectCalls)
        assertEquals(listOf(listOf("/Movies/movie.zip")), native.archiveInspectVolumePaths)
        // Repository 不把密码写入结果模型或任务；秘密清零由独立 Secret 生命周期负责。
        assertEquals(6, password.size)
    }

    @Test
    fun `inspectArchive forwards every enumerated volume in original order`() = runBlocking {
        val volumes = listOf("/Movies/movie.z01", "/Movies/movie.zip")
        val native = FakeNative(archiveInspectResult = """{
            "format":"ZIP","canonicalArchivePath":"/Movies/movie.zip",
            "volumePaths":["/Movies/movie.z01","/Movies/movie.zip"],
            "volumeSnapshots":[
                {"path":"/Movies/movie.z01","type":1,"size":3,
                 "fileIdentity":"0000000000000002",
                 "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                 "mtimeTicksAvailable":false,"mtimeTicks":0,
                 "changeTimeTicksAvailable":false,"changeTimeTicks":0},
                {"path":"/Movies/movie.zip","type":1,"size":2,
                 "fileIdentity":"0000000000000001",
                 "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                 "mtimeTicksAvailable":false,"mtimeTicks":0,
                 "changeTimeTicksAvailable":false,"changeTimeTicks":0}],
            "packedBytes":5,"totalUnpackedBytes":2,
            "entries":[{"index":0,"path":"movie.mkv","directory":false,
                        "unpackedBytes":2,"packedBytes":2,"encrypted":false}]
        }""".trimIndent())

        val result = makeRepo(native).inspectArchive(1L, "/Movies/movie.zip", volumes, null, 12L)

        assertTrue(result is ArchiveContractResult.Success)
        assertEquals(volumes, native.archiveInspectVolumePaths.single())
        assertEquals(volumes, (result as ArchiveContractResult.Success).value.volumeSnapshots.map { it.path })
    }

    @Test
    fun `extractArchive forwards complete typed input and preserves native result`() = runBlocking {
        val native = FakeNative(archiveExtractResult = "{\"code\":0,\"committedItems\":1,\"committedBytes\":2,\"residualPaths\":[]}")
        val input = typedFixture()
        val result = makeRepo(native).extractArchive(
            inspection = input.inspection,
            plans = input.plans,
            scope = input.targetScope,
            password = null,
            token = 9L
        )
        assertEquals(SmbErrorCode.OK, result.code)
        assertEquals(1, result.committedItems)
        assertEquals(1, native.archiveExtractCalls.size)
        assertEquals(9L, native.archiveExtractCalls.single().token)
        val captured = native.archiveExtractCalls.single()
        assertEquals(input.inspection, captured.inspection)
        assertEquals(input.plans, captured.plans)
        assertEquals(input.targetScope, captured.scope)
        assertTypedInput(captured.inspection, captured.plans, captured.scope)
    }

    @Test
    fun `typed extract preserves real stat capture full source and transient password cleanup`() = runBlocking {
        val backing = FakeNative(archiveExtractResult = "{\"code\":0,\"committedItems\":1,\"committedBytes\":2}")
        backing.statResults["/"] = captureStatJson("")
        backing.statResults["Movies"] = captureStatJson("Movies")
        val callerPassword = charArrayOf('s', 'x')
        val transientPassword = AtomicReference<CharArray?>()
        val native = object : SmbNative by backing {
            override fun smbExtractArchive(inspection: ArchiveInspection, plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope, password: CharArray?, token: Long): String? {
                assertTypedInput(inspection, plans, scope)
                assertTrue(password !== callerPassword)
                assertTrue(password?.contentEquals(callerPassword) == true)
                transientPassword.set(password)
                return backing.smbExtractArchive(inspection, plans, scope, password, token)
            }
        }
        val repo = makeRepo(native)
        val input = typedFixture()
        val scope = captureSuccess(repo.captureArchiveTargetScope(1L, input.targetScope.destinationDirectory,
            input.plans, input.targetScope.targets))
        val result = repo.extractArchive(input.inspection, input.plans, scope, callerPassword, 93L)
        assertEquals(SmbErrorCode.OK, result.code)
        val captured = backing.archiveExtractCalls.single()
        assertEquals(input.inspection, captured.inspection)
        assertEquals(input.plans, captured.plans)
        assertEquals(scope, captured.scope)
        assertEquals(SmbFileIdentity(true, "0000000000000001"), captured.scope.root.entry!!.fileIdentity)
        assertEquals(listOf("Movies"), captured.scope.parents.map { it.path })
        assertTrue(transientPassword.get()!!.all { it == '\u0000' })
        assertTrue(callerPassword.contentEquals(charArrayOf('s', 'x')))
    }

    @Test
    fun `typed extract rejects missing active authorization before native and leaves caller password`() = runBlocking {
        val native = FakeNative(archiveExtractResult = "{\"code\":0}")
        val input = typedFixture()
        val missing = input.targetScope.copy(targets = emptyList())
        val password = charArrayOf('s', 'x')
        val result = makeRepo(native).extractArchive(input.inspection, input.plans, missing, password, 94L)
        assertEquals(SmbErrorCode.PROTOCOL, result.code)
        assertTrue(native.archiveExtractCalls.isEmpty())
        assertTrue(native.addRootCalls.isEmpty())
        assertTrue(password.contentEquals(charArrayOf('s', 'x')))
    }

    @Test
    fun `inspectArchive preserves invalid volume name error`() = runBlocking {
        val result = makeRepo(FakeNative(archiveInspectResult = "{\"errorCode\":105}"))
            .inspectArchive(1L, "/Movies/movie.zip", listOf("/Movies/movie.zip"), null, 10L)

        assertEquals(
            "INVALID_VOLUME_NAME",
            (result as ArchiveContractResult.Failure).code.name
        )
    }

    @Test
    fun `inspectArchive preserves invalid request error`() = runBlocking {
        val result = makeRepo(FakeNative(archiveInspectResult = "{\"errorCode\":106}"))
            .inspectArchive(1L, "/Movies/movie.zip", listOf("/Movies/movie.zip"), null, 11L)

        assertEquals(
            "INVALID_REQUEST",
            (result as ArchiveContractResult.Failure).code.name
        )
    }

    @Test
    fun `extractArchive keeps configuration stable until JNI returns and cancellation bypasses gate`() = runBlocking {
        val oldRoot = gateRoot("old-host")
        val newRoot = gateRoot("new-host")
        val dao = GateRootDao(oldRoot)
        val nativeRoot = AtomicReference(oldRoot)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val cancelled = CompletableDeferred<Long>()
        val native = object : SmbNative by FakeNative() {
            override fun smbExtractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?, token: Long
            ): String {
                assertTypedInput(inspection, plans, scope)
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS)) { "测试未释放解压屏障" }
                return "{\"code\":0,\"committedItems\":1,\"committedBytes\":2}"
            }

            override fun smbCancelArchive(token: Long) {
                cancelled.complete(token)
            }
        }
        val repo = makeRepo(native, dao)
        val extract = async(Dispatchers.Default) { runCatching { extractForGate(repo) } }
        var save: kotlinx.coroutines.Deferred<Long>? = null
        var failure: Throwable? = null
        var resultCode: Int? = null
        fun retainFailure(next: Throwable) {
            val first = failure
            if (first == null) failure = next else if (first !== next) first.addSuppressed(next)
        }
        try {
            assertTrue("解压必须进入同步 JNI", entered.await(5, TimeUnit.SECONDS))
            val coordinator = SmbConfigWriteCoordinator(dao, { nativeRoot.set(it); SmbErrorCode.OK })
            // UNDISPATCHED 保证 save 已经尝试获取 Gate，再检查它是否越过边界。
            val saveTask = async(start = CoroutineStart.UNDISPATCHED) { coordinator.save(newRoot) }
            save = saveTask
            val cancel = async(Dispatchers.Default) { repo.cancelArchive(91L) }
            withTimeout(5_000) { cancel.await() }
            assertEquals(91L, withTimeout(5_000) { cancelled.await() })
            assertEquals("JNI 未返回前不得持久化新配置", oldRoot, dao.current.get())
            assertEquals("JNI 未返回前不得改绑 Native 配置", oldRoot, nativeRoot.get())
            assertTrue("配置写入应等待解压释放 Gate", !saveTask.isCompleted)
        } catch (caught: Throwable) {
            retainFailure(caught)
        } finally {
            release.countDown()
            runCatching {
                resultCode = withTimeout(5_000) { extract.await() }.getOrThrow().code
            }.exceptionOrNull()?.let(::retainFailure)
            runCatching {
                save?.let { withTimeout(5_000) { it.await() } }
            }.exceptionOrNull()?.let(::retainFailure)
        }
        failure?.let { throw it }
        assertEquals(SmbErrorCode.OK, resultCode)
        assertEquals(newRoot, dao.current.get())
        assertEquals(newRoot, nativeRoot.get())
    }

    @Test
    fun `extractArchive releases configuration gate when JNI throws`() = runBlocking {
        val oldRoot = gateRoot("old-host")
        val newRoot = gateRoot("new-host")
        val dao = GateRootDao(oldRoot)
        val expectedFailure = GateNativeFailure(Any())
        val native = object : SmbNative by FakeNative() {
            override fun smbExtractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?, token: Long
            ): String {
                assertTypedInput(inspection, plans, scope)
                throw expectedFailure
            }
        }
        val failure = runCatching { extractForGate(makeRepo(native, dao)) }.exceptionOrNull()
        assertSame(expectedFailure, failure)
        val nativeRoot = AtomicReference(oldRoot)
        val coordinator = SmbConfigWriteCoordinator(dao, { nativeRoot.set(it); SmbErrorCode.OK })
        assertEquals(1L, withTimeout(5_000) { coordinator.save(newRoot) })
        assertEquals(newRoot, dao.current.get())
        assertEquals(newRoot, nativeRoot.get())
    }

    @Test
    fun `extractArchive reloads latest configuration after waiting for writer gate`() = runBlocking {
        val oldRoot = gateRoot("old-host")
        val newRoot = gateRoot("new-host").copy(share = "NewMedia", subpath = "/Updated")
        val initialLookup = CompletableDeferred<Unit>()
        val releaseLookup = CompletableDeferred<Unit>()
        val oldLookupReturned = CompletableDeferred<Unit>()
        val writerApplied = CompletableDeferred<Unit>()
        val releaseWriter = CompletableDeferred<Unit>()
        val lookupCount = AtomicInteger()
        val dao = GateRootDao(oldRoot) {
            if (lookupCount.incrementAndGet() == 1) {
                initialLookup.complete(Unit)
                releaseLookup.await()
                oldLookupReturned.complete(Unit)
            }
        }
        val injected = AtomicReference<Triple<String, String, String>>()
        val injectionCount = AtomicInteger()
        val native = object : SmbNative by FakeNative() {
            override fun smbAddRoot(
                rootId: Long, host: String, port: Int, user: String,
                pass: String, share: String, subpath: String
            ): Int {
                injected.set(Triple(host, share, subpath))
                injectionCount.incrementAndGet()
                return SmbErrorCode.OK
            }

            override fun smbExtractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?, token: Long
            ): String {
                assertTypedInput(inspection, plans, scope)
                assertEquals(Triple(newRoot.host, newRoot.share, newRoot.subpath), injected.get())
                assertEquals("writer 与 Repo 必须分别注入新配置", 2, injectionCount.get())
                return "{\"code\":0}"
            }
        }
        val extract = async { runCatching { extractForGate(makeRepo(native, dao)) } }
        var save: kotlinx.coroutines.Deferred<Long>? = null
        var failure: Throwable? = null
        var resultCode: Int? = null
        fun retainFailure(next: Throwable) {
            val first = failure
            if (first == null) failure = next else if (first !== next) first.addSuppressed(next)
        }
        try {
            withTimeout(5_000) { initialLookup.await() }
            val coordinator = SmbConfigWriteCoordinator(dao, { root ->
                val code = native.smbAddRoot(
                    root.id, root.host, root.port, root.user, "secret123", root.share, root.subpath
                )
                writerApplied.complete(Unit)
                releaseWriter.await()
                code
            })
            save = async(start = CoroutineStart.UNDISPATCHED) { coordinator.save(newRoot) }
            withTimeout(5_000) { writerApplied.await() }
            // 第一次 lookup 已捕获 oldRoot，writer 持 Gate 更新 newRoot 后才让它返回。
            releaseLookup.complete(Unit)
            withTimeout(5_000) { oldLookupReturned.await() }
            assertEquals(1, injectionCount.get())
        } catch (caught: Throwable) {
            retainFailure(caught)
        } finally {
            releaseLookup.complete(Unit)
            releaseWriter.complete(Unit)
            runCatching {
                save?.let { withTimeout(5_000) { it.await() } }
            }.exceptionOrNull()?.let(::retainFailure)
            runCatching {
                resultCode = withTimeout(5_000) { extract.await() }.getOrThrow().code
            }.exceptionOrNull()?.let(::retainFailure)
        }
        failure?.let { throw it }
        assertEquals(SmbErrorCode.OK, resultCode)
        assertEquals(newRoot, dao.current.get())
    }

    @Test
    fun `extractArchive cancelled while awaiting configuration gate never starts JNI`() = runBlocking {
        val lookup = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val dao = GateRootDao(gateRoot("old-host")) { lookup.complete(Unit) }
        val extractCalls = AtomicInteger()
        val native = object : SmbNative by FakeNative() {
            override fun smbExtractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?, token: Long
            ): String {
                assertTypedInput(inspection, plans, scope)
                extractCalls.incrementAndGet()
                return "{\"code\":0}"
            }
        }
        val holder = launch(start = CoroutineStart.UNDISPATCHED) {
            SmbConfigRuntimeGate.withExclusive { release.await() }
        }
        val extract = launch { extractForGate(makeRepo(native, dao)) }
        try {
            withTimeout(5_000) { lookup.await() }
            withTimeout(5_000) { extract.cancelAndJoin() }
            assertEquals(0, extractCalls.get())
        } finally {
            extract.cancel()
            release.complete(Unit)
            withTimeout(5_000) { extract.join(); holder.join() }
        }
        assertEquals(0, extractCalls.get())
    }

    @Test
    fun `capture accepts empty root name and queries every nested parent once`() = runBlocking {
        val native = CaptureNative()
        val path = "Movies/folder/deep/file.mkv"
        native.replies["Movies/folder"] = captureStatJson("folder")
        native.replies["Movies/folder/deep"] = captureStatJson("deep")
        val scope = captureSuccess(captureForTest(makeRepo(native), path))
        assertEquals("/", scope.root.path)
        assertEquals("", scope.root.entry!!.name)
        assertEquals("Movies", scope.destinationDirectory)
        assertEquals(listOf("Movies", "Movies/folder", "Movies/folder/deep"), scope.parents.map { it.path })
        assertEquals(listOf("/", "Movies", "Movies/folder", "Movies/folder/deep"), native.statPaths)
        assertEquals(1, native.injectedRoots.size)
        assertCaptureRead(native, "/", "Movies")
    }

    @Test
    fun `capture still queries child prefixes after an absent ancestor`() = runBlocking {
        val native = CaptureNative()
        native.replies["Movies/missing"] = "{\"errorCode\":3}"
        native.replies["Movies/missing/deep"] = "{\"errorCode\":3}"
        val scope = captureSuccess(captureForTest(makeRepo(native), "Movies/missing/deep/file.mkv"))
        assertEquals(listOf("/", "Movies", "Movies/missing", "Movies/missing/deep"), native.statPaths)
        assertEquals(listOf(ArchivePathPresence.PRESENT, ArchivePathPresence.ABSENT, ArchivePathPresence.ABSENT),
            scope.parents.map { it.presence })
        assertCaptureRead(native, "/", "Movies/missing/deep")
    }

    @Test
    fun `capture excludes skipped outputs from parent queries`() = runBlocking {
        val native = CaptureNative()
        val active = capturePlan("Movies/file.mkv")
        val skipped = ArchiveEntryPlan(1, "Movies/ignored/deep/file.mkv", ArchiveConflictMode.SKIP)
        val scope = captureSuccess(makeRepo(native).captureArchiveTargetScope(
            1L, "Movies", listOf(active, skipped), listOf(captureAbsentTarget(active))
        ))
        assertEquals(listOf("/", "Movies"), native.statPaths)
        assertEquals(listOf(0), scope.targets.map { it.nativeIndex })
        assertCaptureRead(native, "/", "Movies")
    }

    @Test
    fun `capture preserves frozen overwrite file version without querying target`() = runBlocking {
        val native = CaptureNative()
        val plan = capturePlan("Movies/file.mkv").copy(conflictMode = ArchiveConflictMode.OVERWRITE)
        val expected = capturePresent(plan.outputPath, directory = false)
        native.replies[plan.outputPath] = captureStatJson("file.mkv", directory = false, identity = "0000000000000009")
        val target = ArchiveTargetSnapshot(plan.nativeIndex, plan.outputPath, expected)
        val scope = captureSuccess(makeRepo(native).captureArchiveTargetScope(1L, "Movies", listOf(plan), listOf(target)))
        assertEquals(0, native.statPaths.count { it == plan.outputPath })
        assertEquals(expected, scope.targets.single().expected)
        assertEquals("0000000000000001", scope.targets.single().expected.entry!!.fileIdentity.indexHex)
        assertCaptureRead(native, "/", "Movies")
    }

    @Test
    fun `capture checks directory target used as parent by identity while preserving frozen version`() = runBlocking {
        val native = CaptureNative()
        val directory = capturePlan("Movies/folder").copy(isDirectory = true)
        val child = capturePlan("Movies/folder/file.mkv").copy(nativeIndex = 1)
        val expected = capturePresent(directory.outputPath, directory = true)
        native.replies[directory.outputPath] = JSONObject(captureStatJson("folder")).put("mtime", 999L).toString()
        val scope = captureSuccess(makeRepo(native).captureArchiveTargetScope(
            1L, "Movies", listOf(directory, child),
            listOf(ArchiveTargetSnapshot(0, directory.outputPath, expected), captureAbsentTarget(child))
        ))
        assertEquals(1, native.statPaths.count { it == directory.outputPath })
        assertEquals(expected, scope.targets.first().expected)
        assertEquals(expected.entry!!.fileIdentity, scope.parents.last().entry!!.fileIdentity)
        assertCaptureRead(native, "/", directory.outputPath)
    }

    @Test
    fun `capture rejects directory target parent identity change`() = runBlocking {
        val native = CaptureNative()
        val directory = capturePlan("Movies/folder").copy(isDirectory = true)
        val child = capturePlan("Movies/folder/file.mkv").copy(nativeIndex = 1)
        native.replies[directory.outputPath] = captureStatJson("folder", identity = "0000000000000002")
        val result = makeRepo(native).captureArchiveTargetScope(
            1L, "Movies", listOf(directory, child),
            listOf(ArchiveTargetSnapshot(0, directory.outputPath, capturePresent(directory.outputPath, true)),
                captureAbsentTarget(child))
        )
        assertTrue(result is ArchiveContractResult.Failure)
        assertCaptureRead(native, "/", directory.outputPath)
    }

    @Test
    fun `capture uses same call error instead of stale global not found`() = runBlocking {
        val errors = listOf(SmbErrorCode.NETWORK to ArchiveErrorCode.NETWORK,
            SmbErrorCode.TIMEOUT to ArchiveErrorCode.TIMEOUT,
            SmbErrorCode.AUTH_FAILED to ArchiveErrorCode.WRONG_PASSWORD)
        for ((wire, expected) in errors) {
            val native = CaptureNative(staleError = "3:stale not found")
            native.replies["Movies"] = "{\"errorCode\":$wire}"
            assertEquals(ArchiveContractResult.Failure(expected), captureForTest(makeRepo(native)))
            assertCaptureRead(native, "/", "Movies")
        }
    }

    @Test
    fun `capture recognizes same call not found despite stale global network error`() = runBlocking {
        val native = CaptureNative(staleError = "7:stale network")
        native.replies["Movies"] = "{\"errorCode\":3}"
        val scope = captureSuccess(captureForTest(makeRepo(native)))
        assertEquals(ArchivePathPresence.ABSENT, scope.parents.single().presence)
        assertCaptureRead(native, "/", "Movies")
    }

    @Test
    fun `capture rejects malformed stat JSON without interpreting not found fragments`() = runBlocking {
        val invalid = listOf(null, "{\"errorCode\":3", "{\"errorCode\":\"3\"}",
            "{\"errorCode\":3.0}", "{\"errorCode\":3} trailing", captureStatJson("Movies") + " trailing",
            "{\"errorCode\":3}\u0000", "{\"errorCode\":3}\u0000trailing",
            captureStatJson("Movies") + "\u0000", captureStatJson("Movies") + "\u0000trailing")
        for (reply in invalid) {
            val native = CaptureNative(staleError = "3:stale not found")
            native.replies["Movies"] = reply
            assertTrue("无效 stat 不得变为 ABSENT: $reply", captureForTest(makeRepo(native)) is ArchiveContractResult.Failure)
            assertCaptureRead(native, "/", "Movies")
        }
    }

    @Test
    fun `capture rejects missing or coerced type and name fields`() = runBlocking {
        val invalid = mutableListOf<String>()
        for (field in listOf("type", "name")) {
            val missing = JSONObject(captureStatJson("Movies")); missing.remove(field)
            invalid.add(missing.toString())
        }
        invalid.add(captureStatJson("Movies").replace("\"type\":2", "\"type\":2.0"))
        for (value in listOf<Any>("2", JSONObject.NULL)) {
            invalid.add(JSONObject(captureStatJson("Movies")).put("type", value).toString())
        }
        for (value in listOf<Any>(JSONObject.NULL, 7, true, "")) {
            invalid.add(JSONObject(captureStatJson("Movies")).put("name", value).toString())
        }
        for (reply in invalid) {
            val native = CaptureNative(); native.replies["Movies"] = reply
            assertTrue("类型或名称必须精确有效: $reply", captureForTest(makeRepo(native)) is ArchiveContractResult.Failure)
            assertCaptureRead(native, "/", "Movies")
        }
    }

    @Test
    fun `capture rejects file parent and untrusted or cross storage directory identities`() = runBlocking {
        val missingIdentity = JSONObject(captureStatJson("Movies")); missingIdentity.remove("fileIdentity")
        val missingStorage = JSONObject(captureStatJson("Movies")); missingStorage.remove("storageIdentity")
        val invalid = listOf(captureStatJson("Movies", directory = false), missingIdentity.toString(),
            missingStorage.toString(), captureStatJson("Movies", storage = "c".repeat(64)))
        for (reply in invalid) {
            val native = CaptureNative(); native.replies["Movies"] = reply
            assertTrue(captureForTest(makeRepo(native)) is ArchiveContractResult.Failure)
            assertCaptureRead(native, "/", "Movies")
        }
        val native = CaptureNative(); native.replies["/"] = captureStatJson("", directory = false)
        assertTrue(captureForTest(makeRepo(native)) is ArchiveContractResult.Failure)
        assertCaptureRead(native, "/")
    }

    @Test
    fun `capture holds configuration gate across native stat and releases on success`() = runBlocking {
        val native = CaptureNative()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        native.beforeStat = { path -> if (path == "/") {
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS)) { "测试未释放 capture stat 屏障" }
        } }
        val oldRoot = gateRoot("old-host")
        val newRoot = gateRoot("new-host")
        val dao = GateRootDao(oldRoot)
        val capture = async(Dispatchers.Default) { runCatching { captureForTest(makeRepo(native, dao)) } }
        var save: kotlinx.coroutines.Deferred<Long>? = null
        var failure: Throwable? = null
        var result: ArchiveContractResult<ArchiveTargetScope>? = null
        fun retainFailure(next: Throwable) {
            val first = failure
            if (first == null) failure = next else if (first !== next) first.addSuppressed(next)
        }
        try {
            assertTrue("capture 必须执行真实 stat", entered.await(5, TimeUnit.SECONDS))
            val saveTask = async(start = CoroutineStart.UNDISPATCHED) {
                SmbConfigWriteCoordinator(dao, { native.applyRoot(it) }).save(newRoot)
            }
            save = saveTask
            assertEquals(oldRoot, dao.current.get())
            assertEquals("old-host", native.injectedRoots.last().first)
            assertTrue(!saveTask.isCompleted)
        } catch (caught: Throwable) {
            retainFailure(caught)
        } finally {
            release.countDown()
            runCatching { result = withTimeout(5_000) { capture.await() }.getOrThrow() }.exceptionOrNull()?.let(::retainFailure)
            runCatching { save?.let { withTimeout(5_000) { it.await() } } }.exceptionOrNull()?.let(::retainFailure)
        }
        failure?.let { throw it }
        captureSuccess(requireNotNull(result))
        assertEquals(newRoot, dao.current.get())
        assertEquals("new-host", native.injectedRoots.last().first)
        assertCaptureRead(native, "/", "Movies")
    }

    @Test
    fun `capture waiting for configuration writer injects latest configuration`() = runBlocking {
        withContext(Dispatchers.IO) {
            val native = CaptureNative()
            val release = CompletableDeferred<Unit>()
            val lookups = AtomicInteger()
            val oldRoot = gateRoot("old-host")
            val dao = GateRootDao(oldRoot) {
                if (lookups.incrementAndGet() == 1) release.await()
            }
            val newRoot = gateRoot("new-host").copy(share = "NewMedia", subpath = "/Updated")
            val save = async(start = CoroutineStart.UNDISPATCHED) {
                SmbConfigWriteCoordinator(dao, { root -> native.applyRoot(root) }).save(newRoot)
            }
            val capture = async(start = CoroutineStart.UNDISPATCHED) { runCatching { captureForTest(makeRepo(native, dao)) } }
            var failure: Throwable? = null
            var result: ArchiveContractResult<ArchiveTargetScope>? = null
            fun retainFailure(next: Throwable) {
                val first = failure
                if (first == null) failure = next else if (first !== next) first.addSuppressed(next)
            }
            try {
                assertEquals("writer 在 Gate 内尚未更新 DAO", oldRoot, dao.current.get())
                assertTrue("writer 持 Gate 时 capture 必须等待", !capture.isCompleted)
                assertEquals("capture 不得在 Gate 外读取旧配置", 1, lookups.get())
                assertTrue(native.injectedRoots.isEmpty())
                assertTrue(native.statPaths.isEmpty())
                assertEquals(0, native.lastErrorCalls)
            } catch (caught: Throwable) {
                retainFailure(caught)
            } finally {
                release.complete(Unit)
                runCatching { withTimeout(5_000) { save.await() } }.exceptionOrNull()?.let(::retainFailure)
                runCatching { result = withTimeout(5_000) { capture.await() }.getOrThrow() }.exceptionOrNull()?.let(::retainFailure)
            }
            failure?.let { throw it }
            captureSuccess(requireNotNull(result))
            assertEquals(2, native.injectedRoots.size)
            assertEquals(Triple(newRoot.host, newRoot.share, newRoot.subpath), native.injectedRoots.last())
            assertCaptureRead(native, "/", "Movies")
        }
    }

    @Test
    fun `capture cancellation while waiting for gate has no native side effects`() = runBlocking {
        withContext(Dispatchers.IO) {
            val native = CaptureNative()
            val release = CompletableDeferred<Unit>()
            val holder = launch(start = CoroutineStart.UNDISPATCHED) { SmbConfigRuntimeGate.withExclusive { release.await() } }
            val capture = launch(start = CoroutineStart.UNDISPATCHED) { captureForTest(makeRepo(native)) }
            try {
                assertTrue("capture 必须尚在等待 Gate", !capture.isCompleted)
                withTimeout(5_000) { capture.cancelAndJoin() }
                assertTrue(native.injectedRoots.isEmpty())
                assertTrue(native.statPaths.isEmpty())
            } finally {
                capture.cancel()
                release.complete(Unit)
                withTimeout(5_000) { capture.join(); holder.join() }
            }
        }
    }

    @Test
    fun `capture releases configuration gate after invalid native response`() = runBlocking {
        val native = CaptureNative()
        native.replies["Movies"] = "{"
        val dao = GateRootDao(gateRoot("old-host"))
        assertTrue(captureForTest(makeRepo(native, dao)) is ArchiveContractResult.Failure)
        assertCaptureRead(native, "/", "Movies")
        val newRoot = gateRoot("new-host")
        withTimeout(5_000) { SmbConfigWriteCoordinator(dao, { native.applyRoot(it) }).save(newRoot) }
        assertEquals(newRoot, dao.current.get())
        assertEquals("new-host", native.injectedRoots.last().first)
    }

    @Test
    fun `capture rejects missing null or non string root name`() = runBlocking {
        val missing = JSONObject(captureStatJson("")); missing.remove("name")
        val invalid = listOf(missing.toString(), JSONObject(captureStatJson("")).put("name", JSONObject.NULL).toString(),
            JSONObject(captureStatJson("")).put("name", 7).toString())
        for (reply in invalid) {
            val native = CaptureNative(); native.replies["/"] = reply
            assertTrue(captureForTest(makeRepo(native)) is ArchiveContractResult.Failure)
            assertCaptureRead(native, "/")
        }
    }

    @Test
    fun `capture checks standalone explicit directory target without child plan`() = runBlocking {
        val native = CaptureNative()
        val plan = capturePlan("Movies/folder").copy(isDirectory = true)
        val expected = capturePresent(plan.outputPath, directory = true)
        native.replies[plan.outputPath] = captureStatJson("folder")
        val scope = captureSuccess(makeRepo(native).captureArchiveTargetScope(
            1L, "Movies", listOf(plan), listOf(ArchiveTargetSnapshot(0, plan.outputPath, expected))
        ))
        assertCaptureRead(native, "/", "Movies", plan.outputPath)
        assertEquals(1, native.statPaths.count { it == plan.outputPath })
        assertEquals(expected, scope.targets.single().expected)
    }

    @Test
    fun `capture rejects explicit root not found without consulting global error`() = runBlocking {
        val native = CaptureNative(staleError = "7:stale network")
        native.replies["/"] = "{\"errorCode\":3}"
        assertTrue(captureForTest(makeRepo(native)) is ArchiveContractResult.Failure)
        assertCaptureRead(native, "/")
    }

    @Test
    fun `capture cancellation during synchronous stat stops before next stat`() = runBlocking {
        val native = CaptureNative()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        native.beforeStat = { path -> if (path == "/") {
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS)) { "测试未释放已取消 capture 屏障" }
        } }
        val capture = launch(Dispatchers.Default) { captureForTest(makeRepo(native)) }
        var failure: Throwable? = null
        try {
            assertTrue("capture 必须进入同步 stat", entered.await(5, TimeUnit.SECONDS))
            capture.cancel()
        } catch (caught: Throwable) {
            failure = caught
        } finally {
            release.countDown()
            runCatching { withTimeout(5_000) { capture.join() } }.exceptionOrNull()?.let { cleanup ->
                val first = failure
                if (first == null) failure = cleanup else if (first !== cleanup) first.addSuppressed(cleanup)
            }
        }
        failure?.let { throw it }
        assertEquals(listOf("/"), native.statPaths)
        assertEquals(0, native.lastErrorCalls)
    }

    private fun assertCaptureRead(native: CaptureNative, vararg paths: String) {
        for (path in paths) assertTrue("必须真实 stat 路径 $path，实际 ${native.statPaths}", path in native.statPaths)
        assertEquals("capture 不得读取可能陈旧的全局 last-error", 0, native.lastErrorCalls)
    }

    private fun capturePlan(path: String) = ArchiveEntryPlan(0, path, ArchiveConflictMode.CREATE)

    private fun captureAbsentTarget(plan: ArchiveEntryPlan) = ArchiveTargetSnapshot(
        plan.nativeIndex, plan.outputPath, ArchivePathSnapshot(plan.outputPath, ArchivePathPresence.ABSENT, null)
    )

    private suspend fun captureForTest(repo: SmbRepository, path: String = "Movies/file.mkv"): ArchiveContractResult<ArchiveTargetScope> {
        val plan = capturePlan(path)
        return repo.captureArchiveTargetScope(1L, "Movies", listOf(plan), listOf(captureAbsentTarget(plan)))
    }

    private fun captureSuccess(result: ArchiveContractResult<ArchiveTargetScope>): ArchiveTargetScope {
        assertTrue("capture 必须返回成功控制，实际为 $result", result is ArchiveContractResult.Success)
        return (result as ArchiveContractResult.Success).value
    }

    private fun capturePresent(path: String, directory: Boolean) = ArchivePathSnapshot(
        path, ArchivePathPresence.PRESENT,
        SmbEntry(path.substringAfterLast('/'), directory, if (directory) 0L else 2L, 3L,
            fileIdentity = SmbFileIdentity(true, "0000000000000001"), storageIdentity = "b".repeat(64),
            mtimeTicks = SmbTimestamp(true, 30L), changeTimeTicks = SmbTimestamp(true, 40L))
    )

    private fun captureStatJson(
        name: String, directory: Boolean = true, identity: String = "0000000000000001", storage: String = "b".repeat(64)
    ) = """{"name":"$name","type":${if (directory) 2 else 1},"size":0,"mtime":3,
        "fileIdentity":"$identity","storageIdentity":"$storage",
        "mtimeTicksAvailable":true,"mtimeTicks":30,"changeTimeTicksAvailable":true,"changeTimeTicks":40}""".trimIndent()

    private inner class CaptureNative(private val staleError: String? = null) : SmbNative by FakeNative() {
        val replies = mutableMapOf<String, String?>("/" to captureStatJson(""), "Movies" to captureStatJson("Movies"))
        val statPaths = mutableListOf<String>()
        val injectedRoots = mutableListOf<Triple<String, String, String>>()
        var beforeStat: (String) -> Unit = {}
        var lastErrorCalls = 0
        override fun smbStat(rootId: Long, path: String): String? {
            statPaths.add(path)
            beforeStat(path)
            return if (replies.containsKey(path)) replies[path] else "{\"errorCode\":3}"
        }
        override fun smbGetLastError(): String? {
            lastErrorCalls += 1
            return staleError
        }
        override fun smbAddRoot(rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String): Int {
            injectedRoots.add(Triple(host, share, subpath))
            return SmbErrorCode.OK
        }
        fun applyRoot(root: SmbRootEntity): Int = smbAddRoot(root.id, root.host, root.port, root.user, "secret123", root.share, root.subpath)
    }

    private suspend fun extractForGate(repo: SmbRepository): ArchiveOperationResult {
        val input = typedFixture()
        return repo.extractArchive(input.inspection, input.plans, input.targetScope, null, 91L)
    }

    private fun typedFixture(): ArchiveExecutionPayload {
        val volumes = listOf("/Movies/movie.z01", "/Movies/movie.zip")
        val destination = "Movies"
        val moviePath = requireNotNull(ArchivePathPolicy.normalizeEntryPath(destination, "movie.mkv"))
        val skippedPath = requireNotNull(ArchivePathPolicy.normalizeEntryPath(destination, "跳过.mkv"))
        val inspection = ArchiveInspection(ArchiveFormat.ZIP, volumes.last(), volumes,
            listOf(ArchiveEntryInfo(0, moviePath, false, 2, 2, false, "movie.mkv"),
                ArchiveEntryInfo(1, skippedPath, false, 3, 3, true, "跳过.mkv")), 5, 5,
            volumes.mapIndexed { index, path -> ArchiveVolumeSnapshot(path, SmbWireFileType.REGULAR_FILE,
                if (index == 0) 3 else 2, SmbFileIdentity(true, if (index == 0) "0000000000000002" else "0000000000000001"),
                "b".repeat(64), SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)) })
        val plans = listOf(ArchiveEntryPlan(0, moviePath, ArchiveConflictMode.CREATE),
            ArchiveEntryPlan(1, skippedPath, ArchiveConflictMode.SKIP))
        fun directory(path: String) = ArchivePathSnapshot(path, ArchivePathPresence.PRESENT,
            SmbEntry(path.substringAfterLast('/').ifEmpty { "根目录" }, true, 0, 0,
                fileIdentity = SmbFileIdentity(true, "0000000000000001"), storageIdentity = "b".repeat(64)))
        val scope = ArchiveTargetScope(1L, destination, directory("/"), listOf(directory(destination)),
            listOf(captureAbsentTarget(plans.first())))
        return ArchiveExecutionPayload(inspection, plans, scope, null)
    }

    private fun assertTypedInput(inspection: ArchiveInspection, plans: List<ArchiveEntryPlan>, scope: ArchiveTargetScope) {
        assertEquals(listOf("/Movies/movie.z01", "/Movies/movie.zip"), inspection.volumePaths)
        assertEquals(inspection.volumePaths, inspection.volumeSnapshots.map { it.path })
        assertEquals(listOf("movie.mkv", "跳过.mkv"), inspection.entries.map { it.rawPath })
        assertEquals(listOf(0, 1), inspection.entries.map { it.nativeIndex })
        assertEquals(listOf(ArchiveConflictMode.CREATE, ArchiveConflictMode.SKIP), plans.map { it.conflictMode })
        assertEquals(1L, scope.rootId)
        assertEquals("Movies", scope.destinationDirectory)
        assertEquals(listOf(0), scope.targets.map { it.nativeIndex })
    }

    private fun gateRoot(host: String) = SmbRootEntity(
        id = 1L, displayName = "archive", host = host, port = 445,
        user = "user", encryptedPass = "enc", share = "Media", subpath = ""
    )

    // 额外字段阻止协程堆栈恢复复制异常，保留 JNI 原异常引用的严格断言。
    private class GateNativeFailure(val marker: Any) : IllegalStateException("测试 Native 异常")

    private class GateRootDao(
        initial: SmbRootEntity,
        private val onLookup: suspend () -> Unit = {}
    ) : SmbRootDao {
        val current = AtomicReference(initial)
        override suspend fun getById(id: Long): SmbRootEntity? {
            val snapshot = current.get()
            onLookup()
            return snapshot.takeIf { it.id == id }
        }
        override suspend fun getAll() = listOf(current.get())
        override suspend fun insert(root: SmbRootEntity): Long {
            current.set(root)
            return root.id
        }
        override suspend fun update(root: SmbRootEntity) { current.set(root) }
        override suspend fun delete(root: SmbRootEntity) { error("本测试不删除配置") }
    }
}
