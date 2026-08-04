# 发布代码终审阻断修复实施计划

**修订历史:**

- V1 (2026-08-04): 建立媒体命令代次、复制错误码、取消 socket 与 JNI NUL 防护修复计划。
- V2 (2026-08-04): 完成五项阻断修复、修改后代码门禁、文档同步和白名单提交准备。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 关闭 2026-08-04 发布代码终审确认的四个并发和输入边界阻断项。

**Architecture:** 由 `MpvCommandGate` 统一提供执行时媒体代次校验，所有时间线和通知栏排队命令复用该入口。Native 层分别在连接结果、socket 所有权和 UTF-16 输入边界保留明确状态，避免错误码丢失、fd 复用和 C 字符串截断。

**Tech Stack:** Kotlin、JUnit4、Android Gradle、C++11、libsmb2、JNI。

## Global Constraints

- 只修改根仓，禁止修改第三方仓 `github/libmpv`、`github/libsmb2`、`github/mpvKt`。
- 不做真机、ADB 或 SMB 配置操作。
- 每个生产改动必须先有失败回归，再做最小修复。
- 保留当前未提交的全库 Markdown 规范化改动，不把它们混入代码修复提交。
- 提交使用简体中文，不 push。

---

### Task 1: 媒体命令执行时代次门

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/MpvCommandGate.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/CurrentFrameThumbnailSource.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/NotificationButtonReceiver.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/MpvCommandGateMediaGenerationTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/NotificationButtonReceiverWiringTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineReleaseSafetyWiringTest.kt`

**Interfaces:**

- Produces: `MpvCommandGate.executeForMediaGeneration(expectedGeneration, block)`。
- Produces: `MpvCommandGate.executeForCurrentMedia(block)`。

- [x] **Step 1: 写入失败回归**

  用单线程 Gate 前置阻塞任务，排队媒体命令后递增代次；断言旧命令不执行、当前代命令执行。接线测试要求通知栏和时间线不再直接使用裸 `execute`。

- [x] **Step 2: 运行 RED**

  Run: `gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.timeline.MpvCommandGateMediaGenerationTest" --tests "is.xyz.mpv.NotificationButtonReceiverWiringTest" --tests "is.xyz.mpv.timeline.TimelineReleaseSafetyWiringTest"`

  Expected: 因执行时代次 API 尚不存在或裸 Gate 接线仍存在而失败。

- [x] **Step 3: 最小实现并运行 GREEN**

  Gate 在入队时捕获代次、执行时再次比较；通知上一首/下一首使用 `invalidateMediaGeneration()` 返回的新代次，播放暂停和时间线操作捕获当前代次。

### Task 2: 复制建连错误码保真

**Files:**

- Modify: `github/mpv-android/app/src/main/jni/smb_stream.cpp`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbNativeSafetyWiringTest.kt`

**Interfaces:**

- Produces: `copy_connect(..., int *error_code)` 在失败时同时返回映射后的稳定错误码。

- [x] **Step 1: 写入失败接线回归**

  断言源和目标复制建连都传入独立错误码，并在非取消失败时返回该错误码，不再硬编码 `7`。

- [x] **Step 2: 运行 RED**

  Run: `gradlew.bat :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.smb.SmbNativeSafetyWiringTest"`

  Expected: 当前源码仍包含建连失败硬编码 NETWORK，测试失败。

- [x] **Step 3: 最小实现并运行 GREEN**

  `copy_connect` 在初始化、异步启动、轮询、超时和回调失败分支写出稳定错误码；复制调用方保留取消优先，其余返回写出的错误码。

### Task 3: 播放取消 socket 所有权

**Files:**

- Modify: `github/mpv-android/app/src/main/jni/smb_stream.cpp`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbNativeSafetyWiringTest.kt`

**Interfaces:**

- Consumes: `SmbCookie.smb_fd`。
- Produces: cancel/close 通过 `exchange(-1)` 单次取得 fd 所有权。

- [x] **Step 1: 写入失败回归并运行 RED**

  断言 cancel 不得使用 `load()`，cancel 与 close 都必须原子交换 fd。

- [x] **Step 2: 最小实现并运行 GREEN**

  cancel 赢得 fd 时负责 `shutdown`；close 赢得时 cancel 看到 `-1`，避免关闭后 fd 被复用窗口。

### Task 4: JNI 内嵌 NUL 拒绝

**Files:**

- Modify: `github/mpv-android/app/src/main/jni/smb_text_codec.cpp`
- Modify: `github/mpv-android/app/src/test/cpp/smb_text_codec_test.cpp`

**Interfaces:**

- Consumes: `smb_utf16_to_utf8(const uint16_t *, size_t, std::string &)`。
- Produces: 包含 U+0000 或无效代理项时返回 `false`，不生成会被 C API 截断的字符串。

- [x] **Step 1: 写入失败回归并运行 RED**

  C++ 测试传入 `safe\0trailing` UTF-16 码元并断言转换失败；当前实现会成功，因此必须先看到失败。

- [x] **Step 2: 最小实现并运行 GREEN**

  在编码循环的边界拒绝 U+0000，保留空字符串和合法 Unicode 行为。

### Task 5: 复审、文档与提交

**Files:**

- Modify: `docs/PROJECT-PROGRESS.md`
- Create: `docs/superpowers/reviews/2026-08-04-release-code-audit-hotfix-adversarial-review.md`

- [x] **Step 1: 运行定向与全量代码验证**

  运行 Kotlin 定向测试、C++ 三项测试、强制全量 Gradle 单测与 APK 构建、`git diff --check`、markdownlint 和 CodeGraph sync。

- [x] **Step 2: 五轴重新审核**

  复核正确性、可读性、架构、安全和性能，并确认没有削弱测试、未触碰设备和第三方仓。

- [x] **Step 3: 白名单提交**

  仅暂存本计划列出的源码、测试、进度和审查文档；检查 cached diff、敏感信息和禁止路径后创建中文本地提交，不 push。
