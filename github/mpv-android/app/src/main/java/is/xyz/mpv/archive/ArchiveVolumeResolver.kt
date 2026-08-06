package `is`.xyz.mpv.archive

import java.util.Locale

object ArchiveVolumeResolver {
    private val zipVolume = Regex("^(.+)\\.z(\\d{2,})$", RegexOption.IGNORE_CASE)
    private val sevenZVolume = Regex("^(.+)\\.7z\\.(\\d+)$", RegexOption.IGNORE_CASE)
    private val newRarVolume = Regex("^(.+)\\.part(\\d+)\\.rar$", RegexOption.IGNORE_CASE)
    private val oldRarVolume = Regex("^(.+)\\.r(\\d{2})$", RegexOption.IGNORE_CASE)

    /** 从当前目录候选中只保留所选归档的同族卷；其他归档不应阻断本次解压。 */
    fun candidatesFor(selected: ArchiveVolume, candidates: List<ArchiveVolume>): List<ArchiveVolume> {
        val selectedInfo = parse(selected.path) ?: return emptyList()
        return candidates.filter { candidate ->
            parse(candidate.path)?.let { info ->
                info.family == selectedInfo.family && info.baseName == selectedInfo.baseName
            } == true
        }
    }

    fun resolve(
        selected: ArchiveVolume,
        candidates: List<ArchiveVolume>
    ): ArchiveContractResult<ArchiveVolumeSet> {
        val allVolumes = (candidates + selected).distinct()
        val selectedInfo = parse(selected.path) ?: return ArchiveContractResult.Failure(
            ArchiveErrorCode.UNSUPPORTED_FORMAT
        )
        val selectedDirectory = directoryOf(selected.path)
        if (allVolumes.any { it.rootId != selected.rootId }) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.CROSS_ROOT)
        }
        if (allVolumes.any { directoryOf(it.path) != selectedDirectory }) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.CROSS_DIRECTORY)
        }

        val parsed = allVolumes.map { volume ->
            val info = parse(volume.path) ?: return ArchiveContractResult.Failure(
                ArchiveErrorCode.UNSUPPORTED_FORMAT
            )
            volume to info
        }
        if (parsed.any { it.second.family != selectedInfo.family || it.second.baseName != selectedInfo.baseName }) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.MIXED_BASENAME)
        }
        val ordered = if (selectedInfo.family == "zip") {
            parsed.sortedWith(compareBy<Pair<ArchiveVolume, VolumeInfo>> { it.second.terminal }.thenBy { it.second.order })
        } else {
            parsed.sortedBy { it.second.order }
        }
        if (!hasContiguousVolumes(ordered.map { it.second })) {
            return ArchiveContractResult.Failure(ArchiveErrorCode.MISSING_VOLUME)
        }
        val canonicalPath = if (selectedInfo.family == "zip") {
            ordered.firstOrNull { it.second.terminal }?.first?.path
        } else {
            ordered.firstOrNull()?.first?.path
        } ?: return ArchiveContractResult.Failure(ArchiveErrorCode.UNSUPPORTED_FORMAT)
        return ArchiveContractResult.Success(
            ArchiveVolumeSet(
                format = selectedInfo.format,
                canonicalArchivePath = canonicalPath,
                volumePaths = ordered.map { it.first.path }
            )
        )
    }

    private fun parse(path: String): VolumeInfo? {
        val fileName = path.substringAfterLast('/')
        if (fileName.isEmpty()) return null
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".zip") -> VolumeInfo(ArchiveFormat.ZIP, "zip", fileName.dropLast(4), 0, true)
            zipVolume.matchEntire(fileName) != null -> zipVolume.matchEntire(fileName)!!.let {
                val index = it.groupValues[2].toIntOrNull() ?: return null
                VolumeInfo(ArchiveFormat.ZIP, "zip", it.groupValues[1], index - 1)
            }
            lower.endsWith(".7z") -> VolumeInfo(ArchiveFormat.SEVEN_Z, "7z", fileName.dropLast(3), 0)
            sevenZVolume.matchEntire(fileName) != null -> sevenZVolume.matchEntire(fileName)!!.let {
                val index = it.groupValues[2].toIntOrNull() ?: return null
                VolumeInfo(ArchiveFormat.SEVEN_Z, "7z", it.groupValues[1], index - 1)
            }
            newRarVolume.matchEntire(fileName) != null -> newRarVolume.matchEntire(fileName)!!.let {
                val index = it.groupValues[2].toIntOrNull() ?: return null
                VolumeInfo(ArchiveFormat.RAR, "new-rar", it.groupValues[1], index - 1)
            }
            lower.endsWith(".rar") -> VolumeInfo(ArchiveFormat.RAR, "old-rar", fileName.dropLast(4), 0)
            oldRarVolume.matchEntire(fileName) != null -> oldRarVolume.matchEntire(fileName)!!.let {
                VolumeInfo(ArchiveFormat.RAR, "old-rar", it.groupValues[1], (it.groupValues[2].toIntOrNull() ?: return null) + 1)
            }
            else -> null
        }
    }

    private fun directoryOf(path: String): String = path.substringBeforeLast('/', "")

    private fun hasContiguousVolumes(volumes: List<VolumeInfo>): Boolean {
        if (volumes.firstOrNull()?.family == "zip") {
            val terminal = volumes.filter { it.terminal }
            val parts = volumes.filterNot { it.terminal }
            return terminal.size == 1 && parts.map { it.order }.withIndex().all { (index, order) -> index == order }
        }
        return volumes.map { it.order }.distinct().size == volumes.size &&
            volumes.firstOrNull()?.order == 0 &&
            volumes.map { it.order }.withIndex().all { (index, order) -> index == order }
    }

    private data class VolumeInfo(
        val format: ArchiveFormat,
        val family: String,
        val baseName: String,
        val order: Int,
        val terminal: Boolean = false
    )
}
