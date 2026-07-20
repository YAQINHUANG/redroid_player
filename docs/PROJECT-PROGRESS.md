# 项目进度事实源

**修订历史:**
- V39 (2026-07-20): **播放中单槽 lookahead seek R0-THUMB-FILL-PLAY-A**（未 commit；叠在 V38 上）。1× 播放自有静默暂停→最多 1 邻空槽 seek/grab→restore→恢复播放；`playLookaheadOwnedPause` 隔离 SEEK-B；冷却 2.5s；≥2× 跳过；播放路径单槽 upsert。全量单测+Debug APK 绿并装 5556；证据 `build_output/play_fill_qa/`（A playFill≥1 且 pausedFill=0；B 4× playFill=0；C 用户暂停仍有 idle；`PASS=True`）。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-playing-lookahead-seek-fill.md`、reviews。
- V38 (2026-07-20): **迷你条缩略图补图 R0-THUMB-FILL-MINI**（未 commit）。调度门禁 `detailVisible`→`filmstripVisible`（详情或迷你条非 GONE）；`closeDetail`/`onHostPauseChanged`/Idle 换桶与 SEEK-B 共用；保持 1:1、PERF-4X、缩放/MainGrab 红线。单测 RED→GREEN（含 MiniHost）；全量单测+Debug APK 绿并装 5556；证据 `build_output/mini_fill_qa/`（未开详情：`idle_play` 连续换桶；播放段 `pausedFill=0`；`PASS=True`）。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-mini-strip-thumbnail-fill.md`、reviews。
- V37 (2026-07-20): **胶片槽固定 1:1**（用户明确要求；未 commit）。取代 V36 源动态宽高比：`FilmstripSlotGeometry.contentAspect` 恒为 `1.0`；槽高=宽；迷你/详情条高 68/82dp（dimen 同源）；删除 `onVideoAspect` 与 video-params→条高 runtime 推送。全量单测+Debug APK 绿并装 5556；证据 `build_output/filmstrip_1x1_qa/`（miniH=136px/68dp，detailH=164px/82dp，派生槽 96×96=1:1；无 TimelineAspect 推送）。计划修订见 `docs/superpowers/plans/2026-07-20-timeline-filmstrip-source-aspect.md` V2。
- V36 (2026-07-20): **胶片槽随片源宽高比**（未 commit；已被 V37 取代）。`FilmstripSlotGeometry.contentAspect`（默认 16:9；clamp 9:21…21:9）；`TimelineController.onVideoAspect` 同源改迷你/详情条高；`MPVActivity` 在 duration/aspect·rotate 回调推送（禁止 onCreate 读 video-params）。单测 RED→GREEN；全量单测+Debug APK 绿并装 5556；横屏证据 `build_output/filmstrip_aspect_qa/`（logcat raw=1.777 miniH=47dp）；竖屏无设备样片、单测覆盖。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-filmstrip-source-aspect.md`、reviews。
- V35 (2026-07-19): **1× 播放 Idle 刷帧 + 槽内裁切修复**（未 commit）。根因：①Idle 只跟整秒 time-pos、750ms 节流导致外推游标下空槽；②JNI `grabThumbnail` 中心裁方；③9:16 竖槽+徽章压胶片。修复：外推换桶调度 Idle、换桶立即放行、JNI 保比例、槽改 16:9、徽章进标尺。契约重申：Idle/SEEK-B 均需 `detailVisible`（迷你条不补图）。5556：`build_output/idle_refresh_qa/` idle 连续多桶且 pausedFill=0。报告 `docs/superpowers/reviews/2026-07-19-timeline-playing-idle-refresh-and-clip-fix.md`。
- V34 (2026-07-19): **SEEK-B A/B/C 代理自测通过**（5556，用户确认可由代理主测）。证据 `build_output/seek_b_selftest/`：A idle×1+paused×7+restore HUD钉`0:09`；B 播放段 pausedFill×0；C `speed=4` 后暂停 idle×1+paused×7+restore HUD钉`1:00`；D=单测/注入覆盖（非真实双指）。未 commit。
- V33 (2026-07-19): Part A 已 commit **`00e90da`**（PERF-4X + pause-fill）。Part B 落地 **R0-THUMB-FILL-SEEK-B**：暂停详情对可见窗全部空槽串行 seek 填满（`MAX_PAUSED_VISIBLE_FILL_SLOTS=48`；仍 `visibleOnly`；保持 `frozenPlayheadT`）。单测+全量单测+Debug APK 绿并装 5556；证据 `build_output/seek_b_qa/`（idleFill×1 + pausedFill×7 + restore，HUD 钉 `0:09`）。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-paused-visible-window-seek-fill.md` 与 reviews。**R0-5** 评估为可 Closed（A+B+C 已齐，无新增 UI 屏债）。**R0-THUMB-FILL** 游标不跳证据已齐（SEEK-A+SEEK-B），待用户口头确认后 Closed。SEEK-B **未 commit**（Part B 禁再提交）。播放中后台 seek / 标尺缓存 / R0-7 / 暂缓 Scrub 仍后续。
- V32 (2026-07-19): 用户验收「现在可以了」：**4×→暂停后时间线补图**通过（PERF-4X + pause-fill hotfix）。**R0-TIMELINE-PERF-4X** 记 Closed（V23 已接受 4× 手感「算通过」；本轮关闭暂停补图阻断）。标尺帧缓存仍为可选后续债。未 commit。
- V31 (2026-07-19): 验收缺陷 hotfix：**4× 播放后再暂停须补图**。根因：pause 路径若 `host.isPaused()` 短暂滞后，仍按 `speed≥2` 跳过 Idle/邻槽。修复：`shouldSkipPlayingIdleFill` 仅 `playing && speed≥2`；`onHostPauseChanged(true)` 以 `treatAsPaused` 权威调度；Idle 失败仍尝试邻槽；Host `isPaused` live 空回退 `psc.pause`。单测 RED→GREEN；全量单测+Debug APK 绿并装 5556；证据 `build_output/perf_4x_pause_fill_qa/`（idleFill×1 + pausedFill×3 + restore）。审核见 `docs/superpowers/reviews/2026-07-19-timeline-4x-pause-fill-hotfix-adversarial-review.md`。未 commit。
- V30 (2026-07-19): 落地 **R0-TIMELINE-PERF-4X**：绘制始终 `visibleOnly`；播放中 Idle 成功改单槽 upsert（禁止完整 refreshSlots）；倍速 ≥2 跳过播放中 Idle；加固 `playbackSpeed`（double 空则 string/`psc.speed`）。单测+全量单测+Debug APK 绿并装 5556；证据 `build_output/perf_4x_qa/`。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-4x-playback-perf.md` 与 reviews。未 commit。
- V29 (2026-07-19): SEEK-A 验收缺陷 hotfix：**填槽期间 UI 游标冻结**（`frozenPlayheadT`，忽略临时 time-pos）；出图「4 张」澄清为 Idle 当前帧 1 + 相邻 seek ≤3（非 off-by-one）。单测 RED→GREEN；全量单测+Debug APK 绿并装 5556；真机证据 `build_output/seek_a_qa/`（logcat 1+3+restore，HUD 停在锚点）。对抗审核见 `docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-playhead-hotfix-adversarial-review.md`。未 commit。
- V28 (2026-07-19): 落地 **R0-THUMB-FILL-SEEK-A**（PausedAdjacentSeekFill）：仅暂停+详情时对播放头相邻最多 3 个可见空槽做有界 `seek→grab→cache→restore`；独立 `pausedAdjacentFillActive`；缩放/Scrub/播放中零调度。单测+Debug APK 绿并装 5556；真机目视待人工。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-paused-adjacent-seek-fill.md`。未 commit。
- V27 (2026-07-19): 用户验收「可以，先通过」：胶片 **9:16** 条高与播放区时间线不再像拉伸（fitCenter）。槽几何 / IdleCurrentFrameFill 目视项关闭；可见空槽后台 seek 填满仍为后续债。未 commit。
- V26 (2026-07-19): 验收缺陷：时间线槽/条按 **9:16**；播放区迷你条根因是 44dp 胶片带把槽高拉扁（非第二 stretch API）。`FilmstripSlotGeometry` 槽高=宽×16/9；迷你/详情共用 `slotContentRect`+fitCenter；条高 44→**105.33dp**、168→**119.33dp**（dimen 同源）。单测+Debug APK 绿并装 5556；未 commit。对抗审核见 `docs/superpowers/reviews/2026-07-19-filmstrip-9x16-adversarial-review.md`。
- V25 (2026-07-19): 验收缺陷修复：详情胶片默认槽宽 **72dp→48dp**（Strip/Controller/Planner 同步）；缩略图绘制与 `scaleToSlot` 改为 fitCenter/fitInside，保持宽高比禁止拉伸。单测+Debug APK 绿并装 5556；人工目视槽宽/比例待确认。计划修订见 RENDER-A V2。
- V24 (2026-07-19): 落地 IdleCurrentFrameFill：非缩放/非 Scrub 时用当前已解码帧（不 seek）填播放头 bucket 进 memory cache；缩放/Scrub 零调度。单测+Debug APK 绿；5556 真机缩略图目视待人工。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-thumbnail-fill-idle-current-frame.md`。
- V23 (2026-07-19): 用户验收：双指捏合/张开「比之前好多了」；1× 播放可接受，4× 时间线仍卡但用户确认「算通过」。R0-1/R0-2 记 Closed（附 4× 残留债）。启动缩略图填槽切片。
- V22 (2026-07-19): R0-5-C 设置/诊断视觉落地并通过对抗审核；R0-5 记 Partial（A+B+C）。下一切片建议缩略图填槽/解码（另开计划）。
- V21 (2026-07-19): 曾跳过 R0-1/R0-2 取证；后由用户补验收见 V23。
- V20 (2026-07-19): R0-1/R0-2 计划与计划对抗审核通过；Task1 外推钳制片长已落地。R0-1/R0-2 仍 Required，待 5556 真机取证（Task2）后方可关闭。
- V19 (2026-07-19): R0-5-B 提交入库；对抗审核见 `docs/superpowers/reviews/2026-07-19-r0-5b-adversarial-review.md`。下一切片进入 **R0-1/R0-2 真机深挖**（渲染切片已完成后）。
- V18 (2026-07-19): 实施 **R0-5-B**：播放器壳 `player_chrome_*` Token + 强调色改 V3.5 蓝；Surface 仍黑底。设计见 `docs/superpowers/specs/2026-07-19-r0-5b-player-chrome-design.md`。
- V17 (2026-07-19): R0-TIMELINE-RENDER-A 提交入库；下一切片 **R0-5-B**（播放器壳深色玻璃顶底栏）。缩略图解码 / Scrub / R0-7 仍不在本切片。
- V16 (2026-07-19): R0-5-A 已提交 `26afa0f`。启动 **R0-TIMELINE-RENDER-A**（胶片槽位几何对齐 + 深色玻璃色板）；计划见 `docs/superpowers/plans/2026-07-19-r0-timeline-render-filmstrip-geometry.md`。单测+Debug APK 已绿。缩略图解码 / Scrub / R0-5 播放器壳仍不在本切片。
- V15 (2026-07-19): R0-5-A 实施完成并装 5556：单测+Debug APK 通过；截图 `build_output/r05a_{home,drawer,folder_list,smb_config}.png`（不入库）。R0-5 记 Partial（浏览 A；播放器仍 Required）。提交待用户确认。
- V14 (2026-07-19): 启动 R0-5-A（文件浏览 UI Token + `AppTheme.Browser`）；R0-1/R0-2 标注为时间线渲染后深挖，不阻断本切片。设计冻结见 `docs/superpowers/specs/2026-07-19-r0-5a-browser-ui-tokens-design.md`。
- V1 (2026-07-18): 重新建立项目基线、仓库边界、设备角色、当前阻断项和后续阶段入口，替代依赖对话历史的进度判断。
- V2 (2026-07-18): 记录独立 libsmb2 仓未跟踪测试文件含硬编码 SMB 凭证，新增安全阻断项并明确不纳入项目提交。
- V3 (2026-07-18): 修复缩放热路径逐帧重绑和合拢缩放过慢问题，新增两个回归测试；真机双指验收仍待完成。
- V4 (2026-07-18): 双指缩放改为依据 ScaleGestureDetector 时间增量计算间距速度，并按速度线性更新密度，替代按间距倍率缩放。
- V5 (2026-07-18): 降低速度缩放增益并增加中等速度回归测试；系统 Back 与 NAS 浏览器页面返回统一为上级目录优先的状态机。
- V6 (2026-07-18): 将缩放密度更新改为速度驱动的对数比例变化，消除低密度收缩时绝对增量导致的可见范围跳变。
- V7 (2026-07-18): 缩放手势改为每显示帧消费最新速度样本，避免多个触控事件在一帧内累积导致收缩跳变，并补充帧协调回归测试。
- V8 (2026-07-18): 审计确认播放/拖动热路径默认逐帧 `refreshSlotsFromCacheOnly`（含 SHA-256），以及预览 seek 仅依赖 `PLAYBACK_RESTART` 可能长时间卡住；进入根因热修，见 `docs/superpowers/plans/2026-07-18-timeline-perf-rootcause-hotfix.md`。未提交代码前不关闭 R0-1/R0-2。
- V9 (2026-07-18): 开发 Agent 已落地 H1/H2 最小修复（播放/拖动禁止逐帧槽位刷新；预览 seek 1.5s 超时释放），全量单测与 Debug APK 构建通过并安装至 5556；真实双指/4K SMB 验收与提交仍归主项目管理 Agent。
- V10 (2026-07-18): 用户确认时间线拖动预览卡顿暂缓；本轮优先正常播放连续刷新与双指缩放流畅，拖动 seek/预览留待后续切片。
- V11 (2026-07-18): 缩放改回指尖间距位移线性映射（灵敏度 6，帧内累加 delta）；播放忽略整秒 `time-pos` 并用墙钟外推游标。单测与 Debug APK 已装 5556；真实双指/手感仍待人工验收，未关闭 R0-1/R0-2。
- V12 (2026-07-18): 关闭 R0-3：生产代码删除 `MainGrabThumbnailProvider`；Scrub 仅用主 Surface + `DisabledPreviewProvider`；新增 classpath 回归测试。
- V13 (2026-07-18): 关闭 R0-4：设计/计划正文与代码对齐为 `absolute+exact` + `DisabledPreviewProvider`；消除 keyframe seek 表述漂移。

## 产品目标

在 Redroid x86_64 上提供播放器、SMB 文件管理和剪辑式固定中线时间线；重点是 4K SMB 播放稳定、时间线拖动实时预览和双指缩放流畅。

## 当前基线

| 项目 | 当前事实 |
|---|---|
| 根仓提交（当前开发基线） | `f14b607`（SEEK-B/Idle/1:1 等已入库）；其上未入库：V38 迷你条 + V39 播放 lookahead |
| Android 源码位置 | `github/mpv-android/`，由根仓管理 |
| 旧时间线基线 | `github/mpv-android/.git.bak.nested` 中的 `76433a1`，其父链含 `b6b80cb` |
| 构建 | 2026-07-18 执行 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` 成功 |
| 参考机 | `192.168.192.159:5555`，只读，不得改动 |
| 新机 | `192.168.192.159:5556`，当前包 `versionCode=8046` |
| UI 参考 | `docs/design/ui-prototype-v3.html` |

## 已确认完成但仍需保持回归

- mpv-android 作为播放器底座，SMB 访问和 4K 媒体播放路径已存在于当前源码。
- 时间线核心类、测试、`MPVActivity` 接线和 `player.xml` 均未在仓库迁移中丢失。
- 时间线 Scrub 当前使用 `absolute+exact`，并由 `MPV_EVENT_PLAYBACK_RESTART` 处理预览 in-flight 完成。
- 普通播放页面存在稀疏时间刻度，详情时间线为底部面板。

## 当前阻断项

| 编号 | 级别 | 事实 | 退出条件 |
|---|---|---|---|
| R0-1 | Closed（用户验收） | 1× 播放时间线可接受；4× 曾残留卡顿，已由 PERF-4X 处理。 | 禁止用降帧伪装；保持 ≥2× 跳过播放中 Idle 与 visibleOnly 绘制回归。 |
| R0-TIMELINE-PERF-4X | Closed（用户验收） | V30 性能项 + V31 暂停补图；用户确认 4×→暂停补图「现在可以了」（V32）；4× 手感此前「算通过」（V23）。代码：`shouldSkipPlayingIdleFill` 仅 playing∧speed≥2；pause 以 `treatAsPaused` 调度 Idle/SEEK-A。 | 保持回归；标尺帧缓存为可选后续债。 |
| R0-2 | Closed（用户验收） | 真实双指捏合/张开手感「比之前好多了」，用户确认通过。 | 保持 deltaSpan 线性与灵敏度回归。 |
| R0-3 | Closed | 生产代码已删除 `MainGrabThumbnailProvider`；`app/src/main` 无命中；classpath 回归测试通过。 | 保持回归：不得再引入 keyframes+grabThumbnail 时间线预览路径。 |
| R0-4 | Closed | 设计/计划已与代码对齐：Scrub 为 `absolute+exact`；预览为 `DisabledPreviewProvider` + 主 Surface；keyframes 表述已清除。 | 后续改 seek/Provider 时须同步修订历史，不得再写回 keyframes 预览。 |
| R0-5 | Closed（评估） | 浏览 A + 播放器壳 B + 设置/诊断 C 已齐；无新增 UI 屏债（V33 评估）。 | 保持 Token/主题回归；新屏另开切片。 |
| R0-THUMB-FILL | Partial → Ready | Idle+SEEK-A 游标冻结已验收；**SEEK-B** 暂停全可见窗；V35 Idle 刷帧/裁切；**V37 1:1**；**V38 迷你条**；**V39 播放中单槽 lookahead**（全窗播放中填满仍非目标）。5556：`seek_b_selftest/` + `idle_refresh_qa/` + `filmstrip_1x1_qa/` + `mini_fill_qa/` + `play_fill_qa/`。 | 用户确认后可 Closed；全窗播放中 seek / 标尺缓存仍后续债。 |
| R0-6 | Low | `local.properties` 的 `sdk.dir` 无效，构建依赖环境变量。 | 在不提交机器私有路径的前提下补可复现构建说明。 |
| R0-7 | Critical | 独立 `github/libsmb2` 仓的未跟踪测试程序含硬编码 SMB 凭证。 | 轮换凭证；删除或改为运行时注入；完成安全复审后方可单独提交。 |

## 当前阶段与下一切片

R0-1/R0-2 / PERF-4X / R0-5（评估）已关闭。HEAD `f14b607` 已含 SEEK-B/Idle/1:1。工作区未入库：**V38 迷你条** + **V39 播放 lookahead**（及计划/reviews/进度）。R0-THUMB-FILL 待用户确认后 Closed。R0-7 仍禁止擅自触碰。

下一开发切片建议：

1. **本堆叠收尾**：用户确认后一并 commit V38+V39（及进度/计划/reviews）；口头确认迷你条有图 + 1× 邻槽 lookahead 可接受闪帧 → 评估 Closed R0-THUMB-FILL。
2. **其后**：全窗播放中 seek（更高风险）或标尺绘制缓存；暂缓 Scrub。
3. **勿并行**：R0-7 libsmb2 凭证须单独授权。

## 证据与审计

- 当前详细审计：`docs/superpowers/reviews/2026-07-18-project-status-audit.md`
- 4× 播放性能计划/实现审核：`docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-adversarial-review.md`
- 4× 暂停补图 hotfix 审核：`docs/superpowers/reviews/2026-07-19-timeline-4x-pause-fill-hotfix-adversarial-review.md`
- 4× 真机证据（不入库）：`build_output/perf_4x_qa/`；暂停补图：`build_output/perf_4x_pause_fill_qa/`
- 暂停相邻 seek 填满计划审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-plan-adversarial-review.md`
- 暂停相邻 seek 填满实现审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-adversarial-review.md`
- SEEK-A 游标冻结 hotfix 审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-playhead-hotfix-adversarial-review.md`
- SEEK-A 真机证据（不入库）：`build_output/seek_a_qa/`
- SEEK-B 计划/实现审核：`docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-adversarial-review.md`
- SEEK-B 真机证据（不入库）：`build_output/seek_b_qa/`；代理自测 A/B/C：`build_output/seek_b_selftest/`
- 1× Idle 刷帧 + 裁切修复报告：`docs/superpowers/reviews/2026-07-19-timeline-playing-idle-refresh-and-clip-fix.md`；证据 `build_output/idle_refresh_qa/`
- 胶片随片源比例计划/实现审核（V36，已被 V37 固定 1:1 取代）：`docs/superpowers/reviews/2026-07-20-timeline-filmstrip-source-aspect-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-filmstrip-source-aspect-adversarial-review.md`；旧证据 `build_output/filmstrip_aspect_qa/`；1:1 证据见 `build_output/filmstrip_1x1_qa/`
- 迷你条补图计划/实现审核：`docs/superpowers/reviews/2026-07-20-timeline-mini-strip-thumbnail-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-mini-strip-thumbnail-fill-adversarial-review.md`；证据 `build_output/mini_fill_qa/`
- 播放中 lookahead 计划/实现审核：`docs/superpowers/reviews/2026-07-20-timeline-playing-lookahead-seek-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-playing-lookahead-seek-fill-adversarial-review.md`；证据 `build_output/play_fill_qa/`
- 胶片槽宽/比例 V25 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-slot-fit-adversarial-review.md`
- 胶片 9:16 / 条高 V26 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-9x16-adversarial-review.md`（V35→16:9；V36 动态；**V37 起固定 1:1**）
- 时间线设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`
- 时间线计划：`docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md`
- 通用工作流：`docs/agent-workflow/PHASE-WORKFLOW.md`

## 真实设备门禁

新机必须完成：应用冷启动、SMB 4K 播放、时间线拖动、详情时间线、连续真实双指放大/缩小、松手恢复播放。无法完成真实双指时必须写“未通过/待人工验证”，不能写“真机通过”。
