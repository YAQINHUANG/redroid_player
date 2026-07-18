# 项目进度事实源

**修订历史:**
- V22 (2026-07-19): R0-5-C 设置/诊断视觉落地并通过对抗审核；R0-5 记 Partial（A+B+C）。下一切片建议缩略图填槽/解码（另开计划）。
- V21 (2026-07-19): 用户确认 **跳过** R0-1/R0-2 Task2 真机取证（播放匀速/双指手感）；阻断项保持 Required，不关闭。下一切片转向 R0-5 收尾或缩略图相关另开计划。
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
| 根仓提交（当前开发基线） | 见 HEAD（含 R0-5-B） |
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
| R0-1 | Required（用户跳过取证） | 代码侧外推/轻量重绘已落地；用户 2026-07-19 确认暂不测播放匀速。 | 日后 5556 补测通过后关闭；不得凭跳过写成已完成。 |
| R0-2 | Required（用户跳过取证） | 代码侧线性 deltaSpan 已落地；用户 2026-07-19 确认暂不测真实双指。 | 日后 5556 真实双指补测通过后关闭；ADB 单指无效。 |
| R0-3 | Closed | 生产代码已删除 `MainGrabThumbnailProvider`；`app/src/main` 无命中；classpath 回归测试通过。 | 保持回归：不得再引入 keyframes+grabThumbnail 时间线预览路径。 |
| R0-4 | Closed | 设计/计划已与代码对齐：Scrub 为 `absolute+exact`；预览为 `DisabledPreviewProvider` + 主 Surface；keyframes 表述已清除。 | 后续改 seek/Provider 时须同步修订历史，不得再写回 keyframes 预览。 |
| R0-5 | Partial（A+B+C） | 浏览 A + 播放器壳 B + 设置/诊断 C 已落地浅暖/`ui_*` 与 chrome Token。 | 若无更多 UI 屏债可评估 Closed；缩略图空槽另项。 |
| R0-6 | Low | `local.properties` 的 `sdk.dir` 无效，构建依赖环境变量。 | 在不提交机器私有路径的前提下补可复现构建说明。 |
| R0-7 | Critical | 独立 `github/libsmb2` 仓的未跟踪测试程序含硬编码 SMB 凭证。 | 轮换凭证；删除或改为运行时注入；完成安全复审后方可单独提交。 |

## 当前阶段与下一切片

R0-1/R0-2 真机取证已按用户要求跳过（仍 Required）。R0-5-C 已完成待提交。时间线仍不得标记完成；R0-7 仍禁止擅自触碰。

下一开发切片建议：

1. **其后**：缩略图解码/填槽服务（另开切片，须单独计划与对抗审核）。
2. **备选**：评估关闭 R0-5；或补 OpenActivity 浅色统一。
3. **勿并行**：R0-7 libsmb2 凭证须单独授权；R0-1/R0-2 待用户再开测。

## 证据与审计

- 当前详细审计：`docs/superpowers/reviews/2026-07-18-project-status-audit.md`
- 时间线设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`
- 时间线计划：`docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md`
- 通用工作流：`docs/agent-workflow/PHASE-WORKFLOW.md`

## 真实设备门禁

新机必须完成：应用冷启动、SMB 4K 播放、时间线拖动、详情时间线、连续真实双指放大/缩小、松手恢复播放。无法完成真实双指时必须写“未通过/待人工验证”，不能写“真机通过”。
