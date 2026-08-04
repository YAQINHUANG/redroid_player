# 实现对抗审核：播放中邻槽 Lookahead Seek（R0-THUMB-FILL-PLAY-A）

**修订历史:**

- V1 (2026-07-20): 对照计划、diff、单测与 5556 `play_fill_qa` 证据审核。

## 结论

**通过（可交付待用户提交）**。1× 播放单槽 lookahead 已落地；owned pause 隔离 SEEK-B；≥2× / 缩放门禁保持；PERF-4X 单槽 upsert 未回退。

## 对照计划

| 契约项 | 结果 |
| --- | --- |
| maxSlots=1 独立 planner | ✓ `playLookaheadPlanner` |
| owned pause 阻断 SEEK-B | ✓ `onHostPauseChanged` early return；单测 `ownedPause_doesNotCascadeFullSeekB` |
| restore 后 resume + 冷却 2500ms | ✓ |
| ≥2× 零调度 | ✓ 与 `PLAYING_IDLE_SKIP_SPEED` 同阈；真机 B 段 playFill=0 |
| play 路径 upsert 非完整 refresh | ✓ `publishPlayingIdleBitmap` |
| 1:1 / filmstripVisible / MainGrab / 缩放 | ✓ 未回退 |
| 非目标（全窗播放填满 / 第二解码器 / Scrub / R0-7） | ✓ 未触碰 |

## 对抗点

| # | 风险 | 判定 |
| --- | --- | --- |
| 1 | 主 Surface 闪邻帧 | **已知接受**（MVP）；冷却降低频率 |
| 2 | 默认 MPV Gate 异步导致单测卡住 paused | **已修**：PERF 1× 测注入 seekDispatcher；生产靠 PLAYBACK_RESTART+超时 |
| 3 | 用户暂停段 pausedFill=0（C） | **观察**：短播后空槽可能已被 playFill 填满；仍有 idleFill；SEEK-B 单测未回归 |
| 4 | playFill 日志计数含 start/bucket/restore 多行 | **可接受**；验收看有无 playFill 而非次数绝对值 |

## 验证

- 全量 `:app:testDefaultDebugUnitTest` + `assembleDefaultDebug` 绿
- 5556：`build_output/play_fill_qa/summary.txt` → `PASS=True`
  - A：idle=9 playFill≥1 pausedFill=0
  - B：4× playFill=0
  - C：用户暂停 idle≥1；无误开详情

## 门禁

无未修严重/高。提交须用户明确要求。
