package `is`.xyz.mpv.smb

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 应用启动后的旧事务恢复入口。
 *
 * 只读取本地 registry 的精确 token，不扫描 SMB；同一 root/目录仍复用普通 mutation 锁。
 * 当前 session 的活动事务跳过，Native 只在 marker HMAC、摘要和对象身份全部通过后清理。
 */
class SmbRecoveryService(
    private val registry: SmbRecoveryRegistry,
    private val repository: SmbRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        scope.launch { recoverAll() }
    }

    suspend fun recoverAll() = withContext(Dispatchers.IO) {
        var clearedCount = 0
        try {
            val loaded = registry.load()
            log("registry_load", loaded.code, loaded.records.size)
            if (loaded.code != SmbErrorCode.OK) {
                log("batch_aborted", loaded.code, clearedCount)
                return@withContext
            }
            loaded.records.forEachIndexed { index, record ->
                currentCoroutineContext().ensureActive()
                if (registry.isCurrentSession(record)) {
                    log("session_skipped", SmbErrorCode.OK, 1)
                    return@forEachIndexed
                }
                log("record_begin", SmbErrorCode.OK, index + 1)
                val result = SmbMutationCoordinator.global.withDirectory(record.rootId, record.directory) {
                    recoverOne(record)
                }
                when (result) {
                    RecordResult.RETAINED -> Unit
                    RecordResult.CLEARED -> clearedCount++
                    RecordResult.STOP_BATCH -> {
                        log("batch_aborted", SmbErrorCode.UNKNOWN, clearedCount)
                        return@withContext
                    }
                }
            }
            log("batch_complete", SmbErrorCode.OK, clearedCount)
        } catch (e: CancellationException) {
            log("batch_cancelled", SmbErrorCode.CANCELED, clearedCount)
            throw e
        } catch (_: Exception) {
            // 未确认的本地异常停止整批，不输出可能包含路径或凭据的异常消息。
            log("batch_aborted", SmbErrorCode.UNKNOWN, clearedCount)
        }
    }

    private enum class RecordResult { RETAINED, CLEARED, STOP_BATCH }

    private suspend fun recoverOne(record: SmbRecoveryRecord): RecordResult {
        val raw = when (val result = repository.recoverRecord(record)) {
            is SmbRepository.RecoveryResult.PreparationFailed -> {
                log("preparation_failed", result.code, 1)
                return RecordResult.RETAINED
            }
            is SmbRepository.RecoveryResult.NativeCallFailed -> {
                log("native_call_failed", result.code, 1)
                return RecordResult.RETAINED
            }
            is SmbRepository.RecoveryResult.Response -> result.raw
        }
        val outcome = parseOutcome(raw, record.kind.maxMappings)
        if (outcome == null) {
            log("response_invalid", SmbErrorCode.PROTOCOL, 1)
            return RecordResult.RETAINED
        }
        log("response", outcome.first, outcome.second.size)
        if (outcome.second.isNotEmpty()) {
            log("residual_retained", outcome.first, outcome.second.size)
            return RecordResult.RETAINED
        }
        if (outcome.first != SmbErrorCode.OK && outcome.first != SmbErrorCode.NOT_FOUND) {
            return RecordResult.RETAINED
        }
        // 两次同步 Registry 调用各自加锁；最后检查之后到达的取消不承诺回滚清退。
        currentCoroutineContext().ensureActive()
        val removeCode = registry.remove(record.token)
        log("cleanup_remove", removeCode, 1)
        if (removeCode != SmbErrorCode.OK) return RecordResult.STOP_BATCH
        val confirmed = registry.load()
        val confirmCode = if (confirmed.code != SmbErrorCode.OK) confirmed.code
            else if (confirmed.records.any { it.token == record.token }) SmbErrorCode.RECOVERY_UNTRUSTED
            else SmbErrorCode.OK
        if (confirmCode != SmbErrorCode.OK) {
            log("cleanup_unconfirmed", confirmCode, 1)
            return RecordResult.STOP_BATCH
        }
        log("cleanup_confirmed", SmbErrorCode.OK, 1)
        return RecordResult.CLEARED
    }

    private fun log(phase: String, code: Int, count: Int) {
        Log.i("SmbRecovery", "phase=$phase code=$code count=$count")
    }

    private fun parseOutcome(raw: String, maxResidualPaths: Int): Pair<Int, List<String>>? {
        return try {
            val value = JSONObject(raw)
            val code = value.optInt("code", SmbErrorCode.PROTOCOL)
            val array = value.optJSONArray("residualPaths")
            if (array == null || array.length() > maxResidualPaths) {
                null
            } else {
                val paths = ArrayList<String>(array.length())
                var valid = true
                for (index in 0 until array.length()) {
                    val path = array.optString(index, "")
                    if (!SmbPathPolicy.isSafeMutationPath(path)) {
                        valid = false
                        break
                    }
                    paths += path
                }
                if (valid) code to paths else null
            }
        } catch (_: Exception) {
            null
        }
    }

}
