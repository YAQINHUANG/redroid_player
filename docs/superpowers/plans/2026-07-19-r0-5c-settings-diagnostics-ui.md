# R0-5-C：设置与诊断视觉收尾

**修订历史:**

- V1 (2026-07-19): 用户跳过 R0-1/R0-2 真机取证后启动；主工作流 `ui-refactor`。

## 目标

- 设置/关于：`AppTheme.Preference` 对齐 V3.5 浅暖蓝 `ui_*`（与 Browser 一致方向）。
- 诊断 HUD：去掉硬编码黑/琥珀/蓝，改用 `player_chrome_*` / `ui_acc*`（仍叠在播放器上）。

## 范围

**改：** `styles.xml`（`AppTheme.Preference`）、`colors.xml`（如需）、`view_diagnostics_hud.xml`、必要时 `activity_about.xml`。

**不改：** preference XML 条目结构、SMB/播放/时间线行为、R0-7。

## 验收

- 设置页浅底 + 深蓝强调，非 Material 默认紫系。
- 播放中打开诊断 HUD 可读，色来自 Token。
- 全量单测绿；5556 可装冒烟。
