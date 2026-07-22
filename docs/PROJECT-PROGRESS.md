# 项目进度事实源

**修订历史:**
- V55 (2026-07-22): **切片 `R0-8` 启用 VAAPI 硬解内环⑦真机验收全部 PASS（待用户授权 commit；不 push）**。修复 V54 的 Critical Blocker（4K HEVC Main 10 长媒退化为软解）。**三证据采集 PASS**：证据1 logcat `[vd:info] Using hardware decoding (vaapi-copy)` + `[vaapi:v] Initialized VAAPI: version 1.22` + `va_openDriver() returns 0`；证据2 截图 45KB 有内容；证据3 GPU 频率 700MHz（≥700MHz）；CPU 占用 88% vs 软解 180% 下降 51%（≥40% 达标）。**HUD fallback 三模式验证 PASS + Critical Bug 修复**：VAAPI_COPY 模式 HUD 显示 `VAAPI-copy → vaapi-copy` 无 fallback；SOFTWARE 模式 HUD 显示 `软件解码 → no` 无 fallback；AUTO 模式 HUD 显示 `自动 → vaapi-copy` 无 fallback。真机验收中发现 Critical Bug：`DecodeModePanel.applyMode` 直接用 `mode.hwdec` 缺 ABI 检测，导致 x86_64 设备上从其他模式切回 AUTO 时设置 `mediacodec,mediacodec-copy` 而非 `vaapi-copy,vaapi,mediacodec,mediacodec-copy`，VAAPI 优先逻辑失效。修复：`DecodeMode.kt` 新增 `effectiveHwdec()` 方法统一 ABI 检测，`MPVView.kt:34` + `DecodeModePanel.kt:76` 共用；新增 `DecodeModeEffectiveHwdecTest` 3 个 Robolectric 测试（x86_64/arm64/非 AUTO）。**30min 稳定性回归 PASS**：0 崩溃/ANR/OOM，0 EOF 提前，0 解码失败，VAAPI 全程保持（GPU 700MHz），CPU 80-104% vs 软解 180% 下降 42-55%，内存 371→396MB 增长 6.6%（<10%），HUD 全程显示 vaapi-copy 无 fallback。**构建细节**：WSL 构建环境已清理，本次从旧 APK 提取 17 个 native .so 到 `app/src/main/jniLibs/x86_64/` 后用 Windows Gradle 重建 APK（39.45MB）；修复了 WSL 克隆缺 UI 重构问题（rsync 主仓 `app/` 同步 V3.5 浅暖蓝主题 + V52 交互）。**改动文件**：`DecodeMode.kt`（新增 effectiveHwdec）、`MPVView.kt`（改用 effectiveHwdec）、`DecodeModePanel.kt`（改用 effectiveHwdec）、`DecodeModeEffectiveHwdecTest.kt`（新增 3 测试）、计划 V5、PROJECT-PROGRESS V55。**对 V54 的影响**：V54 的硬解 FAIL Critical Blocker 已解除，V2 完整交付的硬解保持项可标 PASS；V2-INTERACT-1 场景 5/6.3 硬解验收结论可复核确认（原 hevc_mediacodec 现应改为 vaapi-copy）。计划 `docs/superpowers/plans/2026-07-22-r0-8-vaapi-harddec.md` V5；证据 `build_output/r0_8_qa/`（three_evidence + hud_fallback + stability_30min，不入库 git）。5555 未被改动 ✓；libsmb2 仓未触碰 ✓。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持；SMB 断线恢复客户端侧模拟保持）。R0-7 仍 Critical 开放。等待用户授权 commit、不 push。
- V54 (2026-07-22): **切片 `V2-PERF-ACCEPT` 测试验收完成（待用户授权 commit；不 push）**。本切片是测试验收切片，非功能开发切片；0 业务源码改动。内环 ①→⑦ 全通过：清理工作区 → 计划 V4 落盘 + 2 轮对抗审查 → 执行 42GB 4K REMUX 30min 稳定性 + SMB 断线恢复 6 场景（A/B/C/D/E/F）→ QA summary 主报告 → search subagent 5 维度对抗审查（0C/1H/8M/2L；H-1 场景 B 降级 PARTIAL 已修复；8 Medium 全部记入已知偏差说明）→ 同步文档。**主线 1（30min 稳定性）PASS-WEAK**：无崩溃/缓存稳定/SMB 连接稳定/时间线功能无回归 4 项 PASS，丢帧率 UNVERIFIABLE，硬解保持项 **FAIL（Critical Blocker）**。**主线 2（SMB 断线恢复）**：5/6 完整 + 1/6 部分（B 浏览会话超时核心目标 UNVERIFIABLE）+ 1/6 复用（D）；全部客户端侧模拟标 PASS-WEAK；SMB 错误码映射 PARTIAL（播放 stream 路径无 CODE 前缀符合代码事实，browse session 路径未覆盖）。**V2 完整交付判定：不可标 Closed**（硬解 FAIL Critical Blocker + 100GB 媒体偏差 47.5% + SMB 全部客户端侧模拟）。**Critical Blocker 根因**：`mpv.sh:24` 显式 `-Dvaapi=disabled -Dvaapi-drm=disabled`（注释过时，与容器实际有 `/dev/dri/renderD128` + `libva.so.2` + Intel i3-12100T iGPU 矛盾），`patch_vaapi_drm.py` / `patch_main_cpp.py` 两份 VAAPI patch 脚本存在但无 build 脚本调用，`DecodeMode.kt` 枚举无 VAAPI 项；修复需构建脚本 + native 重编译 + Kotlin DecodeMode 三层联动。**对 V2-INTERACT-1 切片硬解验收结论的影响**：V2-INTERACT-1 场景 5/6.3 曾验收 `hevc_mediacodec` 硬解 + bt.709 + 162.1Mbps PASS，本切片发现 4K HEVC Main 10 长媒在当前构建下退化为软解，原结论需复核（可能仅针对短媒体/不同 profile 有效），建议 R0-8 切片重跑。**下一切片建议 R0-8「启用 VAAPI 硬解（x86_64 Redroid）」**：Layer 1 构建（`mpv.sh` 改 `-Dvaapi=enabled -Dvaapi-drm=enabled` + 调用两份 patch 脚本 + WSL 装 `libva-dev`/`libva-drm-dev` + 打包 `iHD_drv_video.so`）；Layer 2 Kotlin（`DecodeMode` 新增 `VAAPI`/`VAAPI_COPY`；`AUTO` 按 ABI 分流；新增 zh-rCN 字符串）；Layer 3 验证（WSL 重构 libmpv + APK；真机验证 `hwdec-current=vaapi-copy`；重跑本切片 100GB 30min + V2-INTERACT-1 硬解验收场景）。计划 `docs/superpowers/plans/2026-07-22-v2-perf-accept.md` V4；对抗审查 `docs/superpowers/reviews/2026-07-22-v2-perf-accept-adversarial-review.md` V1（PASS-WARN，0C/0 未修复 H/8M/2L）；QA 总结 + 证据 `build_output/v2_perf_accept_qa/`（100gb_30min + smb_disconnect/A~F 共 8 个子目录约 50+ 证据文件，不入库 git）。5555 未被改动 ✓；libsmb2 仓未触碰 ✓；所有 logcat 均仅 `pass_len=11` 无明文密码 ✓。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed。R0-7 仍 Critical 开放。等待用户授权 commit、不 push。
- V53 (2026-07-21): **外环 1+2+3 V52 切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High）。同步实际 `HEAD=3dd4741`（V52 切片 commit；功能父 `975f77b` V49 文档关），纠正 V52 修订条目「未 commit / 等待用户授权 commit」与实际已 commit 的漂移；同步「当前基线」表 HEAD 字段（`975f77b` → `3dd4741`）与「当前阶段与下一切片」首行。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。V52 五项 PRD V2 衍生交互（长按倍速 / 双击快进后退 / 画面横滑 / 收藏 / HDR/缓存信息面板）全部落地验证通过；V50 轻微跑偏消除（PRD V2 衍生交互补齐）。审查发现 6 Low（注释/描述错位，不阻断）：L-2 `MPVActivity.kt:2487/2499` 注释 H1↔H3 标号错位；L-3 V52 修订条目「GestureZone 锁定规则」描述错位（实际由 `timelineGestureLock` + `MpvCommandGate` 串行化）；L-4 倍速硬门禁注释措辞偏强；L-5 文件数 5 vs 6 不一致；L-6 `BackgroundPlaybackService.grabThumbnail` 不受 H2 守卫覆盖（当前无副作用）；L-1 沿用 `activityIsForeground` 入口守卫超范围（保守修复）。UI 漂移：`values-zh-rCN/strings.xml` 缺 17 个 V52 新增 key（运行时因默认 values 已简体中文不致英文外溢，双语同步流程漂移）；`player.xml:228-293` 与 `view_timeline_detail.xml` 重复定义仍存在（V50 遗留，V52 未触及）。建议下一切片 `V2-PERF-ACCEPT`（100GB 4K 30 分钟稳定性 + SMB 断线恢复测试矩阵，PRD §性能目标 + §验收原则硬性验收）或 `R0-7`（libsmb2 凭证，需用户授权）。审查报告 `docs/superpowers/reviews/2026-07-21-v52-cross-slice-adversarial-review.md`。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持；100GB/SMB 断线恢复未验收）。R0-7 仍 Critical 开放。用户授权 commit、不 push。
- V52 (2026-07-21): **切片 `V2-INTERACT-1` 开发侧完成（已 commit `3dd4741`）**。PRD V2 第 55 行衍生交互 5 项全部落地：长按倍速（默认 2×，松手恢复）/ 双击快进后退（左 -10s / 右 +10s）/ 画面横滑（GestureZone 锁定规则）/ 收藏（pathInShare 存储 + 首页快速访问持久化）/ HDR/缓存信息面板（MediaInfoSectionBuilder 三段：基础/HDR色彩/播放）。内环①→⑥ 全通过：基线 BUILD SUCCESSFUL → 计划 V3 落盘 + 对抗审查 → 多 Subagent 并行 TDD → 全量 262 单测绿 + assembleDefaultDebug 绿 → 5 维度对抗审查第一轮发现 2 Critical + 8 High 全部修复 → 第二轮 0 Critical / 0 High 通过。顺手清理 V50 遗留 3 处英文硬编码（`player.xml:109` 1.0× → `@string/speed_chip_default`；`activity_smb_config.xml:80` 445 → `@string/smb_port_default`；`dialog_advanced_menu.xml` 序号 → `@string/advanced_menu_label_1/2/3`）。5556 真机 6 项场景验证：长按倍速/双击快进后退/画面横滑/收藏/HDR信息面板/回归全部 PASS，双指缩放保持 V46 弱旁证（本轮无相关代码改动）。改动文件 12 修改 + 5 新增（含 1 计划文档；业务源码 16 个，超 ≤12 软约束，主因 5 子任务横切多文件，已在对抗审查报告说明）。C1 Critical 修复：`FavoriteController` 改为存储 pathInShare（与 `FileBrowserFragment.addBookmark` 一致），避免 `HomeFragment.onQuickAccessClick` 双重前缀 URI 损坏。H1/H2/H3 修复：`HomeFragment` 加 `local_video` 分支；`MPVActivity` 生命周期清理 `longPressHandler` + `addCurrentFavorite` try-catch + 入口守卫；`TouchGestures` 注释纠正。`build.gradle` 修 Robolectric 锁文件 configuration cache 兼容。计划 `docs/superpowers/plans/2026-07-21-v2-interact-1.md` V3；对抗审查 `docs/superpowers/reviews/2026-07-21-v2-interact-1-adversarial-review.md`；真机证据 `build_output/v2_interact_1_qa/`。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持）。**不得**触碰 R0-7（libsmb2 凭证）。R0-7 仍 Critical 开放。等待用户授权 commit、不 push。
- V51 (2026-07-20): **文档对齐更新**（用户授权「有问题的文档要对齐更新」）。AGENTS.md V3 修正「黑底紫色未获视觉验收」过期描述为「V3.5 浅暖蓝已落地」（R0-5-A/B/C 已入库，`ui_acc=#185FA5`、`ui_acc2=#85B7EB`，三套隔离主题 `AppTheme` / `AppTheme.Browser` / `AppTheme.Preference`）；`docs/superpowers/reviews/2026-07-20-timeline-baseline-adversarial-review.md` V2 修正 §4 「黑底紫主题仍未获视觉验收」事实错误；`docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md` 同步标注 AGENTS.md 已更新。零业务 diff；不 push。
- V50 (2026-07-20): **外环 1+2+3 跨切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High）。同步实际 `HEAD=975f77b`（V49 文档关 commit；功能父 `b5d2b9c` Task A→D），纠正 V49 修订条目未同步顶层 HEAD 字段导致的漂移。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。新增建议下一切片 `V2-INTERACT-1`（PRD V2 衍生交互：长按倍速 / 双击快进后退 / 画面横滑 / 收藏 + HDR/缓存信息面板）。R0-7（libsmb2 凭证）仍 Critical 开放，需用户授权另开切片。审查报告 `docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md`。**不得**标时间线完整交付 / Task E 全契约 Closed。用户授权 commit、不 push。
- V49 (2026-07-20): **切片 `R0-TL-PLAYING-STRIP-UX` 分支 A 文档关**（用户确认播放中迷你条+详情条空槽观感「可以」/可接受）。**仅**关闭「播放中空槽观感」子债；零业务 diff；PLAY-ZERO 保持。**不得**整项关闭 R0-THUMB-FILL / 时间线完整交付 / Task E 4.1–4.4 Closed；A/D 弱旁证保持。用户授权 commit、不 push。计划/验收：`docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` V3；用户结论 `2026-07-20-r0-tl-playing-strip-ux-task1-user-verdict.md` V2；实现对抗审查 N/A `2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`。
- V48 (2026-07-20): **外环 1/内环⑥ 基线对抗审查通过**（0 Critical / 0 High）。审查 `docs/superpowers/reviews/2026-07-20-timeline-baseline-adversarial-review.md`。同步 HEAD=`b5d2b9c`；纠正 R0-THUMB-FILL「PLAY-A 未 commit」残留；裁定 PLAY-A 停播 UX 已由选项 A（`R0-TL-PLAY-ZERO`）代码关闭，开放债改为播放中空槽观感（禁止复活 owned-pause）。全量单测+Debug APK 复跑绿；纯文档无装机。**不得**标时间线完整交付 / E 全契约 Closed。用户授权 commit、不 push。下一切片建议 `R0-TL-PLAYING-STRIP-UX`。
- V47 (2026-07-20): **用户确认 5556 拖动时间线可用**（Task B / §4.2 目视关）。**B+C 主要硬门禁已齐**（双指 C 已于 V46 确认）。A 播放零副作用、D 安全补图仍为**弱旁证**（logcat 倾向满足，缺目视/post-gesture）；`B_scrub/` 正式 logcat **可选补采**。**不得**标时间线完整交付 Closed / Task E 全契约 Closed（A/D 弱旁证 + E 内环⑥待做）。用户授权 commit、不 push。
- V46 (2026-07-20): **文档同步 + 用户授权 commit**。A–D 开发侧与对抗审查已通过；灵敏/死区补丁对抗审查有条件通过。**用户当场确认 5556 双指缩放可用**（Task C 手感/R0-2 手感维度可关）；**B 拖动 15s 仍无正式采证**，保持 Required。**不得**标时间线完整交付 Closed / Task E Closed。用户明确要求 commit、不 push。
- V45 (2026-07-20): **Task E `R0-TL-DEVICE-GATE` 开发 Agent 执行（未 commit）**。全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL；5556 install Success（`versionCode=8046`）；已用 `timeline_4k_smb_100s.mp4` 打开 `MPVActivity` 并采 A 弱旁证（32s 无 fill 字符串）、D 弱旁证（pause 成功）；**B 拖动 15s / C 真实双指 / 完整契约 4.1–4.4 未 Closed**。证据 `build_output/timeline_recovery_qa/`（E_full、A_play_zero、D_thumb_safe；B/C 仍缺人工）。A/B/C/D 对抗审查均已通过；E **开发侧 Step 1 完成**、Step 2 部分、**未过内环⑥**、**不得**标整体交付 Closed。自检 `docs/superpowers/reviews/2026-07-20-r0-tl-device-gate-dev-selfcheck.md`。
- V44 (2026-07-20): **Task D `R0-TL-THUMB-SAFE` 开发落地（未 commit）**。独占 `canFillThumbnails()`（≡ §3.0）；Idle/SEEK-B 入口与松手路径统一门禁；RED→GREEN `TimelineThumbSafeFillGateTest`；全量 `:app:testDefaultDebugUnitTest` BUILD SUCCESSFUL。A/B/C 对抗审查已通过；D **开发完成**、**未过内环⑥**、未装真机。**不得**标 D Closed / 时间线完整交付。下一动作：D 对抗审查 →（通过后）Task E。未开 E 大改。
- V43 (2026-07-20): **Task C `R0-TL-ZOOM-VELOCITY` C3 开发侧收尾（未 commit）**。C1+C2a+C2b 已在工作区；C3 全量单测+Debug APK 绿并装 5556；`build_output/timeline_recovery_qa/C_zoom/` 仅安装基线，**未做** 1× 4K SMB 真实双指门禁。A/B 对抗审查已通过；C **开发完成**、**真机未过**、**未过内环⑥**。**不得**标 C Closed / R0-2 手感 Closed。下一动作：C 对抗审查 → Task D。
- V42 (2026-07-20): **Task B `R0-TL-SCRUB-SURFACE` 开发落地（未 commit）**。在 A 工作区上：锁定回归（Scrub 零 grab、`PREVIEW_INTERVAL_MS=500`）；可证伪 RED→GREEN：`failExactSeek` 恢复 `wasPlaying` + §3.0 仅仍暂停才 Idle fill；`confirmExactSeek` 同步门禁。全量单测+Debug APK 绿并装 5556；`B_scrub/` 仅安装基线，**未做** 4K SMB 拖动 15s 真机门禁。A 对抗审查已通过；B 未过⑥。**不得**标 B/时间线 Closed。下一动作：B 对抗审查 →（通过后）Task C。
- V41 (2026-07-20): **Task A `R0-TL-PLAY-ZERO` 开发落地（未 commit）**。计划复审 V2 已通过；工作区拆除 PLAY-A lookahead（`maybeSchedulePlayingLookaheadFill` 永久 no-op + 删除 owned pause/cooldown）；Idle `!paused → shouldGrab=false`；引入 `TimelineInteractionPhase` 骨架；回归 `TimelinePlayingPathZeroSideEffectTest` + 翻转 Lookahead/Idle/Perf 测试。全量单测+Debug APK 绿。**未做** A 真机 5556 证据、未过内环⑥对抗审查、未宣称时间线完整交付。下一动作：A 对抗审查 → Task B（共享 `TimelineController` 串行）。
- V40 (2026-07-20): **外环 2 最小同步（计划待复审 / 禁止编码）**。`git rev-parse HEAD`=`2be5cc9`（V38 迷你条 + V39 PLAY-A lookahead 已入库，纠正此前「未 commit」表述）。新计划 `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` **V2** 回应计划对抗审查并关闭 C1/R1–R6；**PLAY-A 播放中 lookahead 契约将被该计划取代**（复审通过前不得编码）。R0-2 手感维度按该计划重开（速度线性缩放）。完整功能真机验收未做，不得标 Closed。状态：**计划待复审 / 禁止进入内环④**。
- V39 (2026-07-20): **播放中单槽 lookahead seek R0-THUMB-FILL-PLAY-A**（已随 `2be5cc9` 入库；契约将被 V40 新计划取代）。1× 播放自有静默暂停→最多 1 邻空槽 seek/grab→restore→恢复播放；`playLookaheadOwnedPause` 隔离 SEEK-B；冷却 2.5s；≥2× 跳过；播放路径单槽 upsert。全量单测+Debug APK 绿并装 5556；证据 `build_output/play_fill_qa/`（A playFill≥1 且 pausedFill=0；B 4× playFill=0；C 用户暂停仍有 idle；`PASS=True`）。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-playing-lookahead-seek-fill.md`、reviews。
- V38 (2026-07-20): **迷你条缩略图补图 R0-THUMB-FILL-MINI**（已随 `2be5cc9` 入库）。调度门禁 `detailVisible`→`filmstripVisible`（详情或迷你条非 GONE）；`closeDetail`/`onHostPauseChanged`/Idle 换桶与 SEEK-B 共用；保持 1:1、PERF-4X、缩放/MainGrab 红线。单测 RED→GREEN（含 MiniHost）；全量单测+Debug APK 绿并装 5556；证据 `build_output/mini_fill_qa/`（未开详情：`idle_play` 连续换桶；播放段 `pausedFill=0`；`PASS=True`）。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-mini-strip-thumbnail-fill.md`、reviews。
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
| 根仓提交（当前开发基线） | **`af0ff1f`**（V53 文档同步 commit，零业务 diff；V54 文档更新待 commit）；功能父 `3dd4741`（V52 切片 V2-INTERACT-1 commit）；更早 `975f77b` V49 文档关；`b5d2b9c` Task A→D；`2be5cc9` 迷你条+历史 PLAY-A |
| Android 源码位置 | `github/mpv-android/`，由根仓管理 |
| 旧时间线基线 | `github/mpv-android/.git.bak.nested` 中的 `76433a1`，其父链含 `b6b80cb` |
| 构建 | 2026-07-21 V53 复跑：`:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE） |
| 参考机 | `192.168.192.159:5555`，只读，不得改动 |
| 新机 | `192.168.192.159:5556`，当前包 `versionCode=8046`；**B 拖动 + C 双指用户确认通过**；A 弱旁证；D 弱旁证；B/C logcat 可选补采 |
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
| R0-2 | **手感维度 Closed（用户验收）** | V23 曾验收 deltaSpan；计划改速度线性模型后重开；**2026-07-20 用户确认 5556 双指缩放可用**（含灵敏/死区补丁后）。 | 保持速度模型 + 自管 span 回归；生产热路径不得再依赖 deltaSpan。Task C logcat 证据仍可选补采。 |
| R0-3 | Closed | 生产代码已删除 `MainGrabThumbnailProvider`；`app/src/main` 无命中；classpath 回归测试通过。 | 保持回归：不得再引入 keyframes+grabThumbnail 时间线预览路径。 |
| R0-4 | Closed | 设计/计划已与代码对齐：Scrub 为 `absolute+exact`；预览为 `DisabledPreviewProvider` + 主 Surface；keyframes 表述已清除。 | 后续改 seek/Provider 时须同步修订历史，不得再写回 keyframes 预览。 |
| R0-5 | Closed（评估） | 浏览 A + 播放器壳 B + 设置/诊断 C 已齐；无新增 UI 屏债（V33 评估）。 | 保持 Token/主题回归；新屏另开切片。 |
| R0-THUMB-FILL | Partial | Idle+SEEK-A 游标冻结已验收；**SEEK-B**；迷你条 `filmstripVisible` 保留；**PLAY-A 已随 `d7a82a1` 按选项 A（PLAY-ZERO）废止**（A 真机仍弱旁证）。**播放中空槽观感**子债已于 V49 用户确认 Closed（分支 A 零业务 diff）；整项仍 Partial（标尺帧缓存等后续债）。 | 禁止复活播放中 owned-pause SEEK；标尺缓存为后续债；**不得**因 V49 标整项 Closed 或时间线完整交付 Closed。 |
| R0-6 | Low | `local.properties` 的 `sdk.dir` 无效，构建依赖环境变量。 | 在不提交机器私有路径的前提下补可复现构建说明。 |
| R0-7 | Critical | 独立 `github/libsmb2` 仓的未跟踪测试程序含硬编码 SMB 凭证。 | 轮换凭证；删除或改为运行时注入；完成安全复审后方可单独提交。 |

## 当前阶段与下一切片

HEAD=`af0ff1f`（V53 文档同步 commit，零业务 diff；V54 文档更新待 commit）；功能父 `3dd4741`（V52 切片 V2-INTERACT-1 commit）；**未 push**）。A/B/C/D 切片对抗审查 + V48 基线总对抗审查 + V50 跨切片四维对抗审查 + V53 V52 切片四维对抗审查 + V54 V2-PERF-ACCEPT 切片对抗审查均已通过。V52 五项 PRD V2 衍生交互（长按倍速 / 双击快进后退 / 画面横滑 / 收藏 / HDR/缓存信息面板）全部落地验证通过。V54 V2-PERF-ACCEPT 测试验收切片完成（42GB 4K REMUX 30min 稳定性 PASS-WEAK + SMB 断线 6 场景全部 PASS-WEAK/PARTIAL；硬解保持项 **FAIL Critical Blocker**；V2 完整交付**不可标 Closed**）。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持；硬解 FAIL 阻断；100GB 媒体偏差 47.5%；SMB 全部客户端侧模拟）。R0-7 仍禁止擅自触碰。

下一动作：

1. **下一切片**：`R0-8`（启用 VAAPI 硬解 x86_64 Redroid；构建 + Kotlin DecodeMode + 真机验证三层联动；R0-8 完成后重跑 V2-PERF-ACCEPT 100GB 30min 稳定性 + 硬解保持 + V2-INTERACT-1 场景 5/6.3 硬解验收）或 `R0-7`（libsmb2 凭证，需用户授权）。
2. **后续债**：标尺帧缓存、A/D 弱旁证强化、Scrub 深度增强仍暂缓；R0-7 libsmb2 凭证须用户授权另开切片；`player.xml` 与 `view_timeline_detail.xml` 重复定义 + `TimelineController.preview` UNUSED_PARAMETER 残留 + `TimelineCoordinateModel.zoomByDeltaSpan` 死代码待后续清理（V52 已清理 V50 遗留 3 处英文硬编码）；`values-zh-rCN/strings.xml` 缺 17 个 V52 新增 key 待补齐；V53 审查 6 Low（注释/描述错位）待后续切片顺手清理；V54 SMB 错误码映射 browse session 路径未覆盖待 R0-8 后补测。
3. **勿 push** 直至用户另行要求。

## 证据与审计

- **V54 V2-PERF-ACCEPT 切片对抗审查**：`docs/superpowers/reviews/2026-07-22-v2-perf-accept-adversarial-review.md`（5 维度：需求/模块/交叉/回归/文档；PASS-WARN，0C/0 未修复 H/8M/2L；H-1 场景 B 降级 PARTIAL 已修复；8 Medium 全部记入 QA summary 已知偏差说明；V2 不可标 Closed，硬解 FAIL Critical Blocker）
- **V54 V2-PERF-ACCEPT 计划**：`docs/superpowers/plans/2026-07-22-v2-perf-accept.md` V4（42GB 4K REMUX 30min 稳定性 + SMB 断线恢复 6 场景；2 轮对抗审查通过）
- **V54 V2-PERF-ACCEPT QA 证据**：`build_output/v2_perf_accept_qa/`（100gb_30min + smb_disconnect/A~F 共 8 个子目录约 50+ 证据文件，不入库 git；含 `v2_perf_accept_qa_summary.txt` 主报告 + `HARDDEC_FAILURE_FINDING.md` 硬解失败报告）
- **V53 V52 切片四维对抗审查**：`docs/superpowers/reviews/2026-07-21-v52-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；6 Low 不阻断；R0-7 仍 Critical 开放）
- **V52 切片 `V2-INTERACT-1` 对抗审查**：`docs/superpowers/reviews/2026-07-21-v2-interact-1-adversarial-review.md`（5 维度：需求/模块/交叉/回归/文档；第二轮 0 Critical / 0 High 通过）；真机证据 `build_output/v2_interact_1_qa/`（6 项场景全部 PASS，双指缩放保持 V46 弱旁证）
- **V50 跨切片四维对抗审查**：`docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；R0-7 仍 Critical 开放）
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
- 完整功能恢复计划/A–E 自检与审查：`docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md`；A/B/C/D 对抗审查已通过；B/C 用户确认见 `2026-07-20-r0-tl-device-gate-manual-qa.md` V3、B 自检 `2026-07-20-r0-tl-scrub-surface-dev-selfcheck.md` V2、C 自检 V7；PM 复审 `2026-07-20-timeline-complete-performance-pm-review.md` V3；E 自检 `2026-07-20-r0-tl-device-gate-dev-selfcheck.md`；**V48 基线总对抗审查** `2026-07-20-timeline-baseline-adversarial-review.md`（通过）；真机证据根目录 `build_output/timeline_recovery_qa/`（A 弱旁证、**B 用户目视确认**（logcat 可选）、C 用户确认无 logcat、D 弱旁证、E_full 汇总）
- **播放中空槽 UX（V49 分支 A）**：计划 `docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` V3；计划对抗审查 `2026-07-20-r0-tl-playing-strip-ux-plan-adversarial-review.md`；用户结论 `2026-07-20-r0-tl-playing-strip-ux-task1-user-verdict.md` V2；开发自检 `2026-07-20-r0-tl-playing-strip-ux-dev-selfcheck.md`；实现对抗审查 N/A `2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`；真机证据（不入库）`build_output/timeline_playing_strip_ux/`
- 胶片槽宽/比例 V25 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-slot-fit-adversarial-review.md`
- 胶片 9:16 / 条高 V26 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-9x16-adversarial-review.md`（V35→16:9；V36 动态；**V37 起固定 1:1**）
- 时间线设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`
- 时间线计划：`docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md`
- 通用工作流：`docs/agent-workflow/PHASE-WORKFLOW.md`

## 真实设备门禁

新机必须完成：应用冷启动、SMB 4K 播放、时间线拖动、详情时间线、连续真实双指放大/缩小、松手恢复播放。无法完成真实双指时必须写“未通过/待人工验证”，不能写“真机通过”。
