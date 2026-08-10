# 播放队列与删除热修 Implementation Plan

**修订历史:**

- V1 (2026-08-10): 建立播放队列和删除热修实施计划。
- V2 (2026-08-10): 记录代码、回归和构建门禁通过；5556 离线导致真机闭环阻塞。
- V3 (2026-08-10): 完成 5556 真机闭环并勾选阻断场景；5551 保持未操作。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 修复目录视频精确起播、跨目录播放列表污染、多选删除失效，以及播放器删除当前视频后的非循环续播。

**Architecture:** 当前目录排序快照是播放队列唯一来源；新请求先清旧队列，再装入新队列，并在队列就绪后选中点击项。批量删除和播放器删除分别使用不可变路径快照与不可变播放队列快照，异步回调只消费当前会话。

**Tech Stack:** Kotlin、Android Activity/Fragment、libmpv command API、Kotlin Coroutines、JUnit4、Robolectric、Gradle。

## Global Constraints

- 只修改根仓 `E:\Qin\ai\redroid_player`，不修改第三方仓。
- 保留现有未提交归档修复和 `PlaylistDialog.kt` 的用户改动。
- 未经用户明确授权，不执行 `git add`、`git commit`、`git push`。
- 生产代码必须遵循 RED→GREEN→REFACTOR。
- 设备闭环只允许 `192.168.192.159:5556`；不操作 5551 和 5555。
- 不卸载、不清数据、不修改 SMB 配置。

---

### Task 1: 播放队列精确起播与旧队列隔离

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/PendingPlaylistStartController.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/PendingPlaylistStartControllerTest.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/BrowserPlaybackIntentWiringTest.kt`

**Interfaces:**

- Consumes: `BrowserPlaybackIntentFactory.create(...)` 携带的目录 URI 列表和起播索引。
- Produces: `PlaylistStartAction.Wait`；前台目录请求执行 `playlist-clear`、`loadfile ... replace`，并在队列就绪后切换到点击项。

- [x] **Step 1: 写入队列尚未就绪的失败测试**

```kotlin
@Test
fun `列表尚未展开时等待而不是回退首项`() {
    val controller = PendingPlaylistStartController()
    controller.begin(2)

    assertEquals(PlaylistStartAction.Wait, controller.onStartFile(1, 0, 0))
    assertEquals(PlaylistStartAction.Switch(2), controller.onStartFile(3, 0, 0))
}
```

- [x] **Step 2: 运行 RED 测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.PendingPlaylistStartControllerTest"
```

Expected: FAIL，当前代码返回 `FallbackZero`，且 `Wait` 尚不存在。

- [x] **Step 3: 增加有界等待动作**

```kotlin
sealed class PlaylistStartAction {
    data object None : PlaylistStartAction()
    data object Wait : PlaylistStartAction()
    data object Accept : PlaylistStartAction()
    data object FallbackZero : PlaylistStartAction()
    data class Switch(val index: Int) : PlaylistStartAction()
}
```

`onStartFile` 在 `playlistCount == null || playlistCount <= target` 时保留目标并返回 `Wait`；由 Activity 延迟重查，达到固定次数才回退。新前台目录请求在 `loadfile ... replace` 前执行 `playlist-clear`，禁止残留旧目录项目。

- [x] **Step 4: 运行 GREEN 测试与播放接线测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.PendingPlaylistStartControllerTest" --tests "is.xyz.mpv.player.BrowserPlaybackIntentWiringTest"
```

Expected: PASS；源码接线包含 `playlist-clear`、`Wait` 重查和 `playlist-play-index`。

### Task 2: 播放列表只显示当前 mpv 队列

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/PlaylistDialog.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/PlaylistDialogIsolationWiringTest.kt`

**Interfaces:**

- Consumes: `MPVView.loadPlaylist()` 返回的当前 mpv 队列。
- Produces: 播放列表弹窗只渲染当前队列，不查询 `ManualRecentDao`。

- [x] **Step 1: 写入跨目录历史隔离失败测试**

```kotlin
@Test
fun `播放列表弹窗不读取最近播放记录`() {
    val source = source("src/main/java/is/xyz/mpv/PlaylistDialog.kt")
    assertFalse(source.contains("ManualRecentDao"))
    assertFalse(source.contains("getRecent("))
    assertTrue(source.contains("player.loadPlaylist()"))
}
```

- [x] **Step 2: 运行 RED 测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.PlaylistDialogIsolationWiringTest"
```

Expected: FAIL，当前弹窗读取最近 5 项。

- [x] **Step 3: 移除弹窗中的最近播放查询和适配器**

删除 `ManualRecentDao`、`RecentEntity`、`runBlocking`、`resumeItems` 和 `ResumeAdapter` 的引用；构建视图时将 `resumeHost` 隐藏。保留用户已删除 `setHasFixedSize(true)` 的未提交改动。

- [x] **Step 4: 运行 GREEN 测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.PlaylistDialogIsolationWiringTest"
```

Expected: PASS。

### Task 3: 稳定路径快照的多选删除

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BatchDeleteExecutor.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BatchDeleteExecutorTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserRefreshWiringTest.kt`

**Interfaces:**

- Produces: `BatchDeleteTarget(rootId, fullPath, isDirectory, displayName)`、`BatchDeleteItemResult`、`BatchDeleteExecutor.execute(targets)`。
- Consumes: `SmbRepository.delete(rootId, fullPath, isDirectory)`。

- [x] **Step 1: 写入全部成功和部分失败的失败测试**

```kotlin
@Test
fun `一个目标失败不阻止后续删除`() = runTest {
    val calls = mutableListOf<String>()
    val executor = BatchDeleteExecutor { _, path, _ ->
        calls += path
        if (path.endsWith("b.mp4")) SmbErrorCode.ACCESS_DENIED else SmbErrorCode.OK
    }
    val result = executor.execute(targets("a.mp4", "b.mp4", "c.mp4"))

    assertEquals(listOf("dir/a.mp4", "dir/b.mp4", "dir/c.mp4"), calls)
    assertEquals(2, result.successCount)
    assertEquals(listOf("b.mp4"), result.failed.map { it.target.displayName })
}
```

- [x] **Step 2: 运行 RED 测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.browser.BatchDeleteExecutorTest"
```

Expected: FAIL，新执行器尚不存在。

- [x] **Step 3: 实现不可变目标和顺序执行器**

```kotlin
data class BatchDeleteTarget(
    val rootId: Long,
    val fullPath: String,
    val isDirectory: Boolean,
    val displayName: String,
)

class BatchDeleteExecutor(
    private val delete: suspend (Long, String, Boolean) -> Int,
) {
    suspend fun execute(targets: List<BatchDeleteTarget>): BatchDeleteResult {
        val results = targets.map { target ->
            BatchDeleteItemResult(target, delete(target.rootId, target.fullPath, target.isDirectory))
        }
        return BatchDeleteResult(results)
    }
}
```

`confirmBatchDelete` 在弹窗出现前冻结完整路径目标；`doBatchDelete` 执行结束后先 `exitSelectionMode()` 和 `loadCurrentDir()`，再显示结果摘要。

- [x] **Step 4: 运行 GREEN 与目录刷新接线测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.browser.BatchDeleteExecutorTest" --tests "is.xyz.mpv.browser.FileBrowserRefreshWiringTest"
```

Expected: PASS；失败项保留稳定错误码，刷新不依赖结果弹窗按钮。

### Task 4: 删除当前视频后的非循环续播

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/CurrentMediaPlaylistPlanner.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/CurrentMediaDeleteCoordinator.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/CurrentMediaPlaylistPlannerTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/CurrentMediaDeleteCoordinatorTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/CurrentMediaDeleteWiringTest.kt`

**Interfaces:**

- Produces: `CurrentMediaPlaylistPlan(remainingUris, nextUri, nextIndex)` 和 `onSuccessHandled(sessionId)`。
- Consumes: 删除确认时的 mpv 队列 URI、当前实际 URI 和 `playlist-playing-pos`。

- [x] **Step 1: 写入中间项、末项和失败恢复的失败测试**

```kotlin
@Test
fun `删除中间项后选择原后继项`() {
    val plan = CurrentMediaPlaylistPlanner.plan(listOf("a", "b", "c"), 1, "b")
    assertEquals(listOf("a", "c"), plan.remainingUris)
    assertEquals("c", plan.nextUri)
    assertEquals(1, plan.nextIndex)
}

@Test
fun `删除末项后不循环`() {
    val plan = CurrentMediaPlaylistPlanner.plan(listOf("a", "b"), 1, "b")
    assertNull(plan.nextUri)
    assertNull(plan.nextIndex)
}
```

- [x] **Step 2: 运行 RED 测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.CurrentMediaPlaylistPlannerTest" --tests "is.xyz.mpv.player.CurrentMediaDeleteCoordinatorTest"
```

Expected: FAIL，规划器和成功消费接口尚不存在。

- [x] **Step 3: 实现删除队列规划器和成功消费状态**

```kotlin
data class CurrentMediaPlaylistPlan(
    val remainingUris: List<String>,
    val nextUri: String?,
    val nextIndex: Int?,
)
```

规划器优先校验 `currentIndex` 对应 URI，不一致时按 URI 查找；删除当前项后只选择原索引后面的项目，末项返回 `null`，禁止回绕。协调器在 Activity 安排完续播或返回后才从 `SUCCEEDED` 回到 `IDLE`。

- [x] **Step 4: 接入 Activity 成功分支**

删除确认时冻结队列规划结果。成功后设置“本播放器会话已删除媒体”标记：有后继项时重建剩余 memory playlist、开始新的起播控制并播放后继项；无后继项时沿用原返回目录流程。`finishWithResult` 在会话曾成功删除时统一附带 `EXTRA_MEDIA_DELETED=true`。

- [x] **Step 5: 运行 GREEN 测试**

Run:

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.CurrentMediaPlaylistPlannerTest" --tests "is.xyz.mpv.player.CurrentMediaDeleteCoordinatorTest" --tests "is.xyz.mpv.player.CurrentMediaDeleteWiringTest"
```

Expected: PASS；中间项续播后继项，末项返回目录，失败路径仍恢复当前媒体。

### Task 5: 全量验证、文档同步与 5556 闭环

**Files:**

- Modify: `docs/PROJECT-PROGRESS.md`
- Modify: `docs/superpowers/specs/2026-08-10-playlist-delete-hotfix-design.md`
- Modify: `docs/superpowers/plans/2026-08-10-playlist-delete-hotfix.md`

**Interfaces:**

- Consumes: Tasks 1-4 的通过结果。
- Produces: 当前工作区可复核的代码、构建和设备证据，不产生 Git 提交。

- [x] **Step 1: 运行全量单测和构建**

Run:

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

Expected: BUILD SUCCESSFUL，0 failure、0 error、0 skipped。

- [x] **Step 2: 检查补丁质量和文档格式**

Run:

```powershell
git diff --check
npx --yes markdownlint-cli2 "docs/PROJECT-PROGRESS.md" "docs/superpowers/specs/2026-08-10-playlist-delete-hotfix-design.md" "docs/superpowers/plans/2026-08-10-playlist-delete-hotfix.md"
```

Expected: 两条命令退出码均为 0。

- [x] **Step 3: 仅在 5556 覆盖安装并闭环阻断场景**

确认 `adb devices` 中目标为 `192.168.192.159:5556` 后，仅使用 `install -r`。在隔离 SMB 目录已验证：多文件
全部删除、点击中间视频精确起播、当前目录列表隔离、删除中间项播放原后继项、删除末项返回目录且不循环。
构造夹具时取消了一个重复目标的等待传输任务，未触碰源文件。5551/5555 未操作，未清数据或修改 SMB 配置。

- [x] **Step 4: 同步进度事实源**

仅把本轮新鲜通过项写入 `docs/PROJECT-PROGRESS.md`；未完成的真机项保留为 Required，不使用历史证据代替。

- [x] **Step 5: 最终审查工作区**

检查 `git status --short`、任务文件白名单和完整 diff；确认既有归档改动未被覆盖、没有 APK、构建目录、凭证或设备工件进入 Git 跟踪范围。不执行 Git 写操作。
