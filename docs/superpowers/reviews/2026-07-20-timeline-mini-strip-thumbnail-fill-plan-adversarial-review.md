# 计划对抗审核：迷你条缩略图补图（R0-THUMB-FILL-MINI）

**修订历史:**

- V1 (2026-07-20): 对照 `docs/superpowers/plans/2026-07-20-timeline-mini-strip-thumbnail-fill.md` 与代码事实审核。

## 结论

**通过（可实施）**，附 2 条必须落地的钉死项与 1 条观察项。

## 工作流核对

- 主工作流：`feature-addition` ✓（事实源「其后：迷你条补图」；用户禁 commit / 跳过 R0-7 / Scrub）
- 复杂度：计划 → 本审核 → TDD → 实现审核 → 进度 V38 ✓

## 对抗点

| # | 风险 | 判定 | 处置 |
| --- | --- | --- | --- |
| 1 | `closeDetail` 仅 cancel 不重调度 → 关详情后迷你仍空 | **真实缺口** | 计划 Task2 已要求 closeDetail 后 Idle+SEEK-B；必须落地 |
| 2 | `miniStrip()==null` 时 `filmstripVisible=true` 是否过宽 | **可接受** | 单测夹具与「详情关闭=迷你契约」一致；生产始终有迷你 View |
| 3 | 迷你 SEEK-B 与详情同 cap=48，暂停 seek 成本高 | **已知接受** | 与详情同契约；非本切片降级；仍 paused-only |
| 4 | 播放中迷你 Idle 是否破坏 PERF-4X | **否** | `shouldSkipPlayingIdleFill` 未改 |
| 5 | 关详情时若 pausedFill Restoring 未完，再立刻 start 新会话 | **需注意** | `cancel(..., dispatchRestore=true)` 后 `main.post` 再 schedule，与 openDetail 同模式；测试须 idle looper |
| 6 | 参数仅改名无行为测试 | **计划已补** | RED：hidden 拒绝 + MiniHost 集成 |

## 红线

- 1:1 / Idle 换桶 / SEEK-B frozen / PERF-4X / MainGrab / 缩放零 IO：计划 Global Constraints 完整 ✓
- 非目标清晰 ✓

## 建议实施顺序

Task1 Scheduler → Task2 Controller+集成测 → Task3 5556 迷你路径取证（勿开详情验收主路径）。
