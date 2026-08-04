# 时间线完整功能与性能修复 — 主项目管理复审

**修订历史:**

- V1 (2026-07-20): 主项目管理 / 独立复审 Agent（`composer-2.5-fast`，与各切片开发 Agent 分离）审查工作区未提交交付物；对照计划 V7、`PROJECT-PROGRESS` V45、A–D 对抗审查与 E 自检；复跑全量单测。本轮只新增本复审文档，**未 commit、未 push**。
- V3 (2026-07-20): **附录**——用户 **2026-07-20 确认 5556 拖动时间线可用**（「拖动没问题」）；R1 B 手感关、R2 已关；B/C logcat 可选；A/D 弱旁证；仍不得标整体交付 Closed。
- V2 (2026-07-20): **附录**——用户 **2026-07-20 确认 5556 双指缩放可用**并 **明确授权 commit（不 push）**；R2 手感关、R1 B 仍 Open；更新 commit 裁定。

---

## 复审结论（三选一）

### 允许 commit（B+C 用户关；A/D 弱旁证；整体/E 全契约仍 Open）

| 分级 | 数量（V1 基线） |
| --- | --- |
| Critical | **0** |
| Required | **6** → **V3：R1/R2/R5 已关；R3/R6 部分** |
| Suggestion | **5** |

**摘要（V3 更新）：** A→D 源码与单测与计划/四份切片对抗审查**一致**。用户 **2026-07-20 确认 5556 B 拖动 + C 双指可用**（目视验收；logcat 可选）。A/D 仍为弱旁证。**不得**标时间线完整交付 Closed / Task E 全契约 Closed。**用户授权 commit、不 push**。

---

## 复审范围与方法

| 项 | 事实 |
| --- | --- |
| 基线 HEAD | `2be5cc9`（迷你条 + PLAY-A lookahead 已入库） |
| 工作区 | Task A+B+C+D+E（部分）未 commit；约 **13 修改 + 10 未跟踪**（含 5 个新 Kotlin 源/测 + 计划/审查文档） |
| 计划 | `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` **V7** |
| 进度 | `docs/PROJECT-PROGRESS.md` **V45** |
| 切片对抗审查 | A/B/C/D 均为 **通过**（各 0 Critical / 0 Required） |
| E 自检 | `docs/superpowers/reviews/2026-07-20-r0-tl-device-gate-dev-selfcheck.md` V1 |
| 证据目录 | `build_output/timeline_recovery_qa/`（**不入库**；E_full README + session_summary 可读；A logcat 文件为空） |
| 技能 | `code-review-and-quality`、`verification-before-completion`、`codex-engineering-workflows` |
| 独立复跑 | `:app:testDefaultDebugUnitTest --rerun-tasks` → **BUILD SUCCESSFUL**（约 82s，2026-07-20 复审会话） |
| 方法 | `git status` / `git diff --stat HEAD` / `git log -5`；对照计划 §3.0–§7、四份对抗审查九/覆盖表；抽查 `TimelineController` 关键路径；核对 PROGRESS 是否谎称 Closed |

---

## 1. A–D 代码与计划/审查一致性

### 1.1 总表

| 切片 | 计划要点 | 工作区核对 | 对抗审查 | 回归风险 |
| --- | --- | --- | --- | --- |
| **A PLAY-ZERO** | 删除 PLAY-A；Idle `!paused→shouldGrab=false`；相位骨架；§5.1 单测 | `maybeSchedulePlayingLookaheadFill` 永久 no-op；owned 标志/planner 已删；scheduler L37–40 禁 grab；`TimelineInteractionPhase.kt` 新增 | 通过 | **低**（单测锁定；真机未闭环） |
| **B SCRUB-SURFACE** | Surface+500ms；Scrub 零 grab；failExactSeek 恢复 wasPlaying；§3.0 条件 fill | `beginScrub` abandon `dispatchRestore=false`；confirm/fail 仅 `canFill` 时 fill；fail 对称 resume | 通过 | **低–中**（拖动流畅/黑屏仅真机可证） |
| **C ZOOM-VELOCITY** | 速度 API；起手 abandon；Pinch 零 seek/grab；§3.0 松手 | `beginDensityGesture`→`dispatchRestore=false`；`zoomBySpanVelocity` 热路径；`zoomByDeltaSpan` 仅 `@Deprecated`+单测 | 通过 | **低–中**（R0-2 手感仍缺双指） |
| **D THUMB-SAFE** | 独占 `canFillThumbnails()` ≡ §3.0 | L597–603 统一门禁；Idle/SEEK-B/松手路径收束；与 A/B/C 单测复跑绿 | 通过 | **低**（pinch 微序见 Suggestion） |

### 1.2 与计划偏差（非 Critical）

| 项 | 说明 | 严重度 |
| --- | --- | --- |
| 生产 `TimelineInteractionPhase.allows` 未强制门禁 | 计划 Task A 允许「骨架」；权威为 `canFillThumbnails()` + 单测——**可接受** | Suggestion |
| PLAY-A 空 stub + `ForTest` 仍保留 | 计划 §6.4 / A 审查 S2：对抗审查同意后可删 | Suggestion |
| pinch 松手 fill 略早于 Listener `scheduleUiRefresh` | D 审查 S1；§3.0 硬条件已满足 | Suggestion |
| 晚到 Idle grab 回调在已恢复播放时仍 `publishPlayingIdleBitmap` | A/D 审查 S5/S3；不新增 pause/seek | Suggestion |

### 1.3 未跟踪文件（commit 完整性 Required）

以下文件**必须**纳入下次 commit，否则仓库处于「测试绿但缺文件」状态：

- `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineInteractionPhase.kt`
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePlayingPathZeroSideEffectTest.kt`
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePinchZoomZeroSideEffectTest.kt`
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineStripViewZoomHotPathTest.kt`
- `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineThumbSafeFillGateTest.kt`
- `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md`
- A–D/E 相关 `docs/superpowers/reviews/2026-07-20-r0-tl-*.md` 与计划对抗审查文档

**禁止纳入：** `.codegraph/`、`build_output/`、`github/mpv-android/app/build/`、APK、凭证。

---

## 2. E 真机缺口与文档诚实性

### 2.1 契约 4.1–4.4 矩阵（复审核对）

| 契约 | 计划/E 要求 | 证据状态 | 能否标 Closed |
| --- | --- | --- | --- |
| 4.1 正常播放零副作用 | 1× 4K SMB 30s；playingPath*=0 | **部分**：MPVActivity 播放 32s；过滤 logcat 无 fill 字符串；`A_play_zero/logcat_play_32s.txt` **为空** | **否** |
| 4.2 拖动 Surface | 人工拖动 15s；无黑屏；seek 间隔 | **用户确认通过**（2026-07-20）；logcat 仍缺 | **手感是**；Task B logcat **否** |
| 4.3 双指缩放 | 真实双指各 ≥5；缩放期零 seek | **用户确认通过**（2026-07-20）；logcat 仍缺 | **手感是**；Task C logcat **否** |
| 4.4 安全空闲补图 | 暂停/松手仍暂停 fill；原播放松手零 fill | **弱**：pause state=2；无 fill log；缺目视/post-gesture | **否** |

### 2.2 文档是否超前宣称

| 检查 | 结果 |
| --- | --- |
| `PROJECT-PROGRESS` V45 是否写整体/ A–E Closed | **否**（明确 B/C 未采、E 未过⑥） |
| 计划 V7 Step 6/Step 2–3 勾选 vs 真机 | **一致**（未勾完整门禁） |
| E 自检是否诚实 | **是** |
| 是否把单测绿写成真机通过 | **否** |

**裁定：** 文档诚实性 **Pass**；真机门禁 **B+C 用户关、A/D 弱旁证**——不得标时间线完整交付 Closed / Task E 全契约 Closed；R0-2 手感 **Closed**；B 拖动 **用户验收 Closed（目视）**。

### 2.3 TimelinePerf / logcat 备注

E 自检与 `E_full/session_summary.md` 均记录：5556 上 `TimelinePerf` tag 几乎不可见。A/D「0 行 fill」仅为**弱旁证**，不能单独关闭 A/D 真机契约。建议人工补采前执行：

```powershell
adb -s 192.168.192.159:5556 shell setprop log.tag.TimelinePerf DEBUG
adb -s 192.168.192.159:5556 logcat -c
# … 执行契约剧本 …
adb -s 192.168.192.159:5556 logcat -d -v time TimelinePerf:D mpv:V *:S |
  Out-File build_output/timeline_recovery_qa/<slice>/logcat.txt
```

---

## 3. 是否允许现在 commit

### 结论（V2）：**允许附条件 commit**

| 问题 | 答案 |
| --- | --- |
| 源码质量是否达 A–D 对抗审查标准 | **是** |
| 全量单测（复审独立复跑） | **是** — BUILD SUCCESSFUL |
| 真机硬门禁 B | **是** — 用户 2026-07-20 目视确认拖动可用 |
| 真机 C 手感 | **是** — 用户 2026-07-20 确认 |
| 提交物是否完整（含 untracked） | **是** — 本批 commit 须 `git add` 上列文件 |
| 是否可标 Closed 后 commit | **否** — 整体/E/B 仍 Open |
| 用户是否已确认 commit | **是**（2026-07-20；不 push） |

**允许 commit 的前置条件（Required，全部满足后方可提交）：**

| ID | Required 项 | 结果 |
| --- | --- | --- |
| **R1** | 5556 + **1× 4K SMB** 完成 **B：拖动 15s** | **用户确认通过**（2026-07-20 目视）；`B_scrub/logcat` 可选 |
| **R2** | 5556 完成 **C：真实双指** 捏合/张开各 ≥5 | **用户确认通过**（2026-07-20）；`C_zoom/logcat` 可选 |
| **R3** | 复核 **A/D** logcat（建议开 `TimelinePerf` DEBUG）或接受书面「弱旁证 + 单测」并在 PROGRESS 保持 **未 Closed** | |
| **R4** | `git add` 全部相关源码、测试、计划与审查文档；**排除** `.codegraph/`、`build_output/`、`build/`、APK | |
| **R5** | 用户**明确确认** commit | **是**（2026-07-20） |
| **R6** | commit 后 PROGRESS 修订：**不得**写「时间线完整交付 Closed」，直至 A/D 弱旁证经审查或补采 | **遵守** |

---

## 4. 回滚与基线 `2be5cc9` 安全迁移

| 场景 | 动作 |
| --- | --- |
| 未 commit 工作区 | `git checkout -- .` + 清理未跟踪（**勿**删用户 `build_output` 若需保留证据）；回到 `2be5cc9` |
| 已按切片分 commit | 正序 `git revert <commit>`；5556 重装 revert 前通用 Debug APK |
| 禁止 | `reset --hard` 抹公共历史、force push、删 `2be5cc9` |
| 能力保留 | SEEK-B、用户暂停 Idle、Scrub Surface、`DisabledPreviewProvider` 在 diff 中均保留 |
| PLAY-A | 工作区已废止；revert 本批 commit 会恢复 `2be5cc9` 的 PLAY-A 行为——回滚时需知悉 |

迁移策略与计划 §6 一致：**前向 commit、测试翻转、无 history rewrite**。当前 HEAD 仍为 `2be5cc9`，工作区为单一叠层，适合 **一个** 功能 commit（或按 A→D 拆分多个 revert 友好 commit，非本复审强制）。

---

## 5. 提交范围边界

| 应提交 | 禁止提交 |
| --- | --- |
| `github/mpv-android/app/src/**` 本切片 Kotlin 与测试 | `github/mpv-android/app/build/**` |
| `docs/PROJECT-PROGRESS.md` | `build_output/**`（含 `timeline_recovery_qa/`） |
| `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` | `*.apk` |
| `docs/superpowers/reviews/2026-07-20-r0-tl-*.md`、计划对抗审查、**本 PM 复审** | `.codegraph/` |
| | 凭证、`local.properties` 机器私有路径 |
| | `github/libmpv`、`github/libsmb2` 等第三方仓 |

---

## 6. 验证摘要（复审 Agent 亲跑）

```text
命令: .\gradlew.bat :app:testDefaultDebugUnitTest --rerun-tasks
目录: E:\Qin\ai\redroid_player\github\mpv-android
环境: JAVA_HOME=JDK21, ANDROID_HOME/ANDROID_SDK_ROOT=D:\Dev\Android\sdk
结果: BUILD SUCCESSFUL in ~82s（32 tasks executed）
备注: local.properties sdk.dir 警告（会话 env 已覆盖，与历史一致）
```

未在本轮复跑 `:app:assembleDefaultDebug`（E Step 1 已由开发 Agent 报告 SUCCESS；非阻塞项）。建议 commit 前由用户或协调者再跑 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` 一次。

---

## 7. Suggestion（不阻塞 Required）

| ID | 建议 |
| --- | --- |
| **S1** | commit 前删除或 `@Deprecated` PLAY-A 空 stub（A 审查 S2） |
| **S2** | `TimelineThumbSafeFillGateTest` 增 scrub 对称「原播放松手零 fill」用例（D 审查 S2） |
| **S3** | pinch 松手将 fill 调度挪到 cache-only refresh 之后，与 §3.0 注释完全一致（D 审查 S1） |
| **S4** | 晚到 Idle grab 在 `!canFillThumbnails()` 时丢弃回调（A/D 审查 S5/S3） |
| **S5** | 计划 §11「独立对抗复审」可勾选「PM 复审 V1 完成」；整体交付 Closed 仍待 R1–R2 |

---

## 8. 门禁裁定（给协调者）

| 动作 | 是否允许 |
| --- | --- |
| 宣称 A–D **开发路径**与对抗审查一致 | **是** |
| 宣称 A–E / 时间线完整交付 **Closed** | **否** |
| 现在 **commit** | **是**（B+C 用户关；A/D 弱旁证明示；不 push） |
| 现在 **push** | **否** |
| 派发人工补采 B/C logcat（5556） | **可选**（不阻塞） |
| 在用户确认 + Required 满足后 commit 源码+文档 | **是**（V3：B+C 已确认） |

---

## 9. V3 附录（用户确认 B 拖动）

| 项 | 事实（2026-07-20） |
| --- | --- |
| B 拖动 15s | 用户当场确认 **5556 拖动时间线没问题**（目视验收） |
| C 双指手感 | 用户当场确认 **5556 双指缩放可用**（V2 已记） |
| logcat | `B_scrub/`、`C_zoom/logcat.txt` **仍可选补采**——不得假装已有 |
| commit | 用户 **明确要求** 文档同步后 commit；**不要 push** |
| 不得宣称 | 时间线完整交付 Closed / Task E 全契约 Closed（A/D 弱旁证 + 内环⑥） |

---

## 10. V2 附录（用户确认 C 双指 + commit 授权）

| 项 | 事实（2026-07-20） |
| --- | --- |
| C 双指手感 | 用户当场确认 **5556 双指缩放现在可以**（含灵敏/死区补丁后） |
| B 拖动 15s | **仍无**正式 logcat/会话记录——保持 Required |
| commit | 用户 **明确要求** 文档同步后 commit；**不要 push** |
| 不得宣称 | 时间线完整交付 Closed / Task E 全契约 Closed |

---

## 审查 Agent 声明

- 未修改业务源码（`github/mpv-android`）
- 仅新增本复审文档
- **未 commit、未 push**
- 未对 5555 执行 install/stop/clear
- 模型：`composer-2.5-fast`
