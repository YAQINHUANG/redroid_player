package `is`.xyz.mpv.archive

import android.app.Instrumentation
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import `is`.xyz.mpv.MpvApp
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.smb.SmbConfigRuntimeGate
import `is`.xyz.mpv.smb.SmbMutationCoordinator
import `is`.xyz.mpv.smb.SmbRecoveryRecord
import `is`.xyz.mpv.smb.SmbRecoveryService
import `is`.xyz.mpv.smb.SmbRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** 仅供既有 PID 的 no-restart 诊断；不创建应用、仓库或恢复服务。 */
class R1RetainedReadOnlyInstrumentation : Instrumentation() {
    private var arguments = Bundle()
    private var phase = "admission"
    private var recordIndex = -1
    private var failedPhase: String? = null
    private var failedRecord = -1
    private lateinit var diagnosisDeadline: R1RetainedAdmission.Deadline

    private fun markFailure() {
        if (failedPhase == null) { failedPhase = phase; failedRecord = recordIndex }
    }

    override fun onCreate(arguments: Bundle?) {
        try {
            this.arguments = arguments ?: Bundle()
            start()
        } catch (_: Throwable) {
            finishSafely(99, Bundle().apply {
                putString("status", "UNKNOWN"); putString("phase", "admission"); putInt("record", -1)
            })
        }
    }

    override fun onStart() {
        val output = Bundle().apply { putString("status", "UNKNOWN") }
        var code = 99
        try {
            runBlocking { diagnose(output) }
            val completedElapsed = SystemClock.elapsedRealtime()
            check(R1RetainedAdmission.withinDeadline(diagnosisDeadline, completedElapsed, SystemClock.uptimeMillis()))
            output.putLong("diagnosisCompletedElapsedRealtimeMs", completedElapsed)
            code = 0
            output.putString("status", "READ_ONLY_OBSERVATION_COMPLETE")
        } catch (_: Throwable) {
            // 不把异常对象、消息或堆栈交给框架和日志。
            markFailure()
            output.putString("status", "UNKNOWN")
        } finally {
            output.putInt("code", code)
            output.putString("phase", failedPhase ?: phase)
            output.putInt("record", if (failedPhase != null) failedRecord else recordIndex)
            finishSafely(code, output)
        }
    }

    private fun finishSafely(code: Int, output: Bundle) {
        try { finish(code, output) } catch (_: Throwable) { /* 无终态由外部记录 UNKNOWN。 */ }
    }

    private fun required(name: String): String = checkNotNull(arguments.getString(name)).also { check(it.isNotEmpty()) }
    private fun number(name: String) = required(name).also { check(it.matches(Regex("0|[1-9][0-9]*"))) }.toLong()
    private fun digestArgument(name: String) = required(name).also { check(it.matches(Regex("[0-9a-f]{64}"))) }
    private fun deadline() {
        check(R1RetainedAdmission.withinDeadline(diagnosisDeadline, SystemClock.elapsedRealtime(), SystemClock.uptimeMillis()))
    }

    private fun processIdentity() {
        val stat = File("/proc/self/stat").readText()
        val values = stat.substring(stat.lastIndexOf(')') + 2).trim().split(Regex("\\s+"))
        val actual = R1RetainedAdmission.Identity(Process.myPid().toString(), values[19], Process.myUid().toString(),
            (Process.myUid() / 100000).toString(), File("/proc/sys/kernel/random/boot_id").readText().trim(),
            File("/proc/self/cmdline").readText().split('\u0000').filter { it.isNotEmpty() })
        val expected = R1RetainedAdmission.Identity(required("expectedPid"), required("expectedStartTicks"),
            required("expectedUid"), required("expectedUser"), required("expectedBootId"), listOf(required("expectedCmdline")))
        check(R1RetainedAdmission.process(actual, expected))
        deadline()
    }

    /** 只观察已有业务对象；不调用 getManager/start 或构造仓库。 */
    private fun businessObservation(app: MpvApp) {
        deadline()
        val serviceClass = Class.forName("is.xyz.mpv.fileoperation.FileOperationService", false, app.javaClass.classLoader)
        val field = serviceClass.getDeclaredField("managerInstance").apply { isAccessible = true }
        val manager = field.get(null)
        if (manager == null) {
            check(R1RetainedAdmission.business(false, field.get(null) == null, null, null, null))
        } else {
            check(manager.javaClass.name == "is.xyz.mpv.fileoperation.FileOperationManager")
            check(manager.javaClass.classLoader === app.javaClass.classLoader)
            val active = manager.javaClass.getDeclaredField("activeTaskId").apply { isAccessible = true }
            val before = active.get(manager)
            check(before == null || before is String)
            val snapshot = manager.javaClass.getMethod("snapshot").invoke(manager) as? List<*> ?: error("business")
            val states = snapshot.map {
                val task = checkNotNull(it)
                check(task.javaClass.name == "is.xyz.mpv.fileoperation.FileOperationTask")
                (task.javaClass.getMethod("getState").invoke(task) as? Enum<*>)?.name ?: error("business")
            }
            val after = active.get(manager)
            check(after == null || after is String)
            check(R1RetainedAdmission.business(true, field.get(null) === manager, before as String?, after as String?, states))
        }
        deadline()
    }

    private data class LocalFact(val dev: Long, val inode: Long, val size: Long,
        val mtime: Long, val ctime: Long, val sha: String)

    /** 本地只打开已存在常规文件；O_NOFOLLOW 阻止替换成符号链接。 */
    private fun localFact(file: File, limit: Long, expected: String? = null): LocalFact {
        deadline()
        val before = Os.lstat(file.path)
        check(OsConstants.S_ISREG(before.st_mode) && before.st_size in 0..limit)
        val fd = Os.open(file.path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0)
        try {
            val held = Os.fstat(fd)
            check(held.st_dev == before.st_dev && held.st_ino == before.st_ino && held.st_size == before.st_size)
            val md = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(65536)
            try {
                var remaining = held.st_size
                while (remaining > 0) {
                    deadline()
                    val n = Os.read(fd, buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    check(n > 0); md.update(buffer, 0, n); remaining -= n
                }
                check(Os.read(fd, buffer, 0, 1) == 0)
                val after = Os.fstat(fd)
                deadline()
                check(after.st_dev == held.st_dev && after.st_ino == held.st_ino && after.st_size == held.st_size &&
                    after.st_mtime == held.st_mtime && after.st_ctime == held.st_ctime)
                val hash = md.digest()
                val sha = try { hex(hash) } finally { hash.fill(0) }
                if (expected != null) check(sha == expected)
                return LocalFact(held.st_dev, held.st_ino, held.st_size, held.st_mtime, held.st_ctime, sha)
            } finally { buffer.fill(0) }
        } finally { Os.close(fd) }
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun recordDigest(record: SmbRecoveryRecord): String {
        val directory = record.directory.toByteArray(Charsets.UTF_8)
        val raw = ByteBuffer.allocate(118 + directory.size).order(ByteOrder.BIG_ENDIAN)
        fun putHex(value: String) {
            val b = ByteArray(value.length / 2) { value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            try { raw.put(b) } finally { b.fill(0) }
        }
        try {
            raw.putLong(record.rootId).put(record.kind.wireValue.toByte()).put(record.phase.wireValue.toByte())
                .putLong(record.sessionEpoch).putLong(record.generation).putShort(record.mappingCount.toShort())
            putHex(record.storageIdentity); putHex(record.targetIndexHex); putHex(record.token); putHex(record.markerSha256)
            raw.putShort(directory.size.toShort()).put(directory)
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.array())
            return try { hex(digest) } finally { digest.fill(0) }
        } finally { directory.fill(0); raw.array().fill(0) }
    }

    private fun borrowedDao(app: MpvApp): SmbRootDao {
        fun field(instance: Any, name: String): Any = instance.javaClass.getDeclaredField(name).run {
            isAccessible = true; checkNotNull(get(instance))
        }
        val service = field(app, "recoveryService") as SmbRecoveryService
        val repository = field(service, "repository") as SmbRepository
        return field(repository, "smbRootDao") as SmbRootDao
    }

    private suspend fun diagnose(output: Bundle) {
        check(R1RetainedAdmission.arguments(arguments.keySet()))
        check(required("nonce").matches(Regex("[0-9a-f]{32}")))
        output.putString("nonce", required("nonce"))
        output.putString("manifestHash", digestArgument("manifestHash"))
        // BOOTTIME 仅在入口换算一次；Native 继续使用原 MONOTONIC 接口。
        diagnosisDeadline = checkNotNull(R1RetainedAdmission.deadline(number("deadlineElapsedRealtimeMs"),
            number("nativeBudgetMs"), SystemClock.elapsedRealtime(), SystemClock.uptimeMillis()))
        processIdentity()
        val app = MpvApp.recoveryContextOrNull() as? MpvApp ?: error("identity")
        check(app === targetContext.applicationContext)
        check(javaClass.classLoader?.parent === app.javaClass.classLoader)
        check(app.javaClass.classLoader === MpvApp::class.java.classLoader)
        val registry = checkNotNull(MpvApp.recoveryRegistryOrNull())
        check(registry === app.recoveryRegistry)
        phase = "local_identity"
        val dataDir = File(app.applicationInfo.dataDir)
        val noBackup = File(dataDir, "no_backup")
        check(OsConstants.S_ISDIR(Os.lstat(noBackup.path).st_mode))
        val bin = File(noBackup, "recovery-registry.bin")
        val key = File(noBackup, "recovery-registry.key")
        val lock = File(noBackup, "recovery-registry.lock")
        val config = File(dataDir, "shared_prefs/smb_roots_manual.xml")
        val localFiles = listOf(bin, key, lock, config)
        val expected = listOf(REGISTRY_SHA, digestArgument("expectedKeySha256"),
            digestArgument("expectedLockSha256"), CONFIG_SHA)
        val before = localFiles.mapIndexed { i, f -> localFact(f, if (i == 1) 32 else 2097152, expected[i]) }
        check(before[0].size == 583L && before[1].size == 32L && before[3].size == 939L)
        for ((index, name) in listOf(1 to "expectedKeyIdentity", 2 to "expectedLockIdentity")) {
            val fact = before[index]
            check(listOf(fact.dev, fact.inode, fact.size, fact.mtime, fact.ctime).joinToString(",") == required(name))
        }
        val apk = File(app.applicationInfo.sourceDir)
        check(apk.path == required("expectedApkPath"))
        val apkFact = localFact(apk, 45380405, APK_SHA)
        check(apkFact.size == 45380405L)
        val player = File(app.applicationInfo.nativeLibraryDir, "libplayer.so")
        val libcxx = File(app.applicationInfo.nativeLibraryDir, "libc++_shared.so")
        val playerFact = localFact(player, 2315104, PLAYER_SHA)
        val libcxxFact = localFact(libcxx, 16777216, LIBCXX_SHA)
        val identity = required("expectedNativeIdentity").split(',').map {
            check(it.matches(Regex("0|[1-9][0-9]*"))); it.toLong()
        }.toLongArray()
        check(identity.size == 8 && identity[2] == playerFact.inode && identity[6] == libcxxFact.inode)
        try {
            phase = "registry"
            val loaded = registry.load()
            check(loaded.code == 0 && loaded.records.size == 4)
            check(loaded.records.map(::recordDigest) == RECORD_SHAS)
            phase = "root"
            val dao = borrowedDao(app)
            processIdentity()
            phase = "loader"
            System.loadLibrary("r1_retained_readonly")
            businessObservation(app)
            loaded.records.forEachIndexed { index, record ->
                recordIndex = index
                deadline()
                val waitMs = minOf(diagnosisDeadline.elapsedMs - SystemClock.elapsedRealtime(),
                    diagnosisDeadline.uptimeMs - SystemClock.uptimeMillis())
                check(waitMs > 0)
                withTimeout(waitMs) { SmbMutationCoordinator.global.withDirectory(record.rootId, record.directory) {
                    SmbConfigRuntimeGate.withExclusive {
                        phase = "local_identity"
                        processIdentity()
                        businessObservation(app)
                        check(localFiles.mapIndexed { i, f -> localFact(f, 2097152, expected[i]) } == before)
                        phase = "registry"
                        val current = registry.load()
                        check(current.code == 0 && current.records.map(::recordDigest) == RECORD_SHAS)
                        phase = "root"
                        val roots = dao.getAll()
                        val root = roots.single { it.displayName == "172" }
                        check(root.id == record.rootId && roots.count { it.id == record.rootId } == 1)
                        val marker = (record.directory.trim('/').takeIf { it.isNotEmpty() }?.plus("/") ?: "") +
                            ".${record.token}.mpv-recovery"
                        val ownedKey = readKey(key)
                        var raw = ByteArray(0)
                        try {
                            check(localFact(key, 32, expected[1]) == before[1])
                            processIdentity()
                            businessObservation(app)
                            phase = "marker_read"
                            val markerEnvelope = nativeReadMarker(record.rootId, record.directory,
                                java.lang.Long.parseUnsignedLong(record.targetIndexHex, 16), record.storageIdentity,
                                marker, player.path, libcxx.path, identity, diagnosisDeadline.uptimeMs)
                            raw = body(markerEnvelope, false, output, index, record.storageIdentity)
                            deadline()
                            phase = "marker_auth"
                            val parsed = checkNotNull(R1RetainedMarkerParser.parse(raw, ownedKey,
                                R1RetainedMarkerParser.Record(record.rootId, record.storageIdentity, record.directory,
                                    record.token, record.sessionEpoch, record.generation, record.phase.wireValue,
                                    record.kind.wireValue, record.markerSha256, record.targetIndexHex, record.mappingCount)))
                            output.putBoolean("record${index}_complete", parsed.complete)
                            output.putBoolean("record${index}_indexZero", parsed.fileIndex == 0L)
                            processIdentity()
                            businessObservation(app)
                            phase = "temp_stat"
                            val tempEnvelope = nativeStatTemp(record.rootId, record.directory,
                                java.lang.Long.parseUnsignedLong(record.targetIndexHex, 16), record.storageIdentity,
                                parsed.temporaryPath, player.path, libcxx.path, identity, diagnosisDeadline.uptimeMs)
                            body(tempEnvelope, true, output, index, record.storageIdentity).fill(0)
                            deadline()
                        } finally { raw.fill(0); ownedKey.fill(0) }
                    }
                } }
            }
        } catch (failure: Throwable) {
            markFailure()
            throw failure
        } finally {
            identity.fill(0)
            phase = "postcheck"
            recordIndex = -1
            check(localFiles.mapIndexed { i, f -> localFact(f, 2097152, expected[i]) } == before)
            check(localFact(apk, 45380405, APK_SHA) == apkFact)
            check(localFact(player, 2315104, PLAYER_SHA) == playerFact)
            check(localFact(libcxx, 16777216, LIBCXX_SHA) == libcxxFact)
            processIdentity()
        }
        output.putInt("observedRecords", 4)
    }

    private fun readKey(file: File): ByteArray {
        val key = ByteArray(32)
        try {
            val fd = Os.open(file.path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW, 0)
            try {
                check(Os.fstat(fd).st_size == 32L)
                var offset = 0
                while (offset < key.size) { val n = Os.read(fd, key, offset, key.size - offset); check(n > 0); offset += n }
                val tail = ByteArray(1)
                try { check(Os.read(fd, tail, 0, 1) == 0) } finally { tail.fill(0) }
            } finally { Os.close(fd) }
            check(key.any { it != 0.toByte() })
            val digest = MessageDigest.getInstance("SHA-256").digest(key)
            try { check(hex(digest) == digestArgument("expectedKeySha256")) } finally { digest.fill(0) }
            return key
        } catch (failure: Throwable) { key.fill(0); throw failure }
    }

    /** 只输出数字元数据；原始信封和 marker 由各自所有者清零。 */
    private fun body(envelope: ByteArray, temp: Boolean, output: Bundle, index: Int, storage: String): ByteArray {
        try {
            check(envelope.size in 60..(2097152 + 124))
            val b = ByteBuffer.wrap(envelope).order(ByteOrder.LITTLE_ENDIAN)
            check(b.int == 0x4f523152 && b.int == 1)
            val code = b.int; val type = b.int; val flags = b.int
            val size = b.long; val fileIndex = b.long; val mtime = b.long; val change = b.long
            val storageSize = b.int; val bodySize = b.int
            check(storageSize in 0..64 && bodySize in 0..2097152 && b.remaining() == storageSize + bodySize)
            if (code != 0) {
                check(type == 0 && flags == 0 && size == 0L && fileIndex == 0L && mtime == 0L && change == 0L &&
                    storageSize == 0 && bodySize == 0)
                output.putInt("record${index}_${if (temp) "temp" else "marker"}Code", code)
                if (temp && code == 3) return ByteArray(0)
                error("native")
            }
            check(type == 1 && flags and 1 == 1 && flags and 15 == flags && storageSize == 64)
            if (!temp) check(flags and 2 == 2)
            check(size >= 0 && mtime >= 0 && change >= 0)
            for (char in storage) check(b.get().toInt() == char.code)
            if (temp) {
                check(bodySize == 0)
                output.putInt("record${index}_tempCode", 0)
                output.putInt("record${index}_tempType", type)
                output.putInt("record${index}_tempFlags", flags)
                output.putBoolean("record${index}_tempStorageMatched", true)
                output.putLong("record${index}_tempSize", size)
                output.putString("record${index}_tempIndex", java.lang.Long.toUnsignedString(fileIndex, 16))
                output.putLong("record${index}_tempMtime", mtime)
                output.putLong("record${index}_tempChange", change)
            } else check(bodySize > 0 && size == bodySize.toLong())
            return ByteArray(bodySize).also { b.get(it) }
        } finally { envelope.fill(0) }
    }

    external fun nativeReadMarker(rootId: Long, directory: String, targetIndex: Long, storage: String,
        markerPath: String, playerPath: String, libcxxPath: String, identity: LongArray, deadlineUptimeMs: Long): ByteArray
    external fun nativeStatTemp(rootId: Long, directory: String, targetIndex: Long, storage: String,
        tempPath: String, playerPath: String, libcxxPath: String, identity: LongArray, deadlineUptimeMs: Long): ByteArray

    companion object {
        private const val REGISTRY_SHA = "4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4"
        private const val CONFIG_SHA = "e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998"
        private const val APK_SHA = "abc6aa7c0a0921459d5df5af8f721be764c385a616c2732f192644528463080d"
        private const val PLAYER_SHA = "8a2446d96f3f38b7a328034e96d3b0d60063bbe3dd62d3e45b4a5f25265a44b3"
        private const val LIBCXX_SHA = "e28cb9e0f456caf8498d0e8562b3ac3f73bf78c07555a52b5602396f240abec3"
        private val RECORD_SHAS = listOf(
            "6b006a96d6bf709482383ab5ec46f080e85d2e94480744ff1ddaae9da02c5612",
            "99b4ae83cade3f49bcae9ea7159c52de4088d0609a06e6b21d5e0d5a904fd8ca",
            "c114edb614c4cd25d4d33d84f18a5a5a77789991ec0bb753a1c80a2334a8e81a",
            "f35869eefbe51a52846140686eea84a0b1e95537c1fae090a7de150b55ce2ad7")
    }
}
