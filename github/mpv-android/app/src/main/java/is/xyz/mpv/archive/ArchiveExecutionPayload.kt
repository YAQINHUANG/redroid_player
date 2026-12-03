package `is`.xyz.mpv.archive

import java.util.Collections
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbWireFileType

/**
 * 解压执行期间的敏感参数。该对象只由队列内部持有，不能放进 FileOperationTask、Bundle 或通知。
 */
class ArchiveExecutionPayload(
    inspection: ArchiveInspection,
    plans: List<ArchiveEntryPlan>,
    targetScope: ArchiveTargetScope,
    private val password: ArchivePasswordSecret?
) : AutoCloseable {
    val inspection: ArchiveInspection = inspection.copy(
        volumePaths = Collections.unmodifiableList(ArrayList(inspection.volumePaths)),
        volumeSnapshots = Collections.unmodifiableList(ArrayList(inspection.volumeSnapshots)),
        entries = Collections.unmodifiableList(ArrayList(inspection.entries))
    )
    val plans: List<ArchiveEntryPlan> = Collections.unmodifiableList(ArrayList(plans))
    val targetScope: ArchiveTargetScope = targetScope.copy(
        parents = Collections.unmodifiableList(ArrayList(targetScope.parents)),
        targets = Collections.unmodifiableList(ArrayList(targetScope.targets))
    )

    init {
        val entriesByIndex = this.inspection.entries.associateBy { it.nativeIndex }
        require(entriesByIndex.size == this.inspection.entries.size && entriesByIndex.keys.all { it >= 0 }) {
            "归档条目索引必须有效且唯一"
        }
        require(this.plans.map { it.nativeIndex }.toSet().size == this.plans.size) {
            "执行计划索引不得重复"
        }
        for (plan in this.plans) {
            val entry = requireNotNull(entriesByIndex[plan.nativeIndex]) { "执行计划没有对应的源条目" }
            require(entry.isDirectory == plan.isDirectory) { "执行计划与源条目类型不一致" }
        }
        val scope = this.targetScope
        require(SmbPathPolicy.isSafePath(scope.destinationDirectory)) { "目标目录路径无效" }
        val activePlans = this.plans.filter { it.conflictMode != ArchiveConflictMode.SKIP }
        val activePaths = activePlans.map { it.outputPath.trim('/') }
        require(activePaths.toSet().size == activePaths.size) { "有效输出路径不得重复" }
        val targetsByIndex = scope.targets.associateBy { it.nativeIndex }
        require(targetsByIndex.size == activePlans.size && targetsByIndex.keys == activePlans.map { it.nativeIndex }.toSet()) {
            "目标授权必须与有效计划一一对应"
        }
        val files = activePlans.filter { !it.isDirectory }.mapTo(mutableSetOf()) { it.outputPath.trim('/') }
        val requiredParents = linkedSetOf<String>()
        fun addDirectoryPrefixes(path: String) {
            var slash = path.indexOf('/', if (path.startsWith('/')) 1 else 0)
            while (slash >= 0) {
                requiredParents += path.substring(0, slash)
                slash = path.indexOf('/', slash + 1)
            }
            if (path.isNotEmpty() && path != "/") requiredParents += path
        }
        addDirectoryPrefixes(scope.destinationDirectory)
        val directory = scope.destinationDirectory.trim('/')
        for (plan in activePlans) {
            require(SmbPathPolicy.isSafeMutationPath(plan.outputPath)) { "输出路径无效" }
            val path = plan.outputPath.trim('/')
            require(directory.isEmpty() || path == directory || path.startsWith("$directory/")) {
                "输出路径必须位于目标目录内"
            }
            var slash = path.indexOf('/')
            while (slash >= 0) {
                require(path.substring(0, slash) !in files) { "普通文件不能作为输出父目录" }
                slash = path.indexOf('/', slash + 1)
            }
            val target = requireNotNull(targetsByIndex[plan.nativeIndex])
            require(target.outputPath == plan.outputPath) { "目标授权路径与执行计划不一致" }
            val expected = target.expected
            when (plan.conflictMode) {
                ArchiveConflictMode.CREATE -> if (plan.isDirectory) {
                    require(expected.presence == ArchivePathPresence.ABSENT ||
                        expected.entry?.wireType == SmbWireFileType.DIRECTORY) { "目录合并目标类型无效" }
                } else {
                    require(expected.presence == ArchivePathPresence.ABSENT) { "新建文件目标必须明确不存在" }
                }
                ArchiveConflictMode.OVERWRITE -> {
                    require(plan.outputPath == entriesByIndex.getValue(plan.nativeIndex).relativePath) {
                        "改名不得继承覆盖授权"
                    }
                    require(!plan.isDirectory && expected.presence == ArchivePathPresence.PRESENT &&
                        expected.entry?.wireType == SmbWireFileType.REGULAR_FILE) { "覆盖必须绑定现存普通文件" }
                }
                ArchiveConflictMode.SKIP -> error("跳过条目不得进入有效计划")
            }
            addDirectoryPrefixes(if (plan.isDirectory) plan.outputPath else plan.outputPath.substringBeforeLast('/', ""))
        }
        require(scope.parents.all { SmbPathPolicy.isSafeMutationPath(it.path) } &&
            scope.parents.map { it.path }.containsAll(requiredParents)) { "目标父目录身份不完整" }
    }

    @Volatile
    private var closed = false

    fun copyPasswordForNative(): CharArray? {
        if (closed) return null
        return password?.copyForNative()
    }

    override fun close() {
        if (closed) return
        closed = true
        password?.clear()
    }

    override fun toString(): String =
        "ArchiveExecutionPayload(format=${inspection.format}, entries=${plans.size}, closed=$closed)"
}
