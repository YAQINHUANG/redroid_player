package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbPathPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 队列取得执行权后才递归列目录；Activity 销毁不影响此对象。 */
class ArchiveCompressionExecutor(
    private val listDirectory: suspend (Long, String) -> List<SmbEntry>,
    private val native: SmbNative = SmbNative.Default,
    private val recoveryHooks: ArchiveRecoveryHooks? = null
) {
    suspend fun execute(
        payload: ArchiveCompressionPayload,
        token: Long,
        isCanceled: () -> Boolean = { false }
    ): ArchiveCompressionResult =
        withContext(Dispatchers.IO) {
            val options = payload.options
            val controller = ArchiveCompressionDialogController()
            controller.validate(options, payload.sources)?.let {
                return@withContext ArchiveCompressionResult(it, committed = false)
            }
            val output = options.outputPath()
                ?: return@withContext ArchiveCompressionResult(SmbErrorCode.PROTOCOL, false)
            val builder = ArchiveCompressionManifestBuilder { path ->
                listDirectory(payload.rootId, path)
            }
            val built = try {
                builder.build(
                    payload.rootId,
                    options.currentDirectory,
                    payload.sources,
                    isCanceled
                )
            } catch (failure: ArchiveCompressionListFailure) {
                return@withContext ArchiveCompressionResult(failure.code, false)
            }
            val manifest = when (built) {
                is ArchiveCompressionManifestResult.Failure ->
                    return@withContext ArchiveCompressionResult(built.code.toStableError(), false)
                is ArchiveCompressionManifestResult.Success -> built.manifest
            }
            if (isCanceled()) return@withContext ArchiveCompressionResult(SmbErrorCode.CANCELED, false)
            val volumeCount = options.volumeMiB?.let {
                ArchiveCompressionPolicy.plannedVolumeCount(
                    manifest.totalBytes,
                    it,
                    manifest.serializedBytes,
                    manifest.entries.size
                ) ?: return@withContext ArchiveCompressionResult(SmbErrorCode.TOO_LARGE, false)
            }
            val outputPaths = ArchiveCompressionPolicy.volumePaths(
                output,
                options.volumeMiB,
                volumeCount
            ) ?: return@withContext ArchiveCompressionResult(SmbErrorCode.PROTOCOL, false)
            if (!ArchiveCompressionPolicy.sourceAndOutputPathsAreDisjoint(outputPaths, payload.sources)) {
                return@withContext ArchiveCompressionResult(SmbErrorCode.ALREADY_EXISTS, false)
            }
            val recoveryPrepared = recoveryHooks?.prepare(payload, manifest, outputPaths)
            if (recoveryPrepared != null && recoveryPrepared.lease == null) {
                return@withContext ArchiveCompressionResult(recoveryPrepared.code, false)
            }
            var result = ArchiveCompressionResult(SmbErrorCode.PROTOCOL, false)
            val password = payload.copyPasswordForNative()
            try {
                val json = try {
                    native.smbCreateArchive(
                        payload.rootId,
                        manifest.entries.map { it.sourcePath }.toTypedArray(),
                        manifest.entries.map { it.relativePath }.toTypedArray(),
                        manifest.entries.map { it.wireType.wireValue }.toIntArray(),
                        manifest.entries.map { it.size }.toLongArray(),
                        manifest.entries.map { if (it.mtimeTicks.available) it.mtimeTicks.ticksSince1601 else 0L }
                            .toLongArray(),
                        manifest.entries.map {
                            if (it.changeTimeTicks.available) it.changeTimeTicks.ticksSince1601 else 0L
                        }.toLongArray(),
                        manifest.entries.map {
                            if (it.fileIdentity.available) it.fileIdentity.indexHex else ""
                        }.toTypedArray(),
                        manifest.entries.map { it.storageIdentity ?: "" }.toTypedArray(),
                        payload.parentDirectoryIndex.indexHex,
                        payload.parentStorageIdentity,
                        outputPaths.toTypedArray(),
                        options.method.nativeValue,
                        ArchiveCompressionPolicy.volumeBytes(options.volumeMiB) ?: 0L,
                        options.encryptHeaders,
                        options.overwrite,
                        password,
                        recoveryPrepared?.lease?.record?.sessionEpoch ?: 0L,
                        recoveryPrepared?.lease?.generation ?: 0L,
                        recoveryPrepared?.lease?.token.orEmpty(),
                        token
                    )
                } catch (_: UnsatisfiedLinkError) {
                    null
                }
                result = if (json == null) {
                    ArchiveCompressionResult(SmbErrorCode.NATIVE_UNAVAILABLE, false)
                } else {
                    parseResult(json)
                }
            } finally {
                controller.clearPassword(password)
                if (recoveryPrepared?.lease != null && result.code == SmbErrorCode.OK &&
                    result.committed && result.residualPaths.isEmpty()) {
                    recoveryHooks?.finish(recoveryPrepared.lease, result)
                }
            }
            result
        }

    private fun parseResult(json: String?): ArchiveCompressionResult {
        if (json == null) return ArchiveCompressionResult(SmbErrorCode.PROTOCOL, false)
        return try {
            val objectValue = JSONObject(json)
            val code = objectValue.optInt("code", SmbErrorCode.UNKNOWN)
            val paths = objectValue.optJSONArray("outputPaths")?.let { array ->
                List(array.length()) { index -> array.getString(index) }
            } ?: emptyList()
            val residual = objectValue.optJSONArray("residualPaths")?.let { array ->
                List(array.length()) { index -> array.getString(index) }
            } ?: emptyList()
            ArchiveCompressionResult(
                code = code,
                committed = objectValue.optBoolean("committed", false),
                bytesWritten = objectValue.optLong("bytesWritten", 0L),
                outputPaths = paths,
                residualPaths = residual
            )
        } catch (_: Exception) {
            ArchiveCompressionResult(SmbErrorCode.PROTOCOL, false)
        }
    }

    private fun ArchiveErrorCode.toStableError(): Int = when (this) {
        ArchiveErrorCode.CANCELED -> SmbErrorCode.CANCELED
        ArchiveErrorCode.TOO_MANY_ENTRIES, ArchiveErrorCode.MANIFEST_TOO_LARGE,
        ArchiveErrorCode.ENTRY_TOO_LARGE, ArchiveErrorCode.TOTAL_TOO_LARGE,
        ArchiveErrorCode.SIZE_OVERFLOW -> SmbErrorCode.TOO_LARGE
        ArchiveErrorCode.CROSS_ROOT, ArchiveErrorCode.CROSS_DIRECTORY,
        ArchiveErrorCode.INVALID_PATH, ArchiveErrorCode.PATH_TOO_DEEP,
        ArchiveErrorCode.PATH_TOO_LONG, ArchiveErrorCode.INVALID_MANIFEST_FIELD,
        ArchiveErrorCode.INVALID_VOLUME_NAME, ArchiveErrorCode.INVALID_REQUEST ->
            SmbErrorCode.PROTOCOL
        ArchiveErrorCode.NETWORK -> SmbErrorCode.NETWORK
        ArchiveErrorCode.TIMEOUT -> SmbErrorCode.TIMEOUT
        ArchiveErrorCode.PERMISSION_DENIED -> SmbErrorCode.PERMISSION_DENIED
        ArchiveErrorCode.NATIVE_UNAVAILABLE, ArchiveErrorCode.BACKEND_UNAVAILABLE ->
            SmbErrorCode.NATIVE_UNAVAILABLE
        else -> SmbErrorCode.PROTOCOL
    }
}
