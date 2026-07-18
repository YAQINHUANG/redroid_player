# 时间线修复真机验收报告

**修订历史:**

- V1 (2026-07-17): 初始版本，包含 Test 1~4 验收结果、关键日志片段、性能数据前后对比、剩余风险。

## 1. 验收环境

| 项目 | 值 |
| --- | --- |
| 设备 | 192.168.192.159:5555 (Redroid x86_64) |
| ADB | D:\Dev\Android\sdk\platform-tools\adb.exe |
| JDK | D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10 |
| Android SDK | D:\Dev\Android\sdk |
| 测试视频 | nassmb://smb/r1/v2close_90s.mp4 (1280x720 H.264, 90 秒) |
| APK 构建方式 | build_wsl.sh (含 libsmb2 + smb* JNI 符号) |
| 代码版本 | mpv v0.41.0-878-g94335ab87-dirty, built Jul 16 2026 |
| 验收日期 | 2026-07-17 |
| 验收性质 | 真机验收，不修改产品代码 |

## 2. 测试步骤与结果汇总

### Test 1: 普通播放 10 秒，验证游标连续移动

**步骤:**

1. `am force-stop is.xyz.mpv` → `logcat -c`
2. `am start -a android.intent.action.VIEW -n is.xyz.mpv/.MPVActivity -d 'nassmb://smb/r1/v2close_90s.mp4'`
3. 等待 5 秒让播放稳定
4. 以 500ms 间隔截取 6 张截图 (t1_play_0.png ~ t1_play_5.png)
5. 用 PIL 像素分析底栏 SeekBar 区域 (y=1230-1280) 的差异率

**结果: FAILED**

- 底栏 SeekBar thumb 在 1.5 秒内完全不动（0% 像素差异）
- 视频区有 14.1% 差异（视频在播放）
- 根因：[MPVView.kt#L177](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVView.kt#L177) 仍观察 `time-pos` (MPV_FORMAT_INT64)，未改为 `time-pos/full` (MPV_FORMAT_DOUBLE)
- Plan Task 3 Step 3 要求"观察 `time-pos/full`（`MPV_FORMAT_DOUBLE`）"，代码层面未实现

### Test 2: 连续拖动迷你时间线 10 秒，跨越至少 60 秒

**步骤:**

1. 重启 mpv，等待 5 秒
2. 采集 baseline gfxinfo
3. 后台执行 `input swipe 100 1146 600 1146 10000`（10 秒，跨越约 74 秒内容）
4. swipe 期间以 2 秒间隔截取 4 张截图
5. swipe 完成后立即截图 + 采集 gfxinfo + logcat

**结果: FAILED**

| 验收项 | 结果 | 证据 |
| --- | --- | --- |
| 拖动期间画面保持真实视频预览，不黑屏 | PASS | drag_1~4.png mean_rgb 40-41, video_mean 125, black_pct 72-73%（视频区有画面） |
| 松手落在最终位置 | FAIL | swipe 跨越约 74 秒，但 seek 目标直达 90.0（视频末尾），随后 5.7 秒 EOF 退出 |
| 恢复原播放/暂停状态 | FAIL | mpv 在 swipe 后 5.7 秒 EOF 退出，回到 launcher |
| 拖动阶段不得出现 screenshot-raw | PASS | logcat 中无 screenshot-raw / grabThumbnail 匹配 |
| 不得存在连续旧 seek 队列 | **FAIL** | 9 秒内出现 **56 次** 连续 seek（09:59:01~09:59:10），每次间隔约 166ms |
| 不得出现拖动引发的 Audio underrun | PASS | logcat 中无 underrun 匹配 |

**关键日志片段（连续 seek 队列堆积）:**

```text
07-17 09:59:01.295 22951 23011 V mpv : [lavf:v] queuing seek to 13.104168
07-17 09:59:01.295 22951 23011 V mpv : [lavf:v] execute seek (to 13.104168 flags 0)
07-17 09:59:01.295 22951 23011 V mpv : [lavf:v] seek done
07-17 09:59:01.301 22951 23011 V mpv : event: seek
07-17 09:59:01.460 22951 23011 V mpv : [lavf:v] queuing seek to 14.843749
... (重复 56 次，从 13.1 秒一直 seek 到 90.0 秒)
07-17 09:59:10.561 22951 23011 V mpv : [lavf:v] queuing seek to 90.000000
07-17 09:59:15.797 22951 23011 V mpv : [lavf:v] EOF reached.
07-17 09:59:17.170 22951 23011 V mpv : event: end-file
```

**根因:** TimelineSeekCoordinator 状态机未生效或未集成，每次 scrub move 都直接触发 mpv seek，未实现"最多一个执行中的 absolute+keyframes seek 和一个可覆盖的最新目标"的限流设计。

### Test 3: 进入详情时间线并拖动，验证真实播放区持续可见

**步骤:**

1. 重启 mpv，等待 5 秒
2. tap (360, 650) 让控制栏显示
3. tap (360, 1148) 触发 timelineMiniStrip 的 onOpenDetailRequested
4. 截图 t3_detail_v2.png，dump UI
5. 在详情中 swipe (100, 700) → (600, 700)，3 秒
6. 截图 t3_detail_after_swipe.png
7. 采集 logcat + gfxinfo

**结果: FAILED**

| 验收项 | 结果 | 证据 |
| --- | --- | --- |
| 真实播放区持续可见 | PARTIAL | t3_detail_v2.png video_mean=125.38 ≈ normal 125.81（视频区未全黑） |
| 关闭后控制区正常 | FAIL | swipe 后 mpv EOF 退出，回到 launcher |
| 拖动阶段不得出现 screenshot-raw | PASS | 无匹配 |
| 不得存在连续旧 seek 队列 | **FAIL** | swipe 期间出现 **40+ 次** 连续 seek（10:04:58~10:05:00），从 59.6 秒 seek 到 90.0 秒 |
| 不得出现拖动引发的 Audio underrun | PASS | 无匹配 |
| 不得复现控制区黑屏或详情播放区冻结 | PARTIAL | 视频区未全黑，但详情面板是否真正打开未确认（logcat 无 showDetail 日志） |

**关键日志片段:**

```text
07-17 10:04:52.153 36521 36581 V mpv : [lavf:v] queuing seek to 45.000000
07-17 10:04:52.153 36521 36581 V mpv : [lavf:v] execute seek (to 45.000000 flags 32)  # flags=32=EXACT
...
07-17 10:04:58.494 36521 36581 V mpv : [lavf:v] queuing seek to 59.611110
07-17 10:04:58.561 36521 36581 V mpv : [lavf:v] queuing seek to 61.937500
07-17 10:04:58.627 36521 36581 V mpv : [lavf:v] queuing seek to 64.229164
... (40+ 次连续 seek)
07-17 10:05:00.561 36521 36581 V mpv : [lavf:v] queuing seek to 90.000000  # 已到末尾仍 seek
```

**代码审查:**

- [player.xml#L226-L233](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/res/layout/player.xml#L226-L233): `timelineScrubOverlay` 仍为 `match_parent` + `#FF000000` 全屏黑遮罩（Task 4 要求删除）
- [player.xml#L236-L313](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/res/layout/player.xml#L236-L313): `timelineDetailRoot` 仍为 `match_parent` 全屏面板（Task 4 要求改为贴底 `wrap_content` 半透明面板）
- Plan Task 4 Step 3 要求"删除 `timelineScrubOverlay` 和 `timelineDetailPreview`，`timelineDetailRoot` 改为贴底、`wrap_content` 高度、半透明面板背景"，代码层面未实现

### Test 4: 详情时间线双指缩放 10 秒，验证刻度连续变化，不发送 seek 或截图

**步骤:**

1. adb 无法模拟双指缩放（input swipe 仅支持单指）
2. 改为代码审查 + 静态验证

**结果: PASS（仅代码审查，未真机验证）**

| 验收项 | 结果 | 证据 |
| --- | --- | --- |
| 刻度连续变化 | PASS (代码) | [TimelineStripView.kt#L112-L118](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt#L112-L118): onScale 调用 `model?.zoomBy(scaleFactor)` + `invalidate()`，会重绘标尺 |
| 期间不得发送 seek | PASS (代码) | [TimelineController.kt#L126-L131](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt#L126-L131): onDensityChanged 仅调用 rebindViews/refreshSlotsFromCacheOnly/refreshDetailHud，不触发 seek |
| 期间不得截图 | PASS (代码) | onDensityChanged 不调用 grabThumbnail/screenshot-raw |
| miniStrip 不允许捏合 | PASS (代码) | [TimelineController.kt#L136](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt#L136): `miniStrip().allowPinch = false` |
| detailStrip 允许捏合 | PASS (代码) | [TimelineController.kt#L141](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt#L141): `detailStrip().allowPinch = true` |

**剩余风险:** 未真机验证双指缩放实际行为，无法确认 ScaleGestureDetector 与 Scrub 手势冲突处理、刻度重绘性能。

## 3. 验收日志汇总

| 验收项 | Test 1 | Test 2 | Test 3 | Test 4 |
| --- | --- | --- | --- | --- |
| 拖动阶段不得出现 screenshot-raw | N/A | PASS | PASS | PASS (代码) |
| 不得存在连续旧 seek 队列 | N/A | **FAIL (56次)** | **FAIL (40+次)** | PASS (代码) |
| 不得出现拖动引发的 Audio underrun | N/A | PASS | PASS | N/A |
| 不得复现控制区黑屏或详情播放区冻结 | N/A | PASS (未全黑) | PARTIAL (未全黑但 EOF) | N/A |

## 4. gfxinfo 前后对比

| 指标 | Baseline (启动后 3s) | After (播放 10s 后) | 变化 |
| --- | --- | --- | --- |
| Total frames rendered | 2 | 2 | 无变化 |
| Janky frames | 1 (50%) | 1 (50%) | 无变化 |
| 50th percentile | 150ms | 150ms | 无变化 |
| GPU 50th percentile | 4ms | 4ms | 无变化 |
| Total RenderNode | 51.84 kB | 51.84 kB | 无变化 |

**说明:** mpv 使用 SurfaceView 直接渲染视频帧，UI 线程几乎不参与视频渲染（仅 2 帧），gfxinfo 无法反映视频渲染性能。Janky frames 50% 是因为启动时仅渲染 2 帧其中 1 帧超时，属正常启动开销。

## 5. cpuinfo 前后对比

| 指标 | Baseline (启动后 3s) | After (播放 10s 后) | 变化 |
| --- | --- | --- | --- |
| CPU 使用率 | 16.0% | 12.0% | -4.0% (稳定播放) |
| RSS 内存 | 233 MB | 230 MB | -3 MB (基本稳定) |
| RES 内存 | 115 MB | 115 MB | 无变化 |
| 累计 CPU 时间 | 0:00.94 | 0:02.37 | +1.43s (10秒播放) |

**说明:** CPU 使用率从 16% 降到 12%，属正常稳定播放开销。内存基本稳定（230MB），无内存泄漏迹象。

## 6. 剩余风险

### 高风险（阻断性）

1. **TimelineSeekCoordinator 未生效或未集成** — Test 2/3 均出现 40-56 次连续 seek 队列堆积，违反"最多一个执行中的 absolute+keyframes seek 和一个可覆盖的最新目标"的核心设计约束。需排查 [TimelineController.kt](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt) 的 moveScrub 路径是否正确调用协调器限流。

2. **time-pos 仍为 INT64** — [MPVView.kt#L177](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVView.kt#L177) 未改为 `time-pos/full` + `MPV_FORMAT_DOUBLE`，导致游标以整秒跳动（Test 1 FAILED）。Plan Task 3 未完成。

3. **player.xml 全屏遮罩未移除** — `timelineScrubOverlay` 和 `timelineDetailRoot` 仍为 `match_parent` 全屏布局，Plan Task 4 Step 3 要求"删除 timelineScrubOverlay 和 timelineDetailPreview，timelineDetailRoot 改为贴底 wrap_content 半透明面板"未实现。

### 中风险

4. **详情时间线打开机制不明** — Test 3 中 tap timelineMiniStrip 触发了 exact seek（而非 openDetail），logcat 无 showDetail 日志。需确认 tap 落点是否在 timelineMiniStrip 上，以及 [TimelineStripView.kt#L366-L368](file:///E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt#L366-L368) 的 tap 判定逻辑是否正确。

5. **swipe 越界导致 EOF** — Test 2/3 中 swipe 跨越 60+ 秒内容时，seek 目标直达视频末尾（90.0 秒），导致 5.7 秒后 EOF 退出。需在 TimelineController 中对 seek 目标做 `coerceIn(0, duration-epsilon)` 限界。

### 低风险

6. **Test 4 未真机验证** — adb 无法模拟双指缩放，仅基于代码审查得出 PASS 结论。建议后续用 sendevent 或 Instrumentation 测试补充真机验证。

7. **gfxinfo 无法反映视频性能** — mpv 使用 SurfaceView 直接渲染，UI 线程仅渲染 2 帧。建议改用 `dumpsys SurfaceFlinger --latency` 或 mpv 内置 stats 评估视频渲染性能。

## 7. 验收结论

**整体结论: 不通过**

- 4 项测试中：0 项完全通过，3 项失败（Test 1/2/3），1 项代码审查通过（Test 4）
- 核心阻断问题：TimelineSeekCoordinator 限流失效（56 次连续 seek）、time-pos 未升级为 Double、全屏遮罩未移除
- Plan 文档（[2026-07-17-paused-realtime-timeline-preview.md](file:///E:/Qin/ai/redroid_player/docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md)）中 Task 3 和 Task 4 的代码层面实现未完成
- 建议：完成 Task 3（time-pos/full + Double）和 Task 4（删除全屏遮罩、详情改底部面板）后，重新执行本验收

## 8. 证据文件清单

所有证据文件位于 `E:\Qin\ai\redroid_player\test_artifacts\acceptance_20260717\`：

| 文件 | 说明 |
| --- | --- |
| t1_play_0.png ~ t1_play_5.png | Test 1 播放期间 6 张截图 |
| analyze_t1.py | Test 1 像素分析脚本 |
| t2_initial.png, t2_drag_1~4.png, t2_after.png, t2_final.png | Test 2 截图序列 |
| t2_logcat_v3.txt | Test 2 完整 logcat（含 56 次 seek） |
| t2_gfxinfo_after.txt | Test 2 后 gfxinfo |
| analyze_t2_v2.py | Test 2 像素分析脚本 |
| t3_normal.png, t3_detail_v2.png, t3_detail_after_swipe.png | Test 3 截图 |
| t3_logcat_v2.txt | Test 3 完整 logcat（含 40+ 次 seek） |
| t3_gfxinfo_before.txt, t3_gfxinfo_after.txt | Test 3 gfxinfo |
| analyze_t3_v2.py | Test 3 像素分析脚本 |
| final_gfxinfo_baseline.txt, final_gfxinfo_after.txt | 最终 gfxinfo 对比 |
| final_cpuinfo_baseline.txt, final_cpuinfo_after.txt | 最终 cpuinfo 对比 |
| final_logcat.txt | 最终 logcat |
