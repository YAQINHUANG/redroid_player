# HEADLESS-MPV-THUMB 实现对抗审查

**修订历史:**
- V1 (2026-07-23): 对照计划、代码与单测；三维（需求/模块/回归）。

## 结论

**PASS（0 Critical / 0 High）**。第二 mpv 无头实例（vo=null + hwdec=vaapi-copy）通过 JNI 独立于主 g_mpv；nassmb 有注入源时走 Worker 零主 seek；无源时回退 SEEK-B；kill-switch 保留。

## 证据

| 项 | 结果 |
|---|---|
| 零主 seek 单测 | `nassmbUri_withSource_usesCacheFillNotSeek` PASS（seeks=0, cache≥1） |
| 无源回退单测 | `nassmbUri_noSource_fallsBackToSeekFill` PASS（seeks.isNotEmpty） |
| kill-switch 单测 | `killSwitch_useMainSeekFill_stillSeeks` PASS（不变） |
| Worker cancel | `FilmstripThumbnailWorkerTest` PASS（不变） |
| 全量单测 + assembleDefaultDebug | BUILD SUCCESSFUL |
| 主播放器零干扰 | `thumbnail_headless.cpp` 使用独立 `g_thumb` handle，不触碰 `g_mpv` |
| PLAY-ZERO 未复活 | 无播放中填槽代码改动 |
| Scrub 主 Surface | 未改 |
| Pinch 零 I/O | `beginDensityGesture` → `cancelPausedAdjacentFill` → `cancelCacheFill`（不变） |

## 已知偏差（不阻断）

1. **Native 编译**：`thumbnail_headless.cpp` 需 WSL2 ndk-build 重编译 `libplayer.so`；当前 Windows Gradle 仅编译 Kotlin/Java，JNI 调用在运行时需更新后的 .so。
2. **smbj 本地 jar**：`app/libs/*.jar`（gitignore；构建可用 `build_assets/ruler_cache_qa/download_smbj_jars.ps1`）。
3. **真机验证**：待 WSL2 构建后在 5556 验证暂停胶片刷新无跳闪 + 速度对比。

## 门禁核对

- 主播放器零 seek/零 grab/零干扰：`g_thumb` 独立 handle ✓
- Scrub 主 Surface / DisabledPreviewProvider：未改 ✓
- Pinch 零 I/O：cancel 链路不变 ✓
- PLAY-ZERO：未复活 ✓
- `useMainSeekFill=true` kill-switch：`shouldUseMainSeekFill()` 首行 ✓
- 5555 未触碰 ✓
- 第三方仓未触碰 ✓

## 改动文件

| 文件 | 操作 |
|---|---|
| `app/src/main/jni/thumbnail_headless.cpp` | 新建（279 行） |
| `app/src/main/jni/Android.mk` | 追加源文件 |
| `app/src/main/java/is/xyz/mpv/MPVLib.kt` | 追加 5 个 external fun |
| `app/src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt` | 新建 |
| `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt` | 1 行路由改动 |
| `app/src/main/java/is/xyz/mpv/MPVActivity.kt` | 注入 + destroy |
| `app/src/test/.../TimelinePausedCacheFillTest.kt` | 2 新测试替换 1 旧测试 |

## 不得宣称

不得标时间线完整交付 / V2 Closed（已由用户 V65 接受）；真机验证待 WSL2 构建后补做。
