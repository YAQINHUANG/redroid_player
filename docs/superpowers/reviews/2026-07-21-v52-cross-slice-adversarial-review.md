# V52 切片四维对抗审查报告（2026-07-21）

**修订历史:**

- V1 (2026-07-21): 初始版本。外环 1+2+3 对 V52 切片 `V2-INTERACT-1`（HEAD=`3dd4741`）做代码/文档/UI/PRD 四维对抗审查汇总，对应 PROJECT-PROGRESS V53。

## 审查范围

| 维度 | 范围 | 主审 |
| --- | --- | --- |
| 代码 | V52 五项交互实现质量 + V52 修复验证 + V50 遗留 Low 清理 + 时间线硬门禁保持 + SMB 凭证安全 + 文件清单合规 | search subagent |
| 文档 | PROJECT-PROGRESS.md V52 与实际 HEAD / 引用文件 / 切片状态 / AGENTS.md V3 / 设备角色一致性 | search subagent |
| UI | `docs/design/ui-prototype-v3.html` 与 V52 新增 Layout 对齐 + V50 英文硬编码清理 + 新增文案合规 + 主题保持 + 重复定义 | search subagent |
| PRD | `docs/design/06-产品需求规格PRD.md` V2 第 55 行衍生交互 vs V52 实现 + V52 之后未完成项 + V2 完成度 + 跑偏判定 | search subagent |

主审：项目管理 agent（GLM-5.2）。审查日期：2026-07-21。HEAD=`3dd4741`。

## 一、代码对抗审查

### Critical / High

无。V52 修订条目提到的 C1（FavoriteController pathInShare 存储）+ H1/H2/H3 五项修复全部落地并经源码核对。

### Medium

无。

### Low（6 项，不阻断）

- **L-1（沿用 V52 审查报告）**：`MPVActivity.kt:2388` 入口守卫 `if (!activityIsForeground) return` 拦截所有 `PropertyChange`，超出 `LongPressSpeed` 范围；保守修复，未来若需后台属性变更需细化。
- **L-2 注释标号错位**：`MPVActivity.kt:2487/2499` 注释将「退出倍速释放 VIDEO 锁」标为 `(H1)`，但审查报告 H1 是 `HomeFragment` `local_video` 分支，锁释放对应 H3。代码功能正确，仅注释标号错位。
- **L-3 文档描述错位**：V52 修订条目称「画面横滑（GestureZone 锁定规则）」，实际 `GestureZone.kt` 仅有 LEFT/CENTER/RIGHT 三分逻辑，无锁定规则。横滑与 Scrub 冲突实际由 `MPVActivity.kt:2389-2391` 的 `timelineGestureLock.allowsVideoGestures()` + `MpvCommandGate.execute`（行 2430）串行化处理。功能有效，描述错位。
- **L-4 倍速硬门禁注释措辞偏强**：`MPVActivity.kt:2488` 注释「倍速期间禁发 seek/截图/解码/SMB 请求（硬门禁 M2）」是描述性说明，实际无显式拦截，靠 `TouchGestures` State 机不进 ControlSeek + `ACTION_DOWN` 时已 `tryAcquire(VIDEO)` 阻止时间线 Scrub 并发实现等效。功能等效，注释措辞偏强。
- **L-5 文件数不一致**：V52 修订条目称「5 新增（含 1 计划文档）」，对抗审查报告 §5 实际列 6 个新增（1 计划 + 5 业务/test）。业务源码 16 个数字一致，新增总数差 1。
- **L-6 `BackgroundPlaybackService.grabThumbnail()` 不受 H2 守卫覆盖**：`MPVActivity.kt:520` 调用后台缩略图服务不经过 `onPropertyChange`，H2 守卫不影响该路径。当前无副作用，但若后续在 `LongPressSpeed` 期间触发后台缩略图，需另加门禁。

### V52 五项交互实现验证

| 交互 | 实现类/位置 | 验证结果 |
| --- | --- | --- |
| 长按倍速 | `TouchGestures.kt:24,43,66,205-220,271-281` + `MPVActivity.kt:119-122,2489-2502,2509-2512` | 通过。默认 2.0×，500ms 触发，松手恢复 `savedPlaybackSpeed`，第二指落下 `exitLongPressSpeed()` + `return false` 释放 VIDEO 锁 |
| 双击快进/后退 | `TouchGestures.kt:122-154,222-244` + `MPVActivity.kt:2470-2478` | 通过。左 -10s / 右 +10s（`diff*10f`） |
| 画面横滑 | `TouchGestures.kt:170-184` + `MPVActivity.kt:2389-2391,2429-2438` | 通过（描述与 L-3 不符但功能有效） |
| 收藏 | `FavoriteController.kt` + `MPVActivity.kt:2519-2540` + `HomeFragment.kt:92-115` | 通过。pathInShare 存储 + local_video 分支 + try-catch + Toast 三态反馈 |
| HDR/缓存信息面板 | `MediaInfoSectionBuilder.kt` + `MediaInfoPanel.kt` + `panel_media_info.xml` | 通过。三段：基础/HDR色彩（primaries+trc 判 SDR/HDR10/HLG）/播放（hwdec/cache/drops）；走 `PathRedactor.redact` |

### V50 遗留 Low 清理验证

| 项 | 状态 |
| --- | --- |
| `player.xml:109` 1.0× → `@string/speed_chip_default` | 已清理 |
| `activity_smb_config.xml:80` 445 → `@string/smb_port_default` | 已清理 |
| `dialog_advanced_menu.xml` 序号 → `@string/advanced_menu_label_1/2/3` | 已清理 |
| `TimelineController.preview` UNUSED_PARAMETER 残留 | 仍存在（V52 明示待后续清理） |
| `TimelineCoordinateModel.zoomByDeltaSpan` 死代码 | 仍存在（V52 明示待后续清理） |
| `player.xml` 与 `view_timeline_detail.xml` 重复定义 | 仍存在（V52 明示待后续清理） |

### 时间线硬门禁保持（4 项全部通过）

1. 拖动预览主 Surface；不走 screenshot-raw/grabThumbnail/第二播放器：保持。`DisabledPreviewProvider` 仍为唯一预览 Provider。
2. 双指缩放期间禁 seek/截图/解码/SMB：保持。V52 未触碰 `ScaleGestureDetector`；新增 `LongPressSpeed` 不进 ControlSeek 且 ACTION_DOWN 时持有 VIDEO 锁阻止 Scrub 并发。
3. 缩放每帧只重绘当前详情时间线：保持。V52 未修改 `TimelineController` / `TimelineStripView` 绘制路径。
4. 手势冲突锁定规则：保持。`GestureZone.kt` 三分逻辑未改；`timelineGestureLock` / `MpvCommandGate` 串行化规则未改；新增长按倍速/双击/横滑均通过现有 `PropertyChange` 通道受 `userIsOperatingTimeline || !allowsVideoGestures()` 守卫。

### SMB 凭证安全 / 文件清单合规

- V52 未触碰 `github/libsmb2/`（R0-7 仍 Critical 开放）。
- 新增日志点 `MediaInfoSectionBuilder.kt:28` 走 `PathRedactor.redact`；`MPVActivity.kt:2537` 仅记录异常 message 不含路径。
- 实际改动 12 修改 + 6 新增（含 1 计划文档），业务源码 16 个超 ≤12 软约束（5 子任务横切多文件 + 3 处 V50 遗留 layout XML 清理 + 1 处 build.gradle 基础设施修复，已在 V52 审查报告说明）。
- 禁止项检查：无 APK / `build/` / 截图 / 录屏 / native 二进制 / 凭证进入提交。

## 二、文档一致性对抗审查

### HEAD/commit 状态漂移（严重，已在 V53 修复）

V52 修订条目原文「**切片 V2-INTERACT-1 开发侧完成（未 commit）**」「等待用户授权 commit、不 push」与实际 HEAD=`3dd4741` 矛盾。具体漂移点：

1. V52 修订条目结尾「等待用户授权 commit」与实际已 commit 矛盾。
2. 「当前基线」表 HEAD 字段仍写 `975f77b`，未更新为 `3dd4741`。
3. 「当前阶段与下一切片」首行仍写 `HEAD=975f77b`。
4. 「下一动作」第 1 条「用户授权 commit」动作已执行，文档未同步关闭。

**修复**：V53 同步实际 HEAD=`3dd4741`；V52 修订条目「未 commit」改为「已 commit `3dd4741`」。

### V52 引用文件存在性

| 文件 | 存在 | 版本一致 |
| --- | --- | --- |
| `docs/superpowers/plans/2026-07-21-v2-interact-1.md` | 是 | 是（V3） |
| `docs/superpowers/reviews/2026-07-21-v2-interact-1-adversarial-review.md` | 是 | 是（V1） |
| `build_output/v2_interact_1_qa/` | 是 | 是（含 21 项证据：PNG + UI XML dump + summary） |

### 切片状态一致性

- 内环①→⑥ 全通过：对抗审查报告第二轮「0 Critical / 0 High / 1 Low 通过」✓ 一致。
- 5556 真机 6 项场景 PASS：QA 摘要「PASS=5 / PASS-WEAK=1 / FAIL=0」（双指缩放保持 V46 弱旁证）✓ 一致。
- 全量 262 单测绿：⚠️ 该数字仅在 V52 修订条目出现 1 次，无法从子文档交叉验证。建议后续在自检报告中明确数字来源。

### AGENTS.md V3 一致性 / 设备角色合规

通过。AGENTS.md V3「黑底紫色 → V3.5 浅暖蓝」描述已清除；V52 维持 5555 只读、5556 可写；无未授权 push 痕迹。

## 三、UI 原型对齐对抗审查

### V52 新增 UI 对齐原型

| 原型屏 | V52 实现 | 对齐评估 |
| --- | --- | --- |
| ⑬-㉑ 播放手势（长按倍速/双击/横滑） | `player.xml:202` 仅 `gestureTextView` 调试浮层，无独立 layout | 对齐（手势走代码层） |
| ㉖ 媒体/源信息（HDR+缓存） | `panel_media_info.xml` 三段：`mediaInfoSectionBasic` / `mediaInfoSectionHdr` / `mediaInfoSectionPlayback` | 对齐（三段映射原型「视频(基础+HDR色彩)/缓存解码」） |
| HomeFragment 收藏入口 | `fragment_home.xml:13` 仅 `home_browse_local`，无 `local_video`/`favorite` 静态节点 | 部分对齐（layout 层未见，代码动态注入） |

### V50 英文硬编码清理验证（3/3 全部通过）

- `player.xml:109` 1.0× → `@string/speed_chip_default` ✓
- `activity_smb_config.xml:80` 445 → `@string/smb_port_default` ✓
- `dialog_advanced_menu.xml:115/125/135` 序号 → `@string/advanced_menu_label_1/2/3` ✓

### V52 新增 UI 文案合规

- 默认 `values/strings.xml` 全部简体中文，新增 key 覆盖完整。
- `translatable="false"` 标注合规：`speed_chip_default`、`smb_port_default`、`advanced_menu_label_1/2/3` 共 5 个无需翻译。
- **漂移**：`values-zh-rCN/strings.xml` 缺 17 个 V52 新增 key（三段标题 3 + HDR 信息 10 + 收藏 4）。运行时因默认 values 已简体中文不致英文外溢，但双语同步流程漂移，须补齐。

### 主题/视觉漂移

V3.5 浅暖蓝保持，无回退。`colors.xml:34-35` `ui_acc=#185FA5`、`ui_acc2=#85B7EB` 完整保留；三套隔离主题统一引用 `@color/ui_acc`。

### player.xml 重复定义（仍存在）

`player.xml:228-293` 内嵌 `@+id/timelineDetailRoot` LinearLayout 与独立 `view_timeline_detail.xml` 重复定义。V52 修订条目未提及清理。建议下一切片收敛为单一 include。

### 截图旁证

`build_output/v2_interact_1_qa/` 含 21 项证据：11 PNG + 7 UI XML dump + parse_entries.ps1 + v2_interact_1_qa_summary.txt。覆盖 6 场景（首页/SMB 浏览/播放器/播放器菜单/收藏/媒体信息面板/长按倍速/时间线），证据链完整。

## 四、PRD 需求跑偏对抗审查

### PRD V2 衍生交互 5 项 vs V52 实现

| 交互 | PRD 要求 | V52 实现 | 符合度 |
| --- | --- | --- | --- |
| 长按倍速 | PRD 仅"长按倍速"，无倍率数值 | 默认 2.0×，500ms 触发，松手恢复，第二指落下 exit | 符合（2× 为合理默认） |
| 双击快进/后退 | PRD 无秒数；原型 V3 第 842-843 行"双击前进/后退时长 10s" | 左 -10s / 右 +10s（`diff*10f`） | 符合（与原型默认一致） |
| 画面横滑 | PRD 无冲突处理；文档 07 第 32 行"进入一个手势后锁定区域，直到抬指" | `timelineGestureLock` + `MpvCommandGate` 串行化 | 符合（锁区机制满足文档 07） |
| 收藏 | PRD 第 55 行仅"收藏"；第 76 行"收藏记录不得含密码" | `FavoriteController` pathInShare 存储 + `HomeFragment` smb_video/local_video 双分支 | 符合（双入口满足，去重 + rootMissing 拒绝 + Toast 反馈齐） |
| HDR/缓存信息 | PRD 第 66 行「HDR 编码/HDR类型/色彩/分辨率/帧率/码率 + 当前解码器/缓存/丢帧」 | `MediaInfoSectionBuilder` 三段，PRD 9 字段全部命中 | 完全覆盖 |

### V52 之后的 PRD 未完成项

- PRD §性能目标第 82 行：80–100 GB 4K Remux 连续播放 30 分钟稳定性 —— 仍开放
- PRD §验收原则第 99 行：SMB 断线恢复 —— 仍开放
- R0-7 libsmb2 凭证：Critical 开放（需用户授权）
- V1.5 复制/移动/传输/冲突：后置范围，不算漏实现
- V50 遗留 Low 3 项 + V53 审查 6 Low：待后续切片清理
- 时间线 A/D 弱旁证：不阻断 V2 衍生交互但阻断 Task E 全契约 Closed

### V2 范围完成度

约 80%。功能维度（衍生交互 + 时间线基础）齐；性能/验收维度（100GB 30 分钟 / SMB 断线恢复）未闭。**不可标 V2 完整交付 Closed**（PRD 第 99 行硬性要求实测验收）。

### 跑偏判定

**未跑偏**（V50 轻微跑偏消除）。V52 补齐 5 项衍生交互，PRD 第 55 行 V2 范围功能性落地齐；R0-THUMB-FILL 过度优化债在 V49 已关闭；文件清单超 ≤12 软约束已说明；真机验收 6 项场景 PASS=5 / PASS-WEAK=1 / FAIL=0。

**新发现（文档失真，非代码跑偏）**：V52 对抗审查报告 §2.1 C1-1 引用「PRD 原文『收藏列表在播放器菜单或快速访问中可访问』」—— 该引用在 PRD V2 中不存在（PRD 第 55 行仅"收藏"二字，第 76 行仅"收藏记录不得含密码"）。属审查 agent 过度解读 PRD。V52 实现本身合理，但审查报告引用失真需在下次文档同步时修正。

## 五、综合结论

| 维度 | 结论 |
| --- | --- |
| 代码 | 0 新增 Critical / 0 新增 High；6 Low（注释/描述错位，不阻断） |
| 文档 | HEAD 字段漂移已在 V53 修复；引用文件/切片状态/AGENTS V3/设备角色全部一致 |
| UI | V50 三处英文硬编码 100% 清理；主题 V3.5 蓝保持；`values-zh-rCN` 缺 17 key；`player.xml` 重复定义仍存在 |
| PRD | 未跑偏（V50 轻微跑偏消除）；V2 衍生交互 5 项补齐；100GB/SMB 断线恢复/R0-7 仍开放 |

**审查通过**（0 新增 Critical / 0 新增 High）。R0-7 仍 Critical 开放，需用户授权另开切片。

## 六、建议下一切片

按 PRD 硬性验收项 + 安全阻断优先级排序：

1. **R0-7 libsmb2 凭证切片**（Critical 安全阻断；需用户授权；轮换凭证 + 删除硬编码 + 改运行时注入 + 安全复审）—— 最高优先级，但需用户拍板
2. **`V2-PERF-ACCEPT`**（100GB 4K 30 分钟稳定性 + SMB 断线恢复测试矩阵；PRD §性能目标 + §验收原则硬性验收；V2 完整 Closed 的最后两块硬性验收拼图）—— 主推
3. 时间线 A/D 弱旁证强化（Task E 4.1/4.4 目视补采 + post-gesture 证据）
4. V50/V53 Low 清理切片（F2 `preview` 参数 + F3 `zoomByDeltaSpan` @Deprecated + F4 `player.xml` 内嵌收敛 + `values-zh-rCN` 17 key 补齐 + V53 6 Low 注释修正）
5. V1.5 复制/移动/传输/冲突（后置范围）

**主推下一切片**：若用户授权 R0-7，优先做 R0-7；若不授权，做 `V2-PERF-ACCEPT`。

## 七、文件证据

- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\player\FavoriteController.kt:23-36,40,47` — C1 pathInShare 修复
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\HomeFragment.kt:92-115` — H1 local_video 分支
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\MPVActivity.kt:2388,2487,2488,2499,2519-2540` — H2 守卫 + L-2/L-4 注释错位 + 收藏入口
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\player\TouchGestures.kt:24,43,66,122-154,170-184,205-220,222-244,271-281,294-303` — 五项交互 State 机
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\player\MediaInfoSectionBuilder.kt:1-118` — HDR/缓存信息三段
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\timeline\TimelineController.kt:17` — V50 遗留 UNUSED_PARAMETER
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\timeline\TimelineCoordinateModel.kt:68` — V50 遗留 zoomByDeltaSpan 死代码
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\layout\player.xml:109,228-293` — 英文硬编码已清理 + 重复定义仍存在
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\values\strings.xml:114-183` — V52 新增 key
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\values-zh-rCN\strings.xml` — 缺 17 个 V52 新增 key
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\values\colors.xml:34-35` — V3.5 蓝 Token 保持
- `e:\Qin\ai\redroid_player\build_output\v2_interact_1_qa\` — 21 项真机证据
