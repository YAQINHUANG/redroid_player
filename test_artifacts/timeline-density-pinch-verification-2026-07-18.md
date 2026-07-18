# 时间线双指缩放性能修复验证（2026-07-18）

**修订历史:**
- V1 (2026-07-18): 记录根因、合成测量、构建安装与真机验收状态。

## 设备与环境

| 项 | 值 |
|---|---|
| 设备 | `192.168.192.159:5555` redroid13_x86_64 / Android 13 |
| 基线提交 | `b6b80cb`（时间线实时预览基础包） |
| APK | `app/build/outputs/apk/default/debug/app-default-universal-debug.apk` |
| 构建 | `.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug` → BUILD SUCCESSFUL |

## 根因假设（可证伪）与结论

| ID | 假设 | 证据 | 结论 |
|---|---|---|---|
| H1 | 缩放期 `onPlaybackTime` 仍 `scheduleUiRefresh→rebindViews`（mini+detail+HUD） | 合成测量：基线 30 次进度 → 30 rebind；缩放期同风暴 → 0 rebind（`TimelineDensityGestureMeasureTest`） | **确认并修复** |
| H2 | 拖动切入双指时 `abortScrubForPinch→onScrubCancel` 触发 Exact(起点) seek | 代码路径；`suspendPreview` 回归测试 | **确认并修复** |
| H3 | 缩放未置 `operatingTimeline`，后台抓帧可能并发 | `densityGesture_setsOperatingFlagUntilEnd` | **确认并修复** |
| H4 | `drawFilmstrip` 每帧 `new RectF` 增加分配 | 改为复用 `slotRect` | **微优化已做** |

## 合成测量（前后对比）

| 指标 | 修复前（基线路径） | 修复后（缩放期） |
|---|---|---|
| 30 次 `onPlaybackTime` 触发的 `rebindViews` | 30 | 0 |
| 1h / 1080px 缩到最小密度（每次 scale=0.85） | 未增强时约 40+ 步 | ≤25 步（1.5 次幂） |

真机 gfxinfo（Home 冷启动，**非**时间线捏合场景）：Janky 2/17（11.76%），TotalTime 614ms。  
**捏合期 gfxinfo / Perfetto：未能在 redroid 上注入真实双指，故无捏合帧耗时对比。**

## 真机操作

1. `adb install -r app-default-universal-debug.apk` → Success  
2. `am start -n is.xyz.mpv/.home.HomeActivity` → Status ok，pid 存在，ResumedActivity=HomeActivity  
3. **真机双指验收：未通过 / 待人工验证**  
   - 原因：当前 redroid 会话无法可靠注入多点触控捏合；未加载 NAS 4K SMB 视频做放大/缩小/松手恢复播放的人工操作。  
   - 请人工：打开详情时间线 → 连续捏合放大/缩小 → 松手确认恢复播放；期间 logcat 无 timeline 触发的 seek/截图/SMB。

## 未提交范围

仅时间线相关源码/测试 + 设计/计划文档修订历史；未合并无关 SMB/文件管理改动；**未 git commit**（待主项目管理 agent 审核）。
