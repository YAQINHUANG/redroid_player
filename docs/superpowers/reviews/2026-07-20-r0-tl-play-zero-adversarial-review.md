# Task A `R0-TL-PLAY-ZERO` 对抗审查

**修订历史:**

- V1 (2026-07-20): 独立对抗审查 Agent（`cursor-grok-4.5-high-fast`，与实施切片 A 的开发 Agent 分离）审查未提交工作区改动；主工作流 `code-review-bugfix` + `performance-optimization` / `verification-before-completion` 覆盖。本轮只新增本审查文档，未改业务源码、未 commit、未 push；未启动切片 B。

---

## 审核结论

**通过（可进入切片 B；附非阻塞 Suggestion）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| Required | **0** |
| Suggestion | **5** |

- 代码层面：PLAY-A 已永久短路；playing Idle 禁 grab；A/D 边界未越界；§5.1 单测口径可证伪；文档未超前宣称真机/切片验收通过。
- **Step 6（5556 真机证据）未做**：不阻塞开启 B，但**阻塞**将 Task A 标为「验收通过 / Closed」；完整功能交付仍须后续真机链（含 E）。
- 性能反证成立：单测绿 ≠ 流畅；本审查通过仅放行「开发路径可串行进入 B」。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 切片 | Task A `R0-TL-PLAY-ZERO`（计划 `2026-07-20-timeline-complete-performance-recovery` V3） |
| 基线 HEAD | `2be5cc9`（含入库 PLAY-A）；工作区未 commit 拆除 PLAY-A |
| 进度 | `PROJECT-PROGRESS` **V41**：诚实写明未做 5556、未过⑥、未宣称完整交付 |
| 开发自检 | `docs/superpowers/reviews/2026-07-20-r0-tl-play-zero-dev-selfcheck.md` V1 |
| 计划复审 | `2026-07-20-timeline-complete-performance-plan-adversarial-review.md` V2 **通过** |
| 技能 | `code-review-and-quality`、`performance-optimization`、`verification-before-completion`、`codex-engineering-workflows`（`code-review-bugfix`） |
| codegraph | `codegraph_status` OK；explore `maybeScheduleIdleFill` / `maybeSchedulePlayingLookaheadFill` / `publishPlayingIdleBitmap` / `resolveInteractionPhase` |
| 复跑单测 | `--rerun-tasks`：`TimelinePlayingPathZeroSideEffectTest`、`TimelinePlayingLookaheadFillTest`、`IdleCurrentFrameFillSchedulerTest`、`TimelinePlaybackPerfTest` → **BUILD SUCCESSFUL** |

**方法：** 对照计划 Task A 边界、§5.1 计入/排除表、A/D `canFillThumbnails` 归属；git diff + codegraph 抽查生产可达路径；核对文档是否把未做真机写成 Closed。

---

## 九项覆盖表

| # | 覆盖项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | PLAY-A 是否真正拆除 | **Pass** | `maybeSchedulePlayingLookaheadFill` 永久空体；删除 `playLookaheadOwnedPause` / resume / cooldown / `playLookaheadPlanner` / `MAX_PLAY_LOOKAHEAD_*`；生产路径已无 `main.post { maybeSchedulePlayingLookaheadFill() }`；无 BuildConfig 灰度 |
| 2 | playing Idle 是否仍可能 grab | **Pass** | `IdleCurrentFrameFillScheduler.decide`：`!paused → shouldGrab=false`；`maybeScheduleIdleFill`：`!paused` 早退并推进 `lastObservedFillBucket`；晚到回调若已恢复播放仅 `publishPlayingIdleBitmap`（upsert），不主动 pause/seek |
| 3 | §5.1 计数口径 | **Pass** | `TimelinePlayingPathZeroSideEffectTest` 在 IdlePlaying 下计 `setPaused`/`seek`/`grab`；排除表在夹具中成立（无用户按键/手势路径）；与计划「可选 Host 注入」一致——生产计数器未做不构成失败 |
| 4 | A/D 边界 | **Pass** | 全仓无 `canFillThumbnails`；相位仅骨架；未另造平行补图门禁函数 |
| 5 | 迷你条稀疏刻度 | **Pass** | diff 未触 `TimelineStripView.drawRuler` / 刻度样式；播放热路径仍 `schedulePlayheadPaint`；仅禁 playing grab，未删迷你条可见门禁 |
| 6 | 回归 RED→GREEN 有效性 | **Pass** | Lookahead/Idle/Perf 测试断言已从「应 grab/seek」翻转为「零副作用」；ZeroSideEffect 同时调用 idle+lookahead 入口；基线 `2be5cc9` 上旧断言方向会红——非空洞恒真 |
| 7 | 文档是否超前宣称 | **Pass** | V41 / 计划 V3 Step 6 未勾 / 自检「未完成」一致；未写「A 验收通过」「真机 Closed」 |
| 8 | 性能反证 / Step 6 | **Pass（附 Suggestion）** | 单测绿不证明 1× 4K SMB 流畅；Step 6 目录 `build_output/timeline_recovery_qa/A_play_zero/` 缺失——**不阻塞开 B**，阻塞 A 验收 Closed |
| 9 | 回滚与安全迁移 | **Pass** | 前向改动、保留 stub 入口供测试；无 reset/rebase；回滚可用 revert 工作区或未来 commit；SEEK-B / 用户暂停 Idle 路径保留 |

---

## 源码抽查（相对 `2be5cc9`）

| 计划/自检断言 | 核对 | 判定 |
| --- | --- | --- |
| PLAY-A 永久 no-op + owned 标志删除 | `TimelineController` diff：owned/cooldown/planner/常量删除；方法体仅注释 no-op | **成立** |
| 生产无复活调用 | grep：`maybeSchedulePlayingLookaheadFill` 仅定义 + `ForTest`；测试调用 | **成立** |
| Idle `!paused` 禁 grab | scheduler L37–40；Controller L588–591 双门 | **成立** |
| 暂停 Idle / SEEK-B 仍可用 | `IdleCurrentFrameFillSchedulerTest.decide_allowsWhenFilmstripVisible`（paused=true）；SEEK-B 相关测试保留；restore 路径去掉 playFill resume 分支 | **成立** |
| 相位骨架 | 新文件 `TimelineInteractionPhase.kt` + `allows(op)`；`resolveInteractionPhase` 可区分 IdlePlaying | **成立（骨架，未生产强制）** |
| 未引入 `canFillThumbnails` | grep 无命中 | **成立** |

---

## 分级问题

### Critical

无。

### Required（须先修再复审；禁止开 B）

无。

### Suggestion（不阻塞开 B）

| ID | 建议 | 说明 |
| --- | --- | --- |
| **S1** | Step 6 真机旁证尽快补采，但**不要**挡 B | 计划写明「未完成不得标验收通过」。建议：开 B 并行/紧随采集 `A_play_zero/`（1× 4K SMB、前台 `MPVActivity`、30s、`idleFill=0`、无 owned pause/邻槽 `pausedFill`）；在 E 总验收前必须闭环。**不得**用单测绿替代。 |
| **S2** | 对抗审查同意后删除 PLAY-A 空 stub / `ForTest` 或标 `@Deprecated` | 计划 §6.4「死代码在对抗审查同意后同切片或紧随清理」。当前空体可接受；长期留 stub 易被误复活。可在 A commit 前清理，或并入紧随小清理（勿混进 B 行为改动）。 |
| **S3** | `TimelineInteractionPhase.allows` / `PostGestureSafeIdleFill` 未接入生产 | Task A 仅要求骨架——合格。B/C/D 应逐步用相位门禁替换散落布尔，并让 `resolveInteractionPhase` 能返回 `PostGestureSafeIdleFill`（现永不返回）。 |
| **S4** | `shouldSkipPlayingIdleFill` 在 playing 早退后对 paused 路径恒为 false | 属死代码气味；D 收束 `canFillThumbnails` 时可删或并入，避免误读为「播放中仍可能按倍速跳过」。 |
| **S5** | 晚到 Idle grab 回调在已恢复播放时仍 `publishPlayingIdleBitmap` | 不新增 pause/seek；仅为暂停期已派发 grab 的 cache upsert。可接受；若要更严「playing 零写条带」，可在 D 将回调在 `!paused` 时丢弃（非 A 阻塞）。 |

---

## 文档与宣称诚实性

| 检查 | 结果 |
| --- | --- |
| V41 是否谎称真机/⑥通过 | **否** |
| 计划 V3 Step 0–5 勾选 vs Step 6 未勾 | **一致** |
| 自检是否承认缺口 | **是** |
| 是否宣称时间线完整交付 Closed | **否** |
| 「开发落地」措辞是否可接受 | **是**（明确附未做真机/未过⑥） |

---

## 门禁裁定

| 动作 | 是否允许 |
| --- | --- |
| 开启切片 **B**（共享 `TimelineController` 串行） | **是** |
| 将 Task A 标「验收通过 / Closed」 | **否**（缺 Step 6） |
| 以单测绿宣称 1× 播放流畅 | **否** |
| 本审查轮次改生产代码 / commit / push | **否**（未授权；本 Agent 未做） |
| 开始切片 B 编码（须仍遵守计划 RED 策略与串行） | **是**（由协调者派发，非本 Agent） |

### Step 6 处理建议（给协调者）

1. **不阻塞 B**：A 的结构性拆除已由单测锁定；B 不依赖 A 的 5556 目录作为编译前提。
2. **阻塞 A Closed**：进度/计划须保持 Step 6 未勾，直至 `build_output/timeline_recovery_qa/A_play_zero/` 齐备。
3. **建议时机**：B 开发启动后由同一设备窗口补采 A 旁证，或 B ⑤⑥ 前补齐，避免 E 总测时才发现 playing 路径回归。
4. **媒体约束**：必须 1× **4K SMB** + 前台 `MPVActivity`；禁止用本地短片替代验收叙事。

---

## 审查 Agent 声明

- 未修改业务源码（`github/mpv-android` 等）意图下的继续开发
- 仅新增本审查文档
- 未 commit、未 push
- 未开始切片 B
- 模型：`cursor-grok-4.5-high-fast`
