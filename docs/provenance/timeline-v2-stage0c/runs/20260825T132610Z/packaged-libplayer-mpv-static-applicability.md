# 当前一方 libplayer 与打包 libmpv 的静态适用性

**修订历史:**

- V1 (2026-08-25): 建立当前 x86_64 `libplayer.so`、`libmpv.so`、一方 JNI 源码与 Gradle/native 构建边界的静态证据。

## 1. 范围与审计身份

本记录属于 Stage 0C provenance 审核，只读取当前工作区和当前 `defaultRelease` unsigned APK 的本地文件，不修改产品代码、Gradle、Native、设备或 SMB。

| 项目 | 值 |
| --- | --- |
| 根仓 HEAD | `13f7c556739becbfb3a6d7e44aaee33a47473520` |
| `mpv-android` tree | `eab90ca5c3f017a992ab92dc83f348e7521da913` |
| 一方 JNI tree | `70072ae12f5ebc665810893816dffebf6de90707` |
| `Android.mk` blob | `e8d86de92a5948f0df92ca87262bba7a0ad8fc9c` |
| `libmpv` source commit | `e5486b96d7d06dd148337899bfdc46bf25101663` |
| `libmpv` source tree | `0fc89b7685fea3e7cf492824c34fa707a045991c` |
| 审计时间 | `2026-08-25` |

## 2. 当前二进制身份

| 文件 | 大小 | SHA-256 | 角色 |
| --- | ---: | --- | --- |
| `github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so` | 8,224,912 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` | 当前 JNI 输入、历史 clean replay D06 输出 |
| `github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so` | 2,223,984 | `963C144B2F71F0247B07DCA3C087E479F8EDA5CCF125C2E5A52312D345B45202` | 当前已存在的 native 运行时输入 |

`libplayer.so` 的文件时间为 `2026-08-19 15:39:53`，且该路径被 `.gitignore` 的 `app/src/main/jniLibs` 规则忽略；它不是当前根仓可由 Git 追溯的源码构建输出。

## 3. 一方源码与 API 合同

### 3.1 头文件和构建入口

| 文件 | SHA-256 |
| --- | --- |
| `github/libmpv/include/mpv/client.h` | `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530` |
| `github/libmpv/include/mpv/stream_cb.h` | `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1` |
| `github/mpv-android/app/src/main/jni/Android.mk` | `9EEA3FE6A1EA3C1C73A38530606CC5B993EE884DA3CA1DD896E66A0E04BF9D80` |

`Android.mk` 将 `$(PREFIX)/lib/libmpv.so` 声明为 `PREBUILT_SHARED_LIBRARY`，把 `$(PREFIX)/include` 作为头文件导出；`libplayer` 则从 `app/src/main/jni/*.cpp` 编译，并通过 `LOCAL_SHARED_LIBRARIES := swscale avcodec mpv` 链接 `libmpv`。

当前一方 JNI 源文件的稳定 manifest（按文件名排序后逐文件 SHA-256 连接再哈希）为：

```text
文件数: 48
manifest SHA-256: 4ADEE4BEBC8A19ACD5E958F448FF63BD56A1979ED800BFA6166133077F7A5BD9
```

### 3.2 源码调用点

| 源文件 | 观察到的 MPV API |
| --- | --- |
| `main.cpp` | `mpv_create`, `mpv_initialize`, `mpv_terminate_destroy`, `mpv_command`, `mpv_set_option`, `mpv_set_option_string`, `mpv_request_log_messages`, `mpv_wakeup` |
| `event.cpp` | `mpv_wait_event`, `mpv_event_name` |
| `property.cpp` | `mpv_get_property`, `mpv_set_property`, `mpv_observe_property`, `mpv_error_string`, `mpv_free` |
| `thumbnail.cpp` | `mpv_command_node`, `mpv_free_node_contents` |
| `thumbnail_headless.cpp` | `mpv_create`, `mpv_initialize`, `mpv_wait_event`, `mpv_command`, `mpv_command_async`, `mpv_command_node`, `mpv_terminate_destroy` |
| `smb_stream.cpp` | `mpv_stream_cb_add_ro` |

这些调用点说明一方代码确实使用了 `client.h` 和 `stream_cb.h` 所声明的 API，但不等同于源码已经生成当前 `libplayer.so`。

## 4. ELF 符号闭合

对当前两个 x86_64 ELF 使用 Ubuntu WSL `readelf --dyn-syms --wide` 做静态比较：

- `libplayer.so` 有 19 个未定义的 `mpv_*` 函数导入。
- `libmpv.so` 有 54 个已定义的 `mpv_*` 导出。
- 19/19 个导入名称均在 `libmpv.so` 导出集合中；缺失数量为 `0`。

闭合的导入集合为：

```text
mpv_command
mpv_command_async
mpv_command_node
mpv_create
mpv_error_string
mpv_event_name
mpv_free
mpv_free_node_contents
mpv_get_property
mpv_initialize
mpv_observe_property
mpv_request_log_messages
mpv_set_option
mpv_set_option_string
mpv_set_property
mpv_stream_cb_add_ro
mpv_terminate_destroy
mpv_wait_event
mpv_wakeup
```

该结果只证明当前两个 ELF 在符号名称层面可链接，不能证明 ABI 运行时行为、回调生命周期、线程安全或 SMB/Native quiescence。

## 5. Gradle 与 native 构建边界

本轮执行的命令为：

```text
github/mpv-android/gradlew.bat :app:assembleDefaultRelease --rerun-tasks --no-daemon --console=plain
```

该命令成功生成 `defaultRelease` unsigned APK，并在 APK 中打包与当前 `jniLibs/x86_64/libmpv.so` 字节一致的 D06 `libmpv.so`。当前 `app/build.gradle` 没有 `externalNativeBuild` 配置；仓库的 `buildscripts/README.md` 和 `buildscripts/scripts/mpv-android.sh` 明确要求 native 源码变化先执行 `./buildall.sh -n`，脚本再调用 `ndk-build -C app/src/main`。

因此，本轮 Gradle 命令消费了预先存在的 `jniLibs` native 输入，没有从当前 `app/src/main/jni` 重新生成 `libplayer.so`。当前事实边界为：

```text
CURRENT_LIBPLAYER_ELF_SYMBOL_CLOSURE_TO_CURRENT_LIBMPV: STATICALLY_CLOSED
CURRENT_HEAD_SOURCE_TO_CURRENT_LIBPLAYER_BINARY: NOT_PROVEN
CURRENT_HEAD_GRADLE_TO_RELEASE_CHECK_UNSIGNED_APK: LOCALLY_PROVEN
CURRENT_HEAD_TO_FINAL_RELEASE: NOT_ESTABLISHED
```

## 6. Stage 0C 裁决影响

```text
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: CONDITIONALLY_SUPPORTED_BY_LOCAL_STATIC_EVIDENCE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
PROVENANCE_BYTE_IDENTITY_SUBITEM: CLOSED
```

静态符号闭合不能关闭一方源码到 `libplayer.so` 的构建 provenance，也不能关闭 Native/SMB settled seam、Pinch/Play resume quiescence、Bitmap lease、设备或 Release 验收门。不得据此升级 `LOCAL FEASIBILITY REVIEW`、Architecture Freeze 或 TL-PERF-01 Issue 状态。

## 7. 尚需独立复核的事实

Web B 应独立核对：

1. ELF 导入/导出集合是否按上述命令和 SHA 重算一致。
2. `assembleDefaultRelease` 未执行 native `ndk-build` 的构建边界是否被正确限定。
3. `CURRENT_HEAD_SOURCE_TO_CURRENT_LIBPLAYER_BINARY: NOT_PROVEN` 是否必须保持。
4. “静态适用性条件支持”是否足以进入下一轮审查，且不被误写成 runtime 或 release PASS。
