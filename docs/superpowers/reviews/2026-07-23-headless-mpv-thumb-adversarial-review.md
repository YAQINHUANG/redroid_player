# HEADLESS-MPV-THUMB 实现对抗审查

**修订历史:**

- V1 (2026-07-23): 对照计划、代码与单测；三维（需求/模块/回归）。
- V2 (2026-07-28): 用已编译 native 和 5556 重新审查。关闭实例全局并发、
  取消、请求事件错配、初始化返回值、主/无头并行销毁和延迟 UI 帧越界；
  功能与生命周期 PASS-WARN，性能对照和真实双指零 I/O 仍 Partial。

## V2 当前结论

**PASS-WARN（功能与生命周期）；Partial（性能验收）。**

V1 的静态 PASS 不能作为交付结论：当时 native 未编译、未安装真机，且
“PLAY-ZERO 未复活”已被后续播放中独立无头填槽豁免取代。V2 对最终 native、
Kotlin 生命周期与 5556 失败路径重审，关闭以下问题。

| 级别 | 发现 | 修复 |
| --- | --- | --- |
| High | 多 Activity/worker 可并发访问进程全局 `g_thumb` | 默认 worker 共用单线程 executor |
| High | pinch/release 不能及时中止在途无头请求 | `thumbCancel` + generation 丢弃迟到结果 |
| Medium | load/seek 可能消费上个请求的迟到事件 | request ID + `COMMAND_REPLY` 与目标事件双条件 |
| Medium | Kotlin 无法知道 `thumbCreate/thumbInit` 失败 | JNI 返回 `Int`，仅成功后置 initialized |
| Critical | Activity 先排队无头销毁、立即销毁主实例，真机触发 destroyed-mutex `SIGABRT` | `releaseAndWait` 保证无头实例完成销毁后才销毁主实例 |
| Critical | 已排队 Choreographer 帧在 libmpv 销毁后读取属性 | coalescer `cancel` + controller released 代际屏蔽 |

V2 最终证据：

- 78 suites / 499 tests 全绿；WSL2 NDK r29 全量构建通过。
- `libplayer.so` SHA-256：
  `9D064A0CF1167C6288D3562C8B7E75E2276414118D0AAE330DB92E19EAF442C5`。
- 5556 连续 20 轮真实 4K SMB 快速进入/退出：20/20 启动成功、同一进程、
  native/Java fatal 与销毁后 libmpv 访问均为 0。
- 真机 logcat：VAAPI 1.22 初始化、`Using hardware decoding
  (vaapi-copy)`、连续 `thumbSeekAndGrab: ok`。
- 截图显示主视频与固定中线胶片时间线正常；此前暂停对照中主视频区域
  像素变化 0%，胶片区域变化 15.89%。

仍未关闭：

1. 最终 APK 的受控开关 A/B 性能对照与播放负载统计。
2. 真实双指缩放期间 seek/截图/解码/SMB 请求为 0 的 logcat/计数证据。
3. 松手后仅一次完整刷新并恢复原播放状态的最终真机证据。

因此 HEADLESS 功能和生命周期可通过，但整体只能保持 Partial；不得标
完整性能闭环 Closed。

## V1 结论（历史）

**PASS（0 Critical / 0 High）**。第二 mpv 无头实例（vo=null + hwdec=vaapi-copy）通过 JNI 独立于主 g_mpv；nassmb 有注入源时走 Worker 零主 seek；无源时回退 SEEK-B；kill-switch 保留。

## 证据

| 项 | 结果 |
| --- | --- |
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
| --- | --- |
| `app/src/main/jni/thumbnail_headless.cpp` | 新建（279 行） |
| `app/src/main/jni/Android.mk` | 追加源文件 |
| `app/src/main/java/is/xyz/mpv/MPVLib.kt` | 追加 5 个 external fun |
| `app/src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt` | 新建 |
| `app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt` | 1 行路由改动 |
| `app/src/main/java/is/xyz/mpv/MPVActivity.kt` | 注入 + destroy |
| `app/src/test/.../TimelinePausedCacheFillTest.kt` | 2 新测试替换 1 旧测试 |

## 不得宣称

不得标时间线完整交付 / V2 Closed（已由用户 V65 接受）；真机验证待 WSL2 构建后补做。
