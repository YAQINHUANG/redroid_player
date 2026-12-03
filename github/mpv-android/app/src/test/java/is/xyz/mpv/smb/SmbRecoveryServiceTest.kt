package `is`.xyz.mpv.smb

import android.app.Application
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.SmbSessionStore
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SmbRecoveryServiceTest {
    private lateinit var directory: Path

    @Before
    fun setUp() {
        ShadowLog.clear()
        val project = generateSequence(Paths.get(System.getProperty("user.dir")).toAbsolutePath()) { it.parent }
            .first { Files.exists(it.resolve("AGENTS.md")) && Files.isDirectory(it.resolve("github/mpv-android")) }
        val temporaryRoot = project.resolve("tmp/data/recovery-startup-tests")
        Files.createDirectories(temporaryRoot)
        directory = Files.createTempDirectory(temporaryRoot, "rs01-")
    }

    @After
    fun tearDown() {
        if (::directory.isInitialized) {
            Files.walk(directory).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    @Test
    fun rs01PreparesRootBeforeRecoveringAndRetiresTrustedRecord() = runBlocking {
        val previousRegistry = SmbRecoveryRegistry(directory.toFile())
        val started = previousRegistry.begin(
            rootId = 17L,
            storageIdentity = "1".repeat(64),
            directory = "Movies",
            targetIndexHex = "0000000000000017",
            kind = SmbRecoveryKind.COMPRESSION,
            mappingCount = 1
        )
        assertEquals("旧会话登记必须可信", SmbErrorCode.OK, started.code)
        val initial = checkNotNull(started.record)
        assertEquals(
            SmbErrorCode.OK,
            previousRegistry.authorize(initial.token, "2".repeat(64), SmbRecoveryPhase.WRITING, initial.generation)
        )
        val registry = SmbRecoveryRegistry(directory.toFile())
        assertNotEquals("夹具必须属于旧会话", previousRegistry.sessionEpoch, registry.sessionEpoch)
        val before = registry.load()
        assertEquals(SmbErrorCode.OK, before.code)
        val record = before.records.single()
        assertFalse("不能因当前会话跳过而产生假结果", registry.isCurrentSession(record))
        val beforeDigest = registryDigest()
        val native = RecoveryNative()
        val latestRoot = SmbRootEntity(
            id = record.rootId,
            displayName = "恢复测试",
            host = "rs01.example.invalid",
            port = 1445,
            user = "rs01-user",
            encryptedPass = "rs01-encrypted",
            share = "LatestMedia",
            subpath = "LatestMovies"
        )
        val dao = RecoveryRootDao(latestRoot)
        val decryptedInputs = CopyOnWriteArrayList<String>()
        val encryptor = object : Encryptor {
            override fun encrypt(plain: String): String = error("本例不写配置")

            override fun decrypt(cipherBase64: String): String {
                decryptedInputs += cipherBase64
                return "rs01-secret"
            }
        }
        val repository = SmbRepository(dao, encryptor, native, registry)

        SmbRecoveryService(registry, repository).recoverAll()

        // 先确认真实解析路径和全部恢复参数，再判断缺少根准备的行为。
        val response = JSONObject(native.responses.single())
        assertEquals(if (native.events.contains("addRoot")) 0 else 20, response.getInt("code"))
        assertEquals(0, response.getJSONArray("residualPaths").length())
        assertEquals(listOf(recoveryArguments(record)), native.recoverCalls.toList())
        assertEquals("准备必须读取 DAO 最新配置", listOf(record.rootId), dao.readIds.toList())
        assertEquals(listOf(latestRoot.encryptedPass), decryptedInputs.toList())
        assertEquals(
            listOf(listOf(latestRoot.id, latestRoot.host, latestRoot.port, latestRoot.user,
                "rs01-secret", latestRoot.share, latestRoot.subpath)),
            native.addRootArguments.toList()
        )
        val after = registry.load()
        assertEquals("恢复后的 Registry 必须仍可信", SmbErrorCode.OK, after.code)
        val actual = listOf(native.events.toList(), after.records, beforeDigest != registryDigest())
        val expected = listOf(listOf("addRoot", "recover"), emptyList<SmbRecoveryRecord>(), true)
        assertEquals("必须先 addRoot→recover，并将旧记录从可信持久化 Registry 清退", expected, actual)
        assertTrue(registry.load().records.isEmpty())
        println("stage01-recovery healthy events=${native.events}; code=${response.getInt("code")}; registry-empty=true")
    }

    @Test
    fun rs02MissingDaoRootRetainsRecordWithoutNativeRecovery() = runBlocking {
        val scenario = scenario()
        scenario.dao.roots.clear()
        scenario.service().recoverAll()
        assertRetained(scenario)
        assertTrue(scenario.native.events.isEmpty())
        assertTrue(logMessages().contains("phase=preparation_failed code=3 count=1"))
    }

    @Test
    fun rs02RootRegistrationNotFoundCannotActAsMissingMarker() = runBlocking {
        val scenario = scenario()
        scenario.native.onAddRoot = { SmbErrorCode.NOT_FOUND }
        scenario.service().recoverAll()
        assertRetained(scenario)
        assertEquals(listOf("addRoot"), scenario.native.events.toList())
        assertTrue(logMessages().contains("phase=preparation_failed code=3 count=1"))
        assertFalse(logMessages().any { it.startsWith("phase=cleanup_") })
    }

    @Test
    fun rs03MissingMarkerAfterPreparationAllowsTrustedRetirement() = runBlocking {
        val scenario = scenario()
        scenario.native.onRecover = { response(SmbErrorCode.NOT_FOUND) }
        scenario.service().recoverAll()
        assertEquals(listOf("addRoot", "recover"), scenario.native.events.toList())
        assertCleared(scenario)
        assertTrue(logMessages().contains("phase=response code=3 count=0"))
    }

    @Test
    fun rs04PreparationFailuresNeverRecoverOrChangeConfiguration() = runBlocking {
        val cases: List<Pair<String, (Scenario) -> Unit>> = listOf(
            "非法共享子路径" to { value ->
                val root = value.dao.roots.getValue(ROOT_ID)
                value.dao.roots[ROOT_ID] = root.copy(subpath = "../escape")
            },
            "解密失败且无会话" to { value -> value.crypto.decryptAction = { error("私密异常哨兵") } },
            "DAO失败" to { value -> value.dao.onRead = { error("私密DAO哨兵") } },
            "认证失败" to { value -> value.native.onAddRoot = { SmbErrorCode.AUTH_FAILED } },
            "网络失败" to { value -> value.native.onAddRoot = { SmbErrorCode.NETWORK } },
            "原生不可用" to { value -> value.native.onAddRoot = { SmbErrorCode.NATIVE_UNAVAILABLE } },
            "根注册缺JNI" to { value -> value.native.onAddRoot = { throw UnsatisfiedLinkError("私密JNI哨兵") } },
            "根注册普通异常" to { value -> value.native.onAddRoot = { error("私密注册哨兵") } }
        )
        for ((label, configure) in cases) {
            val scenario = scenario()
            configure(scenario)
            val roots = scenario.dao.roots.toMap()
            scenario.service().recoverAll()
            assertRetained(scenario, label)
            assertTrue("$label 不得进入恢复", scenario.native.recoverCalls.isEmpty())
            assertEquals("$label 不得修改配置", roots, scenario.dao.roots.toMap())
        }
    }

    @Test
    fun rs04OrdinaryDecryptionFailureUsesValidSessionFallback() = runBlocking {
        val scenario = scenario()
        val host = scenario.dao.roots.getValue(ROOT_ID).host
        SmbSessionStore.put(host, "fallback-private-sentinel")
        try {
            scenario.crypto.decryptAction = { error("普通解密失败私密哨兵") }
            scenario.service().recoverAll()
            assertEquals("fallback-private-sentinel", scenario.native.addRootArguments.single()[4])
            assertEquals(listOf("addRoot", "recover"), scenario.native.events.toList())
            assertCleared(scenario)
        } finally {
            SmbSessionStore.remove(host)
        }
    }

    @Test
    fun rs05DecryptionCancellationPropagatesDespiteValidFallback() = runBlocking {
        val scenario = scenario()
        val host = scenario.dao.roots.getValue(ROOT_ID).host
        SmbSessionStore.put(host, "fallback-private-sentinel")
        try {
            scenario.crypto.decryptAction = { throw CancellationException("私密取消哨兵") }
            var cancellation: CancellationException? = null
            try {
                scenario.service().recoverAll()
            } catch (error: CancellationException) {
                cancellation = error
            }
            assertTrue("取消必须传播", cancellation != null)
            assertTrue(scenario.native.events.isEmpty())
            assertRetained(scenario)
            assertLocksAvailable(scenario.records.first())
        } finally {
            SmbSessionStore.remove(host)
        }
    }

    @Test
    fun rs06NativeFailuresAndInvalidOrResidualResponsesRetainRecord() = runBlocking {
        val oversized = response(SmbErrorCode.OK, List(SmbRecoveryKind.COMPRESSION.maxMappings + 1) { "Movies/file$it" })
        val cases: List<Pair<String, (List<Any>) -> String?>> = listOf(
            "空响应" to { _ -> null },
            "缺JNI" to { _ -> throw UnsatisfiedLinkError("私密JNI哨兵") },
            "普通原生异常" to { _ -> error("私密原生异常哨兵") },
            "坏JSON" to { _ -> "私密原始响应哨兵{broken" },
            "缺残留字段" to { _ -> "{\"code\":0}" },
            "超限残留" to { _ -> oversized },
            "不安全残留" to { _ -> response(SmbErrorCode.OK, listOf("../private-path-sentinel")) },
            "合法残留" to { _ -> response(SmbErrorCode.OK, listOf("Movies/private-residual-sentinel")) },
            "不可信原生结果" to { _ -> response(SmbErrorCode.RECOVERY_UNTRUSTED) },
            "网络失败" to { _ -> response(SmbErrorCode.NETWORK) },
            "缺marker但有残留" to { _ -> response(SmbErrorCode.NOT_FOUND, listOf("Movies/private-residual-sentinel")) }
        )
        for ((label, action) in cases) {
            val scenario = scenario()
            scenario.native.onRecover = action
            scenario.service().recoverAll()
            assertRetained(scenario, label)
            assertEquals("$label 应实际调用恢复", 1, scenario.native.recoverCalls.size)
        }
    }

    @Test
    fun rs07TamperedAndTruncatedRegistryNeverReachesNative() = runBlocking {
        for (truncate in listOf(false, true)) {
            val scenario = scenario()
            val path = scenario.directory.resolve("recovery-registry.bin")
            val original = Files.readAllBytes(path)
            val damaged = if (truncate) original.copyOf(original.size - 1) else original.copyOf().also {
                it[it.lastIndex] = (it.last().toInt() xor 1).toByte()
            }
            Files.write(path, damaged)
            assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, scenario.registry.load().code)
            scenario.service().recoverAll()
            assertTrue(scenario.native.events.isEmpty())
            assertArrayEquals("不可信内容不得重写", damaged, Files.readAllBytes(path))
            assertTrue(logMessages().any { it.startsWith("phase=batch_aborted code=20") })
        }
    }

    @Test
    fun rs08CurrentSessionIsSkippedWhileOldSessionIsRecovered() = runBlocking {
        val scenario = scenario()
        val current = appendRecord(scenario.registry, "CurrentMovies", SmbRecoveryKind.TEXT)
        assertTrue(scenario.registry.isCurrentSession(current))
        scenario.service().recoverAll()
        assertEquals(listOf(scenario.records.single().token), scenario.native.recoverCalls.map { it[2] })
        val loaded = scenario.registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertEquals(listOf(current), loaded.records)
        assertNotEquals(scenario.beforeDigest, digest(scenario.directory))
        assertTrue(logMessages().contains("phase=session_skipped code=0 count=1"))
    }

    @Test
    fun rs09EightSyntheticRecordsRunSeriallyAndRetainOnlyFailures() = runBlocking {
        val scenario = scenario(recordCount = 8)
        val retainedTokens = scenario.records.filterIndexed { index, _ -> index == 0 || index == 3 }.map { it.token }.toSet()
        scenario.native.onRecover = { arguments ->
            response(if (arguments[2].toString() in retainedTokens) SmbErrorCode.NETWORK else SmbErrorCode.OK)
        }
        scenario.service().recoverAll()
        assertEquals(scenario.records.map { recoveryArguments(it) }, scenario.native.recoverCalls.toList())
        assertEquals("一次批次只能串行恢复", 1, scenario.native.maxActive.get())
        assertEquals(List(8) { listOf("addRoot", "recover") }.flatten(), scenario.native.events.toList())
        val loaded = scenario.registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertEquals(retainedTokens, loaded.records.map { it.token }.toSet())
        assertEquals(scenario.records.filter { it.token in retainedTokens }, loaded.records)
        assertTrue(logMessages().contains("phase=batch_complete code=0 count=6"))
    }

    @Test
    fun rs10NormalizedDirectoryMutationBlocksPreparation() = runBlocking {
        val scenario = scenario()
        val record = scenario.records.single()
        withHarness { tasks ->
            val held = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            tasks.release { release.complete(Unit) }
            tasks.task {
                SmbMutationCoordinator.global.withDirectory(record.rootId, "/${record.directory}/") {
                    held.complete(Unit)
                    release.await()
                }
            }
            withTimeout(BOUND_MS) { held.await() }
            val recovery = tasks.task { scenario.service().recoverAll() }
            awaitPhase("record_begin")
            assertTrue("持目录锁时不能读取配置", scenario.dao.readIds.isEmpty())
            assertTrue(scenario.native.events.isEmpty())
            release.complete(Unit)
            withTimeout(BOUND_MS) { recovery.await() }
            assertCleared(scenario)
            assertLocksAvailable(record)
        }
    }

    @Test
    fun rs11ConfigurationGateCoversLatestDaoRootAndRecoveryWithoutGap() = runBlocking {
        val scenario = scenario()
        val record = scenario.records.single()
        withHarness { tasks ->
            val daoEntered = CompletableDeferred<Unit>()
            val releaseDao = CompletableDeferred<Unit>()
            val nativeEntered = CompletableDeferred<Unit>()
            val releaseNative = CountDownLatch(1)
            val competitorAttempted = CompletableDeferred<Unit>()
            val competitorEntered = CompletableDeferred<Unit>()
            tasks.release { releaseDao.complete(Unit) }
            tasks.release { releaseNative.countDown() }
            scenario.dao.onRead = {
                daoEntered.complete(Unit)
                releaseDao.await()
            }
            scenario.native.onRecover = {
                nativeEntered.complete(Unit)
                awaitLatch(releaseNative)
                response(SmbErrorCode.OK)
            }
            val recovery = tasks.task { scenario.service().recoverAll() }
            withTimeout(BOUND_MS) { daoEntered.await() }
            val competitor = tasks.task {
                competitorAttempted.complete(Unit)
                SmbConfigRuntimeGate.withExclusive {
                    competitorEntered.complete(Unit)
                    scenario.native.events += "competitor"
                }
            }
            withTimeout(BOUND_MS) { competitorAttempted.await() }
            assertFalse("DAO准备期间竞争者不得进入同一个Gate", competitorEntered.isCompleted)
            val latestRoot = scenario.dao.roots.getValue(ROOT_ID).copy(share = "ChangedBeforeDaoReturns")
            scenario.dao.roots[ROOT_ID] = latestRoot
            releaseDao.complete(Unit)
            withTimeout(BOUND_MS) { nativeEntered.await() }
            assertFalse("同步恢复期间竞争者不得进入Gate", competitorEntered.isCompleted)
            assertEquals(latestRoot.share, scenario.native.addRootArguments.single()[5])
            assertEquals(listOf("addRoot", "recover"), scenario.native.events.toList())
            releaseNative.countDown()
            withTimeout(BOUND_MS) { recovery.await(); competitor.await() }
            assertEquals(listOf("addRoot", "recover", "competitor"), scenario.native.events.toList())
            assertCleared(scenario)
            assertLocksAvailable(record)
        }
    }

    @Test
    fun rs12CancellationWhileWaitingForDirectoryReleasesAllLocks() = runBlocking {
        val scenario = scenario()
        val record = scenario.records.single()
        withHarness { tasks ->
            val held = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            tasks.release { release.complete(Unit) }
            val holder = tasks.task {
                SmbMutationCoordinator.global.withDirectory(record.rootId, record.directory) {
                    held.complete(Unit)
                    release.await()
                }
            }
            withTimeout(BOUND_MS) { held.await() }
            val recovery = tasks.task { scenario.service().recoverAll() }
            awaitPhase("record_begin")
            recovery.cancel()
            release.complete(Unit)
            withTimeout(BOUND_MS) { holder.await(); recovery.join() }
            assertTrue(recovery.isCancelled)
            assertTrue(scenario.dao.readIds.isEmpty())
            assertTrue(scenario.native.events.isEmpty())
            assertRetained(scenario)
            assertLocksAvailable(record)
        }
    }

    @Test
    fun rs12CancellationWhileWaitingForConfigurationReleasesDirectory() = runBlocking {
        val scenario = scenario()
        val record = scenario.records.single()
        withHarness { tasks ->
            val held = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            tasks.release { release.complete(Unit) }
            val holder = tasks.task {
                SmbConfigRuntimeGate.withExclusive {
                    held.complete(Unit)
                    release.await()
                }
            }
            withTimeout(BOUND_MS) { held.await() }
            val recovery = tasks.task { scenario.service().recoverAll() }
            awaitPhase("record_begin")
            // C已被占有，公开目录锁的有界探测确认恢复已持D并等待C。
            withTimeout(BOUND_MS) {
                while (withTimeoutOrNull(LOCK_PROBE_MS) {
                    SmbMutationCoordinator.global.withDirectory(record.rootId, record.directory) { true }
                } == true) yield()
            }
            recovery.cancel()
            release.complete(Unit)
            withTimeout(BOUND_MS) { holder.await(); recovery.join() }
            assertTrue(recovery.isCancelled)
            assertTrue(scenario.native.events.isEmpty())
            assertRetained(scenario)
            assertLocksAvailable(record)
        }
    }

    @Test
    fun rs13CancellationDuringSuspendingDaoPreparationPropagates() = runBlocking {
        val scenario = scenario()
        val evidence = RecoveryCancellationTrace("suspended-dao", scenario)
        val suspended = CompletableDeferred<Unit>()
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { dispatcher ->
            withHarness { tasks ->
                scenario.dao.onRead = { id ->
                    withContext(dispatcher) {
                        evidence.record("dao.enter rootId=$id")
                        // The queued signal cannot run on this executor until awaitCancellation suspends.
                        dispatcher.dispatch(currentCoroutineContext(), Runnable {
                            evidence.record("dao.suspended")
                            suspended.complete(Unit)
                        })
                        try {
                            awaitCancellation()
                        } catch (error: CancellationException) {
                            evidence.record("dao.cancelled")
                            throw error
                        }
                    }
                }
                val recovery = tasks.task { scenario.service().recoverAll() }
                try {
                    withTimeout(BOUND_MS) { suspended.await() }
                    evidence.record("test.cancel")
                    recovery.cancel()
                    withTimeout(BOUND_MS) { recovery.join() }
                    assertCancellationResult(scenario, recovery, evidence)
                } finally {
                    evidence.print()
                }
            }
        }
    }

    @Test
    fun rs13CancellationAtNormalDaoReturnAllowsNoNativeEvents() = runBlocking {
        val scenario = scenario()
        val evidence = RecoveryCancellationTrace("normal-dao-return", scenario)
        withHarness { tasks ->
            scenario.dao.onRead = { id ->
                val job = checkNotNull(currentCoroutineContext()[Job])
                evidence.record("dao.enter rootId=$id")
                evidence.record("dao.cancel active=${job.isActive}")
                job.cancel()
                evidence.record("dao.cancelled value=${job.isCancelled}")
                // Return to the normal getById path without a suspending call after cancellation.
            }
            scenario.dao.onReturn = { root -> evidence.record("dao.return rootId=${root?.id}") }
            val recovery = tasks.task { scenario.service().recoverAll() }
            try {
                withTimeout(BOUND_MS) { recovery.join() }
                assertCancellationResult(scenario, recovery, evidence)
            } finally {
                evidence.print()
            }
        }
    }

    private suspend fun assertCancellationResult(
        scenario: Scenario, recovery: Job, evidence: RecoveryCancellationTrace
    ) {
        evidence.record("joined cancelled=${recovery.isCancelled}")
        assertTrue(recovery.isCancelled)
        assertRetained(scenario)
        evidence.record("registry-unchanged")
        assertLocksAvailable(scenario.records.single())
        evidence.record("directory-and-config-locks-available")
        assertTrue("取消后必须保持零 Native 事件，实际=${scenario.native.events}", scenario.native.events.isEmpty())
        evidence.record("zero-native-events")
    }

    @Test
    fun rs13CancellationDuringSynchronousRootRegistrationPreventsRecovery() = runBlocking {
        val scenario = scenario(recordCount = 2)
        withHarness { tasks ->
            val entered = CompletableDeferred<Unit>()
            val release = CountDownLatch(1)
            tasks.release { release.countDown() }
            scenario.native.onAddRoot = {
                entered.complete(Unit)
                awaitLatch(release)
                SmbErrorCode.OK
            }
            val recovery = tasks.task { scenario.service().recoverAll() }
            withTimeout(BOUND_MS) { entered.await() }
            recovery.cancel()
            release.countDown()
            withTimeout(BOUND_MS) { recovery.join() }
            assertTrue(recovery.isCancelled)
            assertEquals(listOf("addRoot"), scenario.native.events.toList())
            assertTrue(scenario.native.recoverCalls.isEmpty())
            assertTrue("同步addRoot必须确实返回OK后才观察取消", logMessages().contains("phase=preparation code=0 count=1"))
            assertRetained(scenario)
            assertLocksAvailable(scenario.records.first())
            println("stage01-recovery cancelled-after-registration events=${scenario.native.events}; " +
                "addRootCode=0; registry-unchanged=true; locks-available=true")
        }
    }

    @Test
    fun rs14CancellationDuringSynchronousRecoveryRetainsRecordAfterOkResponse() = runBlocking {
        val scenario = scenario(recordCount = 2)
        withHarness { tasks ->
            val entered = CompletableDeferred<Unit>()
            val release = CountDownLatch(1)
            tasks.release { release.countDown() }
            scenario.native.onRecover = {
                entered.complete(Unit)
                awaitLatch(release)
                response(SmbErrorCode.OK)
            }
            val recovery = tasks.task { scenario.service().recoverAll() }
            withTimeout(BOUND_MS) { entered.await() }
            recovery.cancel()
            release.countDown()
            withTimeout(BOUND_MS) { recovery.join() }
            assertTrue(recovery.isCancelled)
            assertEquals(listOf("addRoot", "recover"), scenario.native.events.toList())
            assertEquals(response(SmbErrorCode.OK), scenario.native.responses.single())
            assertRetained(scenario)
            assertFalse(logMessages().any { it.startsWith("phase=cleanup_confirmed") })
            assertLocksAvailable(scenario.records.first())
            println("stage01-recovery cancelled-after-recover events=${scenario.native.events}; " +
                "recoverCode=0; registry-unchanged=true; locks-available=true")
        }

        val service = scenario.service()
        scenario.native.onRecover = { response(SmbErrorCode.OK) }
        service.recoverAll()
        assertEquals(
            listOf(recoveryArguments(scenario.records.first())) + scenario.records.map(::recoveryArguments),
            scenario.native.recoverCalls.toList()
        )
        assertCleared(scenario)
        val completedEvents = scenario.native.events.toList()
        val clearedDigest = digest(scenario.directory)
        service.recoverAll()
        assertEquals("已确认清退的记录不得再次进入 Native", completedEvents, scenario.native.events.toList())
        assertEquals(clearedDigest, digest(scenario.directory))
        assertCleared(scenario)
        assertLocksAvailable(scenario.records.first())
        println("stage01-recovery retry recoveredRows=${scenario.records.size}; " +
            "registry-empty=true; repeat-native-events=0; locks-available=true")
    }

    @Test
    fun rs15LateCancellationDoesNotRebuildConfirmedRetiredRecord() = runBlocking {
        val scenario = scenario()
        withHarness { tasks ->
            val recovery = tasks.task { scenario.service().recoverAll() }
            withTimeout(BOUND_MS) { recovery.await() }
            assertCleared(scenario)
            val clearedDigest = digest(scenario.directory)
            recovery.cancel()
            withTimeout(BOUND_MS) { recovery.join() }
            assertEquals(clearedDigest, digest(scenario.directory))
            assertCleared(scenario)
        }
    }

    @Test
    fun rs16DiagnosticsUseFixedFieldsWithoutSensitiveSentinels() = runBlocking {
        val success = scenario()
        success.service().recoverAll()
        assertCleared(success)
        val preparation = scenario()
        preparation.crypto.decryptAction = { error("private-exception-sentinel") }
        preparation.service().recoverAll()
        assertRetained(preparation)
        val nativeFailure = scenario()
        nativeFailure.native.onRecover = { throw UnsatisfiedLinkError("private-native-sentinel") }
        nativeFailure.service().recoverAll()
        assertRetained(nativeFailure)
        val residual = scenario()
        residual.native.onRecover = { response(SmbErrorCode.OK, listOf("Movies/private-path-sentinel")) }
        residual.service().recoverAll()
        assertRetained(residual)
        val invalid = scenario()
        invalid.native.onRecover = { "private-response-sentinel{broken" }
        invalid.service().recoverAll()
        assertRetained(invalid)
        val untrusted = scenario()
        val untrustedPath = untrusted.directory.resolve("recovery-registry.bin")
        Files.write(untrustedPath, byteArrayOf(1, 2, 3))
        untrusted.service().recoverAll()
        assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, untrusted.registry.load().code)

        val messages = logMessages()
        val requiredPhases = listOf("preparation_failed", "native_call_failed", "residual_retained",
            "response_invalid", "registry_load", "cleanup_confirmed", "batch_aborted")
        for (phase in requiredPhases) assertTrue("缺少阶段 $phase", messages.any { it.startsWith("phase=$phase ") })
        assertTrue(messages.isNotEmpty())
        val format = Regex("phase=[a-z_]+ code=[0-9]+ count=[0-9]+")
        assertTrue("日志必须只有固定阶段、错误码和数量", messages.all { format.matches(it) })
        val allLogs = ShadowLog.getLogs().joinToString("\n") { "${it.msg}\n${it.throwable?.message.orEmpty()}" }
        val sensitive = listOf("private-exception-sentinel", "private-native-sentinel", "private-path-sentinel",
            "private-response-sentinel", "private-pass-sentinel", "private-encrypted-sentinel") +
            listOf(success, preparation, nativeFailure, residual, invalid, untrusted).flatMap {
                listOf(it.dao.roots.getValue(ROOT_ID).host, it.records.single().token,
                    it.records.single().directory, it.directory.toString())
            }
        for (sentinel in sensitive) assertFalse("日志泄漏敏感哨兵", allLogs.contains(sentinel))
    }

    @Test
    fun rs16UntrustedRegistryAtRemovalStopsBatchWithoutSuccessCount() = runBlocking {
        val scenario = scenario(recordCount = 2)
        val registryPath = scenario.directory.resolve("recovery-registry.bin")
        val original = Files.readAllBytes(registryPath)
        scenario.native.onRecover = {
            val damaged = original.copyOf()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            Files.write(registryPath, damaged)
            response(SmbErrorCode.OK)
        }
        try {
            scenario.service().recoverAll()
            assertEquals(listOf(scenario.records.first().token), scenario.native.recoverCalls.map { it[2] })
            assertEquals(SmbErrorCode.RECOVERY_UNTRUSTED, scenario.registry.load().code)
            val messages = logMessages()
            assertTrue(messages.contains("phase=cleanup_remove code=20 count=1"))
            assertTrue(messages.contains("phase=batch_aborted code=99 count=0"))
            assertFalse(messages.any { it.startsWith("phase=cleanup_confirmed") || it.startsWith("phase=batch_complete") })
        } finally {
            // 只还原本例自建夹具以核对原记录，不表示真实数据回滚或断电耐久证明。
            Files.write(registryPath, original)
        }
        assertRetained(scenario)
        assertLocksAvailable(scenario.records.first())
    }

    private data class Scenario(
        val directory: Path,
        val registry: SmbRecoveryRegistry,
        val records: List<SmbRecoveryRecord>,
        val beforeDigest: String,
        val dao: RecoveryRootDao,
        val crypto: RecoveryCrypto,
        val native: RecoveryNative
    ) {
        fun service() = SmbRecoveryService(registry, SmbRepository(dao, crypto, native, registry))
    }

    private fun scenario(recordCount: Int = 1): Scenario {
        val localDirectory = Files.createTempDirectory(directory, "case-")
        val previous = SmbRecoveryRegistry(localDirectory.toFile())
        repeat(recordCount) { appendRecord(previous, "Movies$it") }
        val registry = SmbRecoveryRegistry(localDirectory.toFile())
        assertNotEquals(previous.sessionEpoch, registry.sessionEpoch)
        val loaded = registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertEquals(recordCount, loaded.records.size)
        assertTrue(loaded.records.none { registry.isCurrentSession(it) })
        val root = SmbRootEntity(
            id = ROOT_ID, displayName = "恢复测试", host = "${localDirectory.fileName}.example.invalid",
            user = "private-user-sentinel", encryptedPass = "private-encrypted-sentinel", share = "Media", subpath = "Movies"
        )
        return Scenario(localDirectory, registry, loaded.records, digest(localDirectory),
            RecoveryRootDao(root), RecoveryCrypto(), RecoveryNative())
    }

    private fun appendRecord(
        registry: SmbRecoveryRegistry, path: String, kind: SmbRecoveryKind = SmbRecoveryKind.COMPRESSION
    ): SmbRecoveryRecord {
        val started = registry.begin(ROOT_ID, "1".repeat(64), path, "0000000000000017", kind, 1)
        assertEquals(SmbErrorCode.OK, started.code)
        val record = checkNotNull(started.record)
        assertEquals(SmbErrorCode.OK,
            registry.authorize(record.token, "2".repeat(64), SmbRecoveryPhase.WRITING, record.generation))
        val loaded = registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        return loaded.records.single { it.token == record.token }
    }

    private fun assertRetained(scenario: Scenario, label: String = "失败记录应保留") {
        val loaded = scenario.registry.load()
        assertEquals(label, SmbErrorCode.OK, loaded.code)
        assertEquals(label, scenario.records, loaded.records)
        assertEquals("$label，持久化内容不得变化", scenario.beforeDigest, digest(scenario.directory))
    }

    private fun assertCleared(scenario: Scenario) {
        val loaded = scenario.registry.load()
        assertEquals(SmbErrorCode.OK, loaded.code)
        assertTrue("可信重读必须确认记录已清退", loaded.records.isEmpty())
        assertNotEquals(scenario.beforeDigest, digest(scenario.directory))
        assertTrue(logMessages().contains("phase=cleanup_confirmed code=0 count=1"))
    }

    private fun digest(path: Path): String = MessageDigest.getInstance("SHA-256")
        .digest(Files.readAllBytes(path.resolve("recovery-registry.bin")))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun response(code: Int, residuals: List<String> = emptyList()): String = JSONObject()
        .put("code", code).put("residualPaths", org.json.JSONArray(residuals)).toString()

    private fun logMessages(): List<String> = ShadowLog.getLogsForTag("SmbRecovery").map { it.msg }

    private suspend fun awaitPhase(phase: String) = withTimeout(BOUND_MS) {
        while (logMessages().none { it.startsWith("phase=$phase ") }) yield()
    }

    private suspend fun assertLocksAvailable(record: SmbRecoveryRecord) = withTimeout(BOUND_MS) {
        SmbMutationCoordinator.global.withDirectory(record.rootId, record.directory) {
            SmbConfigRuntimeGate.withExclusive { Unit }
        }
    }

    private fun awaitLatch(latch: CountDownLatch) {
        assertTrue("同步fake必须被有界释放", latch.await(BOUND_MS, TimeUnit.MILLISECONDS))
    }

    private class TaskHarness {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val jobs = mutableListOf<Job>()
        private val releases = mutableListOf<() -> Unit>()

        fun task(block: suspend () -> Unit): Deferred<Unit> = scope.async(start = CoroutineStart.DEFAULT) { block() }
            .also { jobs += it }

        fun release(action: () -> Unit) { releases += action }

        suspend fun close() = withContext(NonCancellable) {
            jobs.forEach { it.cancel() }
            releases.forEach { it() }
            withTimeout(BOUND_MS) { jobs.forEach { it.join() } }
            scope.cancel()
        }
    }

    private suspend fun withHarness(block: suspend (TaskHarness) -> Unit) {
        val tasks = TaskHarness()
        var primary: Throwable? = null
        try {
            block(tasks)
        } catch (error: Throwable) {
            primary = error
            throw error
        } finally {
            try {
                tasks.close()
            } catch (cleanup: Throwable) {
                if (primary == null) throw cleanup else primary.addSuppressed(cleanup)
            }
        }
    }

    private class RecoveryCrypto : Encryptor {
        var decryptAction: (String) -> String = { "private-pass-sentinel" }
        override fun encrypt(plain: String): String = error("本测试不写配置")
        override fun decrypt(cipherBase64: String): String = decryptAction(cipherBase64)
    }

    private fun registryDigest(): String = MessageDigest.getInstance("SHA-256")
        .digest(Files.readAllBytes(directory.resolve("recovery-registry.bin")))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun recoveryArguments(record: SmbRecoveryRecord): List<Any> = listOf(
        record.rootId, record.directory, record.token, record.sessionEpoch, record.generation,
        record.kind.wireValue, record.phase.wireValue, record.storageIdentity, record.markerSha256,
        record.targetIndexHex, record.storageIdentity
    )

    private class RecoveryRootDao(private val latestRoot: SmbRootEntity) : SmbRootDao {
        val readIds = CopyOnWriteArrayList<Long>()
        val roots = ConcurrentHashMap<Long, SmbRootEntity>().apply { put(latestRoot.id, latestRoot) }
        var onRead: suspend (Long) -> Unit = { }
        var onReturn: ((SmbRootEntity?) -> Unit)? = null

        override suspend fun getById(id: Long): SmbRootEntity? {
            readIds += id
            onRead(id)
            return roots[id].also { onReturn?.invoke(it) }
        }

        override suspend fun getAll(): List<SmbRootEntity> = roots.values.toList()
        override suspend fun insert(root: SmbRootEntity): Long = error("本例不写配置")
        override suspend fun update(root: SmbRootEntity): Unit = error("本例不写配置")
        override suspend fun delete(root: SmbRootEntity): Unit = error("本例不写配置")
    }

    private class RecoveryNative : SmbNative by FakeNative() {
        val events = CopyOnWriteArrayList<String>()
        val addRootArguments = CopyOnWriteArrayList<List<Any>>()
        val recoverCalls = CopyOnWriteArrayList<List<Any>>()
        val responses = CopyOnWriteArrayList<String>()
        var onAddRoot: () -> Int = { SmbErrorCode.OK }
        var onRecover: ((List<Any>) -> String?)? = null
        var trace: ((String) -> Unit)? = null
        private val active = AtomicInteger()
        val maxActive = AtomicInteger()
        private val registeredRoots = ConcurrentHashMap.newKeySet<Long>()

        override fun smbAddRoot(
            rootId: Long, host: String, port: Int, user: String, pass: String, share: String, subpath: String
        ): Int {
            events += "addRoot"
            trace?.invoke("addRoot.enter rootId=$rootId")
            addRootArguments += listOf(rootId, host, port, user, pass, share, subpath)
            val code = onAddRoot()
            trace?.invoke("addRoot.return code=$code")
            if (code == SmbErrorCode.OK) registeredRoots += rootId
            return code
        }

        override fun smbRecoverRecovery(
            rootId: Long,
            directory: String,
            token: String,
            sessionEpoch: Long,
            generation: Long,
            kind: Int,
            phase: Int,
            storageIdentity: String,
            markerSha256: String,
            parentDirectoryIndex: String,
            parentStorageIdentity: String
        ): String? {
            events += "recover"
            trace?.invoke("recover.enter rootId=$rootId kind=$kind phase=$phase")
            val arguments = listOf(
                rootId, directory, token, sessionEpoch, generation, kind, phase, storageIdentity,
                markerSha256, parentDirectoryIndex, parentStorageIdentity
            )
            recoverCalls += arguments
            val concurrent = active.incrementAndGet()
            maxActive.updateAndGet { maxOf(it, concurrent) }
            return try {
                val raw = if (!registeredRoots.contains(rootId)) "{\"code\":20,\"residualPaths\":[]}"
                    else onRecover?.invoke(arguments) ?: if (onRecover == null) "{\"code\":0,\"residualPaths\":[]}" else null
                trace?.invoke("recover.return response=$raw")
                raw?.also { responses += it }
            } finally {
                active.decrementAndGet()
            }
        }
    }

    private class RecoveryCancellationTrace(private val name: String, private val scenario: Scenario) {
        private val events = CopyOnWriteArrayList<String>()

        init {
            scenario.native.trace = ::record
        }

        fun record(event: String) { events += event }

        fun print() {
            println("stage01-rs13 $name trace=${events.joinToString(">")}; " +
                "nativeEvents=${scenario.native.events}; daoReads=${scenario.dao.readIds}")
            for (type in listOf(Job::class.java, Dispatchers::class.java, Dispatchers.Main::class.java, CompletableDeferred::class.java,
                kotlinx.coroutines.test.TestCoroutineScheduler::class.java)) {
                val resource = type.getResource("/" + type.name.replace('.', '/') + ".class")
                val codeSource = type.protectionDomain?.codeSource?.location
                val jar = (resource?.openConnection() as? java.net.JarURLConnection)?.jarFileURL ?: codeSource
                val sha256 = jar?.takeIf { it.protocol == "file" }?.let {
                    Paths.get(it.toURI()).takeIf { path -> Files.isRegularFile(path) }?.let { path ->
                        val digest = MessageDigest.getInstance("SHA-256")
                        Files.newInputStream(path).use { stream ->
                            val buffer = ByteArray(64 * 1024)
                            var size = stream.read(buffer)
                            while (size != -1) {
                                digest.update(buffer, 0, size)
                                size = stream.read(buffer)
                            }
                        }
                        digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
                    }
                }
                println("stage01-coroutines class=${type.name} loader=${type.classLoader.javaClass.name}" +
                    " codeSource=$codeSource classResource=$resource jar=$jar sha256=$sha256")
            }
        }
    }

    companion object {
        private const val ROOT_ID = 17L
        private const val BOUND_MS = 5000L
        private const val LOCK_PROBE_MS = 50L
    }
}
