# R0-5-B：播放器壳深色玻璃 chrome

**修订历史:**

- V1 (2026-07-19): 冻结播放器顶底栏 / 进度条 / 详情时间线面板色板；窗口与 Surface 保持黑底，强调色改 V3.5 蓝。

## 目标

对齐 `ui-prototype-v3.html` 的 `--glass` / `--dark2` / `--acc`，去掉播放器壳上的紫强调与纯黑硬编码条，**不改变**主 Surface 可见性与时间线行为。

## Token

| 资源 | Hex / 引用 | 用途 |
| --- | --- | --- |
| `player_chrome_bar` | `#C71C1C1A` | 顶栏 / 底栏玻璃底 |
| `player_chrome_chip` | `#33185FA5` | 倍速芯片 |
| `player_chrome_mini_tl` | `#4D000000` | 迷你时间线底 |
| `player_chrome_bubble` | `#CC2C2C2A` | Seek 气泡 |
| `player_chrome_detail_panel` | `#E61C1C1A` | 详情时间线面板 |
| `player_chrome_detail_strip` | `#FF2C2C2A` | 详情条带容器 |
| `tint_seekbar_progress` / thumb | `ui_acc2` | 进度条 |

`AppTheme` / `AppTheme.Player`：`colorAccent` → `ui_acc`；窗口背景仍 `#000000`。

## 非目标

- 不重排 5 列控制、不改手势、不改时间线 seek
- 不做 R0-7；不宣称像素级一致
