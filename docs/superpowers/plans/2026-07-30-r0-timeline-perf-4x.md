# R0-TIMELINE-PERF-4X 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**修订历史:**

- V1 (2026-07-30): 建立 R0-TIMELINE-PERF-4X 验收矩阵、性能指标、回归测试和真机证据计划。
- V2 (2026-07-30): 根据 RED 根因审查收敛为 Controller/Coordinator 状态修复，保留现有 View 双指热路径不变。
- V3 (2026-07-30): 纳入独立审查的长窗口、冷缓存、真实 MotionEvent、异步 fast seek 和可观测性边界；区分即时刷新与后续补槽更新。
- V4 (2026-07-31): 记录 5556 真实播放态双指的 8 组零副作用窗口；用户明确将 30 分钟、80–100 GB 4K Remux 延期，保留为未验证的长期门禁。
- V5 (2026-07-31): 完成 P1–P7 与最终构建一致性复核，关闭实施检查项；长 Remux 仍依用户指示延期。
- V6 (2026-07-31): 最终 `git diff --check` 与三份正式 Markdown 的 markdownlint 通过，完成质量门禁复核。

**Goal:** 在不改变主 Surface Scrub、SMB 双根配置和现有暂停缩略图架构的前提下，完成 4K SMB 3×/4×播放、Scrub、暂停填槽与真实双指零副作用的性能闭环。

**Architecture:** 播放中只推进主播放器时间线游标，不启动 headless 或主实例抓帧；Scrub 继续由主 Surface 的 `absolute+exact` seek 完成；暂停填槽继续使用 headless frame source，只有无独立源时才保留 SEEK-B 兼容回退。双指手势由 `TimelineStripView` 在本地每帧更新详情模型并 `invalidate()`，控制器只在手势开始/结束切换播放器暂停态，并在松手后执行一次 cache-only 刷新。

**Tech Stack:** Kotlin、Android View/`MotionEvent`、Robolectric/JUnit、Gradle Android 单测、mpv JNI/libmpv、libsmb2、WSL2 NDK r29、ADB 5556 真机验收。

## Global Constraints

- 只测试 `192.168.192.159:5556`；`5555` 只读，绝不安装、停止、清数据或改配置。
- SMB 双根配置必须保留；真机只允许 `install -r`，禁止 `uninstall`、`pm clear` 和配置写入。
- 不得使用 `screenshot-raw`、`grabThumbnail`、全屏 Bitmap 覆盖或第二播放器实现 Scrub。
- 双指缩放期间主播放器必须暂停；不得 seek、截图、解码或发起 SMB 请求。
- 双指缩放每帧只重绘当前详情时间线；松手后只做一次必要完整刷新并恢复原播放状态。
- 代码注释使用中文，用户可见文案使用简体中文，文件保存 UTF-8。
- 先 RED→GREEN，再改生产代码；每次源码更新后运行 `codegraph.cmd sync`。
- 不执行任何 Git 写操作；不提交、不 push、不删除用户文件。

## 验收矩阵与性能指标

| ID | 场景 | 可复核证据 | 通过指标 | 当前状态 |
| --- | --- | --- | --- | --- |
| P1 | 4K SMB 3×播放 | 5556 `time-pos/full` 或 HUD 起止时间、墙钟、mpv 日志、无 FATAL | 有效窗口不少于 10 s；媒体时间推进比为 3.0× ±15%；连续播放，无异常回跳/提前结束 | Pass，V105 为 2.998× |
| P2 | 4K SMB 4×播放 | 同 P1；诊断 HUD 的 decoder/FPS/drop/cache/speed | 有效窗口不少于 10 s；媒体时间推进比为 4.0× ±15%；无 FATAL/ANR；高倍速策略日志存在 | Pass，V105 为 3.993× |
| P3 | Scrub 精确定位 | 5556 真实单指拖动、`seek ... absolute+exact` 日志、松手后 HUD/时间位置 | 真实拖动可用；松手目标与最终 `time-pos/full` 差值 ≤1.5 s；不产生 `screenshot-raw`/`grabThumbnail` | Pass，V105 目标 80 秒，误差 0.066 秒 |
| P4 | 暂停缩略图填充 | 5556 冷缓存暂停后 `TimelinePerf cacheFill`、`HeadlessThumb`、cache/UI 证据 | 从至少 6 个空槽开始可填可见槽；播放中 headless 抽帧为 0；主 Surface 无 Scrub 以外 seek；6 槽目标 ≤5 s，超时保留实际值 | Pass，V105 七槽约 1.27 秒 |
| P5 | 真实双指连续放大/缩小 | 5556 物理双指操作记录、暂停属性、logcat 过滤、结束状态 | 从播放中开始，覆盖至少 3 次连续放大/缩小；整个手势期间 pause=true，且 pointer-down 之后不产生新的 seek、截图、解码、headless 或 SMB I/O；手势结束只有一次即时 cache-only 完整刷新，后续异步补槽单独计数，并恢复原播放态 | Pass，V107 八组真实手势均 pause→restore、窗口零副作用 |
| P6 | 诊断 HUD | 5556 HUD 截图/XML 与 logcat | 显示解码器、源/输出 FPS、解码/输出丢帧、缓存、速度和 SMB 状态；不含凭证 | Pass，V105 |
| P7 | SMB 双根保留 | 安装前后 5556 管理页截图/XML；ADB 命令记录 | 仅 `install -r`；安装后两条既有根仍在；无卸载、清数据、配置写入；`5555` 未触碰 | Pass，V104 |

### 性能预算

- 播放中时间线热路径：每次播放位置更新不得 `rebindViews()`、不得 `refreshSlotsFromCacheOnly()`、不得 `grabThumbnail`、不得 `thumbSeekAndGrab`，只允许当前可见条带重绘/播放头外推。
- 3×/4×播放：以同一真实 4K SMB 文件（记录路径、文件大小/哈希、起止 `time-pos/full` 和单调墙钟）计算有效倍速；每档至少重复一次，必要时扩展到 5 分钟窗口；同时记录 `video-sync`、`framedrop`、`vd-lavc-skipframe` 和诊断 HUD，不以单张截图或短于 10 s 的样本替代窗口。
- 双指手势：每个输入帧只允许详情 `TimelineStripView.invalidate()`；控制器不做双条带重绑、不刷新 HUD、不触发 cache fill；结束后仅一次 `scheduleUiRefresh(refreshSlots=true)`。
- 暂停填槽：独立 headless 源使用 `FilmstripThumbnailWorker` 串行解码；播放态为 false 时不得启动 worker；无独立源的 SEEK-B 仅作为兼容回退并明确记录。
- 零副作用观测：日志计数按 pointer-down 到 pointer-up 的窗口统计新发出的命令；pointer-down 前已经进入 native 的操作必须单独标为 in-flight，不能伪装成零事件。
- 长窗口边界：30 分钟、80–100 GB 4K Remux 由用户在 2026-07-31 明确延期；保持未验证的产品长期门禁，不能用短片或历史截图替代，也不得写作通过。

## 文件范围

- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`，仅修复已证伪的手势状态/副作用边界，并丢弃过期 fast seek。
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineSeekCoordinator.kt`，增加不发 seek 的手势状态终止接口。
- 保持不变：`github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`，现有 `abortScrubForPinch()` 已阻止 View 在第二指进入后派发 Scrub 结束 seek，双指速度与局部 invalidate 热路径不改。
- 测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePinchZoomZeroSideEffectTest.kt`，增加 Scrub→Pinch 状态与零 seek 回归。
- 测试：补充 `TimelineStripViewZoomHotPathTest.kt` 的真实 `MotionEvent` Scrub→Pinch 路径；结束刷新次数仍由 Controller 计数测试覆盖。
- 文档：`docs/PROJECT-PROGRESS.md` 追加 V102，记录本轮结果和仍为 Required 的设备门禁。
- 文档：`docs/superpowers/reviews/2026-07-30-r0-timeline-perf-4x-adversarial-review.md`，记录独立对抗审查、代码/文档/UI/性能/设备边界。
- 证据：真机工件写入 `build_output/r0_timeline_perf_4x_qa/`，不提交 APK、截图、录屏、设备导出物或凭证。

## 实施任务

### Task 1：建立 RED 回归并验证基线

**目标：** 证明 Scrub 后进入 Pinch 时，控制器不会遗留 `scrubbingActive`、操作锁或恢复错误；不先改生产代码。

- [x] 在 `TimelinePinchZoomZeroSideEffectTest.kt` 增加测试：先对原本播放中的 Host 调用 `beginScrubForTest()`，再调用与详情条带监听器等价的 Pinch 起手路径，确认手势期间暂停、`interactionPhaseForTest()` 为 `PinchZooming`、无 seek；结束后恢复播放且相位退出 Scrub。
- [x] 运行：

  ```powershell
  $env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
  $env:ANDROID_HOME='D:\Dev\Android\sdk'
  $env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.timeline.TimelinePinchZoomZeroSideEffectTest' --console=plain
  ```

  预期：新增测试在当前实现上以断言失败结束；失败必须指向 Scrub 状态/播放态未清理，不得接受编译错误或测试夹具错误。
- [x] 将失败输出、测试名、源码行号和当前基线计入审查文档；运行 `codegraph.cmd sync`。RED 已在新增测试第 141 行断言“不得残留 Scrub 状态”处失败。

### Task 2：最小根因修复与 GREEN

- [x] 在 `TimelineSeekCoordinator` 增加一次性状态终止方法，清理 fast seek/preview 状态并回到 IDLE；该方法不得生成 `Fast` 或 `Exact` 动作。
- [x] 在 `TimelineController.beginDensityGesture()` 先保存原始播放态（优先使用 Scrub snapshot），再调用无 seek 放弃接口，释放 timeline 操作锁/状态，最后暂停主播放器；`endDensityGesture()` 继续只恢复原态并由监听器触发一次 cache-only 刷新。
- [x] 在 `TimelineController.dispatchFastSeek()` 使用代次门控，避免 Scrub 已被 Pinch 放弃后，排队中的旧 fast seek 在双指期间落地；超时、错误和 playback-restart 均必须校验当前已发出命令代次，不能由旧事件完成新的 fast seek。
- [x] 运行 Task 1 定向测试，新增测试和相邻时间线测试均通过；若失败，按 `systematic-debugging` 重新定位单一根因，不叠加猜测性修复。
- [x] 修改后立即运行 `codegraph.cmd sync`，再运行：

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.timeline.*' --console=plain
  ```

### Task 3：增量性能门禁与交叉审查

- [x] 保持现有播放中零副作用测试、4×策略测试、headless 播放禁止测试、暂停 cache-fill 测试和 Scrub 精确命令测试，不削弱任何断言。
- [x] 增加或修正一个“结束一次只刷新一次”的纯 JVM/Robolectric 计数测试，并用真实 `MotionEvent` 覆盖 Scrub→Pinch；不把 `invalidate()` 次数伪装成真机性能证据。
- [x] 运行时间线完整套件；检查禁止路径命中：生产 `MainGrabThumbnailProvider` 不存在，Scrub 代码无 `grabThumbnail`/`screenshot-raw`，播放中无 `thumbSeekAndGrab` 调度。
- [x] 邀请独立审查 agent 按正确性、需求、可维护性、测试质量、运行安全五轴审查代码、计划和测试；已发现并纳入 V3 的长窗口、冷缓存、真实输入、异步竞态和可观测性问题。
- [x] 修改后运行 `codegraph.cmd sync`，记录 CodeGraph 状态和审查结论。

### Task 4：更新事实源与交付审查

- [x] 在 `PROJECT-PROGRESS.md` 标题后的修订历史追加 V102–V108；只写当前工作区已验证的测试/构建/代码事实，不把未提交代码写成已交付，不把旧设备证据升级为本轮通过。
- [x] 追加 R0-TIMELINE-PERF-4X 当前状态、P1–P7 证据路径、延期边界和是否可进入下一阶段。
- [x] 创建并更新 `docs/superpowers/reviews/2026-07-30-r0-timeline-perf-4x-adversarial-review.md`，包含代码、文档、UI、性能、设备边界、问题等级和验证命令。
- [x] 源码更新后已运行 `codegraph.cmd sync`；正式 Markdown 文档的 markdownlint 和 `git diff --check` 在最终质量门禁复核。

### Task 5：最终软件与 5556 真机闭环

- [x] 运行全量 `:app:testDefaultDebugUnitTest`、通用 Debug APK 构建、JNI WSL2 NDK r29 重建，并核对 APK 内嵌 `libplayer.so`。
- [x] 在 `192.168.192.159:5556` 只用最终通用 APK 执行 `install -r`；安装前后确认两条既有 SMB 根配置，禁止卸载、清数据、配置写入，绝不操作 `5555`。
- [x] 真实 4K SMB 媒体分别完成 P1 3×、P2 4×、P3 Scrub、P4 暂停填槽，并采集 HUD/日志/起止时间/播放连续性证据。
- [x] 使用物理双指连续放大/缩小至少三轮，记录整个手势期间 pause、seek、截图、解码、headless、SMB I/O 证据；ADB 单指或历史截图只作无效旁证。
- [x] 真实双指和 4K SMB 证据已齐；30 分钟、80–100 GB Remux 依用户指示延期，明确保持未验证。

## 完成门禁

- [x] RED→GREEN 回归链有可复核输出。
- [x] 时间线相关单测和全量单测通过；JNI 重建、APK 构建、`git diff --check`、markdownlint 通过。
- [x] 独立对抗审查无未修 Critical/Important/Required 问题；长 Remux 作为用户延期的长期门禁另列。
- [x] 5556 真实 P1–P7 证据齐全；80–100 GB Remux 依用户指示延期并显式保持未验证。
- [x] 交付报告只包含修改文件、测试结果、真机证据、遗留真实边界和下一阶段结论。
