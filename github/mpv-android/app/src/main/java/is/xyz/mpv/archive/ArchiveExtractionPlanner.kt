package `is`.xyz.mpv.archive

object ArchiveExtractionPlanner {
    fun plan(
        inspection: ArchiveInspection,
        dstDirectory: String,
        existing: Map<String, Boolean>,
        conflictModes: Map<String, ArchiveConflictMode>
    ): ArchiveContractResult<List<ArchiveEntryPlan>> {
        if (!isSafeDestination(dstDirectory)) return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH)
        val result = ArrayList<ArchiveEntryPlan>(inspection.entries.size)
        val existingFiles = existing.filterValues { !it }.keys
        val plannedFiles = mutableSetOf<String>()
        val plannedDirectories = mutableSetOf<String>()
        val plannedPaths = mutableSetOf<String>()
        for (entry in inspection.entries) {
            val path = entry.relativePath
            if (!isWithin(dstDirectory, path)) {
                return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_PATH)
            }
            if (path in plannedPaths || hasFileAncestor(path, plannedFiles) ||
                (!entry.isDirectory && hasDescendant(path, plannedPaths))
            ) {
                return ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT)
            }
            val present = existing[path]
            val mode = conflictModes[path]
            if (entry.isDirectory) {
                if (present == false) return ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT)
                result += ArchiveEntryPlan(entry.nativeIndex, path, ArchiveConflictMode.CREATE, true)
                plannedDirectories += path
                plannedPaths += path
                continue
            }
            if (present == true) return ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT)
            if (hasFileAncestor(path, existingFiles)) {
                return ArchiveContractResult.Failure(ArchiveErrorCode.TYPE_CONFLICT)
            }
            if (present == false && (mode == null || mode == ArchiveConflictMode.CREATE)) {
                return ArchiveContractResult.Failure(ArchiveErrorCode.CONFLICT_REQUIRED)
            }
            if (present == null && mode == ArchiveConflictMode.OVERWRITE) {
                return ArchiveContractResult.Failure(ArchiveErrorCode.INVALID_REQUEST)
            }
            result += ArchiveEntryPlan(
                nativeIndex = entry.nativeIndex,
                outputPath = path,
                conflictMode = mode ?: ArchiveConflictMode.CREATE,
                isDirectory = false
            )
            plannedFiles += path
            plannedPaths += path
        }
        return ArchiveContractResult.Success(result)
    }

    private fun hasFileAncestor(path: String, files: Set<String>): Boolean {
        val segments = path.trim('/').split('/')
        if (segments.size < 2) return false
        var ancestor = ""
        for (segment in segments.dropLast(1)) {
            ancestor = if (ancestor.isEmpty()) segment else "$ancestor/$segment"
            if (files.any { it.trim('/') == ancestor }) return true
        }
        return false
    }

    private fun hasDescendant(path: String, paths: Set<String>): Boolean {
        val normalized = path.trim('/')
        return paths.any { candidate ->
            val candidatePath = candidate.trim('/')
            candidatePath.startsWith("$normalized/")
        }
    }

    private fun isSafeDestination(path: String): Boolean =
        path.none { it == '\\' || it == '\u0000' || it == ':' } &&
            path.split('/').none { it == "." || it == ".." }

    private fun isWithin(directory: String, path: String): Boolean {
        if (path.isEmpty() || path.any { it == '\\' || it == '\u0000' || it == ':' }) return false
        val base = directory.trim('/').let { if (it.isEmpty()) "" else "/$it" }
        val candidate = path.trim('/').let { if (it.isEmpty()) "" else "/$it" }
        return base.isEmpty() || candidate == base || candidate.startsWith("$base/")
    }
}
