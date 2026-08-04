# Task E `R0-TL-DEVICE-GATE` — 5556 真机详细取证记录

**修订历史:**

- V1 (2026-07-20): 真机取证 Agent（`composer-2.5-fast`）按 PM 复审 Required R1–R6 执行 5556 自动化采集 + B/C 人工剧本；**未 commit、未 push**；**不得**标 Closed。
- V3 (2026-07-20): **用户确认 5556 拖动时间线可用**（Task B / §4.2 目视关；`B_scrub/logcat` 可选）；B+C 主要硬门禁已齐；A/D 弱旁证；用户授权 commit、不 push。
- V2 (2026-07-20): **用户确认 5556 双指缩放可用**（Task C / R0-2 手感关）；**B 拖动 15s 仍无正式采证**；用户授权 commit、不 push。

---

## 1. 设备与 APK 状态

| 项 | 结果 |
| --- | --- |
| `adb devices` | `192.168.192.159:5555` **device**（只读，未 install/stop/clear） |
| | `192.168.192.159:5556` **device**（可写机） |
| 包名 | `is.xyz.mpv` |
| versionCode | **8046** |
| versionName | 2026-04-25-release |
| lastUpdateTime | 2026-07-20 08:47:53 |
| install | 会话内**未重装**（与 E 开发 Agent 一致，已确认在装） |
| TimelinePerf | `adb shell setprop log.tag.TimelinePerf DEBUG` → **DEBUG** |
| 测试媒体 | `nassmb://smb/r1/timeline_4k_smb_100s.mp4`（1× 4K SMB，100s） |
| 前台 | `MPVActivity`（`topResumedActivity` 确认） |

---

## 2. 契约 4.1–4.4 取证矩阵

| 契约 | 要求 | 本次状态 | 证据路径 |
| --- | --- | --- | --- |
| **4.1 A 播放零副作用** | 1× 4K SMB 连续播放 30s；playingPath pause/seek/grab=0 | **部分强化** | `build_output/timeline_recovery_qa/A_play_zero/` |
| **4.2 B 拖动 Surface** | 人工拖动 15s；无黑屏；seek 间隔 | **用户确认通过**（2026-07-20 当场；无 logcat） | `B_scrub/`（README；**缺** `scrub_15s_logcat.txt`） |
| **4.3 C 真实双指缩放** | 捏合/张开各 ≥5；缩放期零 seek/grab | **用户确认通过**（2026-07-20 当场；无 logcat） | `C_zoom/`（README；**缺** `logcat.txt`） |
| **4.4 D 安全空闲补图** | 用户暂停允许 fill；播放中零 fill | **部分** | `build_output/timeline_recovery_qa/D_thumb_safe/` |

### 2.1 A — 播放零副作用（v4 最佳样本）

| 项 | 事实 |
| --- | --- |
| 剧本 | `force-stop` → 重开片源 → 等 8s 缓冲 → `logcat -c` → **连续播放 30s** |
| 播放状态 | 前 `state=3 position≈7533` → 后 `state=3 position≈37900`（约 +30s） |
| 过滤 logcat | `TimelinePerf:D mpv:V *:S` → **0 行** |
| 计数 | `idleFill`/`pausedFill`/`playFill`/`pause=yes`/`queuing seek`/`screenshot` → **0** |
| 目视 | **未采**（Agent 无法目视闪帧/刻度） |
| 结论 | logcat **倾向** PLAY-ZERO 契约满足；**不得**单独标 A Closed（缺目视 + Host 计数器） |

关键文件：

- `A_play_zero/logcat_play_30s_v4_from_start.txt`（0 字节 = 无匹配输出，符合零副作用）
- `A_play_zero/session_notes_v4.txt`

**备注：** 开启 `log.tag.TimelinePerf=DEBUG` 后，**暂停**路径可见 `TimelinePerf`/`mpv`；**纯播放** 30s 窗口无 fill/seek 日志——与单测预期一致。v3 样本因片源近 EOF 仅捕获 EOF 链，不作为 A 主证据。

### 2.2 D — 安全空闲补图（v3）

| 项 | 事实 |
| --- | --- |
| 剧本 | 播放中 `KEYCODE_MEDIA_PAUSE` → 等 8s → 过滤 logcat |
| 暂停状态 | `state=2`（PAUSED） |
| `idleFill` | **1** 行（`bucket=28 ok=true`）——**用户暂停后允许** |
| `queuing seek` | **8**（SEEK-B 可见窗补图，暂停态预期行为） |
| `playFill` | **0** |
| `pause=yes` | **1**（用户按键触发，§5.1 排除项） |
| 未采 | 详情补图目视；原播放中松手零 fill（属 B 剧本）；post-gesture 仍暂停 fill |

关键文件：

- `D_thumb_safe/logcat_paused_8s_v3.txt`
- `D_thumb_safe/session_notes_v3.txt`

### 2.3 B / C — 状态汇总

| 项 | 状态 |
| --- | --- |
| B 拖动 15s | **2026-07-20 用户当场确认可用**（「拖动没问题」）；`B_scrub/scrub_15s_logcat.txt` 仍可选补采 |
| C 真实双指 | **2026-07-20 用户当场确认可用**（含灵敏/死区补丁后）；`C_zoom/logcat.txt` 仍可选补采 |
| 缓冲挖掘 | `E_full/logcat_buffer_mine_v2.txt` **0 行**（无历史 scrub/pinch 痕迹） |

---

## 3. 可选补采（B/C logcat）

### 3.1 B — 拖动 15s logcat（可选）

**状态：** 用户 **2026-07-20 已目视确认拖动可用**；下列剧本仅用于可选 logcat 补采，**非阻塞** B 用户关。

**前置：** 5556 已装 APK 8046；建议先执行：

```powershell
adb -s 192.168.192.159:5556 shell setprop log.tag.TimelinePerf DEBUG
adb -s 192.168.192.159:5556 logcat -c
adb -s 192.168.192.159:5556 shell am start -a android.intent.action.VIEW -d "nassmb://smb/r1/timeline_4k_smb_100s.mp4" -t "video/*" -n is.xyz.mpv/.MPVActivity
```

**操作（约 15s）：**

1. 确认 1× 4K SMB 正常播放（非暂停）。
2. 展开详情时间线（若未展开）。
3. **单指**在时间线区域**连续水平拖动**约 15 秒，覆盖多个位置；观察主播放器 Surface 是否实时跟随、无黑屏。
4. 若原在播放：**松手后应恢复播放**；目视无闪帧、无长时间黑屏。
5. seek 体感应约 500ms 一档（允许解码抖动）。

**落盘：**

```powershell
adb -s 192.168.192.159:5556 shell "logcat -d -v time TimelinePerf:D mpv:V *:S" |
  Out-File -Encoding utf8 build_output/timeline_recovery_qa/B_scrub/scrub_15s_logcat.txt
```

在本文件或 `B_scrub/scrub_15s_notes.txt` 补充：是否黑屏、Surface 是否跟随、松手是否恢复播放、seek 间隔体感。

**验收要点：** 无 `screenshot-raw` 预览路径；原播放中松手后 **无** `idleFill`/`pausedFill` 链。

### 3.2 C — 真实双指缩放（R2）

**前置：** 同上 setprop + logcat -c + 打开 4K SMB 进 `MPVActivity`。

**操作：**

1. 1× 播放中打开**详情时间线**。
2. **双指**在详情时间线上 **捏合 ≥5 次**、**张开 ≥5 次**（必须真实双指，不可用 ADB swipe）。
3. 缩放过程中播放器应暂停；时间线密度变化应跟手。
4. **松手**后应一次刷新并**恢复原播放状态**。

**落盘：**

```powershell
adb -s 192.168.192.159:5556 shell "logcat -d -v time TimelinePerf:D mpv:V *:S" |
  Out-File -Encoding utf8 build_output/timeline_recovery_qa/C_zoom/logcat.txt
```

**验收要点：** 缩放期 **零** `queuing seek` / grab / `idleFill`；松手后恰好一次 cache refresh（非 SEEK-B）。

---

## 4. PM 复审 Required 对照

| ID | 项 | 本次 |
| --- | --- | --- |
| **R1** | B 拖动 15s + 证据 | **用户确认通过**（目视）；logcat 仍缺 |
| **R2** | C 真实双指 + 证据 | **用户确认通过**（手感）；logcat 仍缺 |
| **R3** | A/D logcat 复核（TimelinePerf DEBUG） | **部分满足**（A v4 + D v3 已采；缺目视） |
| **R4** | git add 完整源码/文档 | **本次 commit 执行** |
| **R5** | 用户确认 commit | **是**（2026-07-20） |
| **R6** | PROGRESS 不得写 Closed | **遵守**（未标整体/E 全契约 Closed；A/D 弱旁证仍 Open） |

### 是否足以改为「允许 commit」？

**是。** 用户 **2026-07-20 明确授权 commit**；B+C 手势已用户验收；源码/单测 PM 已认。**仍须** PROGRESS 明示 A/D 弱旁证、**不得**标时间线完整交付 Closed。

---

## 5. 证据目录索引（不入库）

根目录：`build_output/timeline_recovery_qa/`

| 子目录 | 新增/更新文件（2026-07-20 取证 Agent） |
| --- | --- |
| `A_play_zero/` | `logcat_play_30s_v4_from_start.txt`, `session_notes_v4.txt`, `session_notes_v3.txt`, `logcat_play_30s_v3_*` |
| `D_thumb_safe/` | `logcat_paused_8s_v3.txt`, `session_notes_v3.txt`, `logcat_paused_8s_v2.txt` |
| `E_full/` | `apk_status.txt`, `device_session.txt` |
| `B_scrub/` | 仍无 scrub logcat；**用户确认拖动可用** |
| `C_zoom/` | 仍无 zoom logcat；**用户确认双指手感通过** |

---

## 6. Agent 声明

- **未** commit / push
- **未**对 5555 执行 install / stop / clear / force-stop / 写入
- **未**修改业务源码（`github/mpv-android`）
- **未**宣称 Task E / A–E / 时间线完整交付 **Closed**
- 模型：`composer-2.5-fast`
