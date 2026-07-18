# 安全 (a690dec6-ee2b-4b62-bce5-0f7e5319f22c)

SUMMARY: V2 时间线安全对抗审核结论为 **PASS_WITH_FIXES**（无 Critical）。当前接线未把 SMB 密码打进日志/Toast/HUD/缓存指纹；主要缺口是 `ThumbnailCacheKey` 未强制 `PathRedactor`，且相关单测只验 SHA 输出，挡不住误传明文。
## 结论：PASS_WITH_FIXES

当前 V2 时间线接线**未见** SMB 密码进入日志 / Toast / HUD / 磁盘文件名；生产路径 `pathRedacted = "play"`。硬门禁未破，但缓存键契约与测试不足以防止后续误传明文。

---

### 硬门禁抽查

| 面 | 结果 | 依据 |
|---|---|---|
| 日志 | ✅ | `timeline/**` 无 `Log`；MPVActivity 时间线路径无 path 日志 |
| Toast | ✅ | 仅 `R.string.timeline_*` 固定文案 |
| HUD/条带 | ✅ | 只画时间标签，无 URI/路径 |
| URI | ✅ | Scrub 只 `seek` + `grabThumbnail`，不拼 SMB URI |
| 缓存键（现状） | ✅ | 常量 `"play"`；磁盘名 = SHA-256 指纹 |
| PathRedactor 强制 | ⚠️ | 字段名暗示脱敏，无工厂/校验 |

---

### Critical
（无）

---

### Important
1. **`ThumbnailCacheKey` 未强制 `PathRedactor`** — 公开构造可塞入含 `user:pass@` / `?password=` 的字符串；`data class.toString()` 会保留明文。计划要求 `pathRedacted` 为 redact 后路径，现状靠约定。
2. **安全单测假绿** — `fingerprint_hasNoPasswordShape` / `fileName_stableAndNoCredentials` 只断言哈希十六进制，即使用密码构造键也会绿；未断言输入侧调用 `PathRedactor` 或拒绝含凭证路径。

---

### Nice
1. `timeline` 包未依赖 `PathRedactor`，后续接真实 SMB path 时易漏脱敏。
2. `DiskEntry.path` 实为缓存文件路径，命名易与媒体 path 混淆（当前实现未泄漏）。

---

### 建议（只审不改）
- 增加 `ThumbnailCacheKey.create(...)`：内部 `PathRedactor.redact` + `containsCredentials` 拒绝。
- 单测改为：输入含密 URI → 构造失败或字段已脱敏；禁止只验 fingerprint 字符串形态。



# 架构 (0084bdee-225a-4eef-b16e-2541b196e1d4)

SUMMARY: 结论 **FAIL**（Critical≥2）。`cancelAll` 会永久禁用后续预览；CANCEL/destroy 跳过 RESTORING 且 snapshot 无原 `time-pos`，MainGrab 后取消会留在错误位置。双实例默认关、非 Scrub 填槽禁 seek、松手 `absolute+exact`、互斥主干基本到位。
## 结论：**FAIL**

架构/状态机对照规格 07/08 与批准计划：双实例默认关、非 Scrub 填槽、松手 `absolute+exact`、互斥主干基本到位；但 **RESTORING/CANCEL** 与 **预览取消语义** 有 Critical 缺口，不能放行。

---

### Critical

1. **`MainGrabThumbnailProvider.cancelAll()` 永久废掉后续预览**  
   `cancelledGen = Long.MAX_VALUE/2`，之后任意 `gen` 均 `<= cancelledGen` → 空回调。而 `endScrub`/`cancelScrub` 每次都会 `cancelAll()`。首次 Scrub 结束后预览架构失效（只剩 `lastPreview`）。

2. **CANCEL/destroy 跳过 RESTORING，且无法恢复原位置**  
   - `ScrubStateMachine.onCancel()` 直跳 `OFF`，清空 snapshot；与计划「任意 CANCEL…必须走完 RESTORING」、08 恢复序冲突。  
   - `ScrubSnapshot` 无原 `time-pos`；`cancelScrub` 只恢复 mute/speed/pause。  
   - Scrub 中 MainGrab 已对主实例 `absolute+keyframes`，取消后揭开遮罩 = **错误时间点**，违反 08「恢复拖动前状态」。

---

### Important

3. **`MpvCommandGate` 未覆盖 SeekBar/手势 seek**  
   计划要求 Timeline/SeekBar/手势相关 `command`/`grabThumbnail` 经 Gate；SeekBar 仍直调 `MPVLib.command`，与预览队列可竞态。

4. **`onSeekFailed` 留在 `SCRUBBING` 且不释锁**  
   松手后失败：遮罩 + `userIsOperatingTimeline` + TIMELINE 锁仍在；无重试入口，仅靠关详视图/再手势间接退出。

5. **缺 `TIMELINE_SECONDARY_MPV_ENABLED=false` 编译死开关**  
   无 `SecondaryMpv*`（默认关成立），但计划写死的 BuildConfig 门闩未落地。

6. **预览无 30–60ms 合并；seek 确认仅靠 `time-pos` 容差/800ms**  
   未接 SEEK/PLAYBACK_RESTART + generation（计划 Task 6）。

7. **`BackgroundPlaybackService.grabThumbnail` 未随 `userIsOperatingTimeline` 跳过**（计划 §1.4）。

---

### 对照通过项（本维度）

| 约束 | 状态 |
|---|---|
| 双实例默认关 | 通过（无第二 `mpv_create`） |
| 非 Scrub 禁 seek 填槽 | 通过（`refreshSlotsFromCacheOnly`） |
| 互斥主干 | 部分通过（`userIsOperatingTimeline` + 四态锁 + 遮罩） |
| 提交 `absolute+exact` | 通过（`commitSeek` / SeekBar） |
| 快乐路径 RESTORING | 形似通过（`COMMITTING→RESTORING→OFF`，但 CANCEL 路径失败） |

---

**门禁：** Critical≥1 → **FAIL**；修 C1/C2 后再审。只审不改。



# 测试+范围 (73723352-3681-49f9-9c2a-81f4f7e7c190)

SUMMARY: VERDICT：**PASS_WITH_FIXES**。范围未越界 V1.5/设置重做/播放列表拖拽/任务15；`timeline/**` 对任务11–13 纯逻辑单测基本到位，但 Overlay 退出「降级回退」与 Task6（Controller/Provider/SeekBar）无单测，磁盘缓存未接线。
## VERDICT: **PASS_WITH_FIXES**

对照 `docs/superpowers/plans/2026-07-16-v2-fixed-center-timeline.md`（任务 11–14）与 Overlay「时间线可交互 + 降级回退」。只审 `timeline/**` 单测 + 实现范围。

---

### Critical
（无）

范围干净：`is.xyz.mpv.timeline` 未见 V1.5 复制/移动/粘贴/冲突、设置重做、播放列表拖拽、任务 15 收藏/HDR/列表编辑；无屏⑳章节、无 Secondary mpv。

---

### Important

1. **降级回退无单测（Overlay 退出缺口）**  
   `DisabledPreviewProvider`、预览 `null` 保留最近帧、`onSeekFailed`→Toast、Provider 异常后 SeekBar 仍 `absolute+exact`（计划 Task 6 明文要求）在 `timeline/**` 与全 `src/test` 均无覆盖。仅有 `ScrubStateMachine.onSeekFailed` 相位测试。

2. **任务 12 磁盘路径未闭环**  
   `ThumbnailDiskCache` 有单测，但 `TimelineController.refreshSlotsFromCacheOnly()` 只查内存，磁盘类未接线 → 「内存+磁盘」DoD 证据不足。

3. **可交互路径测试停在纯逻辑**  
   有坐标/状态机/手势锁/槽位 plan；无 `TimelineController` / `MpvCommandGate` / Strip 迷你条「单击开详视 vs 横滑 Scrub」/松手 `absolute+exact` 契约测试。任务 11–13 逻辑层可宣称覆盖，任务 13 提交与任务 14 接线仍靠真机。

4. **`onCancel` 与计划不一致且被测试锁死**  
   计划：CANCEL 经 RESTORING；实现直跳 OFF；`onCancel_returnsToOff` 固化偏差。

---

### 范围（越界）

| 禁区 | 结论 |
|---|---|
| V1.5 复制/移动/粘贴/冲突 | ✅ 未实现 |
| 设置诊断重做 | ✅ 未触 |
| 播放列表拖拽 | ✅ 未触 |
| 任务 15 收藏等 | ✅ 未触 |

---

### 测试覆盖速览（`timeline/**`，约 21 `@Test`）

| 任务 | 覆盖 | 缺口 |
|---|---|---|
| 11 坐标 | 充分 | — |
| 12 缓存/槽位 | 键/LRU/配额/plan 有 | 磁盘未集成；planner 仅 1 测 |
| 13 Scrub+exact | generation/失败相位 | Controller 提交/降级/恢复顺序 |
| 14 手势隔离 | `TimelineGestureLock` 3 测 | 迷你条语义、与 `TouchGestures` 联调 |

---

**结论：** 范围可放行；单测支撑「可交互」的纯模型层，**不足以单独证明 Overlay「降级回退」**。补 Controller/Provider/SeekBar 降级单测并接线磁盘后再标退出闭环。


