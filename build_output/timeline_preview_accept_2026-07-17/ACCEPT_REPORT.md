# 时间线预览真机验收报告（2026-07-17）

- 设备: `192.168.192.159:5555`
- 片源: `nassmb://smb/r1/timeline_4k_smb_100s.mp4`（4K HEVC / SMB is_local=0 / 100s）
- 总评: **FAIL**

## 用例结果

- ❌ `T1_normal_play_cursor`: `{"pass": false, "sample_count": 0, "unique_progress": 0, "samples_head": [], "samples_tail": [], "note": "SeekBar progress sampled ~4Hz; require >=8 distinct values in 10s"}`
- ❌ `T2_mini_scrub`: `{"pass": false, "bounds": [24, 1028, 696, 1116], "scrub_elapsed_s": 66.72, "approx_span_s": 70, "stats_before": {"mean": 70.3, "var": 5719.73, "black_ratio": 0.4466, "w": 720, "h": 1300}, "stats_after": {"mean": 70.28, "var": 5717.45, "black_ratio": 0.4466, "w": 720, "h": 1300}, "not_black": true, "`
- ✅ `T3_detail_scrub`: `{"pass": true, "opened_detail": true, "controls_ok_after_close": true, "stats_open": {"mean": 60.83, "var": 4600.68, "black_ratio": 0.3452, "w": 720, "h": 1300}, "stats_scrub": {"mean": 60.73, "var": 4592.28, "black_ratio": 0.3452, "w": 720, "h": 1300}, "log": {"screenshot_raw_count": 0, "screenshot`
- ✅ `T4_detail_pinch`: `{"pass": true, "pinch_ok": true, "elapsed_s": 11.65, "hud_before": "0:25 / 1:40 · 可见 10s", "hud_after": "0:36 / 1:40 · 可见 12s", "seek_cmd_count": 0, "seek_cmd_samples": [], "log": {"screenshot_raw_count": 0, "screenshot_raw_samples": [], "seek_queue_count": 0, "seek_queue_samples": [], "underrun_cou`

## 日志验收（拖动阶段）

- screenshot-raw: 0
- seek queue: 934
- Audio device underrun: 0

## gfxinfo / cpuinfo

- gfx before: `{'total_frames': 0, 'janky_frames': 0, 'janky_pct': 0.0, 'missed_vsync': 0, 'p50_ms': 4950.0, 'p90_ms': 4950.0, 'p95_ms': 4950.0, 'has_profile': True}`
- gfx after: `{'total_frames': 3612, 'janky_frames': 10, 'janky_pct': 0.28, 'missed_vsync': 0, 'p50_ms': 28.0, 'p90_ms': 32.0, 'p95_ms': 32.0, 'has_profile': True}`
- cpu before: `{'load': '11.39 / 10.44 / 8.93', 'mpv_lines': ['+0% 62406/is.xyz.mpv: 0% user + 0% kernel']}`
- cpu after: `{'load': '11.39 / 10.44 / 8.93', 'mpv_lines': ['+0% 62406/is.xyz.mpv: 0% user + 0% kernel']}`

## 剩余风险

- T1 采样来自 SeekBar 整数 progress，未必等价于时间线 Double 游标；若需像素级游标连续性需额外 instrumentation。
- 本轮未改产品代码；证据保留于 build_output/timeline_preview_accept_2026-07-17/。