# SMB 分卷压缩包原地解压设计

**修订历史:**

- V1 (2026-08-05): 确认 SMB 同目录原地解压、分卷、密码、事务、安全和真机验收边界。

## 状态

- 需求已确认：压缩包位于 SMB，解压结果仍写入压缩包所在的 SMB 当前文件夹。
- 技术路线已确认：采用原生 7-Zip 解压引擎，通过既有 libsmb2 通道直接流式读写。
- 本文只定义功能契约，不代表代码已实现或真机已通过。
- 开发切片编号：`V1.8-SMB-EXTRACT-1`。

## 用户目标

用户在 SMB 文件浏览器中选择压缩包后，可以直接解压到该压缩包所在目录，不需要下载到
Android 本地存储，也不需要重新配置 SMB。压缩包可为单卷或常见分卷格式；归档加密时允许
输入密码。

## 功能范围

### 支持格式

| 类别 | 首版支持 |
|---|---|
| 单卷 | `.zip`、`.7z`、`.rar` |
| 分卷 ZIP | `.z01`、`.z02` … + 最终 `.zip` |
| 分卷 7z | `.7z.001`、`.7z.002` … |
| 新式分卷 RAR | `.part1.rar`、`.part2.rar` …，兼容补零编号 |
| 旧式分卷 RAR | `.rar`、`.r00`、`.r01` … |
| 加密 | ZIP、7z、RAR 的数据或头部加密，以引擎实际识别结果为准 |

用户可以从任一已识别分卷触发解压；系统在同一 SMB 根、同一父目录中解析首卷和后续卷。
禁止跨目录、跨根或通过归档提供的绝对路径寻找分卷。

### 输出位置

- `dstRootId` 必须等于压缩包的 `srcRootId`。
- `dstPath` 固定为压缩包父目录，不提供本地目录或其他 SMB 目录选择器。
- 归档内已有顶层目录时保留；没有顶层目录时文件直接出现在当前目录。
- 不自动额外创建“压缩包同名文件夹”。
- 不修改、不删除原压缩包及其分卷。

### 用户流程

1. 文件浏览器只对受支持的压缩文件显示“解压到当前文件夹”。
2. 先执行只读预检，解析真实格式、首卷、分卷列表、条目数、总解压大小和加密状态。
3. 需要密码时弹出密码框；错误密码允许重试，取消不创建传输任务。
4. 显示确认框：归档名、格式、分卷数、文件数、预计大小和固定目标目录。
5. 提交到既有文件操作前台服务，并在传输列表中显示进度、当前条目、已完成项和取消入口。
6. 目标冲突复用“覆盖 / 跳过 / 重命名 / 应用于全部”交互。
7. 完成、取消或失败后刷新当前目录，并给出稳定错误文案和残留路径提示。

## 非目标

- 不创建压缩包，不修改、修复或追加现有归档。
- 不把归档或解压结果持久化到 Android 本地目录。
- 不支持跨 SMB 根解压、远程到本地解压或用户选择任意输出目录。
- 不递归自动解压归档中的归档。
- 不恢复 Unix ACL、所有者、设备节点、符号链接或硬链接。
- 首版不承诺进程被系统杀死后的断点续传；进程重启后任务需重新发起。
- 不清除应用数据、不删除 SMB 根、不要求重新输入已配置的 SMB 凭据。

## 引擎与许可证决策

采用 7-Zip 26.02，固定上游提交
[`f9d78aff31a5f2521ae7ddbdc97c4a8855808959`](https://github.com/ip7z/7zip/commit/f9d78aff31a5f2521ae7ddbdc97c4a8855808959)。
官方列出的解包格式覆盖 ZIP、7z 和 RAR，ZIP/7z 支持 AES-256；完整 7-Zip 源码能覆盖本切片的
格式范围。仅采用 LZMA SDK 无法完整覆盖 ZIP/RAR，因此不能替代完整解压引擎。

第三方源码以可追溯目录纳入构建，不提交预编译 `.a`/`.so`。发布资料必须保留：

- 7-Zip 版本、完整上游提交和本地修改补丁。
- 7-Zip 官方许可证全文。
- LGPL 2.1-or-later、BSD 2/3-Clause 文件声明。
- unRAR 限制：相关源码不得用于重新创建 RAR 压缩算法。
- 可复现的 NDK 构建命令和对应源码获取方式。

该要求与待执行的 `RELEASE-PACKAGE-COMPLIANCE-1` 合并审计；许可证资料未完成前，不得把
包含新引擎的 APK 宣称为正式可分发包。官方依据：
[7-Zip 格式说明](https://www.7-zip.org/)、
[7-Zip 许可证](https://www.7-zip.org/license.txt)、
[LZMA SDK 范围](https://www.7-zip.org/sdk.html)。

## 架构

```text
FileBrowserFragment
  -> ArchivePreflightController（格式识别、密码、确认）
  -> FileOperationService / FileOperationManager（串行队列、冲突、取消、通知）
  -> SmbRepository / SmbNative / MPVLib
  -> archive_extract.cpp（7-Zip 打开、清单、单次批量解压）
  -> archive_smb_io.cpp（同根分卷随机读、目标流式写、事务提交）
  -> libsmb2 -> 当前 SMB 文件夹
```

### 两阶段执行

#### 阶段 A：只读预检

Native 使用 7-Zip `IInStream` 打开用户选择的卷，通过
`IArchiveOpenVolumeCallback` 在同一父目录解析其他分卷。输出结构化清单：

- `format`、`canonicalArchivePath`、`volumePaths`。
- `entries[]`：Native 条目索引、归一化相对路径、目录标记、解压大小、加密标记。
- `totalUnpackedBytes`、`packedBytes`、`entryCount`。
- 稳定结果码，不把易变英文错误字符串作为业务判断依据。

头部加密时返回 `PASSWORD_REQUIRED`；错误密码返回 `WRONG_PASSWORD`。清单只有通过 Native 和
Kotlin 双层安全校验后才能进入冲突预处理。

#### 阶段 B：单次批量解压

Kotlin 根据清单逐项解析冲突，向 Native 传递同长度的强类型数组：条目索引、最终 SMB 路径和
冲突模式。Native 对选中条目调用一次 7-Zip Extract，避免固实 7z/RAR 为每个文件重复从头解码。

Native 不信任 Kotlin 传入路径，必须再次验证所有目标仍属于固定 `dstRootId + dstPath`。归档内容
经有界缓冲区直接写入 SMB 临时文件，不在本地落盘。

## 接口契约

### Kotlin 数据模型

- `ArchiveFormat`：`ZIP`、`SEVEN_Z`、`RAR`。
- `ArchiveInspection`：规范首卷、分卷列表、安全条目和汇总。
- `ArchiveEntryPlan`：Native 索引、最终路径、`CREATE`/`OVERWRITE`/`SKIP`。
- `ArchiveOperationResult`：稳定结果码、提交项数/字节数、精确残留路径。
- `ArchiveErrorCode`：归档专属错误；底层 SMB 失败同时保留现有 rc/errno/NT status 映射。

`FileOperationType` 增加 `EXTRACT`。`FileOperationTask` 继续只保存可展示的路径、进度和状态；
密码不进入该 data class，避免 `toString`、日志、通知、Bundle 或测试快照泄露。

### JNI

```kotlin
external fun smbInspectArchive(
    rootId: Long,
    archivePath: String,
    password: CharArray?,
    token: Long
): String?

external fun smbExtractArchive(
    rootId: Long,
    archivePath: String,
    dstDirectory: String,
    entryIndices: IntArray,
    outputPaths: Array<String>,
    conflictModes: IntArray,
    password: CharArray?,
    token: Long
): String?

external fun smbCancelArchive(token: Long)
external fun smbGetArchiveProgress(): Long
external fun smbGetArchiveTotal(): Long
```

返回 JSON 只承载 Native 生成的结构化结果；请求计划使用 JNI 数组，不在 C++ 中引入临时 JSON
请求解析器。

## 密码安全

- UI 使用密码输入类型，不显示明文，不提供“记住密码”。
- 密码存放在独立 `CharArray`，只由当前预检/任务内存持有。
- 密码不得写入 `FileOperationTask`、Intent、Bundle、SharedPreferences、Room、日志或错误信息。
- Kotlin 在取消或终态 `finally` 中用 `fill('\u0000')` 清空；Native 在每次调用退出前覆盖内部 UTF-16
  缓冲区。
- 传输列表、通知和对抗审查只能记录“需要密码/密码错误”状态，不得记录长度、哈希或内容。
- 进程死亡后不恢复密码或任务；重新进入时由用户重新输入。

## 路径与资源安全

所有归档路径均视为不可信输入。以下任一条件命中即整项拒绝，危险条目不得静默改名后落盘：

- 绝对路径、UNC、盘符、NUL、空段、`.`、`..`、反斜杠逃逸或 NTFS ADS `:`。
- 归一化后不属于固定 SMB 当前目录。
- 符号链接、硬链接、设备节点或其他非普通文件/目录。
- 深度超过 64，单条 UTF-8 路径超过 1024 字节。
- 条目数超过 20,000，清单编码超过 16 MiB。
- 单条声明解压大小超过 512 GiB，声明总大小超过 1 TiB，或整数累加溢出。
- 非零压缩大小下，声明展开比超过 1000:1。

Native 还必须按实际写入字节重新执行单条和总量限制，不能只相信归档头。缓冲区固定大小并复用，
不得按条目声明大小一次性分配内存。

## SMB 写入事务

每个普通文件单独保证原子可见：

1. 在最终文件同一父目录创建唯一临时文件
   `.<name>.mpv-extract-<token>.tmp`。
2. 完整解码并校验 CRC 后才进入提交态。
3. `CREATE`：临时文件直接 rename 到目标；竞态出现目标时返回 `ALREADY_EXISTS`，不得覆盖。
4. `OVERWRITE`：目标 rename 到同目录唯一 `.bak`，临时文件 rename 到目标；失败则回滚 `.bak`。
5. 成功后删除 `.bak`；清理失败把精确 SMB 相对路径写入 `residualPaths`。

取消只能中断读取/写入态，不能打断单文件提交态。取消、断网或 CRC 失败时：

- 当前文件保持“旧目标”或“完整新目标”之一，不出现半文件目标。
- 尽力清理当前 `.tmp/.bak` 并报告无法清理的精确路径。
- 已经完成原子提交的前序文件保留，任务显示“部分完成”，不承诺整个归档回滚。
- 新建目录只在为空且属于本任务时清理；不得递归删除可能已被其他客户端写入的目录。

## 冲突语义

- 复用既有 `ConflictResolver` 和 `ConflictDialogFragment`。
- `SKIP` 不向 Native 提交该条目。
- `RENAME` 使用现有 `a(1).ext` 规则并在 Native 提交时防 EEXIST 竞态。
- `OVERWRITE` 仅允许普通文件覆盖普通文件；文件/目录类型冲突返回 `TYPE_CONFLICT`。
- 已存在目录与归档目录合并，但不能据此覆盖其中已有文件。
- “应用于全部”只在当前解压任务内有效，任务终态立即清空。

## 取消、断网与生命周期

- 解压任务与 COPY/MOVE 共用单串行队列，避免多个 SMB 长任务争用连接和播放带宽。
- token 在进入 Repository 前分配，覆盖 JNI 启动前取消窗口。
- 传输态取消关闭当前归档 I/O 句柄；提交态延迟到当前文件事务结束。
- SMB 超时、断网和权限错误沿用稳定错误码链路，不用英文错误文本分支。
- Activity/Fragment 销毁不终止已提交任务；前台服务持有任务和密码内存，并在终态清零密码。
- 系统杀进程后不自动恢复任务，重新启动只扫描本功能命名的孤立 `.tmp/.bak` 并提示处理，
  不扫描或删除其他客户端文件。

## UI 约束

- 保留原型中的文件浏览器、屏 ㉕传输列表和屏 ㉚冲突处理结构。
- 新增密码、预检确认和错误状态时，使用 `AppTheme.Browser`、V3.5 浅暖蓝 token
  `ui_acc=#185FA5`、`ui_acc2=#85B7EB`。
- 密码框支持显示/隐藏切换和取消；默认隐藏。
- 预检期间显示可取消的加载态，禁止重复提交同一归档。
- 传输行类型显示“解压”，详情显示当前条目、已完成项/总项、字节进度和固定目标目录。
- 所有用户可见文案为简体中文，并提供无障碍标签、焦点顺序和横竖屏恢复。

## 可观测性

允许记录：任务 ID、根 ID、脱敏归档 basename、格式、卷数、条目数、阶段、稳定错误码、字节进度和
残留路径数量。禁止记录：SMB 用户名/密码、归档密码、完整服务器地址、未脱敏完整路径和归档内容。

## 验收门禁

### 自动门禁

- 归档格式/分卷名称解析、密码状态、路径校验、限制、冲突计划和秘密清零单测。
- Native 假 SMB 流测试覆盖随机读、跨卷、临时写、覆盖回滚、取消和错误码。
- 7-Zip 26.02 在当前 x86_64 NDK r29 构建成功，APK 内只包含当前构建的 `libplayer.so`。
- 全量 Android 单测、Debug 构建、C++ 测试、Markdownlint、`git diff --check` 和 CodeGraph 通过。

### 5556 真机/NAS 门禁

在 `192.168.192.159:5556`、现有 SMB 配置和用户授权的隔离目录中验证：

- ZIP、7z、RAR 单卷及四类分卷命名。
- 无密码、正确密码、错误密码重试和密码取消。
- 缺卷、CRC 错误、危险路径、超限清单。
- 覆盖、跳过、重命名、应用于全部和提交竞态。
- 运行中取消、断网、超时、后台/前台切换、横竖屏和进程重启后的残留提示。
- 输出内容 SHA-256、目录结构、原压缩卷不变，以及本任务 `.tmp/.bak` 残留检查。
- 真实播放同时解压时播放优先限流，不引入卡死、ANR 或崩溃。

禁止对 `192.168.192.159:5555` 执行安装、停止、清数据或 SMB 写入。不得卸载应用或执行
`pm clear`；必须确认安装前后 SMB 根仍存在。ADB 自动操作不能替代密码、冲突、取消和视觉状态的
人工真机确认。

## 完成定义

只有代码审查、文档同步、自动门禁和 5556 真实 SMB 矩阵均通过，才能把
`V1.8-SMB-EXTRACT-1` 标为 Closed。缺少可丢弃的 SMB 归档夹具时只能标
`CODE_COMPLETE_HOST_PASS / NOT_RUN_EXTERNAL`，不得宣称功能完整交付。
