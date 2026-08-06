package `is`.xyz.mpv.smb

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    private val native: SmbNative = SmbNative.Default
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start() {
        scope.launch { recoverAll() }
    }

    suspend fun recoverAll() = withContext(Dispatchers.IO) {
        val loaded = registry.load()
        if (loaded.code != SmbErrorCode.OK) return@withContext
        loaded.records
            .filterNot { registry.isCurrentSession(it) }
            .forEach { record ->
                SmbMutationCoordinator.global.withDirectory(record.rootId, record.directory) {
                    recoverOne(record)
                }
            }
    }

    private suspend fun recoverOne(record: SmbRecoveryRecord) {
        val raw = try {
            native.smbRecoverRecovery(
                rootId = record.rootId,
                directory = record.directory,
                token = record.token,
                sessionEpoch = record.sessionEpoch,
                generation = record.generation,
                kind = record.kind.wireValue,
                phase = record.phase.wireValue,
                storageIdentity = record.storageIdentity,
                markerSha256 = record.markerSha256,
                parentDirectoryIndex = record.targetIndexHex,
                parentStorageIdentity = record.storageIdentity
            )
        } catch (_: UnsatisfiedLinkError) {
            return
        } ?: return
        val outcome = parseOutcome(raw, record.kind.maxMappings) ?: return
        if (outcome.second.isNotEmpty()) return
        if (outcome.first == SmbErrorCode.OK || outcome.first == SmbErrorCode.NOT_FOUND) {
            registry.remove(record.token)
        }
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
