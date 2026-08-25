# Stage 0B 可读静态证据包

**修订历史:**

- V1 (2026-08-25): 将本地 header、ELF、APK 条目和第一方 Native 调用面整理为 Web B 可直接读取的文本证据；不把静态可读性升级为 ABI、运行时或 quiescence PASS。

## 1. 证据身份

本文件由 Local Codex 在只读检查中生成，服务于 `redroid_player-Web-B` 的独立 Stage 0B 复核。它不修改产品源码、Gradle、第三方仓、设备、SMB/NAS 或用户媒体。

| 字段 | 值 |
| --- | --- |
| root repository | `YAQINHUANG/redroid_player` |
| root HEAD | `7452f152031fd12158023ab5a1af8fce3ae57a02` |
| audit branch tip | `7452f152031fd12158023ab5a1af8fce3ae57a02` |
| first-party Android checkout | `github/mpv-android` at `7452f152031fd12158023ab5a1af8fce3ae57a02` |
| clean libmpv checkout | `github/libmpv` at `e5486b96d7d06dd148337899bfdc46bf25101663` |
| clean libmpv tree | `0fc89b7685fea3e7cf492824c34fa707a045991c` |
| ABI/API | `x86_64` / Android API `23` |
| audit time | `2026-08-25T17:01:01+08:00` |
| run id | `20260825T090101Z` |

## 2. 文件身份

SHA-256 由 Local 当前 checkout 重新计算。它们是输入身份，不是远程 Web B 已完成的原始字节复算。

| 文件 | 字节数 | SHA-256 |
| --- | ---: | --- |
| `github/libmpv/include/mpv/client.h` | 88169 | `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530` |
| `github/libmpv/include/mpv/stream_cb.h` | 9836 | `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1` |
| `github/mpv-android/app/src/main/jni/event.cpp` | 3777 | `E436623D94C59F68F50C51E91637CB06F9040F0B8CC78EB2A97E90CD040DF677` |
| `github/mpv-android/app/src/main/jni/main.cpp` | 99455 | `97EAD8F2468FBE08D64DED52434E217AAE4EC5082FACC58A5FC46D624B7AFD86` |
| `github/mpv-android/app/src/main/jni/smb_stream.cpp` | 153491 | `92301D1FAFB34183B5B0191F0247A9643569613D5BBD0C8417B6E94DD7EDCD8B` |
| `github/mpv-android/app/src/main/jni/thumbnail_headless.cpp` | 14347 | `0B8679A5FE5BEDD44E195EFDA62434A458D9C928164CFDC18296908EB6E9AB47` |
| `github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so` | 8224912 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| `github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so` | 2223984 | `963C144B2F71F0247B07DCA3C087E479F8EDA5CCF125C2E5A52312D345B45202` |
| `app-default-universal-release-unsigned.apk` | 39778268 | `3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C` |

## 3. Header 合同（本地源码字节可读）

### 3.1 `mpv_wait_event`

来源：`github/libmpv/include/mpv/client.h:1689-1720`。

```text
Only one thread is allowed to call this on the same mpv_handle at a time.
The API won't complain if more than one thread calls this, but it will cause
race conditions in the client when accessing the shared mpv_event struct.
...
The return value is never NULL.
MPV_EXPORT mpv_event *mpv_wait_event(mpv_handle *ctx, double timeout);
```

本地 `event.cpp:78-89` 的生产代码在唯一 event thread 中调用 `mpv_wait_event(g_mpv, -1.0)`，收到退出标志后跳出循环。该静态事实支持“存在事件线程”，不证明 stop/destroy 后所有其他 mpv API、stream、decode 或 callback 已 settled。

### 3.2 stream 生命周期、read、close、cancel

来源：`github/libmpv/include/mpv/stream_cb.h:52-86,91-106,143-164`。

```text
A stream remains valid until its close callback has been called.
Protocols remain registered until the mpv instance is terminated.
once mpv_terminate_destroy() is called, your registered callbacks
will not be called again.
...
mpv_terminate_destroy() ... will make sure
all streams are closed once this function returns
...
This callback is used to interrupt any current or future read and seek
operations. It will be called from a separate thread ... and should not block.
typedef int64_t (*mpv_stream_cb_read_fn)(void *cookie, char *buf, uint64_t nbytes);
typedef void (*mpv_stream_cb_close_fn)(void *cookie);
typedef void (*mpv_stream_cb_cancel_fn)(void *cookie);
```

本地 `smb_stream.cpp` 的实际绑定面：

```text
883  smb_read_cb       -> fread() 或 smb2_pread()
979  smb_close_cb      -> fclose()/smb2_close()/disconnect/destroy/delete cookie
1004 smb_cancel_cb     -> cancelled=true，并对活动 fd 调 shutdown()
1302 info->read_fn     = smb_read_cb
1305 info->close_fn    = smb_close_cb
1306 info->cancel_fn   = smb_cancel_cb
1313 mpv_stream_cb_add_ro(mpv, "nassmb", nullptr, smb_open_cb)
```

这给出了第一方 callback 的源级连接，但当前代码没有 request-level `activeMediaOperationCount`、read-enter/read-exit、close-complete、decode-exit 或 callback-pending 计数。因此不能由这些行推出 Pinch 的真正 quiescence。

## 4. ELF 静态证据

工具：Ubuntu WSL `readelf`，对当前 `x86_64` 文件只读执行。输出摘要如下。

### 4.1 `libmpv.so` ELF header 与导出

```text
ELF64, little endian, type DYN, machine Advanced Micro Devices X86-64
Number of program headers: 9
Number of section headers: 32
```

当前 `libmpv.so` 的动态符号表包含：

```text
mpv_create
mpv_initialize
mpv_wait_event
mpv_terminate_destroy
mpv_command
mpv_command_async
mpv_command_node
mpv_command_string
mpv_stream_cb_add_ro
```

其中本地 `readelf -Ws` 记录的关键条目包括：

```text
mpv_wait_event          GLOBAL DEFAULT FUNC
mpv_terminate_destroy   GLOBAL DEFAULT FUNC
mpv_stream_cb_add_ro    GLOBAL DEFAULT FUNC
mpv_create              GLOBAL DEFAULT FUNC
mpv_initialize          GLOBAL DEFAULT FUNC
```

### 4.2 `libplayer.so` ELF header、DT_NEEDED 与 mpv 未定义导入

```text
ELF64, little endian, type DYN, machine Advanced Micro Devices X86-64
SONAME: libplayer.so
DT_NEEDED: libswscale.so, libavcodec.so, libmpv.so
DT_NEEDED: libva.so, libva-drm.so, libdrm.so, libdrm_intel.so, libigdgmm.so
DT_NEEDED: liblog.so, libjnigraphics.so, libc.so, libm.so, libc++_shared.so, libdl.so
```

`libplayer.so` 的 `UND` mpv 导入至少包括：

```text
mpv_create
mpv_initialize
mpv_terminate_destroy
mpv_command
mpv_get_property
mpv_set_property
mpv_wait_event
mpv_command_node
mpv_command_async
mpv_stream_cb_add_ro
```

这证明当前 `libplayer.so` 通过动态依赖使用当前 `libmpv.so` 的导出名；它不证明 ABI 参数、结构体布局、调用约定、编译来源或 runtime 行为已经复核。当前 `libplayer.so` 的 `RUNPATH` 仍带有构建机绝对路径，属于 provenance/重现环境风险，不作 PASS。

### 4.3 Android.mk 的包装边界

来源：`github/mpv-android/app/src/main/jni/Android.mk:59-63,128-173`。

```text
LOCAL_MODULE := libmpv
LOCAL_SRC_FILES := $(PREFIX)/lib/libmpv.so
include $(PREBUILT_SHARED_LIBRARY)
...
LOCAL_MODULE := libplayer
LOCAL_SRC_FILES := main.cpp ... event.cpp ... thumbnail_headless.cpp ... smb_stream.cpp ...
LOCAL_SHARED_LIBRARIES := swscale avcodec mpv
LOCAL_STATIC_LIBRARIES := libsmb2
include $(BUILD_SHARED_LIBRARY)
```

因此 `:app:assembleDefaultRelease` 只包装 `jniLibs` 预置 `libmpv.so`；它不是 clean libmpv source→native 编译。历史 Stage 0C replay 的 source/patch/toolchain→D06 仍应使用角色限定名称 `HISTORICAL_CONTROLLED_REPLAY`。

## 5. APK 条目绑定

目标 APK：`app-default-universal-release-unsigned.apk`，角色 `RELEASE_CHECK_UNSIGNED`，不是 Candidate 或 Final Release。

```text
ZIP entry: lib/x86_64/libmpv.so
entry length: 8224912
entry SHA-256: D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
entry CRC32: BD34FB4F
prebuilt JNI input SHA-256: D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
APK SHA-256: 3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C
```

当前 Local 可复算的三条身份边为：

```text
clean source + patch + locked toolchain -> historical replay D06: PROVEN
historical replay D06 -> current jniLibs/libmpv.so: BYTE_IDENTITY_PROVEN
current HEAD Gradle packaging -> release-check unsigned APK entry: LOCALLY_PROVEN
```

由于 Gradle 使用预置 native，`SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV` 为 `NOT_APPLICABLE`；`CURRENT_HEAD_TO_CANDIDATE_APK` 为 `INCONCLUSIVE`，`CURRENT_HEAD_TO_FINAL_RELEASE` 为 `NOT_ESTABLISHED`。

## 6. 第一方 Native seam 源级调用面

| seam | 本地可读事实 | 仍未证明 |
| --- | --- | --- |
| MPV event | `event.cpp:83` 阻塞 `mpv_wait_event`；`main.cpp:651-656` wakeup、join、terminate | 其他客户端/回调、decode、stream 已全部退出 |
| stream register | `main.cpp:637` 与 `thumbnail_headless.cpp:197` 注册 `nassmb` | 主实例与无头实例的共享 session ownership、取消竞态 |
| SMB read | `smb_read_cb` 进入 mutex 后调用 `fread`/`smb2_pread` | read 已返回、SMB I/O 已关闭、in-flight 计数归零 |
| cancel/close | cancel 设置 flag/shutdown；close 释放 file/fd/context/cookie | cancel→read return→close 的 request-level settled 顺序 |
| thumbnail | 无头 mpv 维护独立 `g_thumb`，`thumbCancel` 发 stop/wakeup，destroy 调 terminate | 第一帧前媒体静默、Bitmap owner/lease、迟到 callback 归零 |
| frame loop | 源码静态上可见现有 Java/Kotlin coalescer；本证据不改动它 | 唯一 Frame Owner、OFF/detach/release 后 callback 数归零 |

## 7. Web B 可复核命令

```text
Get-FileHash <file> -Algorithm SHA256
wsl.exe -d Ubuntu -- readelf -h <elf>
wsl.exe -d Ubuntu -- readelf -Ws <elf>
wsl.exe -d Ubuntu -- readelf -d <elf>
wsl.exe -d Ubuntu -- unzip -l <apk>
wsl.exe -d Ubuntu -- unzip -p <apk> lib/x86_64/libmpv.so | sha256sum
```

这些命令只读，不访问设备、5555/5556、SMB、NAS 或用户媒体。完整 source/patch/toolchain/object/operand/D06/JNI/APK 便携包仍位于上一 run 的 `portable/20260825T132610Z/`；本文件只是把网页无法展开的关键静态判断转换为文本，不替代原始字节。

## 8. Fail-closed 裁决

```text
HEADER_SOURCE_READABILITY: LOCALLY_PROVEN
ELF_SYMBOL_AND_NEEDED_READABILITY: LOCALLY_PROVEN
APK_ENTRY_BYTE_IDENTITY: LOCALLY_PROVEN
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_REPLAY_D06: PROVEN (historical controlled replay)
CURRENT_SOURCE_TO_CURRENT_LIBPLAYER: NOT_PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
NATIVE_SMB_SETTLED_SEAM: NOT_ESTABLISHED
PINCH_PLAY_QUIESCENCE: NOT_IMPLEMENTED / NOT_PROVEN
UNIQUE_FRAME_OWNER: NOT_ESTABLISHED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED
```

本文件不能关闭 Architecture Freeze、TL-PERF-01 Issue Freeze、用户实施授权或 Freeze baseline equality；不得据此进入 Stage 1 或修改产品代码。
