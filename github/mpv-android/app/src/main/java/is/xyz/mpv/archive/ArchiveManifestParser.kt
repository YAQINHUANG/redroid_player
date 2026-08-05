package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbPathPolicy
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object ArchiveManifestParser {
    fun parse(manifestJson: String, dstDirectory: String): ArchiveContractResult<ArchiveInspection> {
        ArchiveSafetyLimits.validateManifestBytes(manifestJson.toByteArray(Charsets.UTF_8).size)?.let {
            return ArchiveContractResult.Failure(it)
        }
        return try {
            parseObject(JSONObject(manifestJson), dstDirectory)
        } catch (_: JSONException) {
            ArchiveContractResult.Failure(ArchiveErrorCode.MALFORMED_MANIFEST)
        }
    }

    private fun parseObject(
        manifest: JSONObject,
        dstDirectory: String
    ): ArchiveContractResult<ArchiveInspection> {
        val format = requiredString(manifest, "format")?.let { raw ->
            runCatching { ArchiveFormat.valueOf(raw) }.getOrNull()
        } ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        val canonicalPath = requiredString(manifest, "canonicalArchivePath")
            ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        val volumePaths = requiredStringArray(manifest, "volumePaths")
            ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        val packedBytes = requiredLong(manifest, "packedBytes")
            ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        val totalUnpackedBytes = requiredLong(manifest, "totalUnpackedBytes")
            ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        val entriesJson = manifest.opt("entries") as? JSONArray
            ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        ArchiveSafetyLimits.validateEntryCount(entriesJson.length())?.let {
            return ArchiveContractResult.Failure(it)
        }
        if (volumePaths.isEmpty() || !SmbPathPolicy.isSafePath(canonicalPath) ||
            volumePaths.any { !SmbPathPolicy.isSafePath(it) }
        ) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH)
        }
        val volumeSet = ArchiveVolumeResolver.resolve(
            ArchiveVolume(0L, canonicalPath),
            volumePaths.map { ArchiveVolume(0L, it) }
        )
        if (volumeSet is ArchiveContractResult.Failure) return volumeSet
        val resolvedVolumes = (volumeSet as ArchiveContractResult.Success).value
        if (resolvedVolumes.format != format || resolvedVolumes.canonicalArchivePath != canonicalPath) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
        }

        val seenIndexes = mutableSetOf<Int>()
        val entries = ArrayList<ArchiveEntryInfo>(entriesJson.length())
        repeat(entriesJson.length()) { position ->
            val item = entriesJson.opt(position) as? JSONObject
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            val index = requiredInt(item, "index")
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            if (index < 0) return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            if (!seenIndexes.add(index)) return ArchiveContractResult.Failure(ArchiveErrorCode.DUPLICATE_ENTRY_INDEX)
            val rawPath = requiredString(item, "path")
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            val destination = ArchivePathPolicy.resolveEntryPath(dstDirectory, rawPath)
            if (destination is ArchiveContractResult.Failure) return destination
            val isDirectory = requiredBoolean(item, "directory")
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            val unpackedBytes = requiredLong(item, "unpackedBytes")
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            val entryPackedBytes = requiredLong(item, "packedBytes")
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            val encrypted = requiredBoolean(item, "encrypted")
                ?: return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD)
            entries += ArchiveEntryInfo(
                nativeIndex = index,
                relativePath = (destination as ArchiveContractResult.Success).value,
                isDirectory = isDirectory,
                unpackedBytes = unpackedBytes,
                packedBytes = entryPackedBytes,
                encrypted = encrypted
            )
        }
        ArchiveSafetyLimits.validateInspection(entries, packedBytes, totalUnpackedBytes)?.let {
            return ArchiveContractResult.Failure(it)
        }
        return ArchiveContractResult.Success(
            ArchiveInspection(
                format = format,
                canonicalArchivePath = canonicalPath,
                volumePaths = resolvedVolumes.volumePaths,
                entries = entries,
                packedBytes = packedBytes,
                totalUnpackedBytes = totalUnpackedBytes
            )
        )
    }

    private fun requiredString(source: JSONObject, key: String): String? = source.opt(key) as? String

    private fun requiredBoolean(source: JSONObject, key: String): Boolean? = source.opt(key) as? Boolean

    private fun requiredLong(source: JSONObject, key: String): Long? {
        val value = source.opt(key)
        return when (value) {
            is Byte, is Short, is Int, is Long -> (value as Number).toLong()
            else -> null
        }
    }

    private fun requiredInt(source: JSONObject, key: String): Int? {
        val value = source.opt(key)
        return when (value) {
            is Byte, is Short, is Int -> (value as Number).toInt()
            is Long -> value.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
            else -> null
        }
    }

    private fun requiredStringArray(source: JSONObject, key: String): List<String>? {
        val array = source.opt(key) as? JSONArray ?: return null
        return List(array.length()) { index -> array.opt(index) as? String ?: return null }
    }
}
