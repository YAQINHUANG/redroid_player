# V1-UI-3 设置与诊断 Implementation Plan

**工作流声明：** 使用 `codex-engineering-workflows`，主工作流：`feature-addition`。专项叠加：`writing-plans`（本文）、后续 `test-driven-development` / `subagent-driven-development`。

**修订历史:**

- V1-skeleton (2026-07-16): 内环①脏树分类 + ②计划骨架落盘。③三路只读审计划**未执行**，待另起一步合并为 V2。
- V2 (2026-07-16): 内环③三路只读审计划合并（范围/架构/安全）；见 §「③ 审计划合并（V2）」。**视为批准，可进入④。**

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.

**Goal:** 落地 V3.5 屏㉒–㉛（排除 V1.5/已完成项）：设置可保存、诊断 HUD、媒体信息、解码模式真面板、SMB 根编辑删除重排、Open URL/Intent；去掉 V1-UI-2 菜单 Decode/Diagnostics 假 Toast。

**Architecture:** 单 module（`github/mpv-android/app`）内新增 `settings/`、`diagnostics/` 包；复用 `PreferenceActivity`、`ManualSmbRootDao`、`PlaylistDialog`、`ManualRecentDao`、`Utils.OpenUrlDialog`。mpv 控制经 `MPVLib`/`MPVView`；诊断与路径展示强制脱敏。

**Tech Stack:** Kotlin + View/XML + SharedPreferences + JUnit4（`:app:testDefaultDebugUnitTest`）

## Global Constraints

- 底座冻结 mpv-android；禁止新播放器库
- UI 只经 `MPVLib` / `MPVView`
- SMB 密码禁止写入日志、URI、诊断 HUD、关于导出
- `github/mpv-android/` 整树 untracked，直接改
- 用户可见文案强制简体中文（PRD V12 / Overlay）；代码注释中文；commit 中文；技术标识可保留英文
- UTF-8 无 BOM；默认不 push
- UX 基线：`ui-prototype-v3.html` V3.5

---

## 1. 基线（内环① · 脏树分类）

| 类别 | 状态 | 说明 |
| --- | --- | --- |
| HEAD | `918a5be` | 已提交基线 |
| Tracked 修改 | **无** | `git diff --name-only` 为空 |
| Staged | **无** | `git diff --cached --name-only` 为空 |
| Untracked 总计 | **~1875 项** | 含构建脚本、证据、build_output 等 |
| **`github/mpv-android/`** | **整目录 untracked** | V1-UI-1/2 代码在此；本切片主要改动区 |
| `github/libmpv/` 等 | untracked | 与 mpv-android 并列，非本切片主改区 |
| `docs/design/` | tracked，当前无未提交修改 | 进度/审核文档仅⑧串行更新 |

**① 操作：** 仅分类记录，**未删除任何文件**。

---

## 2. 范围

### 2.1 纳入

| 屏 | 最小交付 |
| --- | --- |
| ㉒ 播放列表 | 增强 `PlaylistDialog`：分区 Playlist + Resume（`ManualRecentDao`）；★ 收藏可空；**不含**拖拽排序（原型有、V1 明确不做） |
| ㉓ 诊断 HUD | `DiagnosticsHudController`：preferred / `hwdec-current` / drop / cache / speed / SMB host:port；preferred≠actual 时 Note=Fallback |
| ㉔ 设置 | 复用既有 `PreferenceActivity` 子页（General/Gesture/Video 等已在 mpv-android）；根页**仅增** SMB Roots / Open 入口；解码走㉗ 面板或 General 内 `decode_mode` pref |
| ㉖ 媒体信息 | `MediaInfoPanel` V1 最小：分辨率/编码/轨摘要/脱敏路径 |
| ㉗ 解码模式 | `DecodeModePanel` **四档**（Auto / MediaCodec / MediaCodec-copy / Software）；**不含**原型独立「VA-API 行」（Redroid 由 Auto 的 hwdec 链 `mediacodec,mediacodec-copy` 覆盖）；写 `decode_mode` + 同步 legacy `hardware_decoding` + 运行时 `MPVLib.setPropertyString("hwdec", …)` |
| ㉘ SMB 根 | `SmbRootManageActivity` 编辑/删除/重排；`SmbConfigActivity`→Dao+Keystore，停写明文 `smb_pass` |
| ㉛ 打开方式 | `OpenActivity`（URL + Recent/SMB chip）+ 既有 ACTION_VIEW；拒 `user:pass@` |

### 2.2 排除

- ㉕ 传输、㉚ 冲突 → V1.5
- ㉙ 新建文件夹 → V1-UI-1 已有
- V2 固定中线 / Enter timeline → 仍 Toast「Timeline coming in V2」
- HDR/码率/缓存 MiB 详情 → V2 或本切片有意降级
- ㉒ 播放列表**拖拽排序** → 本切片不做（非 Overlay 退出门禁）

> **范围注：** Overlay「V3.5 屏㉒–㉛」指**功能簇**（设置/诊断/SMB/Open/列表增强），非编号 ㉒–㉛ 连续 12 屏全做；㉕/㉙/㉚ 已按上表排除。

### 2.3 硬门禁（切片内）

- Decode/Diagnostics 菜单必须接真实现，禁止假 Toast
- 诊断字段不得含 password / encryptedPass 明文
- 路径脱敏：`user:pass@` 剥掉；仅显示 host/share/path
- `hardware_decoding` 与 `decode_mode` 兼容：`decode_mode` 优先

---

## 3. 退出门禁（4 条）

1. **设置可保存** — decode_mode / 手势等 prefs 重启后仍在
2. **诊断显示** — HUD 可见 preferred→actual、drop/cache/speed/SMB；无密码
3. **SMB 根可编辑** — 增删改重排经 Dao+Keystore，无明文 `smb_pass` 新写入
4. **Intent 可打开** — OpenActivity + ACTION_VIEW 可打开合法 URL/路径；含凭证 URI 被拒

（对齐 Overlay：`设置可保存+诊断显示+SMB根可编辑+Intent可打开`）

---

## 4. 架构草图

```text
is.xyz.mpv
├── settings/       DecodeMode.kt, PathRedactor.kt, SmbRootManageActivity.kt
├── diagnostics/    DiagnosticSnapshot.kt, DiagnosticsHudController.kt, MediaInfoPanel.kt
├── player/         DecodeModePanel.kt, PlayerMenuPopup.kt（去 Toast）
├── OpenActivity.kt
└── preferences/    PreferenceActivity.kt（根页入口）
```

关键映射：`DecodeMode` ↔ prefs `decode_mode` ↔ mpv `hwdec`；启动时 `MPVView.initOptions` 读 prefs，缺省回退 `hardware_decoding` boolean。播放中改档：`DecodeModePanel.applyMode` → prefs + 即时 `hwdec` property。

**Intent 分轨（架构硬约束）：** mpv-android 遗留 Intent extra `decode_mode`（`Byte`，2=软解）**仅** push file-local `hwdec`，**不得**写入 SharedPreferences；用户持久化设置**只**走 `DecodeMode.PREF_KEY`（string）。实现时禁止两键混读。

---

## 5. 共享文件串行约束

| 文件/区域 | 约束 |
| --- | --- |
| **`MPVActivity.kt`** | 多 Task 接线点（HUD 刷新、菜单回调、Open 入口）；**禁止多 agent 并行修改** |
| **`BaseMPVView.kt`** | SMB 根加载（Dao→`smbAddRoot`）；与 `CredentialMigration` 同波次串行 |
| **`preferences_root.xml` / `pref_general.xml`** | 根页 SMB/Open 入口与 `decode_mode` ListPreference 同一切片串行 |
| **prefs**（`decode_mode` / `hardware_decoding` / SMB legacy 键） | Task 4/8/9 写路径需串行；`decode_mode` 写时同步 legacy boolean；Dao 非空后**禁止**再读 `smb_pass` |
| **`docs/design/23-项目进度与阶段状态.md`** | 仅内环⑦串行更新 |
| **`docs/design/27-对抗性审核记录.md`** | 仅内环⑥/⑧串行追加 |

可并行：纯逻辑新文件（`DecodeMode` / `PathRedactor` / `DiagnosticSnapshot`）+ 对应 `*Test.kt`；新建 panel/layout（不含 Activity 接线）。

---

## 6. TDD 策略

| 层 | 策略 |
| --- | --- |
| **prefs / 解析 / 脱敏** | 优先单元测试：`DecodeModeTest`、`PathRedactorTest`、`DiagnosticSnapshotTest`、`SmbRootOrder` 等；RED→GREEN→REFACTOR |
| **UI / Activity** | 最小集成：菜单不再 Toast；HUD toggle；Open 拒凭证 — 以手工 + 构建验证为主，不强求 Espresso 全覆盖 |
| **安全** | 单测断言 redact 后无 `secret`/password 子串；构建后 `logcat \| findstr password` 清单 |

建议波次：纯逻辑 TDD（1–3）→ 面板+Activity 串行接线（4–6）→ SMB/Open/设置（7–10）→ Playlist 增强（11）→ 构建验证（12）。

---

## 7. 安全检查点

- SMB 密码 **不得** 进入：HUD 行、logcat、关于/导出、Intent URI、`OpenUrlDialog` 校验通过的路径
- `PathRedactor` 覆盖 `scheme://user:pass@host` 与 `?password=`/`passwd`/`pass` 查询参数；**V1 不承诺** `\\host\share` UNC 凭证格式（Open 拒 `user:pass@` 已覆盖 URI 主路径）
- `SmbConfigActivity` 保存：Keystore 加密 + Dao；清除 legacy 明文 `smb_pass`
- `BaseMPVView.initialize`：优先 Dao 解密注入；日志仅 host/share；legacy `smb_pass` 仅作迁移前回退
- 启动时执行 `CredentialMigration`（Dao 空且 legacy SP 有值 → 加密入库并清键）
- `MPVActivity`/`FilePickerActivity` 等 **Log 输出 path 前** 经 `PathRedactor.redact`（④ Task 验收项）
- `AboutActivity` 日志区仅 mpv 特性列表；若扩展「复制日志」须全量 redact
- OpenActivity / `Utils.OpenUrlDialog`：拒绝含 `user:pass@` 或凭证 query 的 URL 并 Toast

---

## 8. 实施拆分（内环 ④→⑧）

### ④ TDD 执行（编码主阶段）

- **最小可交付：** Task 0 基线单测绿 → Task 1–3 纯逻辑 TDD 绿 → Task 4–11 功能接线完成 → Task 12 构建验证通过
- **涉及文件：** `settings/*`、`diagnostics/*`、`player/DecodeModePanel.kt`、`MPVActivity.kt`、`MPVView.kt`、`SmbConfigActivity.kt`、`SmbRootManageActivity.kt`、`OpenActivity.kt`、`PreferenceActivity` + 对应 layout/xml
- **风险点：** `MPVActivity` 并发改冲突；`decode_mode` 与 Intent Byte 同名异义需分轨；SMB 明文迁移遗漏

### ⑤ 单测回归

- **最小可交付：** `:app:testDefaultDebugUnitTest` BUILD SUCCESSFUL；新增测试全部绿
- **涉及文件：** `app/src/test/java/is/xyz/mpv/**/*Test.kt`
- **风险点：** Windows 缺 `sdk.dir`；Room/codegen 与 Manual*Dao 测试环境不一致

### ⑥ 对抗审核 / 真机清单

- **最小可交付：** 内环⑥四维审核（安全/架构/测试/范围）结论落 `27`；真机项可标 pending
- **涉及文件：** 全切片改动集；`PlayerMenuPopup` 菜单契约
- **风险点：** Redroid offline 阻塞真机；密码 grep 漏网

### ⑦ 文档同步

- **最小可交付：** `23` 进度 V23+；`27` 追加本轮审核记录；计划本文 §9 完成判定填实
- **涉及文件：** `docs/design/23-项目进度与阶段状态.md`、`docs/design/27-对抗性审核记录.md`、本计划 §9
- **风险点：** 多 agent 并行改 23/27

### ⑧ Commit

- **最小可交付：** 中文 commit；tracked 文档纳入；`github/mpv-android` 仍为 untracked 时在完成报告注明路径
- **涉及文件：** 同上 + 代码树
- **风险点：** 误 push；compileSdk/Gradle 环境差异

---

## 9. 构建与验证（命令清单 · 不执行）

```bat
cd E:\Qin\ai\redroid_player\github\mpv-android
gradlew.bat :app:testDefaultDebugUnitTest
gradlew.bat :app:assembleDefaultDebug
```

WSL mpv-android 构建（可选，与 V1-UI-1/2 一致）：

```bash
cd /mnt/e/Qin/ai/redroid_player/github/mpv-android
./gradlew :app:assembleDefaultDebug
```

设备验收（能连则测）：

```bat
adb connect 192.168.192.159:5555
adb install -r build\outputs\apk\default\debug\app-default-debug.apk
adb logcat -d | findstr /i "password passwd secret"
```

---

## 10. ③ 审计划合并（V2）

**审阅方式：** 2026-07-16 三路只读审（对照 `docs/PROJECT-AGENT-OVERLAY.md`、`docs/design/ui-prototype-v3.html` ㉒–㉛、`docs/design/16-分阶段开发计划.md` V1-UI-3 段、既有 mpv-android 脏树）。

### 10.1 范围审

| # | 发现 | 处置 |
| --- | --- | --- |
| R-S1 | Overlay 退出门禁（设置可保存+诊断+SMB 根+Intent）与 §3 四条件一致 | **采纳**（无改） |
| R-S2 | 纳入 ㉒㉓㉔㉖㉗㉘㉛ 与原型/16 计划一致；㉕㉚→V1.5、㉙→V1-UI-1、Timeline→V2 排除正确 | **采纳** |
| R-S3 | 计划写㉗「四档」与原型五档+「优先顺序」行不一致 | **采纳修订** → §2.1：V1 四档，VA-API 不单独成行；优先顺序只读（Auto hwdec 链） |
| R-S4 | 原型㉒含拖拽排序，计划未声明 | **采纳修订** → §2.1/§2.2 明确不做 |
| R-S5 | ㉔「完整设置页」易误解为重做全部 set-row | **采纳修订** → §2.1：复用既有子页，本切片只增 SMB/Open |
| R-S6 | Overlay 写「屏㉒–㉛」编号含㉕㉙㉚ | **采纳修订** → §2.2 功能簇脚注 |
| R-S7 | 未发现 V1.5 复制/移动/传输或 V2 时间线越界项 | **采纳**（无改） |

### 10.2 架构审

| # | 发现 | 处置 |
| --- | --- | --- |
| R-A1 | UI 只经 `MPVLib`/`MPVView`；`DecodeMode.resolve`→`initOptions` 路径正确 | **采纳** |
| R-A2 | Intent extra `decode_mode`（Byte）与 prefs `decode_mode`（string）**同名异义** | **采纳修订** → §4 Intent 分轨硬约束 |
| R-A3 | 播放中改解码须 prefs + 即时 `hwdec`，非仅重启生效 | **采纳修订** → §4 |
| R-A4 | `MPVActivity` 串行约束必要；缺 `BaseMPVView`/`preferences_root.xml` | **采纳修订** → §5 |
| R-A5 | `hardware_decoding`↔`decode_mode` 双写契约已覆盖 | **采纳** |
| R-A6 | 建议④ Task 顺序：纯逻辑→面板→**单线程** `MPVActivity` 接线→SMB/Open | **采纳**（与 §6 波次一致，无改） |

### 10.3 安全审

| # | 发现 | 处置 |
| --- | --- | --- |
| R-SEC1 | 红线「密码不进 HUD/日志/URI/导出」与 §7 一致 | **采纳** |
| R-SEC2 | `PathRedactor` 已覆盖 authority 凭证与 query；单测已有 | **采纳** |
| R-SEC3 | `BaseMPVView` 仍可读 legacy `smb_pass` 回退 | **采纳修订** → §5/§7：Dao 优先 + 启动 `CredentialMigration` |
| R-SEC4 | `MPVActivity`/`FilePickerActivity` 存在未 redact 的 path Log | **采纳修订** → §7 ④ 验收 |
| R-SEC5 | `AboutActivity` 当前仅特性日志；扩展导出须 redact | **采纳修订** → §7 |
| R-SEC6 | Open/Dialog 拒 `user:pass@` 已在脏树实现 | **采纳**（④ 回归验证） |
| R-SEC7 | 提议增加 `encryptedPass` 字段进 HUD — **过度** | **不采纳**（Hud 只显示 host:port） |

### 10.4 合并修订项摘要

1. §2.1 ㉒/㉔/㉗ 范围措辞收紧（无拖拽排序、四档解码、设置复用）
2. §2.2 功能簇脚注 + 拖拽排序排除
3. §4 Intent `decode_mode` Byte 与 prefs 分轨
4. §5 增 `BaseMPVView`、`preferences_root.xml` 串行
5. §7 增 CredentialMigration、Log redact、About 导出约束

**③ 结论：** 计划 V2 **批准**；范围/架构/安全无阻断项；遗留风险在④ 按 §5 串行与 §7 清单验收。

---

## 11. 完成判定（切片结束时填写）

1. 代码修改清单：见 `github/mpv-android/`（untracked）— `settings/`、`diagnostics/`、`player/DecodeModePanel.kt`、`OpenActivity.kt`、`SmbRootManageActivity.kt`、`PlaylistDialog` Resume、`preferences_root.xml`、`MPVActivity` 接线；④ 补 `CredentialMigration` 启动、`PathRedactor` Log；第十三轮后补 `filepath` 凭证拦截、标题/通知脱敏、`AppCompatDelegate` zh-CN、隐藏 `hardware_decoding` UI。
2. 构建结果：Windows 调试 APK 可用（缺完整 SMB JNI 时勿做浏览验收）；WSL 全量 APK `build_output/app-default-x86_64-wsl-debug.apk`（`wsl -d Ubuntu`）。
3. 设备测试：✅ Redroid 四门禁已过（23 V26，截图 `build_output/v1ui3_*.png`，英文 UI 时代）；单测 74 GREEN。中文 UI 源码已落地，**en-US 设备中文复验截图待补**。
4. 进度文档：`23` V29、`27` 第十二/十三轮、`19` V5。
5. 遗留：收藏播放列表可空；中文 UI 真机复验截图；V2 计划未落盘。
6. 下一切片：V2 固定中线时间线。

---

**视为批准，下一阶段立刻进入④。**
