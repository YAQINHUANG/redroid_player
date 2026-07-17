# V2-CLOSE 真机测试报告

- **时间**: 2026-07-16 ~ 2026-07-17
- **设备**: `192.168.192.159:5555`（redroid13_x86_64）
- **APK**: `build_output/app-default-x86_64-wsl-v2close-debug.apk`（`wsl -d Ubuntu` 全量；`libplayer.so`≈367KB，含 `smbAddRoot`）
- **基线 HEAD**: `c010cb8`（文档后续 commit 另记）
- **片源**:
  - 本地 ≥60s：`content://media/external/video/media/1000001359`（`v2close_90s.mp4`，duration=90023ms）
  - SMB：`nassmb://smb/r1/v2close_90s.mp4`（上传至 NAS share=`1`，路径已脱敏）
- **系统语言**: 测试期间设为 `en-US`（验 T10）

## 结果总表

| # | 用例 | 结果 | 证据 |
|---|---|---|---|
| T1 | 关闭键复验 | ✅ | 详视开时无 `topBar`；点关闭后仍 `MPVActivity`、详视消失。`v2close_close.png` + `v2close_close.xml` / `v2close_timeline.xml` |
| T2 | 菜单进时间线 | ✅ | KEYCODE_MENU →「进入时间线」；详视标题含「时间线」。`v2close_menu.png` + `v2close_timeline.png` |
| T3 | 详视 Scrub+提交 | ✅ | log：`hr-seek, skipping to …`；`v2close_scrubbing.png` / `v2close_post_scrub.png` |
| T4 | 迷你条单击/横滑 | ✅ | **横滑** Scrub 不开详视：`hr-seek` + `v2close_mini_scrub.png`。**单击**开详视：dumpsys 算绝对坐标后 `input tap`；截图 `v2close_mini_tap.png`（标题「时间线」+「关闭时间线」）；日志 `v2close_t4_tap_online.log` |
| T5 | SeekBar 降级 | ✅ | 时间线关详视后底栏可见；SeekBar 横滑 `hr-seek`；`v2close_seekbar.png` |
| T6 | 捏合改密度 | 🟡 人手 | adb 双指不稳。步骤见 `v2close_t6_manual_steps.txt` / `v2close_t6_status.txt`；代码 `ScaleGestureDetector` + `allowPinch` |
| T7 | ≥60s 片源 | ✅ | `v2close_90s.mp4` 90s；Scrub 至中后段。`v2close_t7_long.png` |
| T8 | SMB / nassmb | ✅ | WSL APK；`smb_stream: opened … v2close_90s.mp4`；详视 Scrub+`hr-seek`。`v2close_smb_play.png` / `v2close_smb_scrub.png` / `v2close_smb_logcat.txt`（`pass_len=N`） |
| T9 | 密码不进 logcat | ✅ | grep 无明文 password / `user:pass@` / 测试口令；仅允许 `pass_len=`。`v2close_t9_log_snip.txt` |
| T10 | 中文 UI | ✅ | en-US 下菜单「进入时间线」、详视「时间线」。`v2close_menu.png` + uidump 含中文 |

## 本切片代码小修（真机驱动）

1. **关闭详视恢复底栏**：`showDetail(false)` 显式 `bottomControls`/`topBar` VISIBLE，避免迷你条/SeekBar 父布局仍 GONE。
2. **迷你条单击**：`TimelineStripView` 用 `originDownX` 累计位移判断单击，避免微抖误进 Scrub。
3. **迷你条 elevation/clickable**：降低 SeekBar 热区抢触概率。

## 复验说明（2026-07-17 设备上线）

- 先前 T4 单击失败主因是 **硬编码 Y（1150–1180）与真实迷你条绝对坐标不一致**（需 `dumpsys activity top` 按 `bottomControls` + 相对 bounds 换算；且勿在底栏已 VISIBLE 时再 tap 画面导致 toggle 隐藏）。
- 复验脚本要点：`build_output/v2close_t4_retap.py` / 在线日志 `v2close_t4_tap_online.log`。
- **仍阻塞**：T6 捏合需人手签收（见 `v2close_t6_manual_steps.txt`）。**禁止**将 T6 标 ✅。

## 构建命令（复现）

```powershell
wsl -d Ubuntu -- bash /mnt/e/Qin/ai/redroid_player/build_wsl_local.sh
# 或增量：wsl -d Ubuntu -- bash /mnt/e/Qin/ai/redroid_player/build_output/v2close_rebuild_gradle.sh
D:\Dev\Android\sdk\platform-tools\adb.exe install -r build_output\app-default-x86_64-wsl-v2close-debug.apk
```

## 单测

```text
.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.*
→ BUILD SUCCESSFUL（GREEN）
```
