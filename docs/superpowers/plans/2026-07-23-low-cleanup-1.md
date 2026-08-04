# LOW-CLEANUP-1 Implementation Plan

**修订历史:**

- V1 (2026-07-22): 初稿；内环②落盘。
- V2 (2026-07-22): 内环③ Agent-2 Must-Fix：锁定 Task E「读取」文案与显式 refresh 映射；B→D strings 串行；补 28 vs 17 口径、arrays 双边同步、Timeline 串行顺序与 preview 调用点核对。
- V3 (2026-07-22): 内环③ Agent-1 Must-Fix：收紧 Task A 修码范围（V56 Medium 不升级；改 native/`effectiveHwdec`/ABI/prefs 链的新 C/H 须另开切片）；补 preview 调用点文件清单；显式否决合并 DecodeMode 为 5 项。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 集中清理 V53/V54/V55 遗留 Low（注释/死代码/Token/zh-rCN key）并补做 R0-8 内环⑥对抗审查，行为不变。

**Architecture:** 技术债清理切片，主工作流 `refactoring`（行为等价）。子任务 A 为流程合规审查；B 补双语 key；C/E 为 UI Token/布局对齐；D 保留 DecodeMode 6 项并文档化与原型 5 项偏差（保护 R0-8）；F 删除时间线死参数/死方法并修正注释标号。

**Tech Stack:** Kotlin / Android XML resources / Robolectric 单测 / adb 5556 真机 / 文档 Markdown

## Global Constraints

- 主工作流：`refactoring`（不改变外部可观察行为；UI Token 化与字段化仅视觉/结构对齐）
- 禁止触碰 `github/libsmb2/`（R0-7 Critical）
- 5555 只读；真机安装仅 `192.168.192.159:5556`
- 时间线硬门禁：主 Surface 预览；缩放禁 seek/截图/解码/SMB；每帧只重绘当前详情条；松手一次完整刷新
- 新增日志必须走 `PathRedactor`
- 不得标 V2 完整交付 Closed / Task E 全契约 Closed
- **共享串行（禁止并行改同一文件）：**
  1. `values-zh-rCN/strings.xml`（及 `values/strings.xml`）：**B 完成后再 D**（D 的 label 软对齐并入 B 亦可）
  2. `DecodeMode.kt` → `DecodeModePanel.kt` → `DiagnosticsHudController.kt`
  3. `TimelineCoordinateModel.kt` → `TimelineController.kt` → 测试/`MPVActivity`（F 顺序钉死）
- 基线 HEAD=`394411d`；基线单测 **293** 通过 / 0 失败；`:app:assembleDefaultDebug` BUILD SUCCESSFUL
- 已知文档债：`docs/superpowers/reviews/2026-07-22-v54-v55-cross-slice-adversarial-review.md` 在 git 中为 **0 字节空文件**；本切片以 `PROJECT-PROGRESS.md` V56 条目与用户任务清单为 Low 清单真源，不在本切片重写整份 V56 报告（仅在审查报告中标注）
- R0-8 证据：脚本在 `build_assets/r0_8_qa/`；真机产物期望 `build_output/r0_8_qa/`（缺失则本切片复采到 `build_output/low_cleanup_1_qa/r0_8_recheck/`）

---

## 决策锁定（计划审前固定）

### D：DecodeMode 枚举 — **否决合并为 5 项；保留 6 项**

| 选项 | 结论 |
| --- | --- |
| 合并为原型 5 项 | **否决**（显式否决 V56「对齐原型 5 项」建议中的合并路径） |
| 理由 | R0-8 计划 §11.3 硬性要求枚举 6 项（含独立 `VAAPI`/`VAAPI_COPY`）；`shouldShowFallback` 对二者语义不同（`VAAPI` 接受 `vaapi*`，`VAAPI_COPY` 严格 `vaapi-copy`）；合并会破坏 R0-8 ABI/`effectiveHwdec()` 回退链与既有 prefs `vaapi` |
| 文档动作 | 计划本节 + 对抗审查 + `PROJECT-PROGRESS` V57 写明「原型屏㉗ 列 5 项为简化示意；实现保留 6 项以支持 VAAPI 直连 vs copy 调试；**否决合并**」 |
| UI 软对齐（最小） | 仅改 `decode_mode_vaapi_copy` 文案为 `VA-API (copy)`（与原型标签一致）；**不**从枚举/arrays values 删除 `vaapi` |

### E：诊断 HUD — **字段化（5 个独立 TextView）**

| 选项 | 结论 |
| --- | --- |
| 保留单 monospace | 否（与屏㉓ 分块不符） |
| 字段化 | **是**：XML 拆为 5 行 + 可选备注行；`refresh()` **按 View id 显式赋值**（禁止仅靠文案 `associate`） |
| 文案锁定 | 将 `R.string.diag_speed` 值由「速度」改为「读取」（对齐原型屏㉓ / 真机验收用语）；同步 `values/` + `values-zh-rCN/`；更新 `DiagnosticSnapshotTest` 期望 |
| 映射表（锁定） | `diagnosticsHudDecode` ← decode 行；`diagnosticsHudSpeed` ← speed/读取行；`diagnosticsHudDropped` ← dropped；`diagnosticsHudCache` ← cache；`diagnosticsHudSmb` ← smb；`diagnosticsHudNote` ← note（空则 GONE） |
| 行为不变 | 继续 `collectSnapshot()` + `PathRedactor`；不改数据源字段语义 |

---

## 文件地图

| 子任务 | 创建/修改 | 测试 |
| --- | --- | --- |
| A | Create: `docs/superpowers/reviews/2026-07-22-r0-8-vaapi-harddec-adversarial-review.md` | 对照 `git show c3eff32` + `build_output/r0_8_qa/`（若缺失则标证据缺口 + 复跑三证据） |
| B | Modify: `values-zh-rCN/strings.xml`（补齐缺失 key，实测 **28**；含空 summary） | 脚本 diff 0 缺失 |
| C | Modify: `DecodeModePanel.kt` + `colors.xml`（`player_decode_selected`/`player_decode_unselected`） | Token 门禁测试；真机选中态为 `ui_acc` 蓝 |
| D | Modify: `values/strings.xml` + `values-zh-rCN/strings.xml` + **`values/arrays.xml` + `values-zh-rCN/arrays.xml`**（软对齐文案）；文档说明偏差；**不**改枚举成员数 | `DecodeModeTest` 仍 `entries.size == 6` |
| E | Modify: `view_diagnostics_hud.xml`、`DiagnosticsHudController.kt`、`diag_speed` 文案「读取」 | HUD 字段 ID 绑定测试 + `DiagnosticSnapshotTest` 期望更新 |
| F | Modify: `TimelineCoordinateModel` → `TimelineController` → 测试/`MPVActivity`；注释 L-1/L-4 | 全量 timeline；grep 清零第二位置 preview |

---

### Task A: R0-8 内环⑥对抗审查补做

**Files:**

- Create: `docs/superpowers/reviews/2026-07-22-r0-8-vaapi-harddec-adversarial-review.md`
- Read-only: `git show c3eff32`、`docs/superpowers/plans/2026-07-22-r0-8-vaapi-harddec.md` §10.4/§11
- 证据真源：`build_output/r0_8_qa/`（three_evidence / hud_fallback / stability_30min）；**勿与** `build_assets/r0_8_qa/`（仅采集脚本）混用

**修码范围门禁（Must-Fix / 行为不变）：**

- 本切片目标是 Low 清理 + 行为等价；Task A 以**生成审查报告**为主
- V56 已记 Medium（GPU 负载 / 稳定帧未采）**不得**升级为本切片代码 Must-Fix；记入报告即可
- 若审查新发现需改 **native / `effectiveHwdec` / ABI / prefs 回退链** 的 Critical/High：记入报告并 **另开切片**，禁止在 LOW-CLEANUP-1 默改
- 仅当新 C/H 属于本切片已列范围（Token / strings / HUD 字段视图 / 注释 / 死代码签名）时，才允许本切片顺手修

**Interfaces:**

- Consumes: R0-8 commit diff + 既有真机证据
- Produces: 对抗审查报告（5 纬度）；报告结论 PASS / PASS-WARN；0 未修复且属本切片范围的 C/H

- [ ] **Step 1:** `git show c3eff32 --stat` 与关键源文件复核 `effectiveHwdec` / fallback / native 打包声明
- [ ] **Step 2:** 对照 §11 十二条验收准则逐项填 PASS/FAIL/PARTIAL + 证据路径（真源 `build_output/r0_8_qa/`）
- [ ] **Step 3:** 若证据目录缺失关键子项，在 5556 复采到 `build_output/low_cleanup_1_qa/r0_8_recheck/`；稳定性可引用 V55 摘要
- [ ] **Step 4:** 独立 search subagent 复核报告；按上方修码范围门禁处理新问题

---

### Task B: zh-rCN 缺失 key 补齐

**Files:**

- Modify: `github/mpv-android/app/src/main/res/values-zh-rCN/strings.xml`
- Reference: `values/strings.xml`（默认已是简体中文，翻译值复制一致）
- **串行：** 本任务写完 zh-rCN 后再做 Task D（D 不得与 B 并行改同一文件）

### 口径：28 vs 文档「17」/口头「21」

- V53/V56 写「缺 17 key」= V52 业务新增核心（三段标题 3 + HDR 字段 + 收藏 4 + 长按倍速等）
- 本切片基线脚本按「默认 values 全部非 `translatable=false` 且 zh-rCN 缺失」实测 **28**：含上述 17 + 7 个空 `pref_header_*_summary` + `timeline_hud_placeholder` + `menu_switch_orientation` + 其余边角
- 验收以脚本 `missing=0` 为准，不卡「必须恰好 17/21」

**缺失清单（基线实测 28；含空 summary）：**

```text
timeline_hud_placeholder
media_info_section_basic / media_info_section_hdr / media_info_section_playback
media_info_hdr_encoding / media_info_hdr_type / media_info_color_primaries
media_info_color_matrix / media_info_color_range / media_info_framerate
media_info_bitrate / media_info_hwdec / media_info_cache / media_info_dropped
long_press_speed_label / pref_long_press_speed_title
player_menu_favorite / player_favorite_added / player_favorite_exists / player_favorite_root_missing
pref_header_general_summary / pref_header_video_summary / pref_header_ui_summary
pref_header_gestures_summary / pref_header_developer_summary
pref_header_advanced_summary / pref_header_about_mpv_summary
menu_switch_orientation
```

- [ ] **Step 1 (RED):** 运行缺失 key 脚本，期望 missing>0
- [ ] **Step 2 (GREEN):** 从 `values/strings.xml` 复制同名条目到 zh-rCN（保持 UTF-8）
- [ ] **Step 3:** 复跑脚本，期望 missing=0

---

### Task C: DecodeModePanel Token 化

**Files:**

- Modify: `github/mpv-android/app/src/main/res/values/colors.xml`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/DecodeModePanel.kt`

**Interfaces:**

- 新增颜色（建议）：
  - `player_decode_selected` → `@color/ui_acc`（#185FA5）
  - `player_decode_unselected` → `#33FFFFFF`（或引用既有 chrome 半透明白）

- [ ] **Step 1 (RED):** 断言生产代码不含 `0xFF3949AB`（可用 `DecodeModePanelTokenTest` 或 grep 门禁测试）
- [ ] **Step 2 (GREEN):**

```kotlin
val selected = ContextCompat.getColor(context, R.color.player_decode_selected)
val unselected = ContextCompat.getColor(context, R.color.player_decode_unselected)
setBackgroundColor(if (mode == current) selected else unselected)
```

- [ ] **Step 3:** 文本色继续 `@color/ui_bar_on_dark` / `Color.WHITE` 可暂留；选中态背景必须 Token

---

### Task D: DecodeMode 原型偏差文档化（代码最小）

**Files:**

- Modify: `values/strings.xml` + `values-zh-rCN/strings.xml`：`decode_mode_vaapi_copy` → `VA-API (copy)`
- Modify: `values/arrays.xml` + `values-zh-rCN/arrays.xml`：对应 `<item>VAAPI-copy</item>` → `VA-API (copy)`（双边同步）
- Modify: 本计划决策节已锁定；V57 / 对抗审查复述
- **串行：** 必须在 Task B 完成之后改 zh-rCN strings
- **禁止**: 删除 `DecodeMode.VAAPI`；禁止改 `effectiveHwdec()` 回退链；禁止从 arrays values 删除 `vaapi`

- [ ] **Step 1 (RED):** `DecodeModeTest` 保持 `entries.size == 6` 绿
- [ ] **Step 2:** 软对齐 label + **双边** arrays entries 同步
- [ ] **Step 3:** 文档写明偏差理由（见上决策锁定）

---

### Task E: 诊断 HUD 字段化

**Files:**

- Modify: `values/strings.xml` + `values-zh-rCN/strings.xml`：`diag_speed`「速度」→「读取」
- Modify: `view_diagnostics_hud.xml`、`DiagnosticsHudController.kt`
- Test: `DiagnosticSnapshotTest`（期望「读取」）；新增 `DiagnosticsHudFieldBindingTest`

**XML 结构（示意）：**

```xml
<!-- 删除单一 diagnosticsHudBody；新增 5 行 -->
<TextView android:id="@+id/diagnosticsHudDecode" ... />
<TextView android:id="@+id/diagnosticsHudSpeed" ... />  <!-- 文案=读取 -->
<TextView android:id="@+id/diagnosticsHudDropped" ... />
<TextView android:id="@+id/diagnosticsHudCache" ... />
<TextView android:id="@+id/diagnosticsHudSmb" ... />
<TextView android:id="@+id/diagnosticsHudNote" android:visibility="gone" ... />
```

- [ ] **Step 1 (RED):** inflate 后 `diagnosticsHudBody` 不存在；5 新 id 非 null；`diag_speed` 期望「读取」失败
- [ ] **Step 2 (GREEN):** 改文案 + XML + 显式 refresh（**禁止**文案 associate）：

```kotlin
val snap = collectSnapshot()
decodeView?.text = "${ctx.getString(R.string.diag_decode)}: ${snap.preferredLabel} → ${snap.actualDecoder}"
speedView?.text = "${ctx.getString(R.string.diag_speed)}: ${snap.speedText}"
droppedView?.text = "${ctx.getString(R.string.diag_dropped)}: ${snap.droppedFrames}"
cacheView?.text = "${ctx.getString(R.string.diag_cache)}: ${snap.cacheText}"
smbView?.text = "${ctx.getString(R.string.diag_smb)}: ${snap.smbText}"
noteView?.apply {
    if (snap.fallbackNote.isBlank()) visibility = View.GONE
    else { visibility = View.VISIBLE; text = "${ctx.getString(R.string.diag_note)}: ${snap.fallbackNote}" }
}
```

- [ ] **Step 3:** 确认 `smbStatusFromPath` / `PathRedactor` 路径未改

---

### Task F: V53 遗留注释 + 时间线死代码

**Files:**

- Modify: `TouchGestures.kt:296` `H3` → `H1`
- Modify: `MPVActivity.kt:2488` 倍速注释改为描述性（去掉「硬门禁 M2」过强措辞）
- Modify: `TimelineCoordinateModel.kt` 删除 `zoomByDeltaSpan`（及仅为其服务的 `MIN_ZOOM_FACTOR`）
- Modify: `TimelineController.kt` 删除 `preview` 形参
- Modify: 全部调用点改为 named 参数（优先 `TimelineController(host = …, enabled = …)`）；删除第二位置 `RecordingPreview()` / `preview =`
- Modify: `TimelineCoordinateModelTest.kt` 删除 `deltaSpan_bypass_stillLinearForComparison`
- Modify: `MPVActivity` 去掉 `DisabledPreviewProvider` 仅因构造传入的死参数（若局部变量无他用则删）

**串行顺序（钉死）:** `TimelineCoordinateModel` → `TimelineController` 签名 → 测试/`MPVActivity`

**`preview` 调用点清单（约 50 处；删形参后须清零）：**

- 生产：`MPVActivity.kt`（`TimelineController(host, preview, …)` + 局部 `DisabledPreviewProvider`）
- 测试：`TimelineControllerScrubTest.kt`、`TimelinePlayingPathZeroSideEffectTest.kt`、`TimelineThumbSafeFillGateTest.kt`、`TimelinePausedAdjacentFillTest.kt`、`TimelinePinchZoomZeroSideEffectTest.kt`、`TimelinePlayingLookaheadFillTest.kt`、`TimelineIdleThumbnailFillTest.kt`、`TimelineStripViewZoomHotPathTest.kt`、`TimelinePlaybackPerfTest.kt`
- **保留**：`ZOOM_SENSITIVITY`、`SPAN_VELOCITY_LOG_GAIN`（velocity 热路径仍用）；仅删 `zoomByDeltaSpan` + `MIN_ZOOM_FACTOR`（若无他用）

- [ ] **Step 1 (RED):** 先删测试对 `zoomByDeltaSpan` 的调用；再删方法
- [ ] **Step 2 (GREEN):** 跑 `TimelineCoordinateModelTest`
- [ ] **Step 3 (RED→GREEN):** 删 `preview`；按上表清零；grep 无残留；全量 timeline 绿
- [ ] **Step 4:** 注释 L-1/L-4 修正
- [ ] **Step 5:** 5556 拖动预览 + 双指缩放回归（见真机清单）

---

### Task G: 全量验证 + 真机 7 场景 + 文档 + commit

**真机证据目录（不入库）:** `build_output/low_cleanup_1_qa/`

| # | 场景 | 通过标准 |
| --- | --- | --- |
| 1 | 拖动预览 15s | 帧跟随；松手恢复播放 |
| 2 | 双指缩放 | 缩放中暂停；松手恢复 |
| 3 | 解码模式 AUTO→VAAPI_COPY→SOFTWARE→AUTO | HUD 解码器对应 |
| 4 | 诊断 HUD 5 字段 | 解码/读取/丢帧/缓存/SMB 可见 |
| 5 | 收藏 | 首页快速访问 + 重启持久化 |
| 6 | HDR/缓存信息面板 | 三段标题显示 |
| 7 | R0-8 `hwdec-current=vaapi-copy` | logcat 证据 |

每项：logcat + uiautomator dump + 截图；汇总 `low_cleanup_1_qa_summary.txt` PASS/FAIL。

- [ ] **Step 1:** `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug`
- [ ] **Step 2:** 5556 安装通用 APK；跑 7 场景
- [ ] **Step 3:** 内环⑥ 5 纬度对抗审查（含 A 报告）；0C/0H
- [ ] **Step 4:** `PROJECT-PROGRESS.md` → V57；新增本切片对抗审查
- [ ] **Step 5:** commit（中文 message；不 push）

---

## 内环⑥审查纬度（本切片）

| 纬度 | 检查点 |
| --- | --- |
| 需求 | A–F 验收勾选；D/E 决策与交付一致 |
| 模块 | DecodeModePanel Token；HUD 字段；Timeline 签名 |
| 交叉 | `effectiveHwdec` 未破；PathRedactor 覆盖；prefs `vaapi` 仍可 resolve |
| 回归 | 293+ 单测绿；5556 7 场景；时间线硬门禁 |
| 文档 | V57；R0-8 审查报告；偏差说明；空 V56 文件标注 |

## 回滚

`git revert` 本切片单一 commit；不触及 libsmb2；时间线行为应与 `394411d` 等价。
