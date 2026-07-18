# V2 时间线 Redroid 真机测试报告

- **时间**: 2026-07-16
- **设备**: `192.168.192.159:5555`（redroid13_x86_64）
- **APK**: `build_output/app-default-x86_64-v2-timeline-debug.apk`（Windows `assembleDefaultDebug`）
- **样片**: `content://media/external/video/media/1000001331`（`v2_timeline_test.mp4`，约 5s）

## 环境注意

| 项 | 说明 |
|---|---|
| 启动方式 | **必须** `content://` MediaStore；`file:///sdcard/...` 会 Permission denied 后立刻退出 |
| 权限 | 已 `pm grant READ_MEDIA_VIDEO` |
| 干扰 | 设备上抖音会抢焦点；测试中曾 `disable-user`，结束后已 `enable` |
| 朝向 | 播放器横屏 1300×720 |

## 用例结果

| # | 用例 | 结果 | 证据 |
|---|---|---|---|
| 1 | 播放启动（content URI） | ✅ | log：`VO: [gpu] 1280x720`、`playback restart complete`；焦点 `MPVActivity` |
| 2 | 菜单「进入时间线」 | ✅ | UI：`menuEnterTimeline` 文案「进入时间线」；截图 `v2_menu.png` |
| 3 | 详视图打开 | ✅ | `timelineDetailRoot` + 标题「时间线」+ `timelineDetailStrip`；迷你条消失；`v2_timeline_detail.png` |
| 4 | 详视图横滑 Scrub + 提交 | ✅ | 播放头 0:02→0:04；log：`hr-seek, skipping to 5.000000`；`v2_scrubbing.png` |
| 5 | 迷你条单击开详视 | ✅ | tap 迷你条 → `timelineDetailRoot` 出现、迷你条不可见；`v2_mini_tap.png` |
| 6 | 迷你条横滑 Scrub（不开详视） | ✅ | 时间 `00:00:04`，`timelineMiniStrip` 仍在；`v2_mini_scrub.png` |
| 7 | SeekBar 仍存在 | ✅ | dump 始终有 `playbackSeekbar`；短片下拖动观测有限 |
| 8 | 密码进 logcat | ✅（本轮无密路径） | 本地 content 播放，log 未见 `password`/`user:pass@` |
| 9 | 捏合改密度 | ⏭ 未自动化 | adb 双指不稳定；留人工 |
| 10 | WSL/SMB 全量 APK | ⏭ 未测 | 本轮 Windows APK + 本地片 |

## 发现问题

1. **关闭按钮与返回键命中重叠**：详视图 `timelineDetailClose` 与顶栏 `backBtn` 同区（约 `[8,0]–[104,104]`），点「关闭」易误触返回退出 Activity。建议详视图打开时隐藏顶栏，或关闭键改到右侧。
2. **样片过短（5s）**：Scrub/SeekBar 边界行为难观察；建议用 ≥60s 片源复验。
3. **`file://` 本地路径不可用**：scoped storage；验收脚本应统一 content URI。

## 截图清单

- `v2_menu.png` — 溢出菜单含「进入时间线」
- `v2_timeline_detail.png` — 详视图中线+槽位
- `v2_scrubbing.png` — Scrub 中播放头约 0:04
- `v2_mini_tap.png` / `v2_mini_scrub.png` — 迷你条路径
