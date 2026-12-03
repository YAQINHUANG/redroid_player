package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object ArchiveManifestParser {
    fun parse(
        manifestJson: String,
        dstDirectory: String,
        diagnostics: ((String) -> Unit)? = null
    ): ArchiveContractResult<ArchiveInspection> {
        val manifestBytes = manifestJson.toByteArray(Charsets.UTF_8).size
        ArchiveSafetyLimits.validateManifestBytes(manifestBytes)?.let {
            report(diagnostics, "stage=manifest_bytes code=${it.name} bytes=$manifestBytes")
            return ArchiveContractResult.Failure(it)
        }
        return try {
            parseObject(JSONObject(manifestJson), dstDirectory, diagnostics)
        } catch (_: JSONException) {
            report(diagnostics, "stage=json_parse code=MALFORMED_MANIFEST bytes=$manifestBytes")
            ArchiveContractResult.Failure(ArchiveErrorCode.MALFORMED_MANIFEST)
        }
    }

    private fun parseObject(
        manifest: JSONObject,
        dstDirectory: String,
        diagnostics: ((String) -> Unit)?
    ): ArchiveContractResult<ArchiveInspection> {
        val format = requiredString(manifest, "format")?.let { raw ->
            runCatching { ArchiveFormat.valueOf(raw) }.getOrNull()
        } ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=format", diagnostics)
        val canonicalPath = requiredString(manifest, "canonicalArchivePath")
            ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=canonicalArchivePath", diagnostics)
        val volumePaths = requiredStringArray(manifest, "volumePaths")
            ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=volumePaths", diagnostics)
        val packedBytes = requiredLong(manifest, "packedBytes")
            ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=packedBytes", diagnostics)
        val totalUnpackedBytes = requiredLong(manifest, "totalUnpackedBytes")
            ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=totalUnpackedBytes", diagnostics)
        val entriesJson = manifest.opt("entries") as? JSONArray
            ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=entries", diagnostics)
        ArchiveSafetyLimits.validateEntryCount(entriesJson.length())?.let {
            return failure(it, "reason=entry_count count=${entriesJson.length()}", diagnostics)
        }
        if (volumePaths.isEmpty() || volumePaths.distinct().size != volumePaths.size ||
            !SmbPathPolicy.isSafePath(canonicalPath) ||
            volumePaths.any { !SmbPathPolicy.isSafePath(it) }
        ) {
            return failure(ArchiveErrorCode.INVALID_PATH, "reason=unsafe_volume_path", diagnostics)
        }
        val volumeSet = ArchiveVolumeResolver.resolve(
            ArchiveVolume(0L, canonicalPath),
            volumePaths.map { ArchiveVolume(0L, it) }
        )
        if (volumeSet is ArchiveContractResult.Failure) {
            return failure(volumeSet.code, "reason=volume_resolver", diagnostics)
        }
        val resolvedVolumes = (volumeSet as ArchiveContractResult.Success).value
        if (resolvedVolumes.format != format || resolvedVolumes.canonicalArchivePath != canonicalPath) {
            return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "reason=volume_contract", diagnostics)
        }
        if (resolvedVolumes.volumePaths != volumePaths) {
            return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "reason=volume_order", diagnostics)
        }
        val snapshotsJson = manifest.opt("volumeSnapshots") as? JSONArray
            ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=volumeSnapshots", diagnostics)
        if (snapshotsJson.length() != volumePaths.size) {
            return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "reason=volume_snapshot_count", diagnostics)
        }
        val volumeSnapshots = ArrayList<ArchiveVolumeSnapshot>(snapshotsJson.length())
        repeat(snapshotsJson.length()) { position ->
            val item = snapshotsJson.opt(position) as? JSONObject
                ?: return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=volume_snapshot position=$position", diagnostics)
            val path = requiredString(item, "path")
            val typeValue = requiredInt(item, "type")
            val size = requiredLong(item, "size")
            val fileIdentity = requiredString(item, "fileIdentity")
            val storageIdentity = requiredString(item, "storageIdentity")
            val mtimeAvailable = requiredBoolean(item, "mtimeTicksAvailable")
            val mtimeTicks = requiredLong(item, "mtimeTicks")
            val changeTimeAvailable = requiredBoolean(item, "changeTimeTicksAvailable")
            val changeTimeTicks = requiredLong(item, "changeTimeTicks")
            val wireType = typeValue?.let { SmbWireFileType.fromWire(it) }
            if (path == null || path != volumePaths[position] ||
                wireType != SmbWireFileType.REGULAR_FILE ||
                size == null || size < 0L || fileIdentity == null ||
                !fileIdentity.matches(Regex("[0-9a-f]{16}")) || fileIdentity == "0000000000000000" ||
                storageIdentity == null || !storageIdentity.matches(Regex("[0-9a-f]{64}")) ||
                mtimeAvailable == null || mtimeTicks == null || mtimeTicks < 0L ||
                (!mtimeAvailable && mtimeTicks != 0L) || changeTimeAvailable == null ||
                changeTimeTicks == null || changeTimeTicks < 0L ||
                (!changeTimeAvailable && changeTimeTicks != 0L)
            ) {
                return failure(ArchiveErrorCode.INVALID_MANIFEST_FIELD, "field=volume_snapshot position=$position", diagnostics)
            }
            volumeSnapshots += ArchiveVolumeSnapshot(
                path = path,
                wireType = SmbWireFileType.REGULAR_FILE,
                size = size,
                fileIdentity = SmbFileIdentity(true, fileIdentity),
                storageIdentity = storageIdentity,
                mtime = SmbTimestamp(mtimeAvailable, mtimeTicks),
                changeTime = SmbTimestamp(changeTimeAvailable, changeTimeTicks)
            )
        }

        val seenIndexes = mutableSetOf<Int>()
        val entries = ArrayList<ArchiveEntryInfo>(entriesJson.length())
        repeat(entriesJson.length()) { position ->
            val item = entriesJson.opt(position) as? JSONObject
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry_object position=$position",
                    diagnostics
                )
            val index = requiredInt(item, "index")
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry.index position=$position",
                    diagnostics
                )
            if (index < 0) {
                return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "reason=negative_entry_index position=$position",
                    diagnostics
                )
            }
            if (!seenIndexes.add(index)) {
                return failure(
                    ArchiveErrorCode.DUPLICATE_ENTRY_INDEX,
                    "reason=duplicate_entry_index position=$position",
                    diagnostics
                )
            }
            val rawPath = requiredString(item, "path")
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry.path position=$position",
                    diagnostics
                )
            val destination = ArchivePathPolicy.resolveEntryPath(dstDirectory, rawPath)
            if (destination is ArchiveContractResult.Failure) {
                return failure(destination.code, "reason=entry_path position=$position", diagnostics)
            }
            val isDirectory = requiredBoolean(item, "directory")
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry.directory position=$position",
                    diagnostics
                )
            val unpackedBytes = requiredLong(item, "unpackedBytes")
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry.unpackedBytes position=$position",
                    diagnostics
                )
            val entryPackedBytes = requiredLong(item, "packedBytes")
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry.packedBytes position=$position",
                    diagnostics
                )
            val encrypted = requiredBoolean(item, "encrypted")
                ?: return failure(
                    ArchiveErrorCode.INVALID_MANIFEST_FIELD,
                    "field=entry.encrypted position=$position",
                    diagnostics
                )
            entries += ArchiveEntryInfo(
                nativeIndex = index,
                relativePath = (destination as ArchiveContractResult.Success).value,
                isDirectory = isDirectory,
                unpackedBytes = unpackedBytes,
                packedBytes = entryPackedBytes,
                encrypted = encrypted,
                rawPath = rawPath
            )
        }
        ArchiveSafetyLimits.validateInspection(entries, packedBytes, totalUnpackedBytes)?.let {
            val computedUnpackedBytes = computedUnpackedBytes(entries)
            return failure(
                it,
                "reason=inspection_validation entryCount=${entries.size} packedBytes=$packedBytes " +
                    "totalUnpackedBytes=$totalUnpackedBytes computedUnpackedBytes=${computedUnpackedBytes ?: "overflow"}",
                diagnostics
            )
        }
        report(
            diagnostics,
            "stage=manifest_ok format=${format.name} volumeCount=${resolvedVolumes.volumePaths.size} " +
                "entryCount=${entries.size} packedBytes=$packedBytes totalUnpackedBytes=$totalUnpackedBytes"
        )
        return ArchiveContractResult.Success(
            ArchiveInspection(
                format = format,
                canonicalArchivePath = canonicalPath,
                volumePaths = resolvedVolumes.volumePaths,
                entries = entries,
                packedBytes = packedBytes,
                totalUnpackedBytes = totalUnpackedBytes,
                volumeSnapshots = volumeSnapshots
            )
        )
    }

    private fun computedUnpackedBytes(entries: List<ArchiveEntryInfo>): Long? {
        var total = 0L
        entries.forEach { entry ->
            val sum = ArchiveSafetyLimits.checkedAdd(total, entry.unpackedBytes).first ?: return null
            total = sum
        }
        return total
    }

    private fun failure(
        code: ArchiveErrorCode,
        detail: String,
        diagnostics: ((String) -> Unit)?
    ): ArchiveContractResult<Nothing> {
        report(diagnostics, "stage=manifest_parse code=${code.name} $detail")
        return ArchiveContractResult.Failure(code)
    }

    private fun report(diagnostics: ((String) -> Unit)?, message: String) {
        try {
            diagnostics?.invoke(message)
        } catch (_: Exception) {
            // 诊断回调不能改变清单解析结果。
        }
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
