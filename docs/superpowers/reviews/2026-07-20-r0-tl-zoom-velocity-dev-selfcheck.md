# Task C `R0-TL-ZOOM-VELOCITY` 开发自检要点（供对抗审查）



**修订历史:**

- V1 (2026-07-20): 短任务 Agent（`cursor-grok-4.5-high-fast`）完成 **C1** 落盘与相关单测；**C2 未做**；未 commit、未 push；真机双指未做。

- V2 (2026-07-20): **C2a 完成**——StripView `onScale` 热路径仅 `zoomBySpanVelocity` + 帧协调器；`zoomByDeltaSpan` `@Deprecated` 仅单测对比；相关单测通过；**C2b 待办**；未 commit、未 push；真机双指未做。

- V3 (2026-07-20): 短任务复验 **C2a**——确认 `onScale` 已无 `zoomByDeltaSpan`；`TimelineStripViewZoomHotPathTest` + `TimelineZoomFrameCoordinatorTest` **BUILD SUCCESSFUL**；自检结果回填；**C2b 仍待办**；未 commit、未 push。

- V4 (2026-07-20): **C2b 完成**——零副作用补强 + `endDensityGesture`/§3.0 C 边界核对；相关 pinch/zoom/scrub 单测绿；**C3 待办**；未标 Closed；未 commit、未 push；真机双指未做。

- V5 (2026-07-20): **C3 完成（开发侧）**——全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL；5556 install Success；`build_output/timeline_recovery_qa/C_zoom/` 安装基线；**缺** 1× 4K SMB 真实双指；**不得**标 C Closed；未 commit、未 push。可交 **C 内环⑥对抗审查**（真机缺口须标注）。

- V6 (2026-07-20): **真机手感缺陷修复（死区+灵敏度）**——根因：① `SPAN_VELOCITY_LOG_GAIN=0.001` 过低（慢速≈不动）；② 热路径依赖 `ScaleGestureDetector.onScale`，其 spanSlop（~2×touchSlop）在中线小间距捏合时吞掉小位移。GREEN：增益改为 `ZOOM_SENSITIVITY/1000=0.006`；StripView 自管双指 span→速度（`TimelinePinchSpanMath`），绕过 detector slop；`onScale` 不再写速度。相关单测绿；assemble+5556 install Success。**不得**标手感 Closed（仍须用户真实双指复验）。未 commit、未 push。

- V7 (2026-07-20): **用户确认 5556 双指缩放可用**（2026-07-20 当场验收，含灵敏/死区补丁后）。R0-2 手感维度可关；Task C Step 4 手感项满足。**仍缺** `C_zoom/logcat.txt` 自动化证据——不得标 Task C 全切片 / 时间线完整交付 Closed。用户授权 commit、不 push。

## V6 死区 / 灵敏度修复说明

| 用户反馈 | 根因（可证伪） | 修复 |
|---|---|---|
| 双指缩放不灵敏 | `SPAN_VELOCITY_LOG_GAIN=0.001`：200px/s×100ms 仅 \|Δlog\|≈0.02；相对旧 deltaSpan×6 约弱 6× | 增益 → `0.006`（= `ZOOM_SENSITIVITY/1000`），保持 `Δlog∝velocity×Δt` |
| 中线附近死区 | 非布局 hit-test；`ScaleGestureDetector` spanSlop 要求 \|Δspan\|≳16–32px 才进 `onScale`；用户常跨中线小间距起手 | `onTouchEvent` 自算 span 速度，POINTER_DOWN 即建基线；小位移（8px）单测钉死生效 |

### V6 RED（锁定）

- `zoom_slowSpanVelocity_isPerceptible_notDeadZone`：200px/s×100ms → \|Δlog\|≥0.1
- `zoom_spanVelocity_gainMatchesDeltaSpanOrderAtReferenceViewport`
- `spanVelocity_fromSmallDeltaBelowSpanSlop_isNonZero`（8px/16ms→500px/s）
- `pinchNearCenterline_smallSpanDelta_updatesDensityWithoutDetectorSlop`（Robolectric 真 MotionEvent）

### V6 回归命令与结果

```text
.\gradlew.bat :app:testDefaultDebugUnitTest
  --tests is.xyz.mpv.timeline.TimelineCoordinateModelTest
  --tests is.xyz.mpv.timeline.TimelineStripViewZoomHotPathTest
  --tests is.xyz.mpv.timeline.TimelineZoomFrameCoordinatorTest
  --tests is.xyz.mpv.timeline.TimelinePinchZoomZeroSideEffectTest
  --tests is.xyz.mpv.timeline.TimelinePlayingPathZeroSideEffectTest
  --tests is.xyz.mpv.timeline.TimelineControllerScrubTest
→ BUILD SUCCESSFUL

.\gradlew.bat :app:assembleDefaultDebug
adb -s 192.168.192.159:5556 install -r …/app-default-universal-debug.apk
→ Success
```

### V6 未宣称（V7 更新）

- ~~手感 Closed / Task C Closed / R0-2 手感 Closed~~ → **V7：用户确认 5556 双指可用，手感/R0-2 可关**
- `C_zoom/logcat.txt` 仍缺（可选补采）
- commit / push → **V7：用户授权 commit；不 push**

## C1 范围（本轮已完成）



| 计划条目 | 落地事实 |

|---|---|

| 速度模型 API | `TimelineCoordinateModel.zoomBySpanVelocity(spanVelocityPxPerSec, elapsedMs)`：`Δlog(density) ∝ velocity × Δt` |

| 慢/快线性 RED | `TimelineCoordinateModelTest.zoom_spanVelocity_linear_slowVsFast`（800 vs 200 → 4×） |

| 放大/收缩对称 | `pinchIn_and_pinchOut_spanVelocity_useSameGainMagnitude` |

| 起手 abandon | `beginDensityGesture` → `cancelPausedAdjacentFill(dispatchRestore=false)` |

| begin→end 零 seek RED | `TimelinePinchZoomZeroSideEffectTest`：进行中 pausedFill 起手不追加 restore seek；playing pinch begin→end seek/grab=0 |



## C1 回归命令与结果



```text

.\gradlew.bat :app:testDefaultDebugUnitTest

  --tests is.xyz.mpv.timeline.TimelineCoordinateModelTest

  --tests is.xyz.mpv.timeline.TimelineZoomFrameCoordinatorTest

  --tests is.xyz.mpv.timeline.TimelinePinchZoomZeroSideEffectTest

→ BUILD SUCCESSFUL

```



## C2a 完成（本轮）



| 计划条目 | 落地事实 |

|---|---|

| StripView 热路径 | `onScale` → `spanVelocity` → `TimelineZoomFrameCoordinator.record` → `zoomBySpanVelocity`；无生产 `zoomByDeltaSpan` |

| deltaSpan 退役 | `zoomByDeltaSpan` `@Deprecated`，仅 `TimelineCoordinateModelTest` 对比调用 |

| 热路径单测 | `TimelineStripViewZoomHotPathTest`（速度生效、同帧聚合、手势中不重绑） |



### C2a 回归命令与结果



```text

.\gradlew.bat :app:testDefaultDebugUnitTest

  --tests is.xyz.mpv.timeline.TimelineStripViewZoomHotPathTest

  --tests is.xyz.mpv.timeline.TimelineZoomFrameCoordinatorTest

→ BUILD SUCCESSFUL

```



## C2b 完成（本轮）



| 计划条目 | 落地事实 |

|---|---|

| 手势期零 seek/grab | 既有 `TimelinePinchZoomZeroSideEffectTest` 复验；补强 HUD/重绑断言 |

| 无隐藏条带/HUD 重绑 | `pinchBeginToEnd_whilePlaying_*` + 新测 `pinchEnd_viaListener_restoresPlayNoSeekOrRebindDuringGesture`（Listener 路径） |

| `endDensityGesture` ↔ §3.0 | ② `setPaused(!wasPlaying)`；③ Listener `scheduleUiRefresh(refreshSlots=true)`；④ 仅 `host.isPaused()` 才调度 fill 入口；**不越界实现 `canFillThumbnails`（归 D）** |

| 相关单测 | PinchZero + StripViewZoomHotPath + ZoomFrameCoordinator + CoordinateModel + ControllerScrub |



### C2b 回归命令与结果



```text

.\gradlew.bat :app:testDefaultDebugUnitTest

  --tests is.xyz.mpv.timeline.TimelinePinchZoomZeroSideEffectTest

  --tests is.xyz.mpv.timeline.TimelineStripViewZoomHotPathTest

  --tests is.xyz.mpv.timeline.TimelineZoomFrameCoordinatorTest

  --tests is.xyz.mpv.timeline.TimelineCoordinateModelTest

  --tests is.xyz.mpv.timeline.TimelineControllerScrubTest

→ BUILD SUCCESSFUL

```



### §3.0 C 边界核对（不改 D）



```text

endDensityGesture:

  ② restore play/pause（densityWasPlaying）

  ④ if still paused → maybeScheduleIdleFill / maybeSchedulePausedAdjacentFill

onDensityGestureEnd Listener:

  endDensityGesture()

  ③ scheduleUiRefresh(refreshSlots=true)  // 一次必要完整刷新；非手势热路径

```



统一 `canFillThumbnails()` 收束归 **Task D**；C 仅保证恢复播放后不走 fill 入口。



## C3 完成（开发侧，2026-07-20）



| 项 | 结果 |

|---|---|

| 全量单测 + APK | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` → **BUILD SUCCESSFUL** |

| 5556 install | `adb -s 192.168.192.159:5556 install -r` → **Success**（versionCode=8046） |

| 缩放相关单测 | CoordinateModel×12、ZoomFrameCoordinator×3、StripViewZoomHotPath×3、PinchZoomZeroSideEffect×4 — 全绿 |

| 证据目录 | `build_output/timeline_recovery_qa/C_zoom/`（README + install_baseline） |

| 1× 4K SMB 真实双指 | **未做** — 阻塞 C Closed / R0-2 关闭 |



### C3 回归命令与结果



```text

Set-Location E:\Qin\ai\redroid_player\github\mpv-android

$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'

$env:ANDROID_HOME='D:\Dev\Android\sdk'

$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'

.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug

→ BUILD SUCCESSFUL (48 tasks, ~20s)

```



## C3 待办（已关闭于开发侧；真机仍缺）



~~1. 全量单测 + APK~~ ✅  

~~3. 文档勾选~~ ✅  

1. **5556 真实双指**（仍 Required）：1× 4K SMB；捏合/张开各 ≥5；证据 `logcat.txt`  

2. 内环⑥对抗审查（C 全切片；**可交审**，真机缺口不得隐瞒）



## 对抗审查结论草案（开发 Agent，非通过声明）



- **代码/单测：** C1–C3 计划 Step 1–3 已落地；速度模型、起手 abandon、手势期零 seek/grab、StripView 热路径、`endDensityGesture` §3.0 边界与自检一致。  

- **真机：** Step 4 **手感用户确认通过**（2026-07-20）；`logcat` 仍可选；R0-2 手感维度 **可关**。  

- **建议：** 审查 Agent 聚焦源码与单测可证伪项；B 拖动 15s 真机仍 **Open/Required**。  

- **未做：** Task D/E；commit/push；标 C Closed。



## 明确未做



- ~~Task C Closed / 真机双指 logcat（Step 4）~~ → **手感用户确认通过；logcat 仍缺**

- Task E 完整契约 Closed / 时间线完整交付 Closed（**B 拖动 15s 仍 Required**）

- push


