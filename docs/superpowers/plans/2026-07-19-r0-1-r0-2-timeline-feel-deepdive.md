# R0-1 / R0-2 时间线手感真机深挖计划

**修订历史:**

- V1 (2026-07-19): 渲染切片完成后重启 R0-1/R0-2；主工作流 `code-review-bugfix`；必须先对抗审核本计划再改行为代码。
- V2 (2026-07-19): 用户确认跳过 Task2 真机取证；Task1 已入库。本计划暂停，R0-1/R0-2 保持 Required。

## 背景

已有修复（不得回退）：

- 播放：跳过整秒 `time-pos` 重锚；`playhead` 墙钟外推 + 显示帧 invalidate
- 缩放：帧内累加 `deltaSpan` + `ZOOM_SENSITIVITY=6` 线性因子
- 渲染：胶片 72dp 槽宽对齐；`player_tl_*` / `player_chrome_*`

用户曾反馈：播放时快时慢、捏合卡/张开顺、缩放过慢。渲染与 chrome 落地后需在 **5556** 重新取证，再决定是否还有代码债。

## 范围

**做：**

1. 5556 取证：普通播放详情时间线 30s；真实双指捏合/张开各 ≥5 次（4K SMB）
2. Verbose 日志：`TimelinePerf`、必要时自定义 playhead/zoom 诊断（可临时、不入库）
3. 可证伪假设与对应 RED 测试 → 最小 GREEN
4. 文档关闭或降级 R0-1/R0-2（仅当真机通过）

**不做：** Scrub 拖动预览深挖；缩略图解码服务；R0-7；UI 大改；改 5555。

## 可证伪假设

| ID | 假设 | 证伪 |
| --- | --- | --- |
| P1 | 外推未钳制 `durationSec`，接近片尾时游标跳变 | 单测 + 片尾播放观察 |
| P2 | `FakeHost` 无条带时不跑 `ensurePlayheadFrames`，真机有条带；外推与 `time-pos/full` 锚点冲突导致微抖 | 日志对比锚点间隔 vs 帧间隔 |
| P3 | 捏合卡顿来自绘制/plan，非速度映射 | 缩放期 `visibleOnly` 槽位数与帧时 |
| P4 | 灵敏度 6 仍偏慢/过冲 | 用户手感；可调常量并加回归 |

## 实施顺序（审核通过后）

### Task 1 — 加固外推（可无真机先做）

- RED：`extrapolatedPlayhead` 不得超过 `durationSec`；倍速>1 时比例正确
- GREEN：`extrapolatedPlayhead` 增加 `.coerceIn(0.0, model.durationSec)`
- 补 `ensurePlayheadFrames` 在 `StripHost` 下至少推进一次的 Robolectric 测试（若可行）

### Task 2 — 5556 取证

```powershell
adb -s 192.168.192.159:5556 logcat -c
# 人工：播放 30s + 详情双指捏合/张开
adb -s 192.168.192.159:5556 logcat -d | Select-String 'TimelinePerf'
```

记录：是否仍时快时慢；捏合是否仍明显更卡。ADB 单指**不能**替代双指验收。

### Task 3 — 按证据最小修复

仅对已证实假设改代码；禁止为“感觉更流畅”降刷新率伪装性能。

### Task 4 — 对抗复审 + 文档

- 写 `docs/superpowers/reviews/2026-07-19-r0-1-r0-2-adversarial-review.md`
- 更新 `PROJECT-PROGRESS`：关闭或保持 Required 并写清未通过原因

## 退出条件

- 计划对抗审核通过后才改行为代码
- 全量单测绿；5556 安装验证
- R0-1/R0-2：真机通过才 Closed；否则写「未通过/待人工」不得假关闭
