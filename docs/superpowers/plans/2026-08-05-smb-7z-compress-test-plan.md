# V1.9 SMB 原地 7z 压缩独立测试计划

**修订历史:**

- V1-V2 (2026-08-05): 建立压缩策略、清单、密码、7z writer、可恢复分卷事务、UI、5556 闭环、
  活动事务隔离、不可变 generation 日志、恢复身份校验和实际第 1000 卷
  拦截、handle fstat 和可执行的 4 GiB 边界测试。
- V3-V4 (2026-08-05): 增加可信 registry/HMAC、no-replace、SMB wire、IndexNumber/storageIdentity、
  同 handle mutation、精确代次、双介质崩溃窗、半写 temp、并发 registry、UI 和构建证据。
- V5-V6 (2026-08-05): 增加旧输出完整身份、同 handle no-replace backup、storageIdentity、逐级目录
  guard、路径 rebind 和真实大于 4 GiB SMB Copy/解压/SHA 设备闭环。
- V7-V8 (2026-08-05): 增加有界恢复解析、密码窗口防泄露、不可变入队目录身份和
  enqueue→queue-start 目录 rebind 的 Host/5556 门禁。
- V9-V10 (2026-08-05): 隔离测试 seam、纳入解压密码防泄露，并增加专用 qa build type 与
  QA/Candidate/ReleaseCheck 三工件构建、哈希、安装和证据顺序。
- V11 (2026-08-05): 增加 qa androidTest APK、5556 定向 instrumentation runner、build 目录
  QA Native 隔离和 Candidate 拒绝残留测试调用门禁。
- V12 (2026-08-05): 冻结具体 androidTest 场景、两阶段 kill/verifier、全工件/已安装 APK 哈希、
  QA 前后 Native 快照、签名/targetPackage 和配置保持五快照门禁。
- V13 (2026-08-05): 增加 universal APK 唯一选择、全部 Release 输出扫描，以及不触碰 5555 的 ADB
  argv 负向自测。
- V14 (2026-08-05): 增加 runner 汇总强校验、分段 timeout/finally，并拆分纯 QA 矩阵与最后一次
  QA→Candidate 跨工件恢复，消除重复安装和快照歧义。
- V15 (2026-08-05): 补齐目录 guard 的第二客户端动作映射、设备内 watchdog 和超时远端
  instrumentation 单次 fail-safe 收尾。
- V16 (2026-08-05): 记录 V1.9 压缩实现的 RED→GREEN→REFACTOR 结果、Host 10/10、全量 Gradle、
  QaSeam/Candidate/ReleaseCheck 三工件和 Native 三方哈希；真实 5556 SMB 矩阵因缺少安全夹具保持
  `BLOCKED`。
- V17 (2026-08-06): 重跑最终 Gradle、Host 和三种变体，更新三方 Native/APK 哈希；补充畸形恢复
  残余路径及失败结果不清理 registry 的 fail-closed 回归，5556 真实矩阵仍因安全夹具缺失保持
  `BLOCKED`。
- V18 (2026-08-06): 在最终 Candidate 上补采 5556 隔离目录无密码单卷压缩/解压 UI 证据；两条任务均
  显示“已完成/100%”。100 MiB 分卷尝试停留在入队前目录身份阶段，未进入任务队列；密码往返仅保留为
  旧 Candidate 证据，不绑定最终 Candidate，安全夹具缺失项继续 `BLOCKED`。
- V19 (2026-08-06): 共享安全复核补上恢复目录初始化失败即返回 `PROTOCOL` 的 fail-closed 契约；重新
  生成最终 Candidate/ReleaseCheck，并在最终 Candidate 上再次完成隔离目录单卷压缩/解压。
- V20 (2026-08-06): 继续在最终 Candidate 的 5556 隔离目录验证密码提交、源归档自覆盖和有效视频覆盖。
  密码提交未进入任务队列且未产生输出；源归档自覆盖被源/输出不相交策略拒绝；有效视频覆盖在
  `captureDirectoryIdentity → smbStat` 阶段等待后取消，保持 `BLOCKED/NOT_RUN`，新增状态快照并确认
  `SelfTest`、本地 Candidate 工件校验通过。
- V21 (2026-08-06): 追加只读 SMB 探针：隔离目录刷新和多次 `list_dir` 返回 `OK`，视频属性触发的
  `smb_stat` 只有开始日志且无完成/失败终态；不再把该外部 I/O 卡住误判为压缩代码通过或失败。
- V22 (2026-08-06): 继续 5556 探针时点击既有隔离 SMB 视频触发应用 ANR；系统 ANR 栈将主线程和多个
  `listDir`/`stat` 协程都定位到 `smb_add_root` 全局锁等待，未取得打开终态。进程被系统结束后仅以
  显式 `am start` 恢复到 Home/SMB 根；该结果使当前 Candidate 的播放并发和依赖目录身份的压缩设备项继续
  `BLOCKED/NOT_RUN`，不把恢复后的 UI 可见误写成 SMB 功能通过。
- V23 (2026-08-06): 针对 V22 的 ANR 增加根配置 `generation` 与会话换代回归，使 `smb_add_root` 不再持有
  `g_roots_mutex` 等待正在运行的 SMB 会话；旧会话不得被新配置复用。最终 Gradle 为 28 个 XML、163 tests、
  0 failure、0 error、0 skipped，Host 10/10，Candidate Native 三方为
  `7AFF3341534B6BB118C0816A0267C99D2D54CB2E89D2FAA4DC77C1362DE1D7D9`，Candidate universal APK 为
  `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6`。最终 Candidate 5556 点击既有隔离视频后
  打开 SMB 文件并命中 VAAPI，未出现本次新的 ANR；延时后回到浏览器，故不宣称完整播放或压缩并行 `DEVICE_PASS`。
  分卷、密码、覆盖、>4 GiB、断网/恢复、第二客户端、NO_SPACE 及 QA 注入仍按安全条件保持 `BLOCKED/NOT_RUN`。

> **执行要求:** 按 `docs/agent-workflow/PHASE-WORKFLOW.md` 的切片内环 ①→⑧ 执行。先制造可解释的
> RED，再做最小实现；不得弱化断言。完成后必须由非开发 Agent 对抗审核并运行全部门禁。

## 目标和状态边界

目标是在 SMB 当前目录创建单卷或最多 999 卷的 7z，支持 Copy、LZMA2、可选 AES-256 密码和
头部加密，并能由项目已有解压功能完成逐文件 SHA-256 闭环。

状态定义：

| 状态 | 必须满足 |
| --- | --- |
| `RED_CONFIRMED` | 新测试因缺少目标行为而失败，且现有基线仍绿 |
| `CODE_COMPLETE_HOST_PASS` | JVM、Host、NDK、APK、静态和既有解压回归全绿 |
| `DEVICE_PASS` | 5556 真实 SMB 单卷、分卷、密码、覆盖恢复和播放并行闭环通过 |
| `BLOCKED` | 缺少安全网络注入、第二客户端或授权夹具，明确保留未测项 |

Host/Fake、历史日志和小文件测试都不能替代 `DEVICE_PASS`。

## 开工前门禁

1. 只读确认根仓工作区，记录现有 WIP；禁止覆盖或混入浏览导航切片。
2. `SmbEntry`、`FileBrowserFragment`、`FileOperationManager` 等重叠文件只允许一个集成 Agent 修改。
3. 新跑全量单测和 Debug APK，记录 XML 数量、tests、failure、error、skipped 及 APK 哈希。
4. 新跑现有 Native Host 测试；超时只记 `UNKNOWN`，必须取得最终退出码。
5. 不执行 Git 暂存、提交或 push，除非用户另行明确授权。

审查时的定向基线为 11 XML、28 tests、0 failure、0 error、0 skipped；它不是实施时全量基线的替代。

## 测试文件清单

### 新增 JVM/Robolectric 测试

- `app/src/test/java/is/xyz/mpv/archive/ArchiveCompressionOptionsTest.kt`
- `app/src/test/java/is/xyz/mpv/archive/ArchiveCompressionManifestBuilderTest.kt`
- `app/src/test/java/is/xyz/mpv/archive/ArchiveCompressionPayloadTest.kt`
- `app/src/test/java/is/xyz/mpv/archive/ArchiveCompressionDialogTest.kt`
- `app/src/test/java/is/xyz/mpv/archive/ArchiveRecoveryRegistryTest.kt`
- `app/src/test/java/is/xyz/mpv/fileoperation/FileOperationManagerCompressTest.kt`
- `app/src/test/java/is/xyz/mpv/smb/SmbRepositoryCompressionTest.kt`
- `app/src/test/java/is/xyz/mpv/smb/SmbErrorCodeContractTest.kt`
- `app/src/test/java/is/xyz/mpv/archive/ArchiveNativeErrorCodeContractTest.kt`
- `app/src/test/java/is/xyz/mpv/archive/ArchiveTestSeamIsolationTest.kt`
- `app/src/test/java/is/xyz/mpv/browser/FileBrowserCompressWiringTest.kt`

### 新增 androidTest

- `app/src/androidTest/java/is/xyz/mpv/archive/ArchiveFaultInjectionInstrumentedTest.kt`
- `app/src/androidTest/java/is/xyz/mpv/archive/ArchiveRecoveryVerifierInstrumentedTest.kt`
- `app/src/androidTest/java/is/xyz/mpv/archive/CandidateSeamIsolationInstrumentedTest.kt`

使用 `androidTestImplementation` 引入 AndroidX Test runner/JUnit；测试 APK 的 applicationId 固定为
`is.xyz.mpv.test`，instrumentation targetPackage 固定为 `is.xyz.mpv`。不新增第二套 runner。

### 修改构建配置

- `app/build.gradle`：共享前置切片只改一次，TXT 切片复用，不重复改。

最小 DSL 目标固定为：

```groovy
android {
    defaultConfig {
        testApplicationId "is.xyz.mpv.test"
        testInstrumentationRunner "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        qa {
            initWith debug
            debuggable true
            signingConfig signingConfigs.debug
            matchingFallbacks = ['debug']
        }
    }
    testBuildType = "qa"
    sourceSets {
        qa.jniLibs.srcDir(layout.buildDirectory.dir("generated/archiveQaJniLibs/qa"))
    }
}

dependencies {
    androidTestImplementation 'junit:junit:4.13.2'
    androidTestImplementation 'androidx.test:runner:1.5.2'
    androidTestImplementation 'androidx.test:rules:1.5.0'
    androidTestImplementation 'androidx.test.ext:junit:1.1.5'
}
```

版本与现有 `androidx.test:core:1.5.0` / `ext:junit:1.1.5` 同代锁定，不用动态版本。构建接线测试必须
解析 Gradle model/variant tasks，证明存在 `assembleDefaultQa`、`assembleDefaultQaAndroidTest`，qa 无
applicationId suffix 且与 Debug 使用相同签名；只在测试源码中字符串匹配 DSL 不算通过。

### 修改现有测试

- `ArchivePasswordSecretTest.kt`
- `SevenZipSupplyChainContractTest.kt`
- `FileOperationTaskTest.kt`
- `TransferListAdapterTest.kt`
- `BrowserTransferRefreshPolicyTest.kt`
- `FileOperationServiceWiringTest.kt`
- `SmbPathPolicyTest.kt`

### 新增 Native Host 测试

- `app/src/test/cpp/archive_compress_test.cpp`
- `app/src/test/cpp/archive_volume_transaction_test.cpp`
- `app/src/test/cpp/archive_password_security_test.cpp`
- `app/src/test/cpp/smb_directory_handle_guard_test.cpp`
- `app/src/test/cpp/run_archive_host_tests.sh`
- `app/src/test/scripts/build_archive_variants.ps1`
- `app/src/test/scripts/run_archive_device_fault_matrix.ps1`

`run_archive_host_tests.sh` 是唯一受支持的 Host 入口。它必须把待测源码复制到 WSL 本地临时目录，
显式列出完整源码闭包，并统一启用：

```text
-std=c++11 -Wall -Wextra -Werror -pthread
-fsanitize=address,undefined -fno-omit-frame-pointer
ASAN_OPTIONS=detect_leaks=1
```

若完整 7-Zip 上游对象不兼容 sanitizer，runner 必须把“项目自有事务/缓冲测试”和“7-Zip 完整链接
往返测试”拆成两个目标；前者保留 sanitizer，后者保留 `-Werror`，不得整体关闭门禁。

## Task 1：共享安全前置 RED

### 1.1 稳定文件类型

在 Kotlin 和 Native 测试中先冻结：

- `REGULAR_FILE` 与 `DIRECTORY` 可进入压缩清单。
- `SYMLINK`、socket、device、未知类型在枚举和 Native 打开两层都被拒绝。
- 路径 stat 为普通文件但打开后的 handle `fstat` 为 LINK/OTHER 时拒绝，不能再次 stat 路径替代。
- 畸形 JSON 类型值、缺字段和“非目录即普通文件”的旧行为必须 RED。
- list 与 stat 发生类型变化时，任务不得创建最终归档。
- wire 数值固定为 OTHER=0、REGULAR=1、DIRECTORY=2、SYMLINK=3；未知数值按 OTHER 拒绝。
- 时间固定为 availability 加 1601 epoch 的 100 ns ticks，不在 Kotlin/JSON/JNI 间换算毫秒。
- storageIdentity 至少绑定规范 host、port、share、配置 root、volume serial 与根目录 IndexNumber；
  server GUID 仅在当前 libsmb2 公共 API 能可靠取得时加入，client GUID 绝不能替代。volume serial 或
  根目录 IndexNumber 缺失时恢复 fail closed；本切片不得修改独立 `github/libsmb2` 仓。
- 文件身份使用 availability 加 16 位小写 IndexNumber hex。非法 hex、0、SMB2 CREATE handle FileId
  和 JSON 数值型均拒绝。
- 真机共享必须验证 rename、close、reopen、断线重连后 IndexNumber 稳定；不支持或变化时 fail closed。

预期首轮 RED：`SmbEntry` 和 `ArchiveRemoteStat` 缺少稳定类型字段。

### 1.2 路径和名称

`ArchiveCompressionOptionsTest` 与路径策略测试覆盖：

- 自动补 `.7z`，大小写后缀规范化不产生双后缀。
- 拒绝 `/`、`\`、冒号、NUL、C0/C1 控制字符、`.`、`..`、尾点和尾空格。
- 255 UTF-8 字节接受、256 字节拒绝；完整路径 4095 接受、4096 拒绝。
- 归档 entry 1024 UTF-8 字节接受、1025 拒绝，远端 4095 上限不能替代 entry 上限。
- temp、backup、journal 名仅由固定前缀、短 token 和卷序号组成。
- token 含路径分隔符、控制字符或超过上限时拒绝。
- 配置根到目标 mutation 目录 64 层接受、65 层在远端写入前拒绝。
- `SmbDirectoryHandleGuardTest` 要求从配置根逐级打开每个目录，ShareAccess 允许 READ/WRITE 但不含
  DELETE；实际 handle 必须为 DIRECTORY、非 symlink/reparse，且 IndexNumber 与 storageIdentity/
  registry 一致。任一层失败时首个远端 marker 都不能创建。
- 浏览器确认时把 `storageIdentity + targetDirectory IndexNumber` 固化进不可变 selection snapshot 和
  execution payload；queue-start guard 只能比对，不能采纳当前路径的新 IndexNumber。确认后、任务
  取得队列前外部 rename 目录并在原路径重建时返回 `REMOTE_CHANGED`，基础 registry、marker、temp
  均不得创建，原目录和替换目录都不变。

### 1.3 密码安全回归

先对现有解压链路建立失败测试，再允许新压缩复用：

- 1024 个 UTF-16 code unit 接受，1025 拒绝。
- `toString`、task snapshot、通知、Bundle 和日志不含密码。
- 取消对话框、校验失败、JNI 返回、Native 异常和任务终态均调用清零。
- `password_to_bstr()` 清零原始持密 vector，而非复制品。
- JNI 释放数组前覆盖项目可控缓冲；清零后再次读取测试探针只见零。
- handler/BSTR 生命周期结束后销毁自有 secret；正确密码和错误密码解压回归保持全绿。
- 密码对话框显示前取得 `SecureWindowLease` 并设置 Activity `FLAG_SECURE`；缓冲清零且对话框消失后
  才释放。既有 secure flag 与嵌套 lease 不得被误清，普通非密码页面随后恢复原截图能力。
- 同一组测试必须驱动新增压缩与既有加密归档解压两个密码对话框的显示、明文切换、取消、错误密码、
  成功和 Activity 销毁路径；两者都必须先 secure、后清零、再释放，不能只接线新增入口。

预期首轮 RED：现有 `password_to_bstr()` 清零错误对象，JNI 临时数组释放前未覆盖。

## Task 2：压缩选项和源输出隔离 RED

`ArchiveCompressionOptionsTest` 覆盖：

- 单普通文件、单目录、多选的默认名称由注入时钟稳定生成。
- 选中 `movie.7z` 或 `movie.7z.001` 时默认 `movie-archive.7z`。
- 输出等于任一源文件时拒绝，用户勾选覆盖也不能绕过。
- 大小写变体 `Movie.7z`/`movie.7z` 和不同 Unicode 表示通过 storageIdentity + IndexNumber 判定；
  同一对象永远是源冲突，不能只靠字符串比较。
- 已存在输出的 IndexNumber 不可用且可能是源 alias 时直接拒绝覆盖，不能先备份再判断。
- 已存在单卷或任一分卷只允许 `REGULAR_FILE` 被覆盖；目录、非空目录、SYMLINK、reparse point、
  OTHER，以及路径 stat 为普通文件但 handle `fstat` 类型变化时，Kotlin/Native 均拒绝。最终既有对象
  逐字节不变，且不得留下未授权 temp、backup 或 marker。
- 输出位于任一选中目录内部时拒绝。
- Kotlin 请求校验和 Native 最终路径校验使用相同用例表。
- 纯媒体普通文件默认 Copy；目录、TXT、未知类型默认 LZMA2。
- Copy 和 LZMA2 只接受固定枚举，不接受任意 7-Zip 属性字符串。

分卷覆盖：

- 自定义 1 MiB 与 102400 MiB 接受，0、102401、负数、非数字和乘法溢出拒绝。
- 溢出安全的 `ceil(estimatedBytes / volumeBytes)`。
- 估算 999 卷接受，1000 卷拒绝，并返回最小允许 MiB。
- 最终编号 `.001`、`.999` 合法；`.000`、`.1000` 和跳号非法。
- 即使 UI 估算为 999 卷，7z 头或加密开销推动输出流请求第 1000 卷时，也必须在创建前返回数值
  `TOO_MANY_VOLUMES=19` 并完整清理。

预期首轮 RED：缺少 `ArchiveCompressionOptions`、源输出隔离和 999 卷限制。

## Task 3：队列内清单 RED

`ArchiveCompressionManifestBuilderTest` 使用 Fake SMB tree，覆盖：

- 单文件、空目录、嵌套目录、多选混合和 Unicode 名称。
- 清单按保留原 code point 的 UTF-8 安全相对路径确定性排序，与服务端返回顺序无关；重复键为
  `/` 规范化后的 UTF-8 字节精确值，并额外拒绝 ASCII 大小写折叠冲突。
- 重复规范路径、文件祖先冲突、跨根、跨当前目录和失效选择拒绝。
- 深度 64、条目 20000、entry 1024 UTF-8 字节、序列化 16 MiB 的精确边界与加一失败；20001 和
  旧提议的 100000 必须被拒绝。
- 所有大小累加和序列化长度使用溢出安全运算。
- 单条 512 GiB、总量 1 TiB 的边界与加一失败，与既有解压限制共享常量。
- 清单固化稳定类型、大小、高精度修改时间和可用 change time。
- 枚举开始前、目录 list 中、stat 中、排序前取消，均不调用 Native create。
- Activity 代次只约束入队前选择和对话框；任务入队后旋转、离开目录或 Activity 销毁，枚举与写出
  仍由 Service 继续，不能因 UI 代次失效而丢弃。
- COMPRESS 未取得统一串行队列执行权前，Fake repository 的 `list/stat` 调用次数为零。

预期首轮 RED：当前没有 `ArchiveCompressionManifestBuilder`，且 V1 的入队前枚举契约被新测试否定。

## Task 4：可恢复卷事务 RED

`archive_volume_transaction_test.cpp` 的 FakeRemoteOps 必须把状态落到真实临时目录，不能只保存在对象内存。

### 4.0 可信 registry 和 marker

`ArchiveRecoveryRegistryTest` 与 Host 共同覆盖：

- `SmbDirectoryHandleGuard` 必须在基础 registry 和首个远端 marker 前取得：从配置根到目标目录逐级
  持有 ShareAccess=READ|WRITE、拒绝 DELETE 的真实目录 handle，并在 handle 上验证 DIRECTORY、
  非 reparse 与 IndexNumber。新任务取得失败映射 `FILE_IN_USE`，恢复失败映射
  `RECOVERY_UNTRUSTED`，目录及 SMB 内容零 mutation。
- 在目录身份校验后到首 marker、temp create、每个 old→backup、每个 temp→final、恢复 delete/rename
  的同步点，第二 RemoteOps 客户端或 Host 子进程尝试 rename 当前目录或任一祖先并在原路径重建；
  rename 必须被 share-delete 拒绝。模拟断线后必须先重新取得并验证整条 chain，不能沿旧字符串路径继续。
- 本地 `noBackupFilesDir` registry 在远端首个 marker 前创建，事务完全清理后才删除。
- marker 为确定性长度前缀二进制；HMAC 覆盖 rootId、目录、token、epoch、generation、phase、映射
  和身份，本地 registry 记录授权的最高 generation 与 marker SHA。
- marker raw 上限 2 MiB、compression mapping 上限 999；registry raw 上限 2 MiB、token 上限 256。
  token 固定 32 个字符小写 hex，同目录对象只存 255 UTF-8 字节内 basename。边界检查在读取 payload 和
  按 count 分配前完成；registry 满时新任务以 `TOO_LARGE=14` 在远端写入前失败。
- 固定 header 的实际文件大小、payload length 和 HMAC length 必须以溢出安全加法精确相等；raw bytes
  使用有界分块流式 SHA/HMAC 并常量时间比较，通过后才解析 payload。
- 合法 999 mappings、256-token registry 和序列化大小不超过 2 MiB 的边界必须接受。
- 恶意/损坏磁盘输入中的 1000 mappings、257 entries、2 MiB+1、超长/负数/回绕 length、截断、
  尾随字节、未知 version/phase、generation 0、重复 token/generation/字段、重复或冲突 mapping、HMAC
  错误均返回 `RECOVERY_UNTRUSTED` 且 SMB 零 mutation；不能扫描或降级其他 generation。
- 已合法达到 256 token 或新增序列化后将超过 2 MiB 时，第 257 个新任务以 `TOO_LARGE=14` 在首个
  远端写入前失败；不能误拒合法边界，也不能把容量满误报为磁盘不可信。
- 远端 marker 写完并校验后，先原子更新本地授权，再允许 mutation。
- 未登记目录、未知 token、复制到另一 root/目录、旧 token 重放、字段篡改、HMAC 失败、本地 registry
  缺失/损坏均返回 `RECOVERY_UNTRUSTED=20`，SMB 目录逐项完全不变。
- service init 只遍历 registry 的精确目录；不能扫描 SMB 根寻找看似合法 journal。
- registry 绑定 storageIdentity 与目标目录 IndexNumber；rootId 复用、share/端点变化、卷或目录替换
  均 fail closed。
- 进程内 mutex 与独立 `recovery-registry.lock` 跨进程锁共同串行；`.lock` 在安装生命周期内不被
  atomic replace 或删除，禁止锁 registry inode。HMAC key 首次创建也必须持有该锁。
- 锁覆盖 fresh read/merge、temp fsync、registry atomic replace 和 parent-directory fsync；两个真实
  进程在 replace barrier 并发注册/授权/删除不得丢 token。分别在持锁进程 replace 前、replace 后
  `kill -9`，新进程恢复后 registry 必须是完整旧版本或完整新版本，不能只用线程模拟。
- 恢复、TXT 与压缩共享目录事务协调器，registry 锁内不得执行 SMB I/O。

### 4.1 正常状态机

- 首个 temp 前发布带 session epoch、generation、长度和 SHA-256 的不可变 `WRITING` marker。
- temp 名固定为 `.<token>.tmp.7z` 或 `.<token>.tmp.7z.NNN`。每个路径先获授权再 exclusive create；
  取得 IndexNumber 并授权新 generation 前不得写数据。
- 每卷关闭后才记录 `complete=true`、IndexNumber、大小、mtime 和 SHA；半写或缺身份卷永不在恢复时
  按路径删除，只报告 residual。
- 全部 temp 关闭且既有 reader inspect 通过后，取得并持续持有所有 `hadOriginal` 的
  READ+DELETE、ShareAccess=READ handle；实际类型必须为 REGULAR_FILE。把每个旧目标的
  storageIdentity、IndexNumber、type、size、mtime、SHA 与所有 temp 身份写入并授权 PREPARED，之后
  才允许修改旧目标。
- 旧目标全部转 backup 后，尾卷先发布，`.001` 最后发布。
- 全部 final 发布后发布 `COMMITTED` generation。
- COMMITTED 后 backup 删除失败返回 `committed=true` 和精确 `residualPaths`。
- 单卷和多卷使用同一状态语义。
- 每个卷记录 `hadOriginal`、新卷实际大小和写出时增量 SHA-256。
- 每个 temp 在发布前记录 IndexNumber；所有 final 发布使用同一已校验 handle 的
  `FILE_RENAME_INFORMATION ReplaceIfExists=false`。
- 每个 `old -> backup` 也必须通过上述持续持有的同一已校验 handle 执行
  `FILE_RENAME_INFORMATION ReplaceIfExists=false`；backup 路径被预先占用或校验后并发抢占时不覆盖，
  进入 PREPARED 恢复。
- 只接受 registry 精确授权 generation/hash/HMAC；该 marker 缺失或损坏返回
  `RECOVERY_UNTRUSTED=20` 且零 mutation。只忽略高于授权的 pending，绝不回退旧 generation。

### 4.2 故障注入矩阵

对每个第 N 次调用注入 AUTH、PERMISSION、TIMEOUT、NETWORK、NO_SPACE 或 PROTOCOL：

- journal create、rewrite、close、rename。
- temp open、short write、zero write、close。
- `old -> backup` 的每一个位置。
- old 为目录、非空目录、symlink、OTHER，以及 preflight 后、handle open 前类型变化。
- PREPARED 编码缺少任一 hadOriginal 的 storageIdentity、IndexNumber、type、size、mtime 或 SHA。
- backup 路径预先存在，以及 PREPARED 授权后、对应 old 同 handle rename 前由外部抢占。
- `temp -> final` 的每一个位置。
- backup、temp、journal unlink。
- 新卷数少于旧卷数、多于旧卷数、从分卷改为单卷、从单卷改为分卷。
- 覆盖未确认时存在任意族成员。
- 取消发生在 WRITING、PREPARED 前、PREPARED 后和 COMMITTED 后。
- `.pending` 撕裂写、两个 generation 并存、最高 generation 校验失败和所有 marker 无效。
- 当前 session 的活动 token 在 WRITING、PREPARED、COMMITTED 时触发目录刷新和重复恢复。
- 进程退出后，外部客户端在 final 路径重建文件或篡改已发布 final。
- 每一个 `old -> backup` 和 `temp -> final` 同步点由外部客户端新建 final。
- 发布后外部客户端用同大小、同内容的新 IndexNumber 对象替换 final。
- 身份校验完成到 delete/rename 之间尝试外部替换；必须因拒绝 share-delete 失败或保留外部对象。
- temp 创建后身份尚未授权即 kill，并由外部替换同路径；恢复不得删除。
- backup 保持同 IndexNumber 但内容/mtime 改变；恢复不得 rename 或删除。

断言：

- PREPARED 前失败不修改旧目标。
- 非普通输出冲突只允许清理身份完整且已授权的本任务 temp；既有目录、链接和其他对象逐字节不变。
- PREPARED 状态恢复后旧卷集合逐字节完整，新卷不可见。
- COMMITTED 状态恢复后新卷集合完整，旧 backup 只作为精确残留清理。
- 同 session 活动 token 的所有文件保持不变；恢复必须经统一队列串行，不能与任务并发。
- PREPARED 删除 final 前校验大小和 SHA；身份不匹配时保留外部 final 与 backup，返回冲突残留。
- 自动 mutation 必须在同一 READ+DELETE、ShareAccess=READ handle 上完成 IndexNumber/fstat/SHA 校验与
  SetDisposition/Delete 或 no-replace rename；禁止验证后按路径操作，身份不可用时 fail closed。
- `renameNoReplace` 遇到外部 final 返回冲突，不覆盖；backup 作为精确 residual 保留。
- `old -> backup` 也必须 no-replace；backup 占位冲突不得覆盖外部对象，已移动旧卷按 PREPARED 的
  完整旧身份恢复，无法证明时全部保留并报告 residual。
- 残留列表不得包含其他 token、其他目录或通配模式。
- 恢复日志含越权根、非法 token、重复路径或映射冲突时只报告，不删除。

### 4.3 进程死亡

Host runner 通过父子进程同步点，在以下每一步 `kill -9` 子进程，再启动独立恢复进程：

1. 本地基础登记后、远端 marker 前。
2. marker 写闭后、本地 generation 未授权。
3. registry 已授权、mutation 尚未开始。
4. temp 创建后、身份 generation 未授权，以及部分写入时。
5. PREPARED 后与任一旧卷转 backup 后。
6. 任一尾卷发布后，以及 `.001` 发布后但 COMMITTED 前。
7. COMMITTED 后、backup 清理前。
8. 远端清理完成、本地 registry 条目移除前。
9. 授权 marker 损坏、高于授权的 `.pending` 以及新旧 generation 同时存在时。

每个场景均校验目录精确清单和所有保留文件 SHA-256。不得用对象析构模拟进程死亡。

### 4.4 故障注入 seam 隔离

`ArchiveTestSeamIsolationTest`、merged-manifest 检查和 Native symbol 扫描共同断言：

- seam 代码/依赖只来自专用 debuggable `src/qa`、`src/androidTest`、Host test 与
  `qaImplementation`/`androidTestImplementation`；qa 与 Debug 使用相同 applicationId/签名，但不能
  作为候选。Android DSL 显式设置 `testBuildType = "qa"`、测试 applicationId 和
  `AndroidJUnitRunner`；Native 仅在显式 `NASPLAYER_TEST_SEAMS=1` 的 qa 构建中存在，普通
  Debug/Release 不定义。
- QA `libplayer.so` 只生成到 `app/build/generated/archiveQaJniLibs/qa/x86_64/` 并由 qa source set
  引用，禁止写入 `src/qa/jniLibs`。每次 QA 构建前只清空经解析确认位于 `app/build/` 的精确生成
  目录；构建后严格只允许 `qa/x86_64/libplayer.so`。QaSeam 前后枚举仓库全部非 `build/` `.so` 的
  规范路径与 SHA-256 并要求快照完全相同，必须能发现对已有 `app/src/main/jniLibs` 的误覆写；本轮精确
  WSL 临时目录由 runner 的 `finally` 清理。
- 设备调用同时检查 `BuildConfig.DEBUG`、非导出进程内入口和 instrumentation 随机 capability；只
  接受当前授权 token、目录身份、预定义 phase/故障枚举，拒绝路径、marker bytes、key、密码和通用
  mutation 参数。capability 不落盘、不写日志，任务/进程/instrumentation 结束即失效。
- manifest 不得出现测试 Service/Receiver/Provider/Activity、intent action、socket、shell property 或
  持久开关。伪造/过期 capability、其他 token/目录和 release 调用均无副作用。
- 解析 QA app/test manifest 与签名证书：test applicationId=`is.xyz.mpv.test`、
  targetPackage=`is.xyz.mpv`、runner 为 AndroidJUnitRunner，app/test 证书 SHA-256 相同；Candidate 证书
  也必须相同。只比较源码字符串不构成门禁。
- seam-free Debug/Release NDK 与 `assembleDefaultRelease` 后扫描 DEX、merged manifest、字符串和
  Native dynamic/static symbols，测试类、JNI symbol、宏字符串、intent action 必须零命中。含 seam
  QA APK 只用于授权隔离目录，不得作为发布包或提交产物。

预期首轮 RED：缺少 `ArchiveVolumeSetTransaction`、持久日志、恢复入口和 seam release-absence 门禁。

## Task 5：7z writer 与 SMB 源一致性 RED

`archive_compress_test.cpp` 使用随机访问 Fake SMB 和仓内 7-Zip reader 做往返：

- Copy 单文件、LZMA2 嵌套目录、空文件、空目录和 Unicode 的小型真实 7z 往返。
- 非物化 Fake coder/sink 单独验证 64 位偏移、计数累加以及 4 GiB 前一字节、整边界和后一字节；
  Host 不实际读写 4 GiB 数据，真实大文件留给 5556 隔离媒体。
- AES-256 加密且头部加密：无密码不能列出文件名，错误密码稳定失败，正确密码 SHA 相同。
- 分卷边界前 1 字节、整边界、后 1 字节，以及至少 3 卷往返。
- `.001` 到 `.999` 编号，不生成 `.1000`。
- 构造源估算为 999 卷但头部推动到第 1000 卷的 writer，用例必须返回
  `TOO_MANY_VOLUMES=19` 且无 final。
- 打开前类型变化、读取中缩短、提前 EOF、读取后大小/mtime/type 变化均不发布 final。
- short read 必须循环；zero read 在未到 EOF 时为协议错误。
- 进度只累计源读取字节，单调且不超过总量；目录不虚增数据字节。
- 两个 token 并存时进度互不重置、取消互不串扰。
- 播放活跃回调每个 256 KiB 分块最多触发一次让步；不在阻塞 I/O 中承诺瞬时取消。
- LZMA2 属性固定 `mt=1`、`md=16m`、`solid=off`、预算不超过 128 MiB；Copy 不启用编码器。
- 多文件 inspect 的每个普通条目都必须得到可验证 packed size，不能用 solid 块的零 packed size 绕过
  或误触既有膨胀比门禁。
- temp 关闭后使用既有 reader 按同一密码 inspect；创建端必须复用解压的 20000 条、1024 字节路径、
  512 GiB 单条、1 TiB 总量和 1000 倍膨胀限制。
- 单卷 `.<token>.tmp.7z` 与加密多卷 `.<token>.tmp.7z.001` 族均在 PREPARED 前由 reader 成功识别；
  错误密码失败、正确密码 inspect 后才允许提交。
- 构造 LZMA2 高压缩比超过 1000 的小型数据，必须在 PREPARED 前失败并建议 Copy；恰好 1000 倍
  与加一、20000/20001 条、1024/1025 路径均做创建→既有解压契约测试。

供应链测试解析 `Android.sources.mk` 展开后的最终集合，断言：

- 7z update writer、Copy encoder、LZMA2 encoder 和必需 crypto 在明确 allowlist。
- ZIP/RAR writer、CLI、GUI、DLL、SFX 和预编译未知对象不存在。
- 运行时只有 7z handler 报告 `kUpdate=true`；ZIP/RAR 保持只读。
- 固定 7-Zip 版本、许可证、NOTICE 和来源哈希不漂移。

预期首轮 RED：缺少 `ArchiveCompressRequest`、`Archive7zipBridge::compress`，当前 writer 源码被排除。

## Task 6：Repository、队列和终态 RED

### `SmbRepositoryCompressionTest`

- 非法 root、路径、类型、清单字段和超过 16 MiB payload 在 JNI 前拒绝。
- JNI 仍执行独立双层校验。
- 结构化结果保留 `code`、`committed`、`residualPaths` 和 token progress。
- `UnsatisfiedLinkError`、JNI 异常和畸形结果映射为稳定错误，不崩溃。
- AUTH、PERMISSION、TIMEOUT、NETWORK 不被统一压成 NETWORK。
- Native/Kotlin 明确断言设计表中的 0 至 20、99 数值一致；`ENOSPC/EDQUOT`、disk full 和 quota
  exceeded 映射 `NO_SPACE=13`，禁止只比较枚举名称。
- `RECOVERY_UNTRUSTED=20` 与 rc/errno/NT status 原值保留；未知 wire 类型不能映射为普通文件。
- 归档专属 100 至 107 显式映射；禁止使用 `ArchiveErrorCode.ordinal`，既有解压结果保持兼容。
- JNI 返回、异常和取消路径均关闭 password payload。

### `FileOperationManagerCompressTest`

- COMPRESS、COPY、MOVE、EXTRACT 共用单串行队列。
- 枚举也位于 COMPRESS 运行窗口，不在入队前占用 SMB。
- 启动前取消不进入 Native；运行中取消进入“正在取消”。
- 阻塞分块返回后停止；PREPARED 后等待提交或恢复终态。
- token 进度单调显示总字节、当前条目、速度和完成数。
- 未提交失败、成功、取消、提交后残留警告四类 UI 终态不混淆。
- 所有终态关闭 payload；普通 task、持久状态和通知均无 secret。
- 成功或 committed-warning 只刷新输出目录，失败不伪造新文件。

预期首轮 RED：`FileOperationType` 尚无 COMPRESS，Manager 尚无 token-bound 压缩执行器。

## Task 7：浏览器和对话框 RED

### 浏览器接线

- 文件和目录长按显示“压缩为 7z”；选择模式同目录多选显示工具栏入口。
- 空选择禁用；选择模式点击 `.txt` 仍切换选择，不触发文本切片。
- 切换目录、刷新代次或根切换使旧选择无效。
- 对话框输出父目录不可编辑，固定为当前 SMB 目录。
- Activity/Fragment 销毁后迟到回调不显示对话框、不入队。
- 已经入队后销毁 Activity 不取消任务；重新进入目录从 Service 状态恢复进度 UI。

### 对话框行为

- 非法名称、源输出冲突、1000 卷、密码不一致均不能提交。
- 密码临时显示切换不生成 String，输入框禁用 autofill。
- `ArchiveCompressionDialogTest` 验证密码对话框显示前持有 `SecureWindowLease`；所有退出路径清零后
  释放，预先存在或嵌套的 secure flag 仍保留，普通页面不被永久置为 secure。
- 关闭、返回、取消、提交失败和成功入队后都清空两个密码框。
- 覆盖确认列出精确冲突族；源冲突永不出现覆盖按钮。
- 任务运行与取消 UI 显示当前条目、进度和“正在取消”。
- `committed=true` 清理失败显示“已完成，有残留”，不得显示“压缩失败”。

Robolectric/静态接线测试不能替代 5556 密码键盘、布局和可访问性验收。

### UI 原型与逐屏门禁

- 冻结参考 `docs/design/ui-prototype-v3.html` 的屏③浏览器普通态、屏④选择态、屏⑤长按菜单和
  屏㉚冲突语义；新增入口不得破坏原路径栏、全选、底部工具栏或返回行为。
- 使用 V3.5 `AppTheme.Browser`，保持 `ui_acc=#185FA5`、`ui_acc2=#85B7EB`；禁止修改播放器或
  Preference 主题来迁就新对话框。
- 5556 必须保存以下真实截图：普通浏览器、单选/多选工具栏、文件/目录长按菜单、非法卷数、源输出
  冲突、普通覆盖确认、运行进度、“正在取消”、committed 残留警告、恢复冲突。压缩对话框因
  `FLAG_SECURE` 不保存可见内容截图，改为 Robolectric 布局证据、人工逐项观察和 secure-block 结果。
- 选择工具栏另取横屏截图；压缩对话框横屏只做人工观察，检查标题、路径、输入框、密码显示按钮和
  操作按钮不裁切、不重叠，不保存包含该 secure window 的设备截图/XML。真实密码键盘与视觉可读性
  由人工验收。

## RED 执行命令

在 `github/mpv-android`：

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'

.\gradlew.bat :app:testDefaultDebugUnitTest `
  --tests 'is.xyz.mpv.archive.ArchiveCompressionOptionsTest' `
  --tests 'is.xyz.mpv.archive.ArchiveCompressionManifestBuilderTest' `
  --tests 'is.xyz.mpv.archive.ArchiveCompressionPayloadTest' `
  --tests 'is.xyz.mpv.archive.ArchiveCompressionDialogTest' `
  --tests 'is.xyz.mpv.archive.ArchivePasswordSecretTest' `
  --tests 'is.xyz.mpv.archive.ArchiveRecoveryRegistryTest' `
  --tests 'is.xyz.mpv.archive.ArchiveTestSeamIsolationTest' `
  --tests 'is.xyz.mpv.archive.ArchiveNativeErrorCodeContractTest' `
  --tests 'is.xyz.mpv.fileoperation.FileOperationManagerCompressTest' `
  --tests 'is.xyz.mpv.smb.SmbRepositoryCompressionTest' `
  --tests 'is.xyz.mpv.smb.SmbErrorCodeContractTest' `
  --tests 'is.xyz.mpv.browser.FileBrowserCompressWiringTest' `
  --tests 'is.xyz.mpv.archive.SevenZipSupplyChainContractTest' `
  --rerun-tasks
```

保存完整 RED 输出，必须包含预期缺失能力；若失败来自共享构建产物、环境或旧测试，先按调试流程
定位，不能把环境失败当作 RED。

## GREEN 与全量门禁

定向 GREEN 后执行：

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --rerun-tasks
if ($LASTEXITCODE -ne 0) { throw '全量 Gradle 单测失败' }
```

Native Host：

```powershell
wsl.exe -d Ubuntu -- bash -lc `
  'cd /mnt/e/Qin/ai/redroid_player/github/mpv-android && bash app/src/test/cpp/run_archive_host_tests.sh'
if ($LASTEXITCODE -ne 0) { throw 'Native Host runner 失败' }
```

`Candidate` 模式内部至少按以下 NDK→复制→assemble→三方哈希顺序实现：

```powershell
$nativeBuildOutput = (@'
set -euo pipefail
workdir=$(mktemp -d /home/huang/build/v19-compress-native.XXXXXX)
cp -a /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/. "$workdir"/
export PREFIX_X64=/home/huang/build/prefix-x86_64
/home/huang/build/android-ndk-r29/ndk-build -C "$workdir" -B \
  TARGET_ARCH_ABI=x86_64 \
  NDK_PROJECT_PATH="$workdir" \
  APP_BUILD_SCRIPT="$workdir/Android.mk" \
  NDK_APPLICATION_MK="$workdir/Application.mk" \
  PREFIX_X64="$PREFIX_X64"
native_hash=$(sha256sum "$workdir/libs/x86_64/libplayer.so" | awk '{print toupper($1)}')
cp "$workdir/libs/x86_64/libplayer.so" \
  /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so
printf 'WSL_NATIVE_SHA256=%s\n' "$native_hash"
'@ -replace "`r","") | wsl.exe -d Ubuntu -- bash -s
if ($LASTEXITCODE -ne 0) { throw 'NDK 构建或 Native 复制失败' }
$nativeBuildOutput | ForEach-Object { Write-Output $_ }

$wslHash = $null
foreach ($line in $nativeBuildOutput) {
    if ($line -match '^WSL_NATIVE_SHA256=([0-9A-F]{64})$') {
        if ($null -ne $wslHash) { throw 'WSL Native 哈希 sentinel 重复' }
        $wslHash = $Matches[1]
    }
}
if ($null -eq $wslHash) { throw '缺少 WSL Native 哈希 sentinel' }

& .\gradlew.bat :app:assembleDefaultDebug --rerun-tasks
if ($LASTEXITCODE -ne 0) { throw 'Gradle assemble 失败' }

$native = 'app/src/main/jniLibs/x86_64/libplayer.so'
$apk = 'app/build/outputs/apk/default/debug/app-default-universal-debug.apk'
if (-not (Test-Path -LiteralPath $native)) { throw '缺少 jniLibs Native 产物' }
if (-not (Test-Path -LiteralPath $apk)) { throw '缺少 Debug APK' }
$windowsHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $native).Hash
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $apk))
try {
    $entry = $zip.GetEntry('lib/x86_64/libplayer.so')
    if ($null -eq $entry) { throw 'APK 缺少 x86_64/libplayer.so' }
    $stream = $entry.Open()
    try {
        $sha = [System.Security.Cryptography.SHA256]::Create()
        $apkHash = [Convert]::ToHexString($sha.ComputeHash($stream))
    } finally {
        $stream.Dispose()
    }
} finally {
    $zip.Dispose()
}
if ($wslHash -ne $windowsHash -or $windowsHash -ne $apkHash) {
    throw 'WSL、jniLibs 与 APK 内嵌 Native 三方哈希不一致'
}
"WSL_NATIVE_SHA256=$wslHash"
"WINDOWS_NATIVE_SHA256=$windowsHash"
"APK_NATIVE_SHA256=$apkHash"
```

以上命令必须由同一 PowerShell 7 会话完整执行；WSL/NDK、复制、Gradle、产物缺失、sentinel 缺失或
三方 SHA-256 任一失败都会抛错并停止，禁止继续使用旧 jniLibs 或旧 APK。

最终不得手工复用上述片段拼接 QA 包；统一运行仓内脚本生成三个独立 manifest：

```powershell
$builder = 'app/src/test/scripts/build_archive_variants.ps1'
function Get-NonBuildNativeSnapshot {
    $root = (Resolve-Path -LiteralPath '.').Path
    @(Get-ChildItem -LiteralPath $root -Recurse -File -Filter '*.so' |
        Where-Object { $_.FullName -notmatch '[\\/]build[\\/]' } |
        Sort-Object FullName | ForEach-Object {
            [pscustomobject]@{
                path = $_.FullName.Substring($root.Length + 1).Replace('\\', '/')
                sha256 = (Get-FileHash -Algorithm SHA256 -LiteralPath $_.FullName).Hash
            }
        })
}

$nativeBeforeQa = Get-NonBuildNativeSnapshot | ConvertTo-Json -Compress
& pwsh -NoProfile -File $builder -Mode QaSeam
if ($LASTEXITCODE -ne 0) { throw '归档构建模式失败: QaSeam' }
$nativeAfterQa = Get-NonBuildNativeSnapshot | ConvertTo-Json -Compress
if ($nativeBeforeQa -cne $nativeAfterQa) { throw 'QaSeam 修改了非 build Native 二进制' }
$generated = @(Get-ChildItem 'app/build/generated/archiveQaJniLibs/qa' -Recurse -File)
$expectedGenerated = (Resolve-Path `
  'app/build/generated/archiveQaJniLibs/qa/x86_64/libplayer.so').Path
if ($generated.Count -ne 1 -or $generated[0].FullName -cne $expectedGenerated) {
    throw 'QA Native 生成目录超出精确白名单'
}

foreach ($mode in @('Candidate', 'ReleaseCheck')) {
    & pwsh -NoProfile -File $builder -Mode $mode
    if ($LASTEXITCODE -ne 0) { throw "归档构建模式失败: $mode" }
}

$qa = Get-Content -Raw 'app/build/archive-variants/qa-seam/manifest.json' | ConvertFrom-Json
$candidate = Get-Content -Raw 'app/build/archive-variants/candidate/manifest.json' | ConvertFrom-Json
$release = Get-Content -Raw 'app/build/archive-variants/release-check/manifest.json' | ConvertFrom-Json
if ($qa.mode -ne 'QaSeam' -or -not $qa.seamPresent) { throw 'QA seam manifest 非法' }
if ($qa.testRunner -ne 'is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner') {
    throw 'QA test runner 非法'
}
if ($qa.testApplicationId -ne 'is.xyz.mpv.test' -or $qa.targetPackage -ne 'is.xyz.mpv') {
    throw 'QA test applicationId/targetPackage 非法'
}
foreach ($item in @($qa, $candidate)) {
    if ($item.apkOutputType -ne 'UNIVERSAL' -or @($item.apkFilters).Count -ne 0) {
        throw "设备 APK 不是唯一 universal 输出: $($item.mode)"
    }
}
if ($qa.appSigningCertSha256 -ne $qa.testSigningCertSha256 -or
    $qa.appSigningCertSha256 -ne $candidate.appSigningCertSha256) {
    throw 'QA app/test 或 Candidate 签名不一致'
}
foreach ($path in @($qa.apkPath, $qa.testApkPath)) {
    if (-not (Test-Path -LiteralPath $path)) { throw "缺少 QA APK: $path" }
}
if ((Get-FileHash -Algorithm SHA256 $qa.testApkPath).Hash -ne $qa.testApkSha256) {
    throw 'QA androidTest APK 哈希不一致'
}
if ($candidate.mode -ne 'Candidate' -or $candidate.seamPresent) { throw 'Candidate 含 seam' }
if ($release.mode -ne 'ReleaseCheck' -or $release.seamPresent) { throw 'Release 含 seam' }
foreach ($item in @($qa, $candidate, $release)) {
    if (-not (Test-Path -LiteralPath $item.apkPath)) { throw "缺少 APK: $($item.mode)" }
    if ((Get-FileHash -Algorithm SHA256 $item.apkPath).Hash -ne $item.apkSha256) {
        throw "APK manifest 后发生漂移: $($item.mode)"
    }
    if ($item.wslNativeSha256 -ne $item.jniLibsNativeSha256 -or
        $item.jniLibsNativeSha256 -ne $item.apkNativeSha256) {
        throw "三方 Native 哈希不一致: $($item.mode)"
    }
}
$releaseOutputs = @($release.apkOutputs)
if ($releaseOutputs.Count -eq 0 -or
    @($releaseOutputs | Where-Object { $_.outputType -eq 'UNIVERSAL' }).Count -ne 1) {
    throw 'Release 输出清单或 universal 身份非法'
}
foreach ($output in $releaseOutputs) {
    if ((Get-FileHash -Algorithm SHA256 $output.apkPath).Hash -ne $output.apkSha256 -or
        $output.seamPresent) {
        throw "Release APK 未全量哈希/扫描: $($output.apkPath)"
    }
}
```

脚本契约：Android DSL 显式设置 `testBuildType = "qa"`、
`testApplicationId = "is.xyz.mpv.test"` 和 `AndroidJUnitRunner`。`QaSeam` 使用
`NASPLAYER_TEST_SEAMS=1`、只生成到 `app/build/generated/archiveQaJniLibs/qa/x86_64/`，并执行
`assembleDefaultQa assembleDefaultQaAndroidTest`；manifest 记录 app/test APK 路径与哈希、签名证书、
test applicationId、targetPackage、runner、`UNIVERSAL` output type 和空 ABI filters；通过 Gradle output
metadata 精确选择，禁止按文件名模糊匹配或目录首项取包。
`Candidate` 全新无宏 NDK、复制到普通 jniLibs 并执行 `assembleDefaultDebug`；
`ReleaseCheck` 复用已核验无 seam Native 执行 `assembleDefaultRelease` 和 DEX/manifest/string/symbol
零命中扫描。每个模式都必须检查 WSL/Gradle 退出码、唯一 hash sentinel、APK 本体哈希、产物存在及
三方 Native 哈希。QaSeam 的 `finally` 删除本轮精确 WSL 临时目录，检查源码树无 QA `.so` 残留，且
QA 前后全部非 `build/` `.so` 路径/哈希完全相同。禁止使用会枚举并安装到所有在线设备的
`connectedAndroidTest`。ReleaseCheck manifest 必须列出本次构建产生的全部 split/universal APK，逐一
执行 APK 哈希和 DEX/manifest/string/Native seam 零命中扫描。

静态门禁：

- Markdownlint 和 `git diff --check`。
- 解析后的 7-Zip writer allowlist。
- 敏感信息扫描：凭据、密码、归档文件名明文不进入日志夹具。
- CodeGraph 存在时执行 sync，并检查新增 JNI/Kotlin 调用链。
- 独立 Agent 对需求、代码、交叉调用、回归、文档和 UI 六维审核。

所有自动化必须 0 failure、0 error；skipped 必须逐项解释，不能无条件接受。

## 5556 真实 SMB 闭环

### 安全边界

- 仅使用 `192.168.192.159:5556` 和通用 APK `install -r`。
- 禁止连接或操作 5555，禁止卸载、`pm clear`、清理或重建 SMB 配置。
- 先由用户确认一个可丢弃 SMB 目录，例如 `v19_qa_YYYYMMDD_HHmmss/compress/`。
- 不直接压缩唯一原始媒体；先在隔离目录准备源副本。
- 清理前逐条验证路径仍位于本轮目录，禁止通配删除 `.tmp/.bak/.journal`。
- 暂停/故障仅由同签名 instrumentation 通过当前 session capability 调用非导出 qa seam；普通
  ADB/Intent、过期 capability、其他 token/目录必须被拒且零副作用。含 seam QA APK 不作为候选/发布包。
- 所有 ADB 命令显式带 `-s 192.168.192.159:5556`。基线、QA 双 APK 安装后、QA 注入结束、Candidate
  安装后和 Candidate 最终验收后共五个状态快照必须程序化比较一致，证明未 uninstall、`pm clear` 或
  重配；禁止只打印 `dumpsys`/`run-as` 输出。

```powershell
$serial = '192.168.192.159:5556'
$qa = Get-Content -Raw 'app/build/archive-variants/qa-seam/manifest.json' | ConvertFrom-Json
$candidate = Get-Content -Raw 'app/build/archive-variants/candidate/manifest.json' | ConvertFrom-Json
$deviceRunner = 'app/src/test/scripts/run_archive_device_fault_matrix.ps1'
$stateDir = 'app/build/device-evidence/compress-state'

if ($serial -ne '192.168.192.159:5556') { throw '只允许测试 5556' }

& pwsh -NoProfile -File $deviceRunner -SelfTest
if ($LASTEXITCODE -ne 0) { throw '设备 runner 自测失败' }
& pwsh -NoProfile -File $deviceRunner -Action VerifyLocalArtifacts -Serial $serial
if ($LASTEXITCODE -ne 0) { throw '安装前工件哈希/签名/manifest 漂移' }
& pwsh -NoProfile -File $deviceRunner -Action CaptureState -Serial $serial `
  -Label baseline -OutputDirectory $stateDir
if ($LASTEXITCODE -ne 0) { throw '基线状态快照失败' }
& pwsh -NoProfile -File $deviceRunner -Action InstallQa -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'QA app/test 安装或设备 APK 哈希绑定失败' }
& pwsh -NoProfile -File $deviceRunner -Action CaptureAndCompareState -Serial $serial `
  -Label qa_installed -Baseline "$stateDir/baseline.json" -OutputDirectory $stateDir
if ($LASTEXITCODE -ne 0) { throw 'QA 安装后状态变化' }
& pwsh -NoProfile -File $deviceRunner -Action RunQaOnly -Suite Compression -Serial $serial
if ($LASTEXITCODE -ne 0) { throw '5556 QA 两阶段故障矩阵失败' }
& pwsh -NoProfile -File $deviceRunner -Action PrepareCrossArtifact -Suite Compression -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'QA 跨工件 PREPARED 注入失败' }
& pwsh -NoProfile -File $deviceRunner -Action CaptureAndCompareState -Serial $serial `
  -Label qa_injection_done -Baseline "$stateDir/baseline.json" -OutputDirectory $stateDir
if ($LASTEXITCODE -ne 0) { throw 'QA 注入后状态变化' }
& pwsh -NoProfile -File $deviceRunner -Action InstallCandidate -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'Candidate 安装或设备 APK 哈希绑定失败' }
& pwsh -NoProfile -File $deviceRunner -Action CaptureAndCompareState -Serial $serial `
  -Label candidate_installed -Baseline "$stateDir/baseline.json" -OutputDirectory $stateDir
if ($LASTEXITCODE -ne 0) { throw 'Candidate 安装后状态变化' }
& pwsh -NoProfile -File $deviceRunner -Action VerifyCrossArtifact -Suite Compression -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'Candidate 跨工件恢复验证失败' }
& pwsh -NoProfile -File $deviceRunner -Action VerifyCandidateIsolation -Suite Compression -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'Candidate seam 隔离验证失败' }
```

`-SelfTest` 使用注入命令记录器，不调用真实 ADB。它必须证明 `-Serial 192.168.192.159:5555`、空序列号
和任意其他序列号在首条 ADB 前失败；合法 QA/Candidate/快照/kill/verifier 场景的每条记录 argv 都含
精确 `-s 192.168.192.159:5556`，且零 `adb devices`、零环境默认设备、零 `connectedAndroidTest`。

`VerifyLocalArtifacts` 在每次安装前重算 QA app/test、Candidate 和 ReleaseCheck APK SHA-256，并核对
test applicationId、targetPackage、runner 与签名。`InstallQa`/`InstallCandidate` 内部只使用显式 5556
的 `install -r` 或 `install -r -t`；安装后以 `pm path` 取得 app/test 唯一 base APK，拉取到
`app/build/device-evidence/` 并重算哈希，与对应 manifest 比较。任何命令非零、路径不唯一或哈希漂移
立即失败。ReleaseCheck 只核本地 manifest，不安装。

`CaptureState` 必须检查 `dumpsys package` 退出码并解析唯一 `firstInstallTime`；`run-as` 成功时解析唯一
64 位十六进制配置 SHA，失败时保存原始 stderr/exit code 并写
`CONFIG_FILE_HASH_NOT_AVAILABLE`。`CaptureAndCompareState` 以 baseline 为权威比较字段；两边均无配置
哈希时生成强制人工 root 行数/顺序/逐屏证据清单，不能静默通过。

QA 场景只允许以下 `class#method` 映射：

| 场景 | 模式 | Injector | 第二客户端固定动作/目标 | 新进程 verifier | 工件 |
| --- | --- | --- | --- | --- | --- |
| marker copy | `INLINE` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#markerCopyIsRejected` | — | — | QA |
| marker replay | `INLINE` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#markerReplayIsRejected` | — | — | QA |
| marker tamper | `INLINE` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#markerTamperIsRejected` | — | — | QA |
| 授权 marker 缺失 | `INLINE` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#authorizedMarkerMissingIsRejected` | — | — | QA |
| registry unavailable | `INLINE` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#registryUnavailableIsRejected` | — | — | QA |
| enqueue 后目录 rebind | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#directoryRebindBeforeMarkerIsRejected` | 当前任务目录 rename 到夹具 sibling，并在原相对路径重建 | — | QA |
| 首 marker 目录 guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#guardAtFirstMarkerRejectsCurrentAndAncestorRename` | 依次 rename 当前任务目录及夹具内直属祖先，均应 sharing violation | — | QA |
| temp create 目录 guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#guardAtTempCreateRejectsCurrentAndAncestorRename` | 依次 rename 当前任务目录及夹具内直属祖先，均应 sharing violation | — | QA |
| old→backup 目录 guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#guardAtBackupRenameRejectsCurrentAndAncestorRename` | 依次 rename 当前任务目录及夹具内直属祖先，均应 sharing violation | — | QA |
| temp→final 目录 guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#guardAtFinalRenameRejectsCurrentAndAncestorRename` | 依次 rename 当前任务目录及夹具内直属祖先，均应 sharing violation | — | QA |
| recovery mutation guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#guardAtRecoveryRejectsCurrentAndAncestorRename` | 依次 rename 当前任务目录及夹具内直属祖先，均应 sharing violation | — | QA |
| temp 身份未授权 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#tempBeforeIdentityReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#tempBeforeIdentityIsPreserved` | QA |
| temp 部分写入 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#tempPartialWriteReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#tempPartialWriteIsPreserved` | QA |
| PREPARED 部分 backup 后 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#partialBackupReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#backupRecoveryIsAtomic` | QA |
| 尾卷已发布、`.001` 前 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#tailVolumesBeforeFirstReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#tailPublishRecoveryIsAtomic` | QA |
| `.001` 已发布、COMMITTED 前 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#firstVolumeBeforeCommitReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#firstPublishRecoveryIsAtomic` | QA |
| COMMITTED 后 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#committedBeforeCleanupReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#committedCleanupIsSafe` | QA |
| 远端清理后、registry 移除前 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#remoteCleanupBeforeRegistryRemovalReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#registryCleanupIsIdempotent` | QA |
| PREPARED 跨工件 | `KILL_THEN_VERIFY` | `is.xyz.mpv.archive.ArchiveFaultInjectionInstrumentedTest#preparedForCandidateReady` | — | `is.xyz.mpv.archive.ArchiveRecoveryVerifierInstrumentedTest#candidateRecoversPreparedState` | Candidate |

`INLINE` 直接运行 allowlist 方法。`HANDSHAKE_THEN_VERIFY` 异步等待 READY，由已授权第二 SMB 客户端在
deadline 内执行表中固定 rename 尝试，instrumentation 核对 sharing violation 和同一目录身份后正常
结束；缺少第二客户端时相应项为 `BLOCKED`。`KILL_THEN_VERIFY` 通过
`Start-Process -WindowStyle Hidden` 异步启动显式 5556 的 injector；READY 必须先匹配场景 ID、阶段和
当前 `pidof is.xyz.mpv`。只有主机随后成功 `kill -9` 该 PID并确认其消失时，该次 instrumentation 中止
才记录为 `EXPECTED_INSTRUMENTATION_ABORT`；READY 前退出、PID 漂移或进程未死均失败。然后重启应用，
用表中独立 verifier 再次执行 instrumentation。跨工件行不属于 `RunQaOnly`，只能由
`PrepareCrossArtifact` 最后准备；外层只安装一次 Candidate 后再运行 `VerifyCrossArtifact`。仅在
Candidate 安装后执行
`CandidateSeamIsolationInstrumentedTest#qaMutationEntrypointIsAbsent`，确认 Candidate 零副作用拒绝。
脚本不得接受 5555、任意外部类名或省略 `-s`，也不得调用 `connectedAndroidTest`。

每个正常结束的 inline、handshake 或 verifier 均必须同时满足：ADB 退出 0，精确一个测试开始并完成，
最终 `INSTRUMENTATION_CODE: -1` 与唯一 `OK (1 test)`，0 failure/error/skipped，且输出不含
`FAILURES!!!`、ignored/assumption、abort、crash、`INSTRUMENTATION_FAILED` 或截断标志。单独 shell
退出 0 不算 PASS。每个场景写 evidence JSON，至少包含 action、scenario、classMethod、mode、
app/test APK SHA-256、旧/新 PID、各命令退出码、runner 计数、目录清单 SHA 和判定。

分段 deadline 固定为：设备/快照命令 30 秒、单 APK 安装 180 秒、READY 120 秒、外部 handshake
180 秒、kill 命令 10 秒、旧 PID 消失 15 秒、injector 收尾 30 秒、应用重启 60 秒、verifier 180 秒。
设备内 watchdog 分别为 READY 110 秒、handshake 160 秒、inline/verifier 170 秒，必须先于对应 host
deadline 触发，并在 instrumentation `finally` 撤销 capability。任一 host 超时先标 `UNKNOWN` 并保存
stdout/stderr、PID 和只读目录状态，再以显式 5556 的 `dumpsys activity instrumentation` 与 `pidof`
确认远端状态。若本轮 QA instrumentation/PID 仍活跃，只允许一次
`adb -s 192.168.192.159:5556 shell am force-stop is.xyz.mpv`，随后必须确认 instrumentation 与 PID 均
消失；无论清理成功与否整轮均 FAIL/BLOCKED，立即停止，禁止安装 Candidate 或静默重试。终止本轮精确
本地主机 adb 子进程不能替代远端确认。`finally` 必须关闭流/进程句柄并清理本轮精确本地临时文件；
不得卸载、清数据或改 SMB，没有最终证据时不能判 PASS。

QA 只提供注入证据。功能矩阵、密码/文本 secure-window、真实第二客户端冲突、>4 GiB、NO_SPACE、
播放并行和最终 fatal/ANR 必须在随后安装的 Candidate 上执行；最终报告绑定 Candidate APK/Native
SHA-256。至少保留一个 QA PREPARED 状态，在 `install -r` Candidate 后由 Candidate 完成恢复并核对 SHA，
证明恢复不依赖 seam。androidTest 包可保留，但 Candidate 不含 Native seam；对其再次发起 mutation
调用必须失败且零副作用。禁止为切换工件 uninstall 或 `pm clear`。全部 Candidate 矩阵后执行
`CaptureAndCompareState -Label candidate_final`，与 baseline 程序化比较。ReleaseCheck APK 不安装到设备。

若设备策略拒绝 `run-as`，保存原始失败输出并标记 `CONFIG_FILE_HASH_NOT_AVAILABLE`；改用安装前后相同的
`firstInstallTime`，以及 SMB 根管理页的 root 行数、顺序和逐屏截图/XML 人工对照。该降级仍不得输出
凭据，且任一 root 消失或变化即失败；不能因取不到私有文件就清数据或重配 SMB。

### 夹具

- 一个大于 4 GiB、外部 SHA-256 已记录且有足够双倍空间的真实 SMB 4K 视频副本。
- 嵌套目录、空目录、空文件、Unicode 名称和已压缩媒体混合树。
- 可验证 SHA-256 的原始清单。
- 一组旧 5 卷归档，用于覆盖成 3 卷并验证尾卷清理。
- 与计划输出同名的空目录、非空目录；服务器支持时再准备 symlink/reparse 测试对象。
- 一个已知正确密码的既有 AES 加密归档，用于解压密码 secure-window 回归；密码只在测试员内存中持有。

### 功能矩阵

以下功能项全部使用 Candidate APK，不接受 QA APK 结果：

1. 大于 4 GiB 视频 Copy 单卷：源和 `.7z` 输出都实际跨越 4 GiB；压缩后移开源副本，使用应用既有
   解压功能还原，源、归档内记录大小、还原文件大小及 SHA-256 全部一致。无授权夹具或 NAS 空间时
   此能力标记 `BLOCKED`，不能用稀疏 Host/非物化边界替代。
2. LZMA2 混合目录：嵌套、空目录、空文件和 Unicode 路径均能解压并匹配清单。
3. AES 头部加密：至少 3 卷；无密码或错误密码不能列出名称，正确密码完成 SHA 闭环。
4. 999 卷策略使用小型逻辑/Host 门禁证明；真机不生成 999 个无价值夹具，只验证 3 至 10 卷。
5. 同名不覆盖、确认覆盖、旧 5 卷变新 3 卷，最终不存在旧 `.004/.005`。
6. 源 `.7z` 默认不会覆盖自己；选中目录内部输出在 UI 和 Native 均被阻断。
7. 写入中取消：UI 立即显示“正在取消”，I/O 返回后终止，源保留，最终族不可见。
8. 提交阶段取消：等待事务终态，不能留下半新半旧卷。
9. 同名输出为目录或非空目录时在 PREPARED 前拒绝，目录内容和身份不变；symlink/reparse 不可安全
   创建时标记该子项 `BLOCKED`，不能用 Host 冒充真机。

### 密码窗口防泄露

本节全部使用 Candidate APK：

- 测试员只在内存中生成唯一哨兵密码，输入后临时切到明文显示，再按 Home/最近任务；任务缩略图和
  `adb -s 192.168.192.159:5556 exec-out screencap` 中的 app window 必须被 secure 策略遮蔽，不得显示
  哨兵或对话框正文。
- 密码对话框可见期间禁止导出 UI XML；只保存“窗口被遮蔽”的图像证据。logcat、测试报告、文件名和
  其他文本工件扫描哨兵必须零命中，报告不得反向写出哨兵明文。
- 返回应用并取消对话框后，确认密码缓冲清零；普通浏览页截图能力恢复。若进入前已有 secure flag，
  释放本 lease 后仍保持原状态。
- 对既有加密归档解压密码对话框完整重复“输入唯一哨兵→明文显示→Home/最近任务→screencap 遮蔽→
  返回取消清零→普通页截图恢复”，再以正确/错误密码各走一次终态；任何一步不得只用压缩入口结果代替。

### 进程恢复

除明确的 QA→Candidate 跨工件恢复外，本节的阶段暂停/kill 使用 QA APK 和 instrumentation capability；
每条证据标注 QA manifest 哈希，不能写成 Candidate 直接注入。

使用非敏感结构化阶段日志等待 `WRITING/PREPARED/COMMITTED`，再对 5556 应用进程执行 `kill -9`，
重新启动并进入同一目录触发恢复。至少覆盖：

- temp exclusive-create 后、IndexNumber generation 尚未授权时退出；恢复不得按路径删除，源与旧目标
  SHA 不变，并报告精确 residual。
- temp IndexNumber 已授权但仅写入部分内容、`complete=true` 尚未授权时退出；恢复不得删除或发布该
  半写文件，源与旧目标 SHA 不变。证据收齐后只由用户授权的第二 SMB 客户端按精确路径清理。
- PREPARED 后、旧卷已部分备份。
- 尾卷已发布但 `.001` 未发布。
- `.001` 已发布但 COMMITTED 未落盘。
- COMMITTED 后 backup 清理前。
- 活动压缩期间刷新、离开并重进目录，确认恢复器跳过当前 session token，任务继续推进。
- 进程退出后由第二客户端重建 final，再触发 PREPARED 恢复，确认外部文件不被删除且 backup 保留。
- 复制、重放或篡改远端 marker 以及临时移走本地 registry 的安全夹具只返回不可信恢复，不执行
  任何 SMB 删除；不得真实删除应用 registry 或清数据，使用可恢复的 qa 测试 seam。
- 同一 NAS 上验证 temp 的 IndexNumber 经 rename、close/reopen、断线重连后保持；值为 0 或变化时
  对应恢复项必须 fail closed，而不是改用 SMB2 handle FileId。
- 记录 volume serial、根目录 IndexNumber 与 server GUID availability；前两项缺失时恢复门禁必须
  fail closed。server GUID 不可用只记能力边界，不修改或重建独立 libsmb2。

每次恢复后由第二 SMB 客户端列目录并核对旧集或新集的完整 SHA。若无法可靠命中阶段，保持
`BLOCKED`，不能用 Host 结果冒充真机恢复。

### 目录路径绑定

需要精确同步点的用例使用 QA APK；Candidate 至少复跑正常 guard 获取、外部 rename 被拒和断线后重取，
不调用任何 seam。

- 先用可控队列 blocker 暂停 COMPRESS；在浏览器确认入队后，第二 SMB 客户端 rename 当前目录并在
  原路径重建同名目录，再释放 blocker。任务必须以 `REMOTE_CHANGED` 在基础 registry/首 marker 前
  失败，两个目录均无新对象；取证后由第二客户端恢复原目录布局。
- 在首个 marker、temp create、old→backup、temp→final 和恢复 delete/rename 的测试 seam 暂停，
  第二 SMB 客户端逐次尝试 rename 当前目录和一个祖先目录，并在原路径重建目录。
- app 持有 guard 时外部 rename 必须返回 sharing violation，所有对象仍位于同一 IndexNumber 目录；
  guard 关闭后外部 rename 才可成功。
- 安全断线并重连后，app 必须重新取得从配置根到目标目录的完整 handle chain，再允许 mutation。
- NAS 若忽略 share-delete 或无法取得目录 IndexNumber，本切片保持 `BLOCKED`；Host/Fake 不替代。

### 网络和错误

- 仅在隔离目录安全注入断网和超时；认证/权限使用独立低权限夹具，不修改现有 SMB 配置。
- 断网、超时、认证、权限和空间错误的 UI 类别必须与 Native 稳定码一致。
- 仅在用户另行授权的低配额目录/账号中让 temp write 命中真实 SMB disk-full/quota NT status，映射
  `NO_SPACE=13`，源与旧目标 SHA 不变且最终族不可见；无安全配额条件时该子项标 `BLOCKED`，禁止
  填满整台 NAS、改现有 SMB 配置或用 Host 注入冒充真机。
- 无安全注入条件时对应项标记 `BLOCKED`，不得断开整台 NAS 或清除连接配置。

### 播放并行

压缩真实 SMB 4K 视频副本时，同时播放另一真实 SMB 4K 媒体 60 秒：

- 播放时间单调推进，最长停滞不超过 2 秒，60 秒墙钟内净推进不少于 55 秒。
- 压缩进度至少多次推进，不发生永久饥饿。
- 记录 dropped-frame 增量、CPU/内存、压缩速度和当前条目。
- 无 Fatal、ANR、播放器重载或任务卡死。
- 压缩前、运行中每 5 秒、完成后优先用 shell/root 读取 `/data/user/0/is.xyz.mpv`，其次用
  `run-as` 采样应用私有目录总字节。峰值增长必须小于
  `max(16 MiB, min(64 MiB, sourceBytes / 100))`，且 `files/`、`cache/`、`no_backup/` 中不得出现
  与源大小接近的单文件；registry 与日志计入增长，不排除。
- 两种采样均被设备拒绝时标记 `LOCAL_STORAGE_EVIDENCE_BLOCKED`，不能用源码流式实现或 Host 内存
  用例冒充真机本地落盘 PASS。

若媒体或设备能力本身达不到基线，先完成同媒体无压缩对照，不能直接把失败归因于压缩。

### 证据和清理

- 保存 APK、Native 哈希、测试汇总、阶段日志、目录清单、SHA 清单和必要截图；不记录密码或凭据。
- ADB/XML 只作为结构证据，密码键盘、可见状态和取消反馈需真实交互观察。
- 只删除本轮授权目录和结果中列出的精确残留；源媒体原件、SMB 根和配置永久禁止清理。

## 本轮执行记录（2026-08-06）

- RED：先加入同 handle 备份清理回归，`archive_transaction_test` 和
  `archive_volume_transaction_test` 在缺少 `cleanup_backup` 接口时按预期编译失败；补齐最小接口、
  原句柄 `unlink_handle` 清理和析构关闭后进入 GREEN。
- 追加 RED→GREEN：将畸形 UTF-8、危险残余路径和尾部字节输入改为要求稳定 `PROTOCOL` 结果；
  失败或未提交的 Native 保存/压缩结果不再清理恢复 registry，定向测试先失败后通过。
- GREEN/REFACTOR：唯一 Host runner 无过滤执行通过，输出如下：
  `archive_smb_io`、`archive_transaction`、`smb_directory_handle_guard`、`archive_recovery_marker`、
  `smb_error_mapping`、`smb_text_codec`、`smb_text_file`、`archive_compress`、
  `archive_password_security` 和 `archive_volume_transaction` 共 10/10 PASS。
- Android 基线：`testDefaultDebugUnitTest :assembleDefaultDebug --rerun-tasks` 退出码 0；28 个 XML、
  163 tests、0 failure、0 error、0 skipped，Gradle `71 actionable tasks: 71 executed`。
- 工件：`pwsh build_archive_variants.ps1` 的 QaSeam 退出码 0，seam 存在，三方 Native SHA-256 为
  `B74AD80513B2040D93FBFDD149AFCDDB8B4D904A5F7FDE2E993C7E4204D5E656`，app/test APK SHA-256 分别为
  `518DB972F54FF979755FD38A6D2820200D93528831B3BBABE752CA5856307E4A` 和
  `96232E6DE67ADA34596DB1A74FF3FB28C9FD98D1B149D0FD79CC20926A73CEF1`。Candidate 退出码 0、无 seam、
  三方 Native SHA-256 为 `CE6925DAC446D8D4CEDC45911C2BC3E39312DE3D6149CCAB3B342DC66D201467`，universal
  APK SHA-256 为 `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414`。ReleaseCheck
  退出码 0、无 seam、三方 Native SHA-256 为 `CD0926C264B20225BB12AAC1C6E3D3EA3A8A51AD54C7F99570EAACCC50B33070`，
  universal APK SHA-256 为 `060DF53F1DAA4CEADFC22A9E5451C6F3993619FA40CF710900006A2191CF2298`，x86_64
  split APK SHA-256 为 `A3EDAE59BA9F6CA022612ADFFAF5A01FAEB3747AACB4F91EAA5465683B36B602`；Candidate/Release
  均无 seam。
- 5556 Candidate 设备证据：显式使用 `192.168.192.159:5556`，在时间戳隔离目录
  `v19_20260806_0131` 对无密码 241.6 MB 视频完成单卷压缩和解压；传输列表两条记录均为“已完成/100%”，
  新鲜 logcat 的 Fatal、ANR 和归档稳定错误筛查为空。未执行 5555、uninstall、`pm clear` 或 SMB 配置重建。
- 5556 分卷证据：填写 100 MiB 后点击确定，按钮进入禁用状态但未产生传输任务，随后取消；目录未出现
  `.7z.001` 等输出。该项记录为 `BLOCKED/NOT_RUN`，不把解析器探测缺失卷的 stat 日志写成 Native 失败。
- 旧 Candidate 密码证据：同一隔离目录曾完成密码压缩/同密码解压及源 SHA-256
  `e9bcf7cff16c70b70265a49a2769f5c319554f89135e28aee23b47d06176de0a`；因不是最终 Candidate 哈希，
  不升级为最终 Candidate 的 `DEVICE_PASS`。
- 最终 Candidate 密码复测：在 `v19_20260806_0131` 使用进程内唯一哨兵输入密码并在脚本结束清零；
  提交按钮禁用后未进入传输列表，未出现新归档，返回后传输列表仍只有既有两条 `100%/已完成`，
  快照和筛查日志不含密码。该项为 `BLOCKED/NOT_ENQUEUED`。
- 最终 Candidate 覆盖复测：同名源归档输出自身未产生任务，符合源/输出路径不相交保护；随后以隔离目录
  原始视频覆盖既有 `v19_candidate_final2.7z` 并勾选覆盖，提交在 `captureDirectoryIdentity → smbStat`
  阶段等待约 20 秒后安全取消，未产生新任务或错误归档。取消后状态快照为
  `app/build/archive-variants/device-state/20260806-080440165Z-overwrite-cancel/20260806-080443052Z-compression-state.json`；
  `SelfTest` 与 `LOCAL_ARTIFACTS_OK` 通过。该项为 `BLOCKED/NOT_RUN`，不能以旧任务代替覆盖通过。
- 大于 4 GiB、断网/恢复、第二客户端和 NO_SPACE 仍因无安全夹具保持 `BLOCKED`，Host/Fake 不替代设备证据。
- 只读探针后隔离目录仍可刷新、视频与归档大小仍可见；Native 日志继续显示 `list_dir OK`，但属性 stat
  无稳定 rc/NT status。该现象进一步固定密码、覆盖和目录身份提交的 `BLOCKED` 边界，不改变唯一源文件。
- 后续点击既有隔离视频后，`08:22:54` 发生 `is.xyz.mpv/.home.HomeActivity` ANR；系统堆栈显示
  `smb_add_root` 全局锁等待，主线程与多个目录/stat worker 同时受阻。普通显式启动后 PID `57661` 恢复
  Home/SMB 根，但未再次进入视频、属性或压缩入口；本项记录为当前 Candidate 的新鲜失败证据，仍未改变
  唯一源文件或 SMB 配置。
- 针对上述失败已完成最小 Native 修复：回归先以旧锁顺序 RED，再以根配置代次和锁释放后会话失效 GREEN。
  最终 Candidate 在显式 5556 上再次打开隔离视频，Native 日志显示 `253294414` 字节 SMB 文件和
  `vaapi-copy`，PID `57995` 延时仍存活且无新的应用 ANR；最终界面回到浏览器，仅作为入口读取证据，播放器完整状态和
  压缩并行仍为 `BLOCKED/NOT_RUN`。最终快照为 `20260806-090440086Z-compression-state.json`，QA 注入与跨工件恢复因无夹具/第二客户端/capability 为 `BLOCKED`。

## 完成检查表

- [ ] 共享安全前置 RED→GREEN，既有解压密码回归通过。
- [ ] 策略、清单、事务、writer、Repository、队列和 UI 定向测试通过。
- [ ] Host runner 含 sanitizer 目标与完整 7-Zip 往返目标。
- [ ] QaSeam app/androidTest、Candidate、ReleaseCheck 三 manifest、全量 Gradle、NDK、三方哈希、
  test runner、源码树无 QA `.so` 残留、seam 扫描和供应链门禁通过。
- [ ] 独立代码、事务、安全、UI 和文档审核无未解决 Critical/Required。
- [ ] 5556 单卷、分卷、密码防泄露、覆盖、目录 guard、>4 GiB 解压与 SHA 闭环通过。
- [ ] 5556 QA 注入、QA→Candidate 恢复、Candidate 非注入矩阵和 4K 播放并行通过，或不可安全执行项
  明确 `BLOCKED`。
- [ ] 文档同步且未把未提交或未真机验证内容写成完成。
