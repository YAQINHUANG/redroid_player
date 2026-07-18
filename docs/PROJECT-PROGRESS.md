# 项目进度事实源

**修订历史:**
- V1 (2026-07-18): 重新建立项目基线、仓库边界、设备角色、当前阻断项和后续阶段入口，替代依赖对话历史的进度判断。
- V2 (2026-07-18): 记录独立 libsmb2 仓未跟踪测试文件含硬编码 SMB 凭证，新增安全阻断项并明确不纳入项目提交。
- V3 (2026-07-18): 修复缩放热路径逐帧重绑和合拢缩放过慢问题，新增两个回归测试；真机双指验收仍待完成。
- V4 (2026-07-18): 双指缩放改为依据 ScaleGestureDetector 时间增量计算间距速度，并按速度线性更新密度，替代按间距倍率缩放。
- V5 (2026-07-18): 降低速度缩放增益并增加中等速度回归测试；系统 Back 与 NAS 浏览器页面返回统一为上级目录优先的状态机。

## 产品目标

在 Redroid x86_64 上提供播放器、SMB 文件管理和剪辑式固定中线时间线；重点是 4K SMB 播放稳定、时间线拖动实时预览和双指缩放流畅。

## 当前基线

| 项目 | 当前事实 |
|---|---|
| 根仓提交（审计开始时） | `46f4afe` |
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
| R0-1 | Required | 已移除控制器缩放回调中的完整重绑，新增详情条带不重绑回归测试。 | 全量构建并在 5556 真实双指验证无卡顿；未完成前保持阻断。 |
| R0-2 | Required | 缩放按双指间距速度线性更新密度，增益已降至 0.10，新增快慢速度比例、中等速度和边界回归测试。 | 真实双指确认快慢滑动的缩放速率线性、速度不过灵敏且能合理到达边界。 |
| R0-3 | Required | `MainGrabThumbnailProvider` 重新存在于生产代码，尽管当前未接入 Scrub。 | 完成全仓调用审计并删除或隔离死路径；文档同步。 |
| R0-4 | Required | 设计写“无双视图重绑”，计划正文仍写 keyframe seek，代码为 exact seek。 | 以实际经测试的实现更新设计、计划和验收语句。 |
| R0-5 | Required | 当前 UI 为黑底紫色，与 V3.5 原型的浅暖蓝色系统及时间线密度不一致。 | 单独 UI 切片明确目标屏与 token，经新机截图验收。 |
| R0-6 | Low | `local.properties` 的 `sdk.dir` 无效，构建依赖环境变量。 | 在不提交机器私有路径的前提下补可复现构建说明。 |
| R0-7 | Critical | 独立 `github/libsmb2` 仓的未跟踪测试程序含硬编码 SMB 凭证。 | 轮换凭证；删除或改为运行时注入；完成安全复审后方可单独提交。 |

## 当前阶段与下一切片

当前处于外环 1“重新审计与基线冻结”。在 R0-1 至 R0-4 未关闭前，禁止将时间线标记为完成，也不得开启 UI 大改。

下一开发切片建议为 `R0-TIMELINE-PERF`：

1. 用 `code-review-bugfix` 建立缩放重复重绑的失败测试与真实性能基线。
2. 只修复缩放热路径和缩小手感；不改 SMB、文件管理或播放器其他交互。
3. 更新暂停式实时预览设计和实施计划，使 seek 语义、Provider 边界和缩放约束一致。
4. 在新机 `192.168.192.159:5556` 安装通用 APK，使用真实双指和 NAS 4K SMB 视频验收。
5. 主项目管理 agent 独立复跑单测、构建、安装和对抗审查后方可提交。

## 证据与审计

- 当前详细审计：`docs/superpowers/reviews/2026-07-18-project-status-audit.md`
- 时间线设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`
- 时间线计划：`docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md`
- 通用工作流：`docs/agent-workflow/PHASE-WORKFLOW.md`

## 真实设备门禁

新机必须完成：应用冷启动、SMB 4K 播放、时间线拖动、详情时间线、连续真实双指放大/缩小、松手恢复播放。无法完成真实双指时必须写“未通过/待人工验证”，不能写“真机通过”。
