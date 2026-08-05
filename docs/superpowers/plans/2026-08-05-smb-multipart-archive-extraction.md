# V1.8 SMB 分卷压缩包原地解压实施计划

<!-- 计划中的长命令按项目文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1 (2026-08-05): 建立 SMB 同目录原地解压、分卷、密码、安全事务和 5556 真机验收计划。

> **For agentic workers:** 主工作流使用 `codex-engineering-workflows` 的
> `feature-addition`；严格执行项目外环 1→5 和内环 ①→⑧。每个行为改动必须
> RED→GREEN→REFACTOR，开发完成后依次使用 `code-review-and-quality`、
> `security-and-hardening`、`verification-before-completion`。开发 Agent 的口头通过不构成验收。

**目标:** 在 SMB 文件浏览器中支持 ZIP、7z、RAR 单卷及常见分卷压缩包，输入归档密码后，
通过既有 SMB 配置把内容直接解压到压缩包所在的 SMB 当前文件夹。

**架构:** 7-Zip 26.02 作为 Native 解压引擎；自定义随机读流在同一 SMB 父目录解析分卷，
自定义输出流按文件执行 `.tmp/.bak` 原子事务。Kotlin 负责预检、密码生命周期、冲突计划、
串行任务、前台通知和 UI，Native 负责单次批量解码、CRC、实际字节限额和 SMB 提交。

**技术栈:** Kotlin、协程、Android Fragment/DialogFragment、JNI/C++11、NDK r29、libsmb2、
7-Zip 26.02、JUnit/Robolectric、纯 C++ fake I/O 测试。

## 0. 开工硬前提

- 当前参考基线为根仓 `main` 的 `10d8291`；开工时必须重新读取实际 HEAD，不能盲信本文快照。
- 先读取 `docs/agent-workflow/PHASE-WORKFLOW.md`、`docs/PROJECT-AGENT-OVERLAY.md`、
  `docs/PROJECT-PROGRESS.md` 和配套设计
  `docs/superpowers/specs/2026-08-05-smb-multipart-archive-extraction-design.md`。
- 当前会话曾发现未跟踪 `.git_commit_msg.txt`。它不属于本切片；不得删除、修改、暂存或提交。
- 若工作区仍有其他未提交改动，尤其涉及 `FileBrowserFragment.kt`、`SmbRepository.kt`、
  `FileOperationManager.kt`，停止写代码并先协调共享文件；不得覆盖用户或其他 Agent 的改动。
- `.codegraph/` 已存在。修改前执行 CodeGraph status/sync；每批代码落盘后再次 sync。
- 不修改独立第三方仓 `github/libmpv`、`github/libsmb2`、`github/mpvKt`。
- 不清除应用数据、不卸载应用、不删除或重建现有 SMB 根。
- Git 暂存、commit、branch、push 必须另有用户明确授权；未授权时只保留工作区改动。

## 1. 切片范围与完成口径

### 1.1 支持矩阵

| 能力 | 首版门禁 |
|---|---|
| 单卷 | ZIP、7z、RAR |
| 分卷 | `.z01 + .zip`、`.7z.001`、`.part1.rar`、`.rar + .r00` |
| 密码 | ZIP、7z、RAR；含数据和头部加密 |
| 输出 | 同 `rootId`、压缩包父目录，直接展开，不自动套同名目录 |
| 冲突 | 覆盖、跳过、`(1)` 重命名、应用于全部 |
| 取消/失败 | 单文件原子，前序已提交文件保留，当前 `.tmp/.bak` 清理并报告残留 |
| 生命周期 | Activity 销毁不终止；进程死亡不恢复密码和任务 |

### 1.2 状态定义

- `CODE_COMPLETE_HOST_PASS`：代码、Host/JVM/Native/NDK/构建门禁通过。
- `NOT_RUN_EXTERNAL`：没有授权的 SMB 夹具目录，真机/NAS 矩阵未执行。
- `PASS-WARN`：核心真机矩阵通过，但明确保留非阻断限制。
- `Closed`：自动门禁、对抗审查、文档同步和 5556 真实 SMB 矩阵全部通过。

禁止用本地文件、FakeNative、旧报告、ADB 单点截图或构建成功替代 SMB 真机解压验收。

## 任务 1：冻结 7-Zip 来源、许可与最小 NDK 构建

**文件:**

- 创建：`github/mpv-android/app/src/main/jni/third_party/7zip/UPSTREAM.md`
- 创建：`github/mpv-android/app/src/main/jni/third_party/7zip/LICENSE.txt`
- 创建：`github/mpv-android/app/src/main/jni/third_party/7zip/Android.sources.mk`
- 创建：`github/mpv-android/app/src/main/jni/third_party/7zip/` 下经审计的上游源码子集
- 修改：`github/mpv-android/app/src/main/jni/Android.mk`
- 创建：`github/mpv-android/app/src/main/assets/licenses/7zip-license.txt`
- 创建：`docs/THIRD-PARTY-NOTICES.md`
- 修改：`docs/design/18-开源许可证与发布风险.md`

**固定来源:**

- 上游：`https://github.com/ip7z/7zip`
- 版本：`26.02`
- 提交：`f9d78aff31a5f2521ae7ddbdc97c4a8855808959`
- 许可证：LGPL-2.1-or-later 为主，部分 BSD-2/3-Clause，RAR 解压代码含 unRAR 限制。

- [ ] **步骤 1：先写供应链失败门禁**

  创建 `github/mpv-android/app/src/test/java/is/xyz/mpv/archive/SevenZipSupplyChainContractTest.kt`，
  断言 `UPSTREAM.md` 中版本与完整提交、`LICENSE.txt`、APK assets 许可证、
  `Android.sources.mk` 和 `docs/THIRD-PARTY-NOTICES.md` 同时存在；禁止只有二进制没有源码。

- [ ] **步骤 2：运行测试确认 RED**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player\github\mpv-android
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.archive.SevenZipSupplyChainContractTest' --rerun-tasks --console=plain
  ```

  预期：因第三方材料尚未加入而失败；不得降低断言。

- [ ] **步骤 3：按 allowlist 引入源码**

  从固定提交导出源码，只保留 ZIP/7z/RAR 解包和其编解码依赖；不引入 7-Zip GUI、Shell、更新、
  压缩命令行入口或无关格式处理器。`UPSTREAM.md` 记录导出命令、目录清单和本地补丁。

  禁止提交下载压缩包、Windows 可执行文件、预编译 `.a/.so` 或构建缓存。

- [ ] **步骤 4：独立静态模块编译**

  `Android.sources.mk` 把第三方源码编为 `sevenzip_extract` 静态模块；第三方告警策略只作用于该模块，
  自研 JNI 仍保持 `-Werror`。`libplayer` 静态链接 `sevenzip_extract`。

  在 WSL 本地构建目录执行 NDK r29 x86_64 构建，Windows `/mnt/e` 只用于复制源码和最终产物，
  不直接在挂载目录编译。预期 `libplayer.so` 链接成功且不新增独立 7-Zip `.so`。

- [ ] **步骤 5：GREEN 与许可证复核**

  重新运行供应链测试；检查 APK 中存在许可证 asset，`readelf -d libplayer.so` 不出现未知
  `DT_NEEDED`。把 7-Zip 纳入 `RELEASE-PACKAGE-COMPLIANCE-1`，但不得提前宣布正式发布合规。

**建议提交（仅获授权后）:** `引入可追溯的7-Zip解压引擎源码与许可材料`

## 任务 2：建立归档格式、分卷、路径和限制的纯 Kotlin 契约

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveModels.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveErrorCode.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveVolumeResolver.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchivePathPolicy.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveSafetyLimits.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveManifestParser.kt`
- 创建测试：对应 `app/src/test/java/is/xyz/mpv/archive/*Test.kt`

**接口:**

```kotlin
enum class ArchiveFormat { ZIP, SEVEN_Z, RAR }

data class ArchiveInspection(
    val format: ArchiveFormat,
    val canonicalArchivePath: String,
    val volumePaths: List<String>,
    val entries: List<ArchiveEntryInfo>,
    val packedBytes: Long,
    val totalUnpackedBytes: Long
)

object ArchivePathPolicy {
    fun normalizeEntryPath(dstDirectory: String, rawEntryPath: String): String?
}
```

- [ ] **步骤 1：先写分卷 RED 测试**

  覆盖从任意卷解析规范入口：`.z01/.zip`、`.7z.001/.002`、补零/不补零
  `.part1.rar`、旧式 `.rar/.r00`；混合 basename、跨目录和未知扩展必须拒绝。

- [ ] **步骤 2：先写 Zip Slip 与限制 RED 测试**

  覆盖绝对路径、UNC、盘符、`..`、`.`、空段、反斜杠、NUL、ADS `:`、64/65 层、
  UTF-8 1024/1025 字节、20,000/20,001 条目、16 MiB 清单、512 GiB 单项、1 TiB 总量、
  1000:1 展开比和 `Long` 溢出。

- [ ] **步骤 3：运行定向测试确认 RED**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.archive.*' --rerun-tasks --console=plain
  ```

- [ ] **步骤 4：实现最小纯函数并 GREEN**

  仅做词法归一化，不把危险路径“修好后继续”；所有失败返回稳定枚举。清单解析使用 `org.json`
  严格检查字段类型、负数、重复 Native index 和数组长度，不信任 Native 返回。

**建议提交（仅获授权后）:** `建立归档分卷与安全路径契约`

## 任务 3：实现可测试的 SMB 归档随机读写层

**文件:**

- 创建：`github/mpv-android/app/src/main/jni/archive_smb_io.h`
- 创建：`github/mpv-android/app/src/main/jni/archive_smb_io.cpp`
- 创建：`github/mpv-android/app/src/main/jni/archive_transaction.h`
- 创建：`github/mpv-android/app/src/main/jni/archive_transaction.cpp`
- 修改：`github/mpv-android/app/src/main/jni/smb_stream.h`
- 修改：`github/mpv-android/app/src/main/jni/smb_stream.cpp`
- 创建：`github/mpv-android/app/src/test/cpp/archive_smb_io_test.cpp`
- 创建：`github/mpv-android/app/src/test/cpp/archive_transaction_test.cpp`

**接口边界:**

- `ArchiveRemoteFileOps` 抽象 open/pread/write/close/stat/mkdir/rename/unlink，生产实现使用已配置根。
- 每个分卷输入流使用独立 libsmb2 context 和 fh，支持 64 位随机读和取消关闭。
- 输出流固定 256 KiB 有界缓冲，统计实际写入字节，不按条目声明大小分配。
- 只向归档模块暴露脱敏、稳定的错误结构，不暴露 SMB 密码或根配置副本。

- [ ] **步骤 1：先写 fake I/O RED 测试**

  覆盖随机 seek/read、跨卷独立句柄、短读、EOF、断网、超时、取消、并发关闭幂等和 64 位偏移。

- [ ] **步骤 2：先写事务 RED 测试**

  覆盖 CREATE EEXIST、OVERWRITE `dst→bak→tmp→dst`、每个改名点失败回滚、取消落在写入态/提交态、
  CRC 失败、`.tmp/.bak` 清理失败精确路径，以及不删除其他客户端写入目录。

- [ ] **步骤 3：以 `-Wall -Wextra -Werror` 编译并确认 RED**

  在 WSL 临时目录编译两个测试；测试日志保存到 `build_output/v18_extract_1/host/`，只输出汇总和
  首个错误到终端。预期接口未实现导致编译或断言失败。

- [ ] **步骤 4：实现最小 I/O 与事务**

  复用现有 root 配置注入和稳定 SMB 错误映射；不得复制或记录凭据。自研接口不得把
  `smb2_get_error()` 英文字符串作为业务分支。

- [ ] **步骤 5：GREEN 并复跑既有 C++ 测试**

  新增两项与现有 `smb_error_mapping_test`、`smb_text_codec_test`、
  `thumbnail_rgba_copy_test` 全部通过。

**建议提交（仅获授权后）:** `实现SMB归档随机流与单文件原子事务`

## 任务 4：接通 7-Zip 预检、分卷回调和密码回调

**文件:**

- 创建：`github/mpv-android/app/src/main/jni/archive_extract.h`
- 创建：`github/mpv-android/app/src/main/jni/archive_extract.cpp`
- 创建：`github/mpv-android/app/src/main/jni/archive_7zip_bridge.h`
- 创建：`github/mpv-android/app/src/main/jni/archive_7zip_bridge.cpp`
- 修改：`github/mpv-android/app/src/main/jni/Android.mk`
- 创建：`github/mpv-android/app/src/test/cpp/archive_inspect_test.cpp`
- 创建：`github/mpv-android/app/src/test/resources/archive/` 小型、可追溯归档夹具

**夹具矩阵:**

- 单卷 ZIP/7z/RAR。
- 分卷 ZIP、7z、新式 RAR、旧式 RAR。
- 加密 ZIP/7z/RAR；测试密码固定为 `archive-test-only`，必须标明只用于测试。
- 缺中间卷、CRC 损坏、危险路径、符号链接、超限清单。
- 每个二进制夹具附 `MANIFEST.sha256` 和生成/来源说明；禁止把夹具放入主 APK assets。

- [ ] **步骤 1：先写预检 RED 测试**

  断言格式、首卷、卷序、条目、大小、加密标记和稳定错误码；选择任一分卷都得到同一规范清单。

- [ ] **步骤 2：实现 `IInStream` 与卷回调**

  `IArchiveOpenVolumeCallback` 只接受安全 basename，并把请求限制在相同 root/父目录；缺卷返回
  `MISSING_VOLUME` 和脱敏的期望卷名。

- [ ] **步骤 3：实现密码回调和清零**

  JNI 接收 `CharArray?`；未提供返回 `PASSWORD_REQUIRED`，错误返回 `WRONG_PASSWORD`。
  Native 退出前覆盖秘密缓冲，不打印密码、长度或哈希。

- [ ] **步骤 4：实现清单生成与双层限制**

  拒绝链接/设备条目；在 Native 侧执行条目、路径、大小、深度和展开比限制，生成有界 JSON。

- [ ] **步骤 5：GREEN 与内存审查**

  使用 ASan 可用的 Host 构建或 Valgrind 等价检查夹具矩阵；没有泄漏、越界和按声明大小分配。

**建议提交（仅获授权后）:** `接通7-Zip分卷预检与密码识别`

## 任务 5：接通 JNI、Repository 和稳定错误链

**文件:**

- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/MPVLib.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbNative.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/FileOperationRepo.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/FakeNative.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRepositoryArchiveTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/archive/ArchiveJniGuardTest.kt`

- [ ] **步骤 1：先写 Repository/JNI 缺失 RED 测试**

  覆盖安全路径拒绝、root 不存在、根注入失败、`UnsatisfiedLinkError→NATIVE_UNAVAILABLE`、
  结构 JSON 错误、底层 SMB rc/errno/status 保留和 password 数组原样传递但不被记录。

- [ ] **步骤 2：新增强类型 JNI 方法**

  按设计文档加入 inspect/extract/cancel/progress/total。请求使用 `IntArray`、`Array<String>` 和
  `CharArray`；检查所有数组长度一致、索引唯一、路径安全。

- [ ] **步骤 3：实现 Repository**

  `inspectArchive`/`extractArchive` 在 `Dispatchers.IO`，复用 `ensureNativeRoot`；所有出入口执行
  `SmbPathPolicy` 与 `ArchivePathPolicy`。不得增加新的 SMB 凭据存储。

- [ ] **步骤 4：运行定向测试 GREEN**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.smb.SmbRepositoryArchiveTest' --tests 'is.xyz.mpv.archive.ArchiveJniGuardTest' --rerun-tasks --console=plain
  ```

**建议提交（仅获授权后）:** `接通归档解压JNI与SMB仓库错误链`

## 任务 6：实现密码预检、确认和浏览器入口

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchivePasswordSecret.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchivePreflightController.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchivePasswordDialogFragment.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchivePreflightDialogFragment.kt`
- 创建：`github/mpv-android/app/src/main/res/layout/dialog_archive_password.xml`
- 创建：`github/mpv-android/app/src/main/res/layout/dialog_archive_preflight.xml`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 修改：`github/mpv-android/app/src/main/res/values/strings.xml`
- 修改：`github/mpv-android/app/src/main/res/values-zh-rCN/strings.xml`
- 修改：`docs/design/ui-prototype-v3.html`
- 创建测试：`ArchivePasswordSecretTest.kt`、`ArchivePreflightControllerTest.kt`、
  `FileBrowserArchiveWiringTest.kt`

**交互状态:** `IDLE → INSPECTING → PASSWORD_REQUIRED → INSPECTING → CONFIRMABLE → SUBMITTED`，
任一状态可取消；目录代次变化后旧回调必须丢弃。

- [ ] **步骤 1：先写密码秘密 RED 测试**

  断言 cancel/success/error/Fragment destroy 后 `CharArray` 被清零，且 task、Bundle、Intent、日志资源中
  不出现密码字段。

- [ ] **步骤 2：先写浏览器 wiring RED 测试**

  只对支持扩展的普通文件显示入口；目录和未知扩展隐藏。选择任一分卷传入当前 root/path；
  重复点击只启动一个预检；路径改变后旧结果不弹窗。

- [ ] **步骤 3：更新原型状态**

  保留文件浏览、屏 ㉕和屏 ㉚；新增密码/预检对话框状态，沿用 `AppTheme.Browser`、
  `ui_acc`/`ui_acc2`。不改播放器与时间线屏。

- [ ] **步骤 4：实现 UI 最小闭环**

  密码默认隐藏，允许显示/隐藏；错误密码原框提示并保留用户重新输入能力。预检确认明确写“解压到
  当前文件夹”，显示格式、卷数、文件数、预计大小和目标路径；不出现其他目标选择器。

- [ ] **步骤 5：定向 GREEN 与 Robolectric 生命周期回归**

  覆盖旋转、返回、目录切换、重复点击、错误密码、取消和成功提交。

**共享文件警告:** `FileBrowserFragment.kt` 只能由一个 Agent 串行修改；必须在当前 HEAD 上合并
删除总大小、缩略图、书签和复制/移动现有逻辑，不得用旧版本整文件覆盖。

**建议提交（仅获授权后）:** `增加SMB压缩包密码预检与同目录解压入口`

## 任务 7：扩展文件操作队列、冲突计划和秘密生命周期

**文件:**

- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/FileOperationTask.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/FileOperationManager.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/ConflictResolver.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveExtractionPlanner.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveExecutionPayload.kt`
- 修改测试：`FileOperationTaskTest.kt`、`FileOperationManagerTest.kt`、`ConflictResolverTest.kt`
- 创建测试：`ArchiveExtractionPlannerTest.kt`、`FileOperationManagerArchiveTest.kt`

**接口:**

- `FileOperationType.EXTRACT` 使用 `srcRootId=dstRootId`、`srcPath=规范首卷`、
  `dstPath=压缩包父目录`、`isDir=false`。
- `ArchiveExecutionPayload` 保存 inspection、entry plans 和 secret；仅存 Manager 内部 map，
  不进入 `FileOperationTask`。
- `submitArchive(task, payload)` 负责在 token 分配后入队；终态 `finally` 移除 payload 并清零 secret。

- [ ] **步骤 1：先写状态机 RED 测试**

  覆盖 EXTRACT 排队、预检冲突挂起、恢复、取消排队态/冲突态/JNI 前/写入态/提交态、失败和完成。
  COPY/MOVE 既有测试必须原样保留。

- [ ] **步骤 2：先写冲突计划 RED 测试**

  覆盖目录合并、文件冲突四策略、文件/目录类型冲突、applyToAll 任务隔离、重命名建议和提交竞态。

- [ ] **步骤 3：实现串行分支**

  `executeTask` 先按 `type` 分发，EXTRACT 不进入 COPY/MOVE 单文件路径。冲突全部预处理完成后才
  调一次 Native extract；固实归档不得逐条重开。

- [ ] **步骤 4：实现取消和清零**

  新增独立 `archiveInProgress`/token，不能复用 copy 全局 token。提交态延迟取消，写入态立即关闭
  当前 socket；所有终态覆盖密码清零和 payload 移除。

- [ ] **步骤 5：GREEN 与旧回归**

  先运行 Archive Manager 定向测试，再运行完整 `FileOperationManagerTest` 和 COPY/MOVE 取消竞态测试。

**建议提交（仅获授权后）:** `把解压任务接入串行队列与冲突处理`

## 任务 8：实现单次批量解压、进度和部分完成语义

**文件:**

- 修改：`archive_extract.cpp`、`archive_7zip_bridge.cpp`、`archive_transaction.cpp`
- 修改：`smb_stream.cpp`、`smb_stream.h`
- 创建：`github/mpv-android/app/src/test/cpp/archive_extract_test.cpp`
- 修改：`SmbRepositoryArchiveTest.kt`、`FileOperationManagerArchiveTest.kt`

- [ ] **步骤 1：先写 Extract RED 矩阵**

  覆盖一次 Extract 多条、固实归档、skip 子集、rename 路径、overwrite 回滚、CRC 错误、实际写入超限、
  网络短写、缺卷、错误密码、取消和清理残留。

- [ ] **步骤 2：实现 7-Zip 输出回调**

  每项只返回对应 SMB 临时输出流；目录仅安全 mkdir。7-Zip 报成功且 CRC 完整后才提交当前文件。

- [ ] **步骤 3：实现进度和播放优先**

  进度使用实际解压输出字节和完成项；500ms/1% 节流。检测已有播放活动时沿用文件传输的带宽让步，
  不触碰播放器、时间线或 headless 实例。

- [ ] **步骤 4：实现结果结构**

  返回 `code/committedItems/committedBytes/residualPaths`；中断后已提交文件保留，当前条目保持旧目标或
  完整新目标。UI 明确“部分完成”，不伪称全量回滚。

- [ ] **步骤 5：Native/JVM/NDK GREEN**

  运行全部归档 C++、Repository、Manager 测试，并在 WSL2 NDK r29 重新构建 x86_64 `libplayer.so`。

**建议提交（仅获授权后）:** `完成分卷归档流式解压与原子提交`

## 任务 9：接入传输列表、通知、刷新和错误文案

**文件:**

- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/TransferItemFormatter.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/TransferListAdapter.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/TransferListActivity.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/fileoperation/FileOperationService.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserTransferRefreshPolicy.kt`
- 修改：`strings.xml`、`values-zh-rCN/strings.xml`
- 修改测试：`TransferItemFormatterTest.kt`、`BrowserTransferRefreshPolicyTest.kt`
- 创建测试：`TransferListArchiveTest.kt`、`FileOperationServiceArchiveTest.kt`

- [ ] **步骤 1：先写显示 RED 测试**

  断言“解压”类型、当前条目、项数、字节/速度/ETA、固定目标、部分完成、密码/缺卷/CRC/危险路径/
  超限/网络/残留错误文案。任何文案和日志不得含密码。

- [ ] **步骤 2：实现通知和列表**

  通知沿用 dataSync 前台服务和 500ms 节流；点击进入传输列表。冲突可从浏览器或传输列表恢复，
  Activity 重建不重复显示已解决冲突。

- [ ] **步骤 3：实现目录刷新**

  EXTRACT 提交成功项、部分完成、取消或失败后只刷新对应 root/父目录一次；不得刷新无关根或丢失
  当前搜索、排序和选择状态。

- [ ] **步骤 4：GREEN 与 COPY/MOVE UI 回归**

  运行传输列表、通知、浏览器刷新和现有复制/移动测试。

**建议提交（仅获授权后）:** `完善解压传输列表通知与目录刷新`

## 任务 10：自动总回归与对抗性审核

**文件:**

- 创建：`docs/superpowers/reviews/2026-08-05-smb-multipart-archive-extraction-adversarial-review.md`
- 修改：`docs/PROJECT-PROGRESS.md`
- 必要时修改：本切片源码、测试和正式文档；不得顺手重构无关代码。

- [ ] **步骤 1：全量 Android 门禁**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player\github\mpv-android
  $env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
  $env:ANDROID_HOME='D:\Dev\Android\sdk'
  $env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
  .\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --console=plain
  ```

  保存完整日志，报告 XML 数、tests/failures/errors/skipped、首个错误、APK 和 `libplayer.so` SHA-256。
  超时只能标 `UNKNOWN`，必须收集最终退出状态。

- [ ] **步骤 2：Native/产物门禁**

  在 WSL 运行全部纯 C++ 测试和 NDK r29 x86_64 构建；验证 APK 内嵌 `libplayer.so` 与刚构建产物
  SHA-256 一致，JNI 符号存在，7-Zip 许可证 asset 存在，没有提交 Native 二进制变化。

- [ ] **步骤 3：安全与供应链审查**

  独立检查 Zip Slip、链接、bomb、整数溢出、数组长度、JNI 异常、秘密清零、日志脱敏、socket 所有权、
  temp/bak 回滚、竞态、依赖版本和许可证义务。新增依赖需检查已知高危漏洞，不能用“最新版本”代替
  固定提交与实质审查。

- [ ] **步骤 4：多轴代码审查**

  按正确性、可读性、架构、安全、性能、生命周期、UI/文档一致性审核。重点检查
  `FileOperationManager`、`FileBrowserFragment`、`SmbRepository` 和 JNI 共享核心无回归。

- [ ] **步骤 5：文档和静态门禁**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player
  git diff --check
  npx.cmd --yes markdownlint-cli2 "*.md" "docs/**/*.md"
  ```

  CodeGraph sync/status 必须无 pending；正式文档追加递增修订历史。`PROJECT-PROGRESS` 只记录当前新证据，
  不把计划、Mock 或旧报告写成真机 PASS。

## 任务 11：5556 真实 SMB/NAS 最终验收

**前提:**

- 目标只能是 `192.168.192.159:5556`；先用 `adb devices` 精确确认序列号为 `device`。
- 5555 只读，禁止向其发送 install、force-stop、pm clear 或任何写操作。
- 使用现有 SMB 根，不卸载、不清数据、不删除配置。安装只允许 `install -r` 通用 Debug APK。
- SMB 测试目录必须是用户授权的可丢弃隔离目录，例如
  `/v18_extract_1/<timestamp>/`；目录外禁止写入、覆盖和删除。
- 夹具进入 NAS 时使用已挂载共享或运行时凭据；密码不得写入命令历史、脚本、日志或仓库。

### 11.1 安装前配置保护

- [ ] 记录 5556 包版本、APK/Native 哈希和 SMB 根非敏感摘要；摘要只含 rootId/标签/路径哈希，
  不含 host、用户名、密码。
- [ ] `adb -s 192.168.192.159:5556 install -r ...app-default-universal-debug.apk`。
- [ ] 安装后确认应用数据未清除、既有 SMB 根仍出现；若配置丢失立即 FAIL，禁止继续重建后假装通过。

### 11.2 功能矩阵

- [ ] 单卷 ZIP、7z、RAR：目录结构和逐文件 SHA-256 与 `MANIFEST.sha256` 一致。
- [ ] 分卷 ZIP、7z、新式 RAR、旧式 RAR：从首卷和非首卷触发均定位同一卷集，只执行一次任务。
- [ ] 加密 ZIP/7z/RAR：正确密码 PASS；错误密码提示后重试 PASS；取消后无任务、无输出、密码不入日志。
- [ ] 缺中间卷、CRC 损坏、危险路径、链接和超限：稳定失败，压缩卷不变，目标外零写入。
- [ ] 冲突矩阵：覆盖、跳过、重命名、应用于全部、文件/目录类型冲突和提交前 EEXIST 竞态。
- [ ] 取消窗口：排队、等待冲突、JNI 启动前、传输中和单文件提交态；检查旧目标/完整新目标与残留。
- [ ] 网络窗口：传输中断网、恢复网络、超时；不自动重试写入，不产生损坏目标，`.tmp/.bak` 按契约清理。
- [ ] 生命周期：后台/前台、横竖屏、返回浏览器；任务不重复、不丢冲突，终态只刷新一次。
- [ ] 进程死亡：任务不伪恢复；重新进入提示仅属于本功能命名的孤立残留，不删除其他文件。
- [ ] 真实 4K SMB 播放同时解压至少 10 分钟：播放持续推进，解压限流，无 ANR/fatal；记录播放与解压
  各自状态，不能只看最终文件存在。

### 11.3 UI 与无障碍

- [ ] 人工长按/菜单进入解压，确认入口仅出现在支持文件。
- [ ] 人工验证密码显示/隐藏、错误提示、预检信息、冲突框、传输行、部分完成和残留文案。
- [ ] 竖屏和横屏均无裁切、重叠或焦点丢失，返回键行为一致。
- [ ] ADB XML/截图可作辅助证据，但不能替代密码输入、冲突选择、取消和视觉人工确认。

### 11.4 清理与证据

- [ ] 只清理本轮隔离目录；删除前列出精确目标并复核都位于授权目录。
- [ ] 不删除原始夹具，除非夹具副本本身明确属于隔离目录。
- [ ] 汇总 APK/Native SHA、夹具 SHA、各矩阵 PASS/FAIL、残留路径、fatal/ANR 和配置保护结果。

任一真实 SMB 硬门禁失败，回到对应 RED 测试和最小修复，复跑定向、全量、NDK 和失败真机项；
不得只在设备上反复试操作。

## 任务 12：文档收口与提交边界

- [ ] `docs/PROJECT-PROGRESS.md` 追加当前版本修订历史和诚实状态。
- [ ] 对抗审查报告逐项列出源码、自动、Native、5556、人工 UI 和未执行证据。
- [ ] 更新 `docs/PROJECT-AGENT-OVERLAY.md` 的阶段表；仅全部门禁通过时标 Closed。
- [ ] 更新 Native/Android 设计文档中 7-Zip、SMB 流、密码、分卷和事务边界。
- [ ] 扫描 diff 中的 `password|passphrase|secret|token`，确认没有真实秘密或归档密码日志。
- [ ] 用户明确授权后，按 allowlist 暂存本切片文件，检查 cached diff，再用中文详细 commit；不 push。

建议最终 commit 信息：

```text
新增SMB分卷压缩包原地解压功能

- 支持ZIP、7z、RAR单卷与常见分卷直接解压到SMB当前目录
- 增加归档密码、冲突处理、进度取消和单文件原子提交
- 完成路径穿越、解压炸弹、断网及tmp/bak残留防护
- 补齐7-Zip许可材料、自动测试和5556真机验收记录
```

## 预期文件清单

### 新增源码

- `app/src/main/java/is/xyz/mpv/archive/`：模型、错误码、路径/卷策略、秘密、预检、计划和对话框。
- `app/src/main/jni/archive_*.{h,cpp}`：7-Zip 桥、SMB I/O、事务、检查和解压。
- `app/src/main/jni/third_party/7zip/`：固定提交的可追溯源码与许可证。

### 修改共享源码

- `MPVLib.kt`、`SmbNative.kt`、`SmbRepository.kt`、`FileOperationRepo.kt`。
- `FileOperationTask.kt`、`FileOperationManager.kt`、`FileOperationService.kt`。
- `FileBrowserFragment.kt`、传输列表/格式化/刷新策略、两份中文 strings。
- `Android.mk` 和 UI 对话框布局。

### 新增/修改测试

- `app/src/test/java/is/xyz/mpv/archive/`、`SmbRepositoryArchiveTest.kt`、
  `FileOperationManagerArchiveTest.kt`、浏览器/传输/服务测试。
- `app/src/test/cpp/archive_*_test.cpp` 和小型可追溯归档夹具。

### 文档

- 本设计、计划、对抗审查、项目进度、Overlay、UI 原型、Native/许可证设计和第三方 NOTICE。

## 禁止项

- 禁止使用 `java.util.zip`、Commons Compress 或本地 shell 命令悄悄降级，导致 RAR/密码/分卷缺失。
- 禁止把 SMB 归档完整下载到本地再解压。
- 禁止把密码写入 String 字段、任务模型、配置、日志、通知或证据。
- 禁止接受 `../`、绝对路径、链接或类型冲突后“尽量解压”。
- 禁止取消时打断 rename 提交事务，或用 `unlink(dst)` 直接覆盖。
- 禁止扫描/删除非本功能命名的 `.tmp/.bak`。
- 禁止为通过测试降低路径、大小、条目或展开比限制。
- 禁止清 SMB 配置、卸载应用、操作 5555、提交 APK/Native 二进制/设备导出物/凭据。
- 禁止在真机矩阵未通过时写“已完成”或输出下一阶段交付提示词。

## 计划完成定义

本计划文档完成不等于功能完成。执行 Agent 只有在任务 1–12 的代码、自动、Native、审查、文档和
5556 真机门禁均有当前证据后，才可报告 `V1.8-SMB-EXTRACT-1 Closed`。任何未运行项必须使用
`NOT_RUN_*`/`Required` 标记并说明精确阻断。
