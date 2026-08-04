# 跨切片四维对抗审查报告（2026-07-20）

**修订历史:**

- V1 (2026-07-20): 初始版本。外环 1+2+3 跨切片四维对抗审查汇总（代码 / 文档 / UI / PRD），对应 PROJECT-PROGRESS V50。
- V2 (2026-07-22): **scrub** §1 C-1 证据行残留明文凭证（`admin123` / `QWEasd123..` / `192.168.192.159` / `172.22.0.1`），对齐 V58 R0-7 删除含密测试文件后的工作区现状；凭证已替换为 `<redacted>`。原文撰写时（V50）工作区仍含密文件，引用属事实记录；V58 已删除文件，本条 scrub 防止历史审查文档继续作为凭证泄露源。其他结论不变。

## 审查范围

| 维度 | 范围 | 主审 |
| --- | --- | --- |
| 代码 | 时间线硬门禁、SMB 凭证安全、UI 强制中文、文件清单合规 | search subagent |
| 文档 | PROJECT-PROGRESS.md 与代码 HEAD / 切片状态 / 子文档引用一致性 | search subagent |
| UI | `docs/design/ui-prototype-v3.html` 与 Android Layout/Fragment 屏级对齐 | search subagent |
| PRD | `docs/design/06-产品需求规格PRD.md` 与 V1/V2 实现状态跑偏判定 | search subagent |

主审：项目管理 agent（GLM-5.2）。审查日期：2026-07-20。HEAD=`975f77b`。

## 一、代码对抗审查

### Critical

- **C-1: R0-7 libsmb2 仓内未跟踪测试程序仍硬编码 SMB 凭证**（已知阻断项，未解决）
  - 证据：`github/libsmb2/test_smb2.c:16-20`、`github/libsmb2/test_smb2_b.c:14-18` 硬编码 `<redacted>` / `<redacted>` / `<redacted>` / `<redacted>`（原明文 SMB 凭证与 NAS/容器 IP；V58 已删除两文件，本行 V2 scrub）。
  - 状态：根仓 `.gitignore:30` 已忽略 `github/libsmb2/`，不会进入提交；V58（2026-07-22）已删除两含密测试文件，工作区不再含明文。R0-7 整项已于 V59 Closed（用户确认密码已更换）。本条 Critical 状态保留为历史记录。

### High

无。

### Medium

无。

### Low

- **L-1: AGENTS.md「时间线硬门禁」措辞与代码语义存在歧义**
  - AGENTS.md 字面禁止 `grabThumbnail` 与 `screenshot-raw`；但 `CurrentFrameThumbnailSource.kt:19` 在 Idle/SEEK-B 填槽路径（非 Scrub 拖动预览）调用 `MPVLib.grabThumbnail`，`thumbnail.cpp:38` 内部使用 `screenshot-raw`。
  - 设计意图：Scrub 拖动预览已切主 Surface seek + `DisabledPreviewProvider`，Idle/SEEK-B 抓当前已解码帧是允许的填槽路径，受 `canFillThumbnails()` 严格门禁。
  - 建议：在 AGENTS.md 硬门禁中区分「Scrub 拖动预览路径」与「Idle/SEEK-B 填槽路径」。

- **L-2: `TimelineController` 构造参数 `preview` 标记为 `UNUSED_PARAMETER`**
  - 证据：`TimelineController.kt:17` `preview: TimelinePreviewProvider?` 参数 `@Suppress("UNUSED_PARAMETER")`，`MPVActivity.kt:1599` 仍传入 `DisabledPreviewProvider()`。
  - 这是 R0-3 关闭后的残留接口。建议删除参数或注释保留理由。

- **L-3: `TimelineCoordinateModel.zoomByDeltaSpan` 死代码**
  - 证据：`TimelineCoordinateModel.kt:68` `fun zoomByDeltaSpan(deltaSpanPx: Float)` 仍保留，但生产热路径无调用方（仅 `TimelineZoomFrameCoordinator.kt:5` 注释「禁止再累加 deltaSpan」）。
  - 与 R0-2「不得再依赖 deltaSpan」精神上存在张力。建议清理或加 `@Deprecated`。

### 已确认一致项

- 时间线硬门禁（AGENTS.md）4 项全部通过：拖动预览主 Surface / 缩放期间禁 seek/截图/解码 / 缩放每帧只重绘当前详情 / 松手后一次完整刷新恢复播放。
- SMB 凭证安全（生产路径）：`KeystoreCrypto` AES-GCM + AndroidKeyStore；`SmbSessionStore` 仅内存；`smb_stream.cpp:553/579` 仅打印 `pass_len`；`PathRedactor` 在 8 处调用点覆盖。
- UI 强制中文：`values/strings.xml` 默认简体中文；`MpvApp.kt` 强制 `Locale.zh_CN` + `locales_config.xml` 单 zh-CN。
- 文件清单合规：根仓与 mpv-android 子仓 `.gitignore` 完整；`jniLibs/` 软链接忽略；`build_output/` 忽略。

## 二、文档一致性对抗审查

### HEAD/版本漂移（严重，已在本审查中修复）

1. PROJECT-PROGRESS.md L93 声称 `HEAD=3d55f53`，实际仓库 HEAD=`975f77b`。V49 修订条目已 commit，HEAD 必然前进。
2. L62「当前开发基线」表写 `b5d2b9c`，L93「HEAD」字段写 `3d55f53`，自相矛盾。
3. L62 写「功能父 `d7a82a1`」，L93 写「功能父 `b5d2b9c`」，自相矛盾。

**修复**：V50 同步实际 HEAD=`975f77b`；功能父统一为 `b5d2b9c` Task A→D。

### 切片状态漂移

| 切片 | 文档声称 | 实际仓库状态 | 漂移 |
| --- | --- | --- | --- |
| R0-1 | Closed；`shouldSkipPlayingIdleFill` 仅 `playing∧speed≥2` | `TimelineController.kt:588/629/251` 命中；测试覆盖 | 一致 |
| R0-2 | 手感维度 Closed；生产热路径不得依赖 deltaSpan | 主码无 `zoomByDeltaSpan` 调用方；函数本身作为可疑死代码驻留（L-3） | 轻漂移 |
| R0-3 | Closed；`app/src/main` 无 `MainGrabThumbnailProvider` | Grep 0 命中 | 一致 |
| R0-4 | Closed；keyframes 表述已清除 | 计划/规范中 `keyframes` 残留均为历史背景或禁令 | 一致 |
| R0-5 | Closed；Token/主题保持 | `AndroidManifest.xml` 6 处 `AppTheme.Browser`；`colors.xml:56-65` 8 个 `player_chrome` token | 一致 |
| R0-THUMB-FILL | Partial；PLAY-A 已按选项 A 废止；标尺帧缓存为后续债 | `maybeSchedulePlayingLookaheadFill()` no-op；`playLookaheadOwnedPause` 主码 0 命中；`RulerFrameCache` 主码 0 命中 | 一致 |
| R0-7 | Critical；libsmb2 凭证仍未解决 | 见 C-1 | 一致 |

### 子文档引用漂移

V49 与「证据与审计」章节引用的 `docs/superpowers/{plans,reviews}/*.md` 全部存在；版本号核对（V1/V2/V3）全部一致。无缺失文件。

### 设备角色合规

5555 只读、5556 可写；文档层无未授权 push 痕迹；V46/V47/V49 多处「用户授权 commit、不 push」明确。

## 三、UI 原型对齐对抗审查

### 原型屏级覆盖

31 屏中 26 屏已实现，3 屏缺失（属 V1.5 后置范围），2 屏部分实现：

| 缺失屏 | 原型屏 | 范围 | 评估 |
| --- | --- | --- | --- |
| ⑥ 粘贴条 | V1.5 | 复制/移动·粘贴 | V1.5 后置，不违规 |
| ㉕ 传输列表 | V1.5 | 传输列表 | V1.5 后置，不违规 |
| ㉚ 冲突处理 | V1.5 | 复制/移动冲突 | V1.5 后置，不违规 |

| 部分实现屏 | 缺失内容 | 评估 |
| --- | --- | --- |
| ⑤ 长按菜单 | 视频/文件夹区分待核对 | 可接受 |
| ㉖ 媒体/源信息 | HDR 源信息、缓存信息分区未单独交付 | PRD V2 漏实现 |

### 主题/视觉漂移

- **黑底紫色已退役**：`values/colors.xml:26-43` 明确标注「R0-5-A：V3.5 原型浅暖蓝 Token」，`ui_acc=#185FA5`、`ui_acc2=#85B7EB`。
- `values/styles.xml:27` 注释「暗色主题：强调色为 V3.5 蓝（非紫）」。
- 已落地三套隔离主题：`AppTheme`（播放器黑底+深色玻璃 chrome）、`AppTheme.Browser`（浅暖蓝）、`AppTheme.Preference`（Material3 浅暖蓝）。
- **AGENTS.md「黑底紫色未获视觉验收」描述已过时**（用户已授权更新，AGENTS.md V3 已修正为「V3.5 浅暖蓝已落地」；本审查报告 V48 基线审查 §4 同步追加 V2 修订）。

### 时间线对齐

- 固定中线：`colors.xml` `player_tl_playhead=#FFA32D2D`（红色中线）；`TimelineStripView` 居中 playhead。
- 1:1 槽：`dimens.xml` `timeline_slot_width=48dp`、`timeline_slot_height=48dp`，满足 V37 决策。
- 主 Surface 预览：`player.xml` 中 `MPVView` 与 `timelineDetailRoot` 同级，未走 screenshot-raw/第二播放器。
- **重复定义漂移**：`player.xml:228-293` 内嵌 `timelineDetailRoot` 与 `view_timeline_detail.xml` 重复定义同一组件，存在维护漂移风险。

### 文案合规

- `values/strings.xml` 与 `values-zh-rCN/strings.xml` 全中文。
- **真实英文硬编码清单**（违规）：
  - `player.xml:109` `android:text="1.0×"`（速度 chip 默认值，应抽到 `@string/speed_default`）
  - `activity_smb_config.xml:80` `android:text="445"`（端口默认值，应抽到 `@string/smb_port_default`）
  - `dialog_advanced_menu.xml:115/125/135` `android:text="1"/"2"/"3"`（标签序号，应抽到 `@string/` 或用 `tools:text`）

### 截图旁证

`build_output/` 下 PNG/XML 截图证据充足（v2close_*.png、w5556_*.png、filmstrip_aspect_qa/*.png 等），按 `.gitignore` 不入库。V50 之前的 UI 审查 subagent 报「截图旁证完全缺失」是 glob 范围错（`**\*.png` 在根目录被 .gitignore 屏蔽）。

## 四、PRD 需求跑偏对抗审查

### PRD 核心需求 vs 实现状态

| 范围 | 状态 | 跑偏 |
| --- | --- | --- |
| V1 文件浏览器（V1-UI-1） | 全部满足 | 未跑偏 |
| V1 播放界面（V1-UI-2） | 全部满足 | 未跑偏 |
| V1 设置与诊断（V1-UI-3） | 全部满足 | 未跑偏 |
| V2 固定中线时间线基础规格 | 已齐 | 未跑偏 |
| V2 衍生交互（长按倍速 / 双击 / 横滑 / 收藏） | 漏实现 | 漏实现 |
| V2 HDR 源信息 / 缓存信息 | 漏实现 | 漏实现 |
| PRD §性能目标 100GB 4K 30 分钟 | 未验收 | 未验收 |
| PRD §验收原则 SMB 断线恢复 | 未验收 | 未验收 |

### 过度实现

R0-THUMB-FILL 系列切片（V24–V49 共 26 个版本）是 PRD V2「连续缩略图+拖动快速预览+精确 Seek」的工程实现细节，但已远超 PRD/文档 07 基础规格，进入「性能优化与观感打磨」层级。胶片槽几何 5 次重构（V25→V26→V35→V36→V37）属工程美学迭代，不在 PRD 验收项内。PLAY-A 播放中 lookahead owned-pause 自行设计并落地后又自行废止（V40→V48），未对应任何 PRD 强制需求。

### UI 强制中文（PRD V12）

合规。`values/strings.xml` 默认即简体中文；`MpvApp.kt` 强制 `Locale.zh_CN`；`locales_config.xml` 单 zh-CN。

### 硬解证据

合规（按豁免条款）。证据1（vaapi-copy 解码器名）✅；证据2（稳定帧 ≥30s）✅；证据3（intel_gpu_top）🔴（fnOS SSH 不可连，按 Overlay §4 显式豁免）；替代证据（CPU 对比 + GPU 频率 + 稳定帧）✅。文档 28 §6 表格已显式标注「部分证据闭环」。

### 总体结论

**轻微跑偏**。V1 范围全部满足，V2 时间线基础规格已齐；R0-THUMB-FILL 系列过度优化，PRD V2 衍生交互与性能验收漏做。建议下一切片补齐 PRD V2 衍生交互。

## 五、综合结论

| 维度 | 结论 |
| --- | --- |
| 代码 | 0 新增 Critical / 0 新增 High；R0-7 仍 Critical 开放；3 个 Low 待下一切片清理 |
| 文档 | HEAD 字段漂移已在 V50 修复；切片状态/子文档引用/设备角色全部一致 |
| UI | 主题已迁移 V3.5 蓝（AGENTS.md 旧描述待用户授权更新）；3 处英文硬编码 + `player.xml` 重复定义待下一切片清理 |
| PRD | 轻微跑偏；建议下一切片 `V2-INTERACT-1` 补齐 PRD V2 衍生交互 |

**审查通过**（0 新增 Critical / 0 新增 High）。R0-7 仍 Critical 开放，需用户授权另开切片。

## 六、建议下一切片

**`V2-INTERACT-1`**：PRD V2 衍生交互（长按倍速 / 双击快进后退 / 画面横滑 / 收藏 + HDR/缓存信息面板）。详见下一阶段 agent 提示词。

## 七、文件证据

- `e:\Qin\ai\redroid_player\github\libsmb2\test_smb2.c:16-20`、`test_smb2_b.c:14-18` — R0-7 硬编码凭证
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\timeline\TimelineController.kt:17,335-345,597-603` — L-1/L-2
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\java\is\xyz\mpv\timeline\TimelineCoordinateModel.kt:68` — L-3
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\layout\player.xml:109,228-293` — 英文硬编码 + 重复定义
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\layout\activity_smb_config.xml:80` — 端口硬编码
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\layout\dialog_advanced_menu.xml:115,125,135` — 序号硬编码
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\values\colors.xml:26-43,56-65` — V3.5 蓝 Token
- `e:\Qin\ai\redroid_player\github\mpv-android\app\src\main\res\values\styles.xml:27,50` — 主题定义
