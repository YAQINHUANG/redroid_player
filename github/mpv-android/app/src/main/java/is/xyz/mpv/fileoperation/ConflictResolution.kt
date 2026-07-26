package `is`.xyz.mpv.fileoperation

/**
 * 冲突解决策略（M3：仅 OVERWRITE/SKIP/RENAME，无 APPLY_TO_ALL）。
 *
 * 设计说明：
 * - `APPLY_TO_ALL` 不作为枚举成员，避免策略语义被混入"是否记忆"概念。
 * - "是否记忆"通过 [ConflictDecision.applyToAll] Boolean 修饰符表达。
 */
enum class ConflictResolution {
    OVERWRITE,  // 覆盖目标（删 dst → 用源替换）
    SKIP,       // 跳过该文件，不操作
    RENAME      // 重命名为 (1)/(2)/... 直到目标可用
}

/**
 * 用户对单个冲突的决策。
 *
 * @param resolution 策略（OVERWRITE/SKIP/RENAME）
 * @param applyToAll true=对后续同 dstPath 冲突自动套用此策略，不再弹窗（L-4："同名"定义=同 dstPath）
 */
data class ConflictDecision(
    val resolution: ConflictResolution,
    val applyToAll: Boolean = false
)

/**
 * 冲突处理结果动作（Manager 据此执行后续 IO）。
 */
sealed class ConflictAction {
    /** 继续传输：使用 [effectivePath] 写入，[resolution] 决定 IO 行为（OVERWRITE 时 JNI 会先 unlink dst）。 */
    data class Proceed(
        val effectivePath: String,
        val resolution: ConflictResolution
    ) : ConflictAction()

    /** 跳过该文件：transferred += file.size，不调用 copy。 */
    object Skip : ConflictAction()

    /** 失败：所有可用名都被占用（仅 RENAME 在 (1)..(10) 全占用时触发）。 */
    object Fail : ConflictAction()
}
