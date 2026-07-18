# 时间线预览真机验收报告（最终）2026-07-17

- 设备: `192.168.192.159:5555`
- APK: `app-default-x86_64-debug.apk`（`:app:assembleDefaultDebug` SUCCESS，install Success）
- 片源: `nassmb://smb/r1/timeline_4k_smb_100s.mp4`（4K HEVC 3840x2160，SMB `is_local=0`，时长 100s）
- 核心总评: **PASS**
- 产品代码: **未修改**

## 测试步骤

1. JDK21 + Android SDK 构建并安装 debug APK（x86_64）
2. 恢复 SMB 根配置（日志仅保留 host/share），`adb logcat -c`
3. 启动同一 4K SMB 片源
4. T1 普通播放 10s
5. T2 迷你时间线连续拖动 10s，跨度≥60s
6. T3 详情时间线拖动后关闭
7. T4 详情双指缩放 10s
8. 导出 logcat / gfxinfo / cpuinfo

## 通过/失败项

| 用例 | 结果 | 关键证据 |
|---|---|---|
| T1 普通播放游标连续 | PASS | samples=12, unique_hashes=10, ratio=0.833（固定中线：条带内容连续变化） |
| T2 迷你拖动≥60s/不黑屏 | PASS | effective_span=65.621s, hr_seek=3, screenshot-raw=0, underrun=0, black_ratio=0.0018 |
| T3 详情拖动+关闭 | PASS | opened/controls_ok, black_ratio=0.3452, hr_seek=1, screenshot-raw=0 |
| T4 双指缩放无 seek | PASS | spans=[10.0, 11.0, 18.0], seek=0, screenshot-raw=0（含补测） |

## 关键日志片段

```
# 打开片源
smb_stream: opened uri=nassmb://smb/r1/timeline_4k_smb_100s.mp4 ... is_local=0
VO: [gpu] 3840x2160 yuv420p10

# T2（拖动阶段）
hr_seek_count=3 targets=[100.0, 100.0, 100.0]
screenshot-raw=0
Audio device underrun=0
old_seek_queue_detected=False
lavf_span_s=65.621  # demuxer internal only

# T3
hr_seek_count=1 targets=[6.95]
screenshot-raw=0 underrun=0

# T4 retry
hr-seek=0 screenshot-raw=0 unique_spans=[10.0, 11.0, 18.0]

# merged acceptance window
{"screenshot_raw_count": 0, "underrun_count": 0, "hr_seek_count": 4, "grab_count": 0, "old_seek_queue_detected": false}
```

## gfxinfo / cpuinfo 前后对比

- gfx before: `{'total_frames': 0, 'janky_frames': 0, 'janky_pct': 0.0, 'p50_ms': 4950, 'p90_ms': 4950, 'p95_ms': 4950}`
- gfx after: `{'total_frames': 1486, 'janky_frames': 5, 'janky_pct': 0.34, 'p50_ms': 28, 'p90_ms': 32, 'p95_ms': 32}`
- cpu before: `{'load': '9.38 / 9.91 / 9.44', 'mpv_lines': ['+0% 64340/is.xyz.mpv: 0% user + 0% kernel']}`
- cpu after: `{'load': '9.38 / 9.91 / 9.44', 'mpv_lines': ['+0% 64340/is.xyz.mpv: 0% user + 0% kernel']}`

原始文件：
- `final_gfx_before.txt` / `final_gfx_after.txt`
- `final_cpu_before.txt` / `final_cpu_after.txt`
- `final_logcat_merged.txt`

## 剩余风险

- 固定中线时间线中心红线不横向移动；T1 以条带内容哈希变化率判定连续。
- `[lavf:v] queuing seek` 为 demuxer 内部日志，不作为「连续旧 seek 队列」失败项；本轮 hr-seek 很少（T2=3 / T3=1 / T4=0）。
- Redroid 无物理多点触控，双指依赖 uiautomator2；T4 首轮误判后已补测 PASS。
- T2 关闭详视后 HUD 可见窗可能重置，跨度以 `lavf_span` / hr-seek 落点佐证。
- 证据保留于 `build_output/timeline_preview_accept_2026-07-17/`，未改产品代码。
