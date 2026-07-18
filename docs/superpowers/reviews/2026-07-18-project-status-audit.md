# 2026-07-18 项目状态对抗性审计

**修订历史:**
- V11 (2026-07-19): R0-5-A 计划对抗审核通过并实施：浏览类 Activity 切至 `AppTheme.Browser` + `ui_*` Token；播放器主题未改。R0-5 记 Partial（浏览关闭视觉债；播放器仍开）。设计冻结见 `docs/superpowers/specs/2026-07-19-r0-5a-browser-ui-tokens-design.md`。
- V1 (2026-07-18): 审核当前代码、文档、UI、历史基线和 Redroid 设备状态，记录提交前阻断项与下一阶段建议。
- V2 (2026-07-18): 补充未跟踪工具与独立第三方仓审查，记录 libsmb2 测试程序中的硬编码 SMB 凭证并设为安全阻断项。
- V3 (2026-07-18): 复核 R0-TIMELINE-PERF 修复，确认缩放热路径不再执行完整重绑，并新增缩放灵敏度回归测试；真机门禁未关闭。
- V4 (2026-07-18): 复核双指缩放改为按间距速度线性更新密度，记录 Android ScaleGestureDetector 时间增量作为实现依据。
- V5 (2026-07-18): 复核缩放增益下调和 NAS 系统 Back 路径，确认文件浏览器系统 Back 不再绕过上级目录状态机。
- V6 (2026-07-18): 复核收缩卡顿根因，确认缩略图槽位数受屏宽约束；缩放模型改为速度驱动的比例更新以避免低密度跳变。
- V7 (2026-07-18): 复核触控事件与渲染帧不一致问题，新增帧协调器以保证一帧只消费最新速度样本。
- V8 (2026-07-18): 根因审计确认播放/拖动默认逐帧槽位刷新（SHA-256）与预览 seek 仅等 PLAYBACK_RESTART；热修方案见 `docs/superpowers/plans/2026-07-18-timeline-perf-rootcause-hotfix.md`。真机双指门禁仍未关闭。
- V9 (2026-07-18): R0-3 关闭：`MainGrabThumbnailProvider` 已从生产代码删除；`DisabledPreviewProvider` 仍为唯一时间线预览接线；classpath 回归测试防止回潮。
- V10 (2026-07-18): R0-4 关闭：设计/计划正文与 `absolute+exact`、主 Surface 预览对齐；审计中“计划仍写 keyframes”项已消除。

## 审计范围与证据

- 当前根仓提交：`46f4afe`。
- 旧的 Android 独立仓 Git 元数据保留在 `github/mpv-android/.git.bak.nested`；其中时间线基线提交为 `76433a1`，其父链包含 `b6b80cb`。
- 当前 `github/mpv-android` 已由根仓管理，不能再以其为独立 Git 仓提交。
- 已运行：`./gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug`，结果成功。`local.properties` 中的 `sdk.dir` 无效，构建依赖当前终端设置的 `ANDROID_HOME`/`ANDROID_SDK_ROOT`。
- 设备仅只读检查：`192.168.192.159:5555` 为参考机，未安装、停止或修改；`192.168.192.159:5556` 为新机。两者当前包版本均为 `versionCode=8046`、`versionName=2026-04-25-release`。

## 进度与历史基线

| 项目 | 结论 | 证据 |
|---|---|---|
| 时间线核心文件是否被删除 | 未发现删除 | 对 `76433a1` 的时间线、`MPVActivity`、`MpvApp`、`player.xml` 文件树逐项检查均存在。 |
| 行为是否保持一致 | 否 | 当前树相对 `76433a1` 在 `MPVActivity`、`TimelineController`、`TimelinePreviewProvider`、`player.xml` 等存在未入库行为差异。 |
| 当前构建 | 通过，但可复现性不完整 | Gradle 成功；`local.properties` 的 SDK 路径警告仍存在。 |
| 当前真机双指验收 | 未通过/未执行 | 本次仅检查新机包与进程；未注入或执行真实双指操作。 |

## 对抗性审核发现

### Required：缩放热路径重新绑定两套时间线和 HUD

`TimelineController.onDensityChanged()` 调用 `rebindViewsLightweight()`；该方法同时对普通时间线和详情时间线调用 `bindModel()`，并刷新详情 HUD。它会在每个已合并显示帧触发，即使普通时间线已隐藏也会参与 UI 刷新。

这与暂停式预览设计 V8/V9 中“缩放期不重绑两套视图及 HUD”的约束相反，且直接对应用户报告的双指缩放卡顿。

修复方向：缩放期由正在接收手势的详情 `TimelineStripView` 自行 `invalidate()`；控制器只在缩放结束后进行一次完整重绑和缓存槽位刷新。修复必须先增加能捕获普通条带/HUD 不被逐帧绑定的回归测试。

### Required：缩小手感的回归测试被删除

`TimelineCoordinateModelTest.zoomOutGesture_reducesDensityFasterThanRawScale` 已不在当前树。实现改为 `zoomByDeltaSpan()`，使用固定 `sensitivity = 2.0f`，但没有与“缩至最小范围不需要反复捏合”对应的单元测试或真机量化证据。

修复方向：用固定视口、时长和手势累计距离定义最小可接受缩小次数，先写失败测试，再调整手势映射；放大和缩小应分别有回归覆盖。

### Closed：文档与实现矛盾（原 R0-4，含 R0-3 文档侧）

- 缩放期双视图重绑：代码侧已改为详情条带自行 invalidate（见 R0-TIMELINE-PERF）。
- 快速预览 seek：设计/计划 V12 已与代码一致为 `absolute+exact`。
- `MainGrabThumbnailProvider`：生产类已删除（R0-3）。

仍开：R0-1/R0-2 真机手感验收；不得仅凭文档关闭时间线阶段。

### Closed：主实例截图预览死路径（原 R0-3）

`MainGrabThumbnailProvider` 已从生产代码删除；`MPVActivity` 仅接线 `DisabledPreviewProvider`。`MainGrabThumbnailProviderRemovedTest` 防止 classpath 回潮。`MPVLib.grabThumbnail` / 后台服务缩略图能力保留，但不进入时间线 Scrub。

### Partial：R0-5-A 浏览 UI 已对齐 Token；播放器仍未落地

R0-5-A（2026-07-19）已将屏①–⑫对应浏览 Activity 切至 `AppTheme.Browser` 与 `ui_*` 浅暖蓝 Token；`MPVActivity` / `AppTheme.Player` 仍为深色。播放器壳、时间线胶片密度与详情面板视觉债仍 Required，须另开切片。验收截图存 `build_output/`（不入库）。

### Low：构建本地 SDK 路径失效

`github/mpv-android/local.properties` 指向不存在的 SDK；当前构建依赖外部环境变量才通过。应在后续构建可复现性切片中修正为本机有效路径或明确由环境变量提供，且不得提交机器私有路径。

### Critical：独立 libsmb2 仓的未跟踪测试程序含硬编码 SMB 凭证

`github/libsmb2/test_smb2.c` 与 `github/libsmb2/test_smb2_b.c` 含明文 SMB 用户名、密码和测试地址。它们属于独立第三方仓，不纳入根仓本次提交。

处置要求：立即轮换对应 SMB 凭证；将测试程序改为从受控运行时输入读取账号信息，或删除本地测试文件；完成安全复审前不得在任一仓提交这些文件。

## UI 审核证据

- 参考：`docs/design/ui-prototype-v3.html`。
- 当前新机相关截图：`build_output/w5556_play.png`、`build_output/t5556_detail.png`。
- 结论：功能页面中文文本存在，但信息层级、色彩 token、列表密度和时间线空状态均未满足原型表达；本轮仅记录问题，不擅自进行 UI 重构。

## 提交与后续门禁

本次仅提交当前源码与文档快照，不将 APK、截图、录屏、下载包、构建目录、SDK、native 二进制、旧 Git 元数据、独立第三方仓或设备导出物纳入版本库。

下一开发切片必须走 `docs/agent-workflow/PHASE-WORKFLOW.md` 的内环：清理工作区、计划、审核计划、TDD、测试、多维对抗审查、文档同步、提交。退出条件包括：缩放重绑回归测试、完整 Gradle 构建、安装到 `192.168.192.159:5556`、真实双指 4K SMB 验收。`192.168.192.159:5555` 始终只读参考。
