# 时间线预览真机验收报告 v2（2026-07-17）

- 设备: `192.168.192.159:5555`
- 片源: `nassmb://smb/r1/timeline_4k_smb_100s.mp4`（4K/SMB/100s）
- 核心总评: **FAIL**

## 用例

- ❌ `T1_normal_play_cursor`
  ```
  {"pass": false, "samples": 11, "unique_x": 2, "x_head": [361, 361, 361, 361, 361, 358, 358, 358, 358, 358], "x_tail": [361, 361, 361, 361, 358, 358, 358, 358, 358, 358], "strip_bounds": [24, 1028, 696, 1116]}
  ```
- ❌ `T2_mini_scrub`
  ```
  {"pass": false, "mode": "detail_strip_multi_swipe_after_zoom_out (fixed-center; mini equiv path)", "hud_before": "0:20 / 1:40 · 可见 10s", "hud_zoom": "0:25 / 1:40 · 可见 23s", "hud_after": "1:05 / 1:40 · 可见 23s", "t_start": 20, "t_end": 65, "span_from_hud_s": 45, "lavf_span_s": 37.832, "effective_span_s": 45, "stats_before": {"mean": 60.97, "black_ratio": 0.3452, "w": 720, "h": 1300}, "stats_after": {"mean": 60.92, "black_ratio": 0.3452, "w": 720, "h": 1300}, "not_black": true, "log": {"screenshot_
  ```
- ❌ `T3_detail_scrub`
  ```
  {"pass": false, "opened": false}
  ```
- ❌ `T4_detail_pinch`
  ```
  {"pass": false, "opened": false}
  ```
- ✅ `T2b_mini_strip_drag`
  ```
  {"pass": true, "stats": {"mean": 58.6, "black_ratio": 0.0013, "w": 720, "h": 1300}, "log": {"screenshot_raw_count": 0, "underrun_count": 0, "hr_seek_count": 2, "hr_seek_targets": [88.155572, 100.0], "grab_count": 0, "lavf_queuing_seek_count": 120, "lavf_span_s": 30.409, "old_seek_queue_detected": false, "pass_log": true}}
  ```

## 日志验收

- merged: `{"screenshot_raw_count": 0, "underrun_count": 0, "hr_seek_count": 4, "hr_seek_targets": [45.157008, 64.523674, 88.155572, 100.0], "grab_count": 0, "lavf_queuing_seek_count": 249, "lavf_span_s": 73.309, "old_seek_queue_detected": false, "pass_log": true}`

## gfxinfo / cpuinfo

- before gfx: `{'total_frames': 0, 'janky_frames': 0, 'janky_pct': 0.0, 'p50_ms': 4950, 'p90_ms': 4950, 'p95_ms': 4950, 'missed_vsync': 0}`
- after gfx: `{'total_frames': 1356, 'janky_frames': 12, 'janky_pct': 0.88, 'p50_ms': 9, 'p90_ms': 32, 'p95_ms': 32, 'missed_vsync': 0}`
- before cpu: `{'load': '11.22 / 10.9 / 9.51', 'mpv_lines': ['+0% 62607/is.xyz.mpv: 0% user + 0% kernel']}`
- after cpu: `{'load': '11.22 / 10.9 / 9.51', 'mpv_lines': ['+0% 62607/is.xyz.mpv: 0% user + 0% kernel']}`

## 剩余风险

- lavf 'queuing seek' 为 demuxer 内部日志，不作为『连续旧 seek 队列』判据；旧队列以 hr-seek 堆积/screenshot-raw 为准。
- 固定中线时间线单次横滑跨度≈可见窗口，T2 需先缩小密度再连续横滑累计。