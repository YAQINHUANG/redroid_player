package `is`.xyz.mpv.fileoperation

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * 冲突解决器单元测试。
 *
 * 验收点：
 * - H1: `suggestRename` 在扩展名前插入 `(1)`/`(2)`，对齐 UI 原型 ㉚。
 * - M3: `ConflictResolution` 枚举仅 OVERWRITE/SKIP/RENAME，无 APPLY_TO_ALL；`applyToAll` 仅作 `ConflictDecision` 的 Boolean 修饰符。
 * - C-1/M-4: RENAME 失败(EEXIST) 时 ConflictResolver 重新 `suggestRename` 探测下一序号重试，禁 unlink 他人文件。
 * - L-4: APPLY_TO_ALL "同名"定义=同 dstPath。
 */
class ConflictResolverTest {

    // ---------- H1: suggestRename 命名格式 ----------

    @Test
    fun `suggestRename_appendsParensOneBeforeExtension`() = runBlocking {
        val resolver = ConflictResolver(existsProbe = { _, _ -> false })
        val suggested = resolver.suggestRename(1L, "/Movies/a.mkv")
        assertEquals("/Movies/a(1).mkv", suggested)
    }

    @Test
    fun `suggestRename_noExtension_appendsParensOne`() = runBlocking {
        val resolver = ConflictResolver(existsProbe = { _, _ -> false })
        val suggested = resolver.suggestRename(1L, "/Movies/playlist")
        assertEquals("/Movies/playlist(1)", suggested)
    }

    @Test
    fun `suggestRename_multipleDots_onlySplitLastExtension`() = runBlocking {
        val resolver = ConflictResolver(existsProbe = { _, _ -> false })
        val suggested = resolver.suggestRename(1L, "/Movies/my.video.clip.mkv")
        assertEquals("/Movies/my.video.clip(1).mkv", suggested)
    }

    @Test
    fun `suggestRename_incrementsUntilFree`() = runBlocking {
        // 命中 (1) 已存在 → 探测 (2) 不存在 → 返回 (2)
        val existing = setOf("/Movies/a(1).mkv")
        val resolver = ConflictResolver(existsProbe = { _, path -> existing.contains(path) })
        val suggested = resolver.suggestRename(1L, "/Movies/a.mkv")
        assertEquals("/Movies/a(2).mkv", suggested)
    }

    @Test
    fun `suggestRename_incrementsUpToMaxAttempts_thenReturnsNull`() = runBlocking {
        // (1)..(10) 全部已存在 → 第 11 次返回 null（最多 10 次重试）
        val existing = (1..10).map { "/Movies/a(${it}).mkv" }.toSet()
        val resolver = ConflictResolver(existsProbe = { _, path -> existing.contains(path) })
        val suggested = resolver.suggestRename(1L, "/Movies/a.mkv")
        assertNull(suggested)
    }

    // ---------- M3: 枚举契约 ----------

    @Test
    fun `conflictResolution_enum_hasNoApplyToAll`() {
        val values = ConflictResolution.values().map { it.name }.toSet()
        assertEquals(setOf("OVERWRITE", "SKIP", "RENAME"), values)
        // APPLY_TO_ALL 不应作为枚举成员存在
        assertFalse(values.contains("APPLY_TO_ALL"))
    }

    // ---------- 决策与策略执行 ----------

    @Test
    fun `resolve_overwrite_keepsPath`() = runBlocking {
        val resolver = ConflictResolver(existsProbe = { _, _ -> true })
        val action = resolver.resolve(
            dstRootId = 1L,
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = false)
        )
        assertTrue(action is ConflictAction.Proceed)
        assertEquals("/Movies/a.mkv", (action as ConflictAction.Proceed).effectivePath)
        assertEquals(ConflictResolution.OVERWRITE, action.resolution)
    }

    @Test
    fun `resolve_skip_returnsSkipAction`() = runBlocking {
        val resolver = ConflictResolver(existsProbe = { _, _ -> true })
        val action = resolver.resolve(
            dstRootId = 1L,
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.SKIP, applyToAll = false)
        )
        assertTrue(action is ConflictAction.Skip)
    }

    @Test
    fun `resolve_rename_suggestsNewPath`() = runBlocking {
        // a.mkv 已存在；RENAME 应返回 a(1).mkv
        val existing = setOf("/Movies/a.mkv")
        val resolver = ConflictResolver(existsProbe = { _, path -> existing.contains(path) })
        val action = resolver.resolve(
            dstRootId = 1L,
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.RENAME, applyToAll = false)
        )
        assertTrue(action is ConflictAction.Proceed)
        assertEquals("/Movies/a(1).mkv", (action as ConflictAction.Proceed).effectivePath)
        assertEquals(ConflictResolution.RENAME, action.resolution)
    }

    @Test
    fun `resolve_rename_allSuffixesTaken_returnsFailure`() = runBlocking {
        // (1)..(10) 全部已存在 → RENAME 失败
        val existing = (1..10).map { "/Movies/a(${it}).mkv" }.toSet().plus("/Movies/a.mkv")
        val resolver = ConflictResolver(existsProbe = { _, path -> existing.contains(path) })
        val action = resolver.resolve(
            dstRootId = 1L,
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.RENAME, applyToAll = false)
        )
        assertTrue(action is ConflictAction.Fail)
    }

    @Test
    fun `resolve_dstNotExists_returnsProceedWithOriginalPath`() = runBlocking {
        // 目标不存在 → 不需要冲突处理，直接 Proceed（无论用户选什么策略）
        val resolver = ConflictResolver(existsProbe = { _, _ -> false })
        val action = resolver.resolve(
            dstRootId = 1L,
            dstPath = "/Movies/new.mkv",
            decision = ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = false)
        )
        assertTrue(action is ConflictAction.Proceed)
        assertEquals("/Movies/new.mkv", (action as ConflictAction.Proceed).effectivePath)
    }

    // ---------- L-4: applyToAll 记忆 ----------

    @Test
    fun `applyToAll_remembered_strategy_autoApplied_forSameDstPath`() {
        val resolver = ConflictResolver(existsProbe = { _, _ -> true })
        // 第一次决策：OVERWRITE + applyToAll
        resolver.rememberDecision(
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = true)
        )
        // 后续相同 dstPath 命中记忆
        val remembered = resolver.lookupRemembered("/Movies/a.mkv")
        assertNotNull(remembered)
        assertEquals(ConflictResolution.OVERWRITE, remembered!!.resolution)
        assertTrue(remembered.applyToAll)
    }

    @Test
    fun `applyToAll_notApplied_forDifferentDstPath`() {
        val resolver = ConflictResolver(existsProbe = { _, _ -> true })
        resolver.rememberDecision(
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = true)
        )
        // 不同 dstPath 不命中记忆
        val remembered = resolver.lookupRemembered("/Movies/b.mkv")
        assertNull(remembered)
    }

    @Test
    fun `applyToAll_skip_remembered_skipsFutureConflictsForSamePath`() {
        val resolver = ConflictResolver(existsProbe = { _, _ -> true })
        resolver.rememberDecision(
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.SKIP, applyToAll = true)
        )
        val remembered = resolver.lookupRemembered("/Movies/a.mkv")
        assertNotNull(remembered)
        assertEquals(ConflictResolution.SKIP, remembered!!.resolution)
    }

    @Test
    fun `applyToAll_false_notRemembered`() {
        // applyToAll=false 的决策不应记忆
        val resolver = ConflictResolver(existsProbe = { _, _ -> true })
        resolver.rememberDecision(
            dstPath = "/Movies/a.mkv",
            decision = ConflictDecision(ConflictResolution.OVERWRITE, applyToAll = false)
        )
        assertNull(resolver.lookupRemembered("/Movies/a.mkv"))
    }
}
