package `is`.xyz.mpv.fileoperation

/**
 * 冲突解决器（无 Android 依赖，纯 Kotlin，便于单测）。
 *
 * 职责：
 * - [suggestRename]：生成 `(1)`/`(2)`/... 候选名，直到目标可用或达上限（H1）。
 * - [resolve]：根据用户决策和目标存在性返回 [ConflictAction]。
 * - [rememberDecision] / [lookupRemembered]：applyToAll 记忆（L-4："同名"=同 dstPath）。
 *
 * 注：[existsProbe] 注入存在性判断，生产代码用 SmbRepository.stat 实现（suspend）；
 * 测试用 lambda 隔离 JNI。所有方法均为 suspend 以便 Manager 在协程上下文调用。
 *
 * @param existsProbe suspend (rootId, path) -> Boolean：true=目标已存在
 * @param maxRenameAttempts RENAME 最大重试次数（默认 10，即 (1)..(10)）
 */
class ConflictResolver(
    private val existsProbe: suspend (rootId: Long, path: String) -> Boolean,
    private val maxRenameAttempts: Int = 10
) {
    // applyToAll 记忆：dstPath -> 决策（仅存 applyToAll=true 的）
    private val remembered = mutableMapOf<String, ConflictDecision>()

    /**
     * 生成重命名建议路径：在扩展名前插入 `(i)`（H1）。
     *
     * - `/Movies/a.mkv` → `/Movies/a(1).mkv` → `/Movies/a(2).mkv` ...
     * - `/Movies/playlist` → `/Movies/playlist(1)`
     * - `/Movies/my.video.clip.mkv` → `/Movies/my.video.clip(1).mkv`（仅切最后一个点）
     *
     * @return 第一个不存在的候选路径；全部占用返回 null
     */
    suspend fun suggestRename(rootId: Long, path: String): String? {
        val lastSlash = path.lastIndexOf('/').coerceAtLeast(-1)
        val dir = path.substring(0, lastSlash + 1)  // 含末尾 /
        val fullName = path.substring(lastSlash + 1)
        val dot = fullName.lastIndexOf('.')
        val (name, ext) = if (dot > 0) {
            fullName.substring(0, dot) to fullName.substring(dot)
        } else {
            fullName to ""
        }
        for (i in 1..maxRenameAttempts) {
            val candidate = "${dir}${name}(${i})${ext}"
            if (!existsProbe(rootId, candidate)) {
                return candidate
            }
        }
        return null
    }

    /**
     * 根据决策解析冲突动作。
     *
     * 决策优先级：
     * 1. 查 applyToAll 记忆，命中直接套用其 resolution
     * 2. 否则用传入 [decision]
     *
     * 行为：
     * - 目标不存在 → Proceed(effectivePath=dstPath, resolution=decision.resolution)（用户决策此时无意义）
     * - 目标存在：
     *   - OVERWRITE → Proceed(dstPath, OVERWRITE)
     *   - SKIP → Skip
     *   - RENAME → suggestRename 探测；成功 Proceed(newPath, RENAME)，失败 Fail
     *
     * @param dstRootId 目标根 ID（用于 existsProbe）
     * @param dstPath 目标路径
     * @param decision 当前用户决策（若已有 applyToAll 记忆，此参数被忽略）
     */
    suspend fun resolve(
        dstRootId: Long,
        dstPath: String,
        decision: ConflictDecision
    ): ConflictAction {
        val effective = lookupRemembered(dstPath) ?: decision
        val exists = existsProbe(dstRootId, dstPath)

        if (!exists) {
            // 目标不存在 → 无冲突，直接进行（无论用户选什么）
            return ConflictAction.Proceed(effectivePath = dstPath, resolution = effective.resolution)
        }

        return when (effective.resolution) {
            ConflictResolution.OVERWRITE -> ConflictAction.Proceed(
                effectivePath = dstPath,
                resolution = ConflictResolution.OVERWRITE
            )
            ConflictResolution.SKIP -> ConflictAction.Skip
            ConflictResolution.RENAME -> {
                val suggested = suggestRename(dstRootId, dstPath)
                if (suggested != null) {
                    ConflictAction.Proceed(effectivePath = suggested, resolution = ConflictResolution.RENAME)
                } else {
                    ConflictAction.Fail
                }
            }
        }
    }

    /**
     * 记录用户决策（仅 applyToAll=true 才记忆）。
     * L-4："同名"定义=同 dstPath。
     */
    fun rememberDecision(dstPath: String, decision: ConflictDecision) {
        if (decision.applyToAll) {
            remembered[dstPath] = decision
        }
    }

    /**
     * 查询 applyToAll 记忆。
     * @return 命中返回记忆的决策；否则 null
     */
    fun lookupRemembered(dstPath: String): ConflictDecision? = remembered[dstPath]

    /** 清空所有记忆（任务结束/取消时调用） */
    fun clearRemembered() {
        remembered.clear()
    }
}
