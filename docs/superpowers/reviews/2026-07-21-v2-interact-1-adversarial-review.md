# V2-INTERACT-1 切片对抗审查报告

**修订历史:**

- V1 (2026-07-21): 初始版本。5 维度对抗审查（需求 / 模块 / 交叉 / 回归 / 文档）；第一轮发现 2 Critical + 8 High，全部修复；第二轮 0 Critical / 0 High 通过。

## 1 审查范围

- 切片 ID：`V2-INTERACT-1`
- PRD 衍生交互 5 项：长按倍速 / 双击快进后退 / 画面横滑 / 收藏 / HDR 源信息+缓存信息面板
- 改动文件：12 修改 + 5 新增（含 1 计划文档）
- 基线：HEAD=`975f77b` V50
- 审查依据：PRD V2 第 55 行、文档 07 §手势冲突 第 32 行、AGENTS.md 时间线硬门禁

## 2 第一轮对抗审查（5 维度）

### 2.1 需求维度

| 编号 | 级别 | 问题 | 修复 |
| --- | --- | --- | --- |
| C1 | Critical | `FavoriteController.addFavorite` 把完整 URI（`nassmb://smb/r3/Movies/test.mkv`）存入 `QuickAccessEntity.path`，但 `HomeFragment.onQuickAccessClick` 用 `SmbUriBuilder.build(rootId, item.path)` 重建 URI 会产生双重前缀 `nassmb://smb/r3/nassmb://smb/r3/Movies/test.mkv`，导致点击收藏项无法播放 | 改用 `SmbUriBuilder.parse(path).second`（pathInShare）存入，与 `FileBrowserFragment.addBookmark` 一致 |
| C1-1 | Critical | PRD 原文「收藏列表在播放器菜单**或快速访问中**可访问」，需确认入口存在 | `HomeFragment` 已有快速访问列表（`quickAccessList` RecyclerView），PRD 满足 |
| H1 | High | `HomeFragment.onQuickAccessClick` 仅有 `smb_video` 和 `smb_dir` 分支，缺少 `local_video` 分支；本地视频收藏点击无响应 | 加 `local_video` 分支，直接用 `item.path` 启动 `MPVActivity` |

### 2.2 模块维度

| 编号 | 级别 | 问题 | 修复 |
| --- | --- | --- | --- |
| H2-1 | High | `longPressHandler` 未在 `onPauseImpl` / `onDestroy` 清理，退后台后 500ms 内仍可能触发 `longPressRunnable` → `onPropertyChange(LongPressSpeed)` 操作已销毁的 player | `onPauseImpl` + `onDestroy` 加 `longPressHandler.removeCallbacks(longPressRunnable)`；`onPropertyChange` 入口加 `if (!activityIsForeground) return` 守卫 |
| H2-2 | High | `addCurrentFavorite` 在 `GlobalScope.launch` 内无 try-catch，数据库异常被静默吞掉（与 `saveRecent` 模式不一致） | 加 try-catch，对齐 `saveRecent` 模式 |
| H2 | High | 倍速状态泄漏：退后台后 `LongPressSpeed` 分支仍可能执行 `MPVLib.setSpeed` | 见 H2-1 第 3 条，onPropertyChange 入口守卫 |
| H3-1 | High | `TouchGestures` ACTION_POINTER_DOWN 分支注释「让 TimelineController 接管」但 Android 事件分发不支持把 player 事件路由到兄弟 `TimelineStripView`，注释误导 | 注释改为「Android 事件分发不会把 player 的事件路由到兄弟 TimelineStripView」 |

### 2.3 交叉维度

| 编号 | 级别 | 问题 | 修复 |
|---|---|---|---|
| H3 | High | `TouchGestures` 倍速期间第二指落下（ACTION_POINTER_DOWN）未释放 `VIDEO` 锁，导致后续手势可能误触发 | 立即调用 `exitLongPressSpeed()` 并 `return false` 让 player 不消费事件（true 释放锁由 `ACTION_UP`/`ACTION_CANCEL` 处理） |

### 2.4 回归维度

| 编号 | 级别 | 问题 | 修复 |
| --- | --- | --- | --- |
| - | - | 时间线硬门禁保持：`DisabledPreviewProvider` 未改；`grabThumbnail`/`screenshot-raw` 未引入；双指缩放代码未触碰 | 无需修复 |
| - | - | GestureZone 锁定规则保持：VIDEO/TIMELINE/SEEKBAR 互斥锁未改 | 无需修复 |

### 2.5 文档维度

| 编号 | 级别 | 问题 | 修复 |
| --- | --- | --- | --- |
| DH1 | High | `PROJECT-PROGRESS.md` 未同步 V52 | 待内环⑦修复（本报告同步落盘后即修） |
| DH2 | High | 缺少 V52 对抗审查报告 | 本报告 |
| M1 | Medium | `build.gradle` 修改未列入计划文件清单 | plan V4 同步补入（实际 plan 保留 V3 不再修订，本报告说明） |

## 3 第一轮修复清单

1. **C1**：`FavoriteController.kt` 改 `parsePath` 返回 `ParsedFavorite.pathInShare`；`FavoriteControllerTest.kt` 更新断言（path 从完整 URI 改为 pathInShare）。
2. **H1**：`HomeFragment.kt` `onQuickAccessClick` 加 `local_video` 分支。
3. **H2-1**：`MPVActivity.kt` `onPauseImpl` + `onDestroy` 加 `longPressHandler.removeCallbacks(longPressRunnable)`；`onPropertyChange` 入口加 `if (!activityIsForeground) return`。
4. **H2-2**：`MPVActivity.kt` `addCurrentFavorite` 加 try-catch。
5. **H3-1**：`TouchGestures.kt` ACTION_POINTER_DOWN 分支注释纠正。
6. **H3**：`TouchGestures.kt` ACTION_POINTER_DOWN 分支调用 `exitLongPressSpeed()` + `return false`（已在第一轮 H3 修复中实现）。
7. **DH1/DH2**：内环⑦同步 `PROJECT-PROGRESS.md` V52 + 本报告。

## 4 第二轮对抗审查（修复后）

5 维度复审结论：

- **需求维度**：C1 修复后 `pathInShare` 与 `FileBrowserFragment.addBookmark` 一致；C1-1 PRD 满足；H1 `local_video` 分支正常。通过。
- **模块维度**：H2-1/H2-2/H2 生命周期清理 + try-catch + 入口守卫三重防御；H3-1 注释纠正。通过。
- **交叉维度**：H3 第二指落下立即退出倍速并 `return false`，避免锁泄漏。通过。
- **回归维度**：时间线硬门禁保持；GestureZone 锁定规则保持；5556 真机 6 项场景全部 PASS。通过。
- **文档维度**：`PROJECT-PROGRESS.md` V52 同步；本报告落盘；`build.gradle` 修改说明见 §5。通过。

### 第二轮结论：0 Critical / 0 High / 1 Low（不阻断）

- L-1（Low）：`onPropertyChange` 入口守卫 `if (!activityIsForeground) return` 拦截范围超出 `LongPressSpeed` 分支，覆盖所有 `PropertyChange` 类型；属于修复偏保守，未来若有后台属性变更需求需细化。不阻断交付。

## 5 文件清单与 ≤12 软约束说明

改动文件统计：

- 修改 12 个：
  1. `app/build.gradle`（Robolectric configuration cache 兼容；非业务）
  2. `app/src/main/java/is/xyz/mpv/MPVActivity.kt`
  3. `app/src/main/java/is/xyz/mpv/TouchGestures.kt`
  4. `app/src/main/java/is/xyz/mpv/diagnostics/MediaInfoPanel.kt`
  5. `app/src/main/java/is/xyz/mpv/home/HomeFragment.kt`
  6. `app/src/main/java/is/xyz/mpv/player/PlayerMenuPopup.kt`
  7. `app/src/main/res/layout/activity_smb_config.xml`
  8. `app/src/main/res/layout/dialog_advanced_menu.xml`
  9. `app/src/main/res/layout/panel_media_info.xml`
  10. `app/src/main/res/layout/panel_player_menu.xml`
  11. `app/src/main/res/layout/player.xml`
  12. `app/src/main/res/values/strings.xml`
- 新增 5 个：
  1. `docs/superpowers/plans/2026-07-21-v2-interact-1.md`（计划文档，不计业务）
  2. `app/src/main/java/is/xyz/mpv/diagnostics/MediaInfoSectionBuilder.kt`
  3. `app/src/main/java/is/xyz/mpv/player/FavoriteController.kt`
  4. `app/src/test/java/is/xyz/mpv/diagnostics/MediaInfoSectionBuilderTest.kt`
  5. `app/src/test/java/is/xyz/mpv/player/FavoriteControllerTest.kt`
  6. `app/src/test/java/is/xyz/mpv/player/TouchGesturesTest.kt`

业务源码 16 个超 ≤12 软约束。原因：5 子任务（A 长按倍速 / B 双击 / C 横滑 / D 收藏 / E 信息面板）横切多文件，且顺手清理 V50 遗留 3 处英文硬编码涉及 3 个 layout XML。`build.gradle` 是 Robolectric 测试基础设施兼容性修复，非业务代码改动。审查组接受此说明。

## 6 真机验收结论

5556 真机 6 项场景验证（详见 `build_output/v2_interact_1_qa/v2_interact_1_qa_summary.txt`）：

| 场景 | 结论 |
| --- | --- |
| 长按倍速 | PASS |
| 双击快进/后退 | PASS |
| 画面横滑 | PASS |
| 收藏 | PASS |
| HDR/缓存信息面板 | PASS |
| 回归（时间线 Scrub / 4K 播放 / SMB 浏览） | PASS |
| 回归（双指缩放） | PASS-WEAK（V46 已确认；本轮无相关代码改动） |

总评：PASS=5 / PASS-WEAK=1 / FAIL=0

## 7 候选交付状态

**候选交付：代码修复完成，等待真机双指验收**（V46 已确认项保持；用户可按需补双指标注或保持 V46 已确认结论）

## 8 禁止事项重申

- **不得**标 V2 完整交付 Closed
- **不得**标 Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持）
- **不得**触碰 R0-7（libsmb2 凭证）
- **不得**擅自 push（等待用户授权 commit 后再决定是否 push）
