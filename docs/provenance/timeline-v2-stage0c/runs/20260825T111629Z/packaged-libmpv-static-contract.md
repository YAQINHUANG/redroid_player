# 打包 libmpv 静态 API 合同证据

**修订历史:**

- V1 (2026-08-25): 基于实际打包 D06、锁定 `github/libmpv` headers 和第一方调用点，补充静态符号/API 证据；明确不把它升级为 settled runtime PASS。

## 身份

| 字段 | 值 |
| --- | --- |
| `github/libmpv` commit | `e5486b96d7d06dd148337899bfdc46bf25101663` |
| `client.h` SHA-256 | `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530` |
| `stream_cb.h` SHA-256 | `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1` |
| `MPV_CLIENT_API_VERSION` | `2.5` |
| actual packaged `libmpv.so` | `github/mpv-android/app/src/main/jniLibs/x86_64/libmpv.so` |
| packaged binary bytes | `8224912` |
| packaged binary SHA-256 | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| APK entry | `lib/x86_64/libmpv.so`；同一 D06 SHA-256 |

## 实际二进制符号

在上述 D06 `x86_64` ELF 上执行 `readelf -Ws` 和 `nm -D --defined-only`，确认以下导出符号存在：

| 符号 | ELF 地址 | 大小 |
| --- | --- | --- |
| `mpv_terminate_destroy` | `0x2be750` | `10` |
| `mpv_initialize` | `0x2bf380` | `79` |
| `mpv_stream_cb_add_ro` | `0x2c22c0` | `333` |

这只证明实际 D06 二进制导出与当前 headers 的声明面一致；不证明调用时序、线程安全或 settled 生命周期已经在运行时满足。

## Header 合同与第一方使用点

实际 `client.h` 的合同包括：

- `mpv_terminate_destroy()` 会阻塞直到其他 client/核心销毁完成；同一 context 上不能与其他 API 并发。
- `mpv_initialize()` 用于启动 player core。

实际 `stream_cb.h` 的合同包括：

- stream 在 `close_fn` 被调用前仍有效。
- `cancel_fn` 用于中断当前或未来 read/seek，可能从不同线程调用且不得阻塞。
- `mpv_terminate_destroy()` 返回后注册 callback 不再调用，stream 已关闭。
- `mpv_stream_cb_add_ro()` 注册只读自定义 stream。

当前第一方调用点：

- `github/mpv-android/app/src/main/jni/thumbnail_headless.cpp`：`mpv_initialize()`、`mpv_terminate_destroy()`。
- `github/mpv-android/app/src/main/jni/smb_stream.cpp`：`mpv_stream_cb_add_ro()`。

## 结论分层

```text
PACKAGED_BINARY_SYMBOL_SURFACE: LOCALLY PROVEN
HEADER_TO_FIRST_PARTY_CALL_SURFACE: LOCALLY PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: CONDITIONALLY SUPPORTED BY LOCAL STATIC EVIDENCE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
```

该证据补齐了实际 D06 的符号面和第一方调用面，但没有证明 Native/SMB read→close→release→owner destroy 的
settled seam、Pinch quiescence、Play resume quiescence 或设备行为。正式 Web B、Local PASS、Architecture Freeze 和
Stage 1 门禁仍按 fail-closed 处理。
