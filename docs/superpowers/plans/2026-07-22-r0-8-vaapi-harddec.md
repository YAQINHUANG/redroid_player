# R0-8 启用 VAAPI 硬解（x86_64 Redroid）

**修订历史:**

- V1 (2026-07-22): 初建。基于 V2-PERF-ACCEPT 发现的 Critical Blocker，将 2026-07-15 已验证的 VA-API POC 改动正式合并到主仓 `github/mpv-android/`，并扩展 Kotlin 解码模式枚举与 HUD fallback 逻辑。
- V2 (2026-07-22): 内环③对抗审查修复。Layer 1 审查 4 项 Must-Fix：(1) §3.1 第 5 项补 `ifeq` 守卫语法；(2) §4.1 补 mpv.sh 条件判断 bash 语法示例；(3) §4.1 明确 `patch_vaapi_drm.py` 仅 x86_64 调用；(4) §3.2 第 6 项改为运行期 ABI 检测，避免非 x86_64 设备启动延迟。Layer 2 审查 1 项 Must-Fix：§3.2 第 8 项修正 `values/` 语言描述（实际为中文非英文）。Should-Fix 4 项同步修正。
- V3 (2026-07-22): 内环⑤构建验证修复。(1) §3.1 第 3 项 `patch_vaapi_drm.py` 路径修正：mpv 新版 `hwdec_vaapi.c` 位于 `video/out/hwdec/`（非 `video/out/opengl/`），mpv.sh L28 路径同步修正；(2) `vaapi_cross.sh` 增强：meson 有时只生成无版本号 `.so`，新增手动复制为 `libva.so.2`/`libdrm.so.2` 等带版本号文件 + 符号链接；(3) 既有 lint 错误记录：`PlaylistDialog.kt:57` `setHasFixedSize(true)` + `wrap_content` 冲突（非 R0-8 引入，不影响 APK 生成，BUILD FAILED 但 APK 已产出）。
- V4 (2026-07-22): 内环⑥对抗审查 Must-Fix 修复（8 项）。Layer 1：(MF-1) `ffmpeg.sh` `--enable-vaapi` 加 ABI 守卫，仅 `ndk_triple == x86_64-linux-android` 时追加；(MF-2) `Android.mk` 移除 `iHD_drv_video` PREBUILT 块和 `LOCAL_SHARED_LIBRARIES` 依赖（libva 驱动应运行时 dlopen，不应在 `libplayer.so` 的 DT_NEEDED 中声明），`mpv-android.sh` 在 ndk-build 后手动复制 `iHD_drv_video.so` 到 `libs/x86_64/`（保持原文件名供 libva `LIBVA_DRIVER_NAME=iHD` 加载），删除 `jniLibs/x86_64/iHD_drv_video.so` POC 残留；(MF-3) `patch_vaapi_drm.py` 找不到锚点时 `sys.exit(1)`，增加幂等性检查（已 patch 时跳过不报错）；(MF-4) `patch_main_cpp.py` 同上修复 + 打印逻辑修正（只有实际修改才打印 "patched"）。Layer 2：(MF-1) `DiagnosticsHudController.shouldShowFallback` 补 `MEDIACODEC_COPY` 严格分支（`actual="mediacodec"` 视为升级回退，显示 fallback）；(MF-2) `DiagnosticsHudControllerFallbackTest` 新增 4 个 `MEDIACODEC_COPY` 测试 + `caseInsensitiveMatching` 补 1 断言，测试总数 7(DecodeModeTest) + 20(FallbackTest) = 27；(MF-3) `MPVView.HWDECS` 注释明确标注 `cycleHwdec()` 当前无调用方（既有 dead code，非 R0-8 引入），HWDECS 扩展为预备性修改；(MF-4) 本修订历史记录。
- V5 (2026-07-22): 内环⑦真机验收发现 Critical Bug 修复（DecodeModePanel ABI 检测缺失）。**Bug 现象**：`DecodeModePanel.applyMode` 直接用 `mode.hwdec`，未做 ABI 检测，导致 x86_64 设备上从其他模式切回 AUTO 时设置 `mediacodec,mediacodec-copy` 而非 `vaapi-copy,vaapi,mediacodec,mediacodec-copy`，VAAPI 优先逻辑失效，logcat 证据 `Set property: hwdec="mediacodec,mediacodec-copy"` → 退化为软解。**修复**：(1) `DecodeMode.kt` 新增 `effectiveHwdec()` 方法，统一 ABI 检测逻辑（`AUTO + x86_64 → vaapi-copy 回退链`，其他情况返回 `hwdec`）；(2) `MPVView.kt:34` 改用 `decodeMode.effectiveHwdec()` 替换原有内联 ABI 检测；(3) `DecodeModePanel.kt:76` 改用 `mode.effectiveHwdec()` 替换 `mode.hwdec`；(4) 新增 `DecodeModeEffectiveHwdecTest` 3 个 Robolectric 测试（`auto_onX86_64_injectsVaapiFallbackChain` / `auto_onArm64_keepsOriginalMediacodec` / `nonAuto_modes_returnOwnHwdec_regardlessOfAbi`），用反射设置 `Build.SUPPORTED_ABIS` 模拟不同设备。全量单测通过 + APK 重建（39.45MB）+ 5556 真机三模式切换回归验证 PASS。

## 0. 切片定义

| 字段 | 值 |
| --- | --- |
| 切片 ID | R0-8 |
| 切片类型 | feature-addition + Critical Bug 修复 |
| 主工作流 | codex feature-addition |
| 关联切片 | V2-PERF-ACCEPT（发现 Critical Blocker） |
| 关联文档 | `docs/design/28-VA-API硬解POC方案与构建记录.md` V5 |
| 关联报告 | `build_output/v2_perf_accept_qa/100gb_30min/HARDDEC_FAILURE_FINDING.md` |
| 验收设备 | `192.168.192.159:5556`（5555 只读禁装） |
| 验收媒体 | 4K HEVC HDR10 REMUX（≥40GB） + 100GB 30min 稳定性片段 |
| 当前基线 | `af0ff1f`（PROJECT-PROGRESS.md V54） |

## 1. 背景与必要性

V2-PERF-ACCEPT 在 100GB 30min 稳定性测试中发现 Critical Blocker：mpv 默认构建显式禁用 VAAPI（`-Dvaapi=disabled -Dvaapi-drm=disabled`），导致 4K HEVC 只能走软解，CPU 占满后掉帧卡顿。`mpv.sh` 第 18 行注释「no Intel GPU /dev/dri」与 Redroid 容器实际有 `/dev/dri/renderD128` + Intel i3-12100T + iHD 驱动的事实矛盾。

2026-07-15 已在 WSL 克隆 `~/build/mpv-android/` 完成 P0-A-1 POC 验证：`vaapi-copy` 模式播放 4K HEVC HDR10 稳定，CPU 占用 ~96%（软解 ~180%），按 `PROJECT-AGENT-OVERLAY.md` §4 豁免条款以四证据（解码器名 + 稳定帧 + CPU 对比 + GPU 频率）完成部分闭环。POC 改动只在 WSL 克隆中，**主仓 `github/mpv-android/` 未合并**。

R0-8 的任务：把 POC 改动正式合并到主仓，并补齐 Kotlin 层的 `DecodeMode` 枚举与 HUD fallback，让用户可在「解码模式」面板中显式选择 VAAPI/VAAPI_COPY，默认 AUTO 仍走 MediaCodec 优先。

## 2. 目标与非目标

### 2.1 目标

1. 主仓 `github/mpv-android/` 重建后 `libmpv.so` 含 VAAPI/VAAPI-DRM 符号，APK 内打包 libva/libva-drm/libdrm/libdrm_intel/iHD_drv_video/libigdgmm 6 个 `.so`。
2. `DecodeMode` 枚举新增 `VAAPI` / `VAAPI_COPY` 两项，`MPVView.HWDECS` 扩展为 `vaapi-copy,vaapi,mediacodec,mediacodec-copy`，`DiagnosticsHudController` fallback 覆盖 VAAPI 路径。
3. 5556 真机播放 4K HEVC HDR10 REMUX 时，logcat 出现 `Using hardware decoding (vaapi-copy)`，CPU 占用较软解下降 ≥40%，无花屏/绿屏/崩溃。
4. 100GB 30min 稳定性回归：无 EOF 提前、无 `failed to start`、无内存泄漏趋势。

### 2.2 非目标

- 不验证 `vaapi` 零拷贝模式（DMABUF interop EGL 跨线程问题已知，作为后续优化项）。
- 不改 `github/libmpv/`、`github/libsmb2/`、`github/mpvKt/` 三个独立第三方仓。
- 不改 5555 参考机（只读）。
- 不重构既有 `DecodeMode` 枚举的命名或 prefs key（向后兼容）。
- 不动 `DecodeModePanel.kt`（已动态遍历 `DecodeMode.entries`，自动支持新增项）。
- 不动 `build.gradle`（`useLegacyPackaging=true` 已就绪，见 `app/build.gradle` L53-55）。

## 3. 改动清单（10 项，三层）

### 3.1 Layer 1 构建链（5 项）

| # | 文件 | 改动类型 | 改动内容 |
| --- | --- | --- | --- |
| 1 | `buildscripts/scripts/ffmpeg.sh` | 修改 | 第 31 行 `--enable-{jni,mediacodec,mbedtls,libdav1d,libxml2}` 追加 `,vaapi`。**不**加 `--enable-libva`（FFmpeg 7+ 已废弃，非法选项）。 |
| 2 | `buildscripts/scripts/mpv.sh` | 修改 | (a) 删除第 18-19 行过时注释；(b) 第 24 行 `-Dvaapi=disabled -Dvaapi-drm=disabled` 改为条件判断：仅 `ndk_triple == x86_64-linux-android` 时 `-Dvaapi=enabled -Dvaapi-drm=enabled`，其他 ABI 保持 disabled（bash 语法见 §4.1）；(c) 保留第 20 行 `sed` meson.build DRM 解耦补丁（幂等）。 |
| 3 | `buildscripts/scripts/mpv.sh` | 新增调用 | 仅当 `ndk_triple == x86_64-linux-android` 时，在 `meson setup` 之前调用 `python3 "$prefix_dir/../../scripts/patch_vaapi_drm.py" "$prefix_dir/../../deps/mpv/video/out/opengl/hwdec_vaapi.c"`（脚本已存在，幂等）。其他 ABI 跳过，避免 libmpv.so 含 VAAPI 符号引用但 prefix 无 libva.so 导致链接失败。 |
| 4 | `buildscripts/scripts/mpv-android.sh` | 新增调用 | 在第 38 行 `ndk-build -C app/src/main -j$cores` 之前（L37 与 L38 之间）调用 `python3 ./buildscripts/scripts/patch_main_cpp.py app/src/main/jni/main.cpp`（脚本已存在，幂等，所有 ABI 调用——`setup_libva_env()` 内部用 dladdr 动态定位，非 x86_64 无副作用）。 |
| 5 | `app/src/main/jni/Android.mk` | 修改 | 第 129 行 `LOCAL_SHARED_LIBRARIES := swscale avcodec mpv` 保持不变，紧接其后新增 `ifeq ($(TARGET_ARCH_ABI),x86_64)` 块用 `+=` 追加 6 个 VAAPI 库（语法见 §4.1）。让 6 个 PREBUILT 块（L65-105 已存在）仅 x86_64 链入 `libplayer.so`。 |

### 3.2 Layer 2 Kotlin/资源（4 项）

| # | 文件 | 改动类型 | 改动内容 |
| --- | --- | --- | --- |
| 6 | `app/src/main/java/is/xyz/mpv/settings/DecodeMode.kt` | 修改 | 在 `MEDIACODEC_COPY` 与 `SOFTWARE` 之间新增两项：`VAAPI("vaapi", "vaapi", R.string.decode_mode_vaapi)`、`VAAPI_COPY("vaapi-copy", "vaapi-copy", R.string.decode_mode_vaapi_copy)`。`AUTO` 的 `hwdec` **保持原值** `"mediacodec,mediacodec-copy"`（向后兼容，非 x86_64 设备无启动延迟）。VAAPI 优先逻辑由 `MPVView.kt` 运行期 ABI 检测注入（见第 7 项）。 |
| 7 | `app/src/main/java/is/xyz/mpv/MPVView.kt` | 修改 | (a) 第 32 行 `val hwdec = ...resolve(sharedPreferences).hwdec` 后新增运行期 ABI 检测：若 `Build.SUPPORTED_ABIS.contains("x86_64")` 且 `mode == AUTO`，则 `hwdec = "vaapi-copy,vaapi,mediacodec,mediacodec-copy"`（VAAPI 优先，MediaCodec 兜底）。(b) 第 398 行 `private const val HWDECS = "mediacodec,mediacodec-copy"` 改为 `private const val HWDECS = "vaapi-copy,vaapi,mediacodec,mediacodec-copy"`（供 `cycleHwdec()` 在硬解回退链与软解之间二态切换；`cycle-values` 把整个逗号分隔串作为单个 hwdec 值传入，mpv hwdec 选项支持逗号分隔回退链）。 |
| 8 | `app/src/main/res/values/strings.xml` + `values-zh-rCN/strings.xml` | 新增 | 两份文件均新增：`<string name="decode_mode_vaapi">硬解 VAAPI</string>`、`<string name="decode_mode_vaapi_copy">VAAPI-copy</string>`。`values/` 为默认 fallback（实际内容为中文，与 `values-zh-rCN/` 同步），`values-zh-rCN/` 为简体中文显式定义。 |
| 8b | `app/src/main/res/values/arrays.xml` + `values-zh-rCN/arrays.xml` | 修改 | `decode_mode_entries` 数组在 `MediaCodec-copy` 与 `软件解码` 之间插入两项：`硬解 VAAPI`、`VAAPI-copy`（`values/` 与 `values-zh-rCN/` 两份同步）。`decode_mode_values` 数组对应插入 `vaapi`、`vaapi-copy`（**仅** `values/arrays.xml` 修改，因 `translatable="false"`，`values-zh-rCN/arrays.xml` 无此数组）。 |
| 9 | `app/src/main/java/is/xyz/mpv/diagnostics/DiagnosticsHudController.kt` | 修改 | 第 92-102 行 fallback 逻辑扩展。既有分支1 `mode != SOFTWARE && actual == "no"` 保留（覆盖 VAAPI/VAAPI_COPY 失败为 `no` 的场景）。新增分支：`mode == VAAPI && !actual.contains("vaapi", ignoreCase=true)` → fallback；`mode == VAAPI_COPY && !actual.contains("vaapi-copy", ignoreCase=true)` → fallback。**设计决策**：VAAPI 模式下 actual=`vaapi-copy`（mpv 自动降级）视为成功，不显示 fallback（`"vaapi-copy".contains("vaapi") == true`）；VAAPI_COPY 模式下 actual=`vaapi`（mpv 升级到零拷贝）视为回退，显示 fallback（`"vaapi".contains("vaapi-copy") == false`）。 |

### 3.3 Layer 3 构建资产与验证（1 项 + 验证步骤）

| # | 文件 | 改动类型 | 改动内容 |
| --- | --- | --- | --- |
| 10 | `build_assets/iHD_drv_video.so` + `build_assets/libigdgmm.so` | 新增（恢复） | 从 5556 设备 `adb pull /vendor/lib64/dri/iHD_drv_video.so` 和 `adb pull /vendor/lib64/libigdgmm.so` 到 `build_assets/`，供 `vaapi_cross.sh` 第 59-60 行拷入 prefix。当前 `build_assets/` 缺这两个文件（POC 后被清理）。 |

## 4. ABI 守卫策略

VAAPI 仅在 `x86_64` ABI 启用，其他 ABI（armv7l/arm64/x86）保持禁用，避免在无 Intel GPU 的设备上误启用导致崩溃。

### 4.1 构建期守卫

- `vaapi_cross.sh` 只在 `prefix_name=x86_64` 时执行（脚本内 `export prefix_dir="$PWD/prefix/x86_64"` 已隐含，但需在 `buildall.sh` 调用前判断）。
- `mpv.sh` 的 `-Dvaapi=enabled` 用条件判断：仅当 `ndk_triple == x86_64-linux-android` 时启用，其他 ABI 保持 `-Dvaapi=disabled -Dvaapi-drm=disabled`。具体 bash 语法：

  ```bash
  # 在 mpv.sh 第 21 行 meson setup 之前插入
  if [[ "$ndk_triple" == "x86_64-linux-android" ]]; then
      VAAPI_OPTS="-Dvaapi=enabled -Dvaapi-drm=enabled"
      python3 "$prefix_dir/../../scripts/patch_vaapi_drm.py" \
          "$prefix_dir/../../deps/mpv/video/out/opengl/hwdec_vaapi.c"
  else
      VAAPI_OPTS="-Dvaapi=disabled -Dvaapi-drm=disabled"
  fi

  # L24 改为
  -Diconv=disabled -Dlua=enabled $VAAPI_OPTS \
  ```

- `patch_vaapi_drm.py` **仅**在 x86_64 构建时调用（其他 ABI 跳过，避免 libmpv.so 含 VAAPI 符号引用但 prefix 无 libva.so 导致链接失败）。
- `patch_main_cpp.py` 在所有 ABI 调用（main.cpp 是公共文件，但 `setup_libva_env()` 内部用 `dladdr` 动态定位，非 x86_64 设备即使调用也找不到 iHD 驱动，无副作用）。
- `Android.mk` 第 129 行的 `LOCAL_SHARED_LIBRARIES` 扩展：用 `ifeq ($(TARGET_ARCH_ABI),x86_64)` 守卫，仅 x86_64 链入 6 个 VAAPI 库；其他 ABI 保持原 `swscale avcodec mpv`。具体 makefile 语法：

  ```makefile
  LOCAL_SHARED_LIBRARIES := swscale avcodec mpv
  ifeq ($(TARGET_ARCH_ABI),x86_64)
      LOCAL_SHARED_LIBRARIES += libva libva-drm libdrm libdrm_intel iHD_drv_video igdgmm
  endif
  LOCAL_STATIC_LIBRARIES := libsmb2
  ```

  注意必须用 `+=` 追加（不能 `:=` 覆盖），且 `ifeq` 块必须在 `LOCAL_SHARED_LIBRARIES :=` 初始赋值之后、`include $(BUILD_SHARED_LIBRARY)` 之前。
- `Android.mk` L65-105 的 6 个 PREBUILT 块已用 `ifneq (,$(wildcard ...))` 守卫（库不存在则跳过），天然支持多 ABI。

### 4.2 运行期守卫

- `DecodeMode.AUTO` 的 `hwdec` 字段**保持** `"mediacodec,mediacodec-copy"`（编译期常量，向后兼容）。VAAPI 优先逻辑由 `MPVView.kt` 第 32 行运行期 ABI 检测注入：仅当 `Build.SUPPORTED_ABIS.contains("x86_64")` 且 `mode == AUTO` 时，把 hwdec 覆盖为 `"vaapi-copy,vaapi,mediacodec,mediacodec-copy"`。**优势**：非 x86_64 设备无 mpv 依序尝试 VAAPI 失败的 100-300ms 启动延迟。
- `DecodeMode.VAAPI` / `VAAPI_COPY` 是显式选项：用户在非 x86_64 设备上手动选择会导致播放失败，由 HUD fallback 文案提示（`diag_fallback`），可接受（用户主动选择）。
- `setup_libva_env()` 仅 setenv，不强制加载；非 x86_64 设备 libva 找不到 iHD 驱动时返回错误，mpv 走 hwdec 回退链。

## 5. 驱动 .so 恢复前置

### 5.1 恢复流程

1. `adb connect 192.168.192.159:5556`
2. `adb -s 192.168.192.159:5556 pull /vendor/lib64/dri/iHD_drv_video.so e:\Qin\ai\redroid_player\build_assets\iHD_drv_video.so`
3. `adb -s 192.168.192.159:5556 pull /vendor/lib64/libigdgmm.so e:\Qin\ai\redroid_player\build_assets\libigdgmm.so`
4. 校验：`iHD_drv_video.so` 应为 ~42MB（POC 记录 41.9MB），`libigdgmm.so` 应为 ~2MB。
5. 这两个 `.so` **不**提交到 git（属于设备导出物，AGENTS.md 禁止提交），仅在本地构建使用。

### 5.2 交叉编译流程

参考 `docs/design/28-VA-API硬解POC方案与构建记录.md` §3.3 和 `build_assets/vaapi_cross.sh`：

1. `wsl -d Ubuntu bash /mnt/e/Qin/ai/redroid_player/build_assets/vaapi_cross.sh`
2. 脚本编 libpciaccess（system=linux crossfile）+ libdrm 2.4.130 + libva 2.22.0，装入 `prefix/x86_64/lib`
3. 脚本第 59-60 行拷贝 `build_assets/iHD_drv_video.so` + `libigdgmm.so` 到 prefix
4. 校验：`prefix/x86_64/lib/` 应含 `libva.so.2`、`libva-drm.so.2`、`libdrm.so.2`、`libdrm_intel.so.1`、`iHD_drv_video.so`、`libigdgmm.so` 及对应无版本号符号链接

### 5.3 APK 构建流程

参考 `build_assets/build_vaapi_apk.sh`：

1. `wsl -d Ubuntu bash /mnt/e/Qin/ai/redroid_player/build_assets/build_vaapi_apk.sh`
2. 脚本流程：(1) `rm -rf deps/mpv/_build_x86_64` 强制重配；(2) `buildall.sh -n --arch x86_64 mpv`；(3) `nm -D prefix/x86_64/lib/libmpv.so | grep -i vaapi` 验证符号；(4) `buildall.sh -n --arch x86_64 mpv-android`
3. 输出：`app/build/outputs/apk/default/debug/app-default-universal-debug.apk`
4. 校验：`unzip -l APK | grep -E "libva|libdrm|iHD|igdgmm|libmpv"` 应列出 6+ 个 `.so`

## 6. 真机验收门禁（内环⑦）

### 6.1 三证据判据（按 `PROJECT-AGENT-OVERLAY.md` §4）

| 证据 | 要求 | 采集方法 |
| --- | --- | --- |
| 证据1 解码器名 | logcat 出现 `Using hardware decoding (vaapi-copy).`（含句号，与 POC 文档 §10.2 一致；grep 用子串匹配 `Using hardware decoding (vaapi-copy)`）或 `[vd:v] Trying hardware decoding via hevc-vaapi-copy` | `adb -s 192.168.192.159:5556 logcat -v time \| grep -iE "vaapi\|hwdec"` |
| 证据2 稳定帧 | 4K HEVC HDR10 播放 ≥10 分钟无花屏/绿屏/黑屏/EOF 提前，截图可见正常画面 | `adb -s 192.168.192.159:5556 exec-out screencap -p > vaapi_playback.png` |
| 证据3 GPU 负载 | fnOS 宿主机 `intel_gpu_top` 观察 Video/VEBox engine 占用 | fnOS SSH 不可得时按 §4 豁免，以「CPU 对比 + GPU 频率」替代：`adb shell cat /sys/class/drm/card0/gt_cur_freq_mhz` 播放时应 ≥700MHz |

### 6.2 100GB 30min 稳定性回归

复用 V2-PERF-ACCEPT 的 100GB 30min 测试片段，验证：

- 无 EOF 提前（`eof-reached` 仅在播放结束时触发）
- 无 `failed to start` 解码错误
- CPU 占用较软解下降 ≥40%（`top` 或 `dumpsys meminfo`）
- 无内存泄漏趋势（`dumpsys meminfo is.xyz.mpv` 的 `TOTAL` 30min 内增长 <10%）

### 6.3 HUD fallback 验证

- 切换到 `VAAPI_COPY` 模式：HUD 显示 `vaapi-copy`，无 fallback 文案
- 切换到 `SOFTWARE` 模式：HUD 显示 `no`，无 fallback 文案
- 切换到 `AUTO` 模式：HUD 显示 `vaapi-copy`（x86_64 设备），无 fallback 文案

## 7. 内环步骤与产物

| 内环 | 步骤 | 产物 |
| --- | --- | --- |
| ① 清理工作区 + 基线认知 | 已完成（本计划文档 V1） | 本文件 |
| ② writing-plans | 本文件 | `docs/superpowers/plans/2026-07-22-r0-8-vaapi-harddec.md` V1 |
| ③ 多 Agent 对抗性审查计划 | 启动 2 个 search subagent 并行审查：(a) 构建链完整性 + ABI 守卫；(b) Kotlin 枚举 + HUD fallback + 资源键一致性 | 审查报告（写入 `docs/superpowers/reviews/`） |
| ④ TDD 实施 | 按 RED→GREEN→REFACTOR：(a) 先写 `DecodeModeTest`（VAAPI/VAAPI_COPY 枚举项 + AUTO 新 hwdec 字符串）；(b) 先写 `DiagnosticsHudControllerTest`（VAAPI fallback 路径）；(c) 再改 `DecodeMode.kt` / `DiagnosticsHudController.kt` / `MPVView.kt` / strings.xml / arrays.xml | 单测通过 |
| ⑤ 构建验证 | (a) `adb pull` 恢复 2 个驱动 .so；(b) `vaapi_cross.sh` 交叉编译；(c) `build_vaapi_apk.sh` 构建 APK；(d) `nm -D` 验证符号；(e) `unzip -l` 验证打包；(f) Windows 单测 `gradlew :app:testDefaultDebugUnitTest` | APK + 符号证据 + 单测报告 |
| ⑥ 对抗性审查 | 审查 diff + 复跑构建 + 检查文档与 UI 证据 | 审查报告 |
| ⑦ 真机验收 + 同步文档 | (a) 5556 安装 APK；(b) 三证据采集；(c) 100GB 30min 回归；(d) HUD 验证；(e) 更新 `PROJECT-PROGRESS.md` V55；(f) 更新 `docs/design/28-VA-API硬解POC方案与构建记录.md` V6 | 验收报告 + 文档更新 |
| ⑧ commit（待用户授权） | commit message 中文，不 push | commit hash |

## 8. 风险与缓解

| 风险 | 说明 | 缓解 |
| --- | --- | --- |
| 非 x86_64 ABI 误启用 VAAPI | armv7l/arm64/x86 设备无 Intel GPU，启用会导致构建失败或运行崩溃 | §4 ABI 守卫：构建期 `ndk_triple` 判断 + `Android.mk` `ifeq` 守卫；运行期 hwdec 字符串回退链 |
| 驱动 .so 体积过大 | `iHD_drv_video.so` ~42MB，显著增加 APK 体积 | 仅打入 x86_64 ABI 的 APK；其他 ABI 不含。可接受（Redroid 目标设备固定 x86_64） |
| `patch_vaapi_drm.py` 找不到目标文件 | deps/mpv 路径变化或 mpv 版本升级导致 `hwdec_vaapi.c` 路径变更 | 脚本已有 `if old_body in s` + 正则双路匹配 + `WARN` 打印；构建失败时立即中断 |
| `vaapi_cross.sh` 在非 x86_64 prefix 执行 | 误在 arm64 prefix 执行会污染 prefix | 脚本内 `prefix_dir` 硬编码 `x86_64`，不会污染其他 ABI |
| 5556 设备驱动版本与 POC 时不一致 | 设备 OTA 或 Redroid 镜像更新后 `/vendor/lib64/dri/iHD_drv_video.so` 变更 | 每次构建前重新 `adb pull`，不依赖 git 中存的旧版本 |
| WSL `bash -c` 损坏 | 内联命令赋值失效 | 全程文件模式：`wsl -d Ubuntu bash /mnt/e/.../script.sh` |
| 默认 wsl 错进 docker-desktop | 无构建环境 | 固定 `wsl -d Ubuntu` |
| `useLegacyPackaging=true` 已生效 | 安装时 native libs 解压到真实目录 | 5556 安装前先 `adb uninstall` 再 `install`，强制重解压 |

## 9. 回滚方法

若 R0-8 验收失败或引入回归：

1. `git revert <R0-8 commit hash>`（单 commit 回滚）
2. 重新构建 APK（不带 VAAPI）：`wsl -d Ubuntu bash -c "cd ~/build/mpv-android && git checkout af0ff1f -- . && bash buildall.sh --arch x86_64 mpv-android"`
3. 5556 重装旧 APK：`adb -s 192.168.192.159:5556 install -r app-default-universal-debug.apk`
4. 不影响 5555 参考机（全程只读）

## 10. 文件清单

### 10.1 待修改（主仓 `github/mpv-android/`）

- `buildscripts/scripts/ffmpeg.sh`
- `buildscripts/scripts/mpv.sh`
- `buildscripts/scripts/mpv-android.sh`
- `app/src/main/jni/Android.mk`
- `app/src/main/jni/main.cpp`（由 `patch_main_cpp.py` 自动注入）
- `app/src/main/java/is/xyz/mpv/settings/DecodeMode.kt`
- `app/src/main/java/is/xyz/mpv/MPVView.kt`
- `app/src/main/java/is/xyz/mpv/diagnostics/DiagnosticsHudController.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values/arrays.xml`
- `app/src/main/res/values-zh-rCN/strings.xml`
- `app/src/main/res/values-zh-rCN/arrays.xml`
- `deps/mpv/video/out/opengl/hwdec_vaapi.c`（由 `patch_vaapi_drm.py` 自动注入，gitignore 不提交）

### 10.2 待新增（构建资产，不提交 git）

- `build_assets/iHD_drv_video.so`（设备导出物）
- `build_assets/libigdgmm.so`（设备导出物）

### 10.3 已就绪（无需改动）

- `buildscripts/scripts/patch_vaapi_drm.py`（幂等补丁脚本）
- `buildscripts/scripts/patch_main_cpp.py`（幂等补丁脚本）
- `app/build.gradle`（`useLegacyPackaging=true` 已就绪）
- `app/src/main/java/is/xyz/mpv/player/DecodeModePanel.kt`（动态遍历 `DecodeMode.entries`）
- `build_assets/vaapi_cross.sh`（交叉编译脚本）
- `build_assets/build_vaapi_apk.sh`（APK 构建脚本）

### 10.4 待新增（文档与测试）

- `docs/superpowers/plans/2026-07-22-r0-8-vaapi-harddec.md`（本文件）
- `docs/superpowers/reviews/2026-07-22-r0-8-vaapi-harddec-adversarial-review.md`（内环⑥）
- `app/src/test/java/is/xyz/mpv/settings/DecodeModeTest.kt`（若不存在，新增；若存在，扩展）
- `app/src/test/java/is/xyz/mpv/diagnostics/DiagnosticsHudControllerTest.kt`（若不存在，新增；若存在，扩展）
- `build_output/r0_8_qa/`（验收报告目录）

## 11. 验收准则

R0-8 宣称完成前必须满足：

1. ✅ 主仓 `github/mpv-android/` 重建后 `libmpv.so` 含 `vaapi` 符号（`nm -D` 证据）
2. ✅ APK 内打包 6 个 VAAPI `.so`（`unzip -l` 证据）
3. ✅ `DecodeMode` 枚举有 6 项（AUTO/MEDIACODEC/MEDIACODEC_COPY/VAAPI/VAAPI_COPY/SOFTWARE）
4. ✅ `MPVView.HWDECS` 含 `vaapi-copy,vaapi`
5. ✅ `DiagnosticsHudController` fallback 覆盖 VAAPI/VAAPI_COPY/MEDIACODEC_COPY（MF-5 修复：MEDIACODEC_COPY 严格期望 `mediacodec-copy`）
6. ✅ strings.xml + arrays.xml（values/ + values-zh-rCN/）含 vaapi/vaapi-copy 键
7. ✅ 5556 真机三证据全部通过（或证据3按 §4 豁免）
8. ✅ 100GB 30min 稳定性回归无 Critical/High 问题
9. ✅ 单测全部通过（`gradlew :app:testDefaultDebugUnitTest`）
10. ✅ `PROJECT-PROGRESS.md` 同步至 V55
11. ✅ 对抗审查报告 PASS（0C/0 未修复 H）
12. ✅ commit message 中文，未 push
