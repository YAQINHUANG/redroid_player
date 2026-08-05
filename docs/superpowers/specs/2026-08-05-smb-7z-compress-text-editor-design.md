# SMB 原地 7z 压缩与 TXT 编辑设计

**修订历史:**

- V1-V2 (2026-08-05): 确认功能边界，并补充分卷恢复、源输出隔离、密码清零、稳定类型、TXT
  事务冲突、混合换行和大文件分块契约。
- V3-V4 (2026-08-05): 补充活动事务、不可变日志、运行时卷数、TXT 拒写锁、可信 registry/HMAC、
  no-replace、SMB wire、自解压上限和构建证据顺序。
- V5-V6 (2026-08-05): 改用 FileInternalInformation 与同 handle mutation，收紧 registry 代次，
  并补充 reader 临时族、存储身份、并发锁、双介质崩溃窗和半写 temp。
- V7-V8 (2026-08-05): 补充旧输出身份、同 handle backup、storageIdentity、TXT 读取锁、逐级目录
  guard、祖先 rebind 和大于 4 GiB 设备门禁。
- V9-V10 (2026-08-05): 冻结 marker/registry 解析资源上限、有界 HMAC 和密码窗口防泄露门禁，并将
  浏览确认/文本初读时的目标目录身份固化进不可变 payload/session，关闭目录替换窗口。
- V11-V12 (2026-08-05): 为 TextEditorActivity 增加作用域 secure window，隔离 device 故障注入 seam，
  并把既有解压密码入口纳入共享防泄露回归。
- V13-V14 (2026-08-05): 冻结 QA/Candidate/ReleaseCheck 独立工件，并增加 qa androidTest APK、指定
  5556 instrumentation 入口和 build 目录 QA Native 隔离门禁。
- V15-V16 (2026-08-05): 冻结 androidTest 场景、配置快照和两阶段 injector/verifier，并增加 QA
  Native 全量快照、生成目录白名单、instrumentation 身份及设备 APK 哈希绑定。
- V17-V18 (2026-08-05): 冻结 universal/Release 全输出、5555 负向自测、AndroidJUnitRunner 汇总、
  结构化证据及 READY/kill/恢复/verifier 分段 deadline。
- V19 (2026-08-05): 增加小于 host deadline 的设备内 watchdog，以及超时后远端 instrumentation/PID
  确认和单次 fail-safe 终止门禁。

## 状态

- 用户已批准功能范围和推荐技术路线。
- V19 已吸收多轮对抗审核，可据此编写 RED 测试并实施；不代表源码已实现或真机已通过。
- 开发切片为共享前置 `V1.9-SMB-SAFETY-1`、压缩 `V1.9-SMB-COMPRESS-1` 和文本
  `V1.9-SMB-TEXT-EDIT-1`。
- 压缩与文本切片顺序实施。共享核心文件只能由一个 Agent 修改。
- 当前工作区另有文件浏览导航、目录播放列表和文件类型图标 WIP；实施前必须先稳定该 WIP，
  尤其不得覆盖 `SmbEntry`、`FileBrowserFragment` 等重叠文件的未提交改动。

## 用户目标

1. 在 SMB 文件浏览器中选择文件、目录或多个条目，在当前 SMB 文件夹生成 7z 归档。
2. 支持可选密码、可选分卷和适合视频文件的快速打包，不把源文件完整下载到 Android 本地。
3. 单击 SMB 中的 `.txt` 文件可在应用内查看；原始文件和编码后保存内容不超过 2 MiB 时可编辑。
4. TXT 查看上限为 10 MiB，支持 UTF-8 和 GB18030，不依赖外部 APK。

## 总体架构

Kotlin 层负责 UI、输入校验、串行任务调度和生命周期；Native 层负责稳定类型的 SMB `stat/list`、
原始字节读写、7-Zip 26.02 写出及事务提交。禁止把完整源文件下载到 Android 本地后再处理。

为避免继续膨胀现有大文件，功能逻辑放入聚焦模块：

- `ArchiveCompressionDialogController` 与 `ArchiveCompressionPolicy`：对话框和纯校验。
- `ArchiveCompressionExecutor`：队列内枚举、Native 调用和 token 进度。
- `archive_7zip_create.*`：7z 创建桥接。
- `archive_volume_transaction.*`：分卷事务日志、提交和恢复。
- `TextFilePolicy`、`TextCodec`、`TextEditorSession` 与 `TextSaveCoordinator`：文本契约。
- `smb_text_file.*`：Native 文本读取、指纹和保存。

`FileBrowserFragment`、`FileOperationManager`、`SmbRepository` 和 JNI 入口只做接线，不内联上述逻辑。

## 共享安全前置

### 稳定文件类型

`SmbEntry`、目录 JSON、Native `stat/list` 和归档远端 DTO 使用相同稳定枚举：

- `OTHER = 0`
- `REGULAR_FILE = 1`
- `DIRECTORY = 2`
- `SYMLINK = 3`

压缩只接受普通文件和目录，文本只接受普通文件。Kotlin 在请求前拒绝不支持类型，Native 在打开后
再次检查，不能把所有“非目录”默认为普通文件。

### 路径和名称

- 单个名称不得为空、`.` 或 `..`，不得含 `/`、`\`、NUL、冒号、C0/C1 控制字符。
- 拒绝尾随点、尾随空格；名称最长 255 UTF-8 字节，完整共享内相对路径最长 4095 UTF-8 字节。
- 归档内路径只允许 `/` 分隔的安全相对路径，拒绝绝对路径、UNC、盘符、空段、`.` 和 `..`。
- 远端 mutation 路径上限为 4095 UTF-8 字节；为保证由现有解压器自解压，归档 entry 另限
  1024 UTF-8 字节和 64 段。
- 临时、备份和事务日志名称只使用短任务 token 与序号，不拼接可能接近上限的目标 basename。
- 配置根到当前 mutation 目录的相对层级最多 64；超过时在任何远端写入前拒绝，避免为路径保护持有
  无界目录 handle。
- Kotlin 和 Native 执行相同的安全校验；清理只使用日志或结果中记录的精确路径，禁止通配清理。
- 共享内路径保留服务器返回的 Unicode code point，不做 NFC/NFD 改写；归档 entry 重复键按规范化
  `/` 后的 UTF-8 字节精确比较，并额外拒绝 ASCII 大小写折叠冲突。源与输出是否同一远端对象以
  `storageIdentity + FileInternalInformation.IndexNumber` 为权威，不能只做客户端字符串比较。

### SMB wire contract

- 文件类型使用上述固定整数；未知整数按 `OTHER=0` 拒绝，不能向前兼容成普通文件。
- `lastWriteTime` 和 `changeTime` 分别编码为 `available: Boolean + ticks100nsSince1601: Long`；不可用时
  `available=false` 且 ticks 必须为 0。Kotlin、JSON 和 JNI 不换算毫秒、不舍入服务器 100 ns 值。
- 存储身份 `storageIdentity` 是安装级 HMAC 对规范 host、port、share、配置 root、根目录
  IndexNumber、volume serial 及当前 libsmb2 能取得时的 server GUID 的摘要，不输出端点明文。
  根目录 IndexNumber 与 volume serial 是自动恢复的必需输入；任一不可用时返回
  `RECOVERY_UNTRUSTED`，禁止自动恢复、覆盖或清理。server GUID 只在现有公共 API 能可靠取得时加入，
  不得误用 client GUID，也不得为本切片越权修改独立 `github/libsmb2` 仓。registry 还记录当前目标目录的
  IndexNumber，目录对象被替换时 fail closed。文件身份使用 `FILE_INTERNAL_INFORMATION.IndexNumber`，编码为
  `available: Boolean + indexNumberHex`；值为固定 16 位小写十六进制，避免 JSON 数值精度损失。
  SMB2 CREATE Response 的 16-byte `SMB2_FILEID` 只代表一次 open，不能当跨进程文件身份。
  IndexNumber 为 0、不支持、storageIdentity 变化、关闭重开后变化或真实 NAS 稳定性门禁未通过时，
  禁止自动删除、覆盖或恢复疑似 final/backup。
- 共享测试向量逐字段覆盖最小值、当前时间、最大合法正值、不可用 sentinel、非法 hex、未知类型和
  Kotlin→JSON→JNI→Native 往返。

### 密码生命周期

- 密码最多 1024 个 UTF-16 code unit；不得转换为 `String`，不得进入任务快照、Bundle、通知、
  日志、磁盘或测试报告。
- 密码输入框禁用 autofill。提交、取消、失败、Activity 销毁和任务终态均清空 `Editable` 与
  Kotlin `CharArray`。
- 新压缩密码与既有加密归档解压密码入口必须复用同一密码生命周期和 secure-window 契约；禁止只
  保护新对话框而让解压密码进入截图、最近任务、日志或未清零缓冲。
- 密码对话框显示前取得作用域化 `SecureWindowLease`，使所属 Activity window 设置
  `FLAG_SECURE`；在所有密码缓冲已清零且对话框消失后才释放。lease 必须保留进入前已有 secure 状态
  并支持引用计数，不能误清其他安全界面的 flag，也不能让非密码浏览页永久禁止截图。
- JNI 先复制到自有可变缓冲，再覆盖 Java/JNI 临时副本；Native 必须清零真正持有密码的原始
  vector，不能只清零副本。
- BSTR 和 7-Zip handler 销毁后清零调用方自有缓冲。保证范围仅限本项目持有的缓冲，不宣称能
  清零第三方库内部不可见副本。
- 该修复属于共享前置，必须同时保留既有解压密码和错误密码回归。

### 稳定结果

- 不解析易变英文错误字符串。认证、权限、超时、网络、空间、冲突、取消和协议错误使用稳定数值码。
- connect 失败必须保留真实稳定错误类别，不能统一折叠为 `NETWORK`。
- 事务结果至少包含 `code`、`committed` 和精确 `residualPaths`。
- “未提交失败”和“已提交但清理有残留”是不同终态；后者不得诱导用户重复覆盖。

Kotlin、JNI 和 Native 共用以下数值，不得依赖 enum ordinal：

| 数值 | 名称 | 主要来源 |
| --- | --- | --- |
| 0 | `OK` | 成功 |
| 1 | `AUTH_FAILED` | 认证失败 |
| 2 | `PERMISSION_DENIED` | 拒绝访问 |
| 3 | `NOT_FOUND` | 路径不存在 |
| 4 | `ALREADY_EXISTS` | 非覆盖发布时目标已出现 |
| 5 | `NOT_EMPTY` | 目录非空 |
| 6 | `TIMEOUT` | SMB 超时 |
| 7 | `NETWORK` | 连接或网络失败 |
| 8 | `PROTOCOL` | 协议或结构化结果非法 |
| 9 | `TRASH_VERIFY_FAILED` | 保留既有兼容值 |
| 10 | `FILE_IN_USE` | sharing violation 或无法取得拒写共享锁 |
| 11 | `NATIVE_UNAVAILABLE` | JNI 不可用 |
| 12 | `CANCELED` | 用户取消 |
| 13 | `NO_SPACE` | `ENOSPC/EDQUOT`、SMB disk full 或 quota exceeded |
| 14 | `TOO_LARGE` | 本功能字节上限 |
| 15 | `REMOTE_CHANGED` | 权威版本不匹配 |
| 16 | `UNSUPPORTED_TYPE` | 非普通文件或目录等不支持类型 |
| 17 | `UNSUPPORTED_ENCODING` | 文本编码不支持 |
| 18 | `BINARY_CONTENT` | NUL 或禁止控制字符 |
| 19 | `TOO_MANY_VOLUMES` | 运行时将创建第 1000 卷 |
| 20 | `RECOVERY_UNTRUSTED` | 本地注册缺失、HMAC/代次/身份校验失败 |
| 99 | `UNKNOWN` | 无法归类且保留底层 rc/errno/NT status 供脱敏诊断 |

`smb_error_mapping` 必须先保存 rc/errno/libsmb2 NT status，再映射上述稳定值；测试逐项断言 Native 与
Kotlin 常量一致。

既有归档专属 Native 码保持 100 至 107：`PASSWORD_REQUIRED=100`、`WRONG_PASSWORD=101`、
`MISSING_VOLUME=102`、`UNSUPPORTED_FORMAT=103`、`BACKEND_UNAVAILABLE=104`、
`INVALID_VOLUME_NAME=105`、`INVALID_REQUEST=106`、`CRC_FAILED=107`。Kotlin 必须显式映射，禁止把
`ArchiveErrorCode.ordinal` 传过 JNI；压缩新增远端/事务失败优先复用 0 至 20 的共享数值。

### 可信恢复注册表

SMB 目录中的 journal 属于不可信远端输入，不能单凭格式正确就执行删除或 rename。应用在
`noBackupFilesDir` 维护原子、校验和保护的 recovery registry，并保存随机安装级 HMAC-SHA256 key。
registry 只记录 rootId、storageIdentity、规范目录、随机 token、session epoch、已授权最高
generation 和 marker SHA-256，不记录 SMB 凭据、归档密码或 TXT 正文。

远端 marker 与本地 registry 都使用固定外层 header 和确定性二进制 payload。硬上限为：单个 marker
2 MiB、registry 2 MiB、registry 最多 256 个 token；压缩 marker 最多 999 个映射，TXT marker 最多
3 个映射。token 固定为 16 随机字节的 32 个字符小写 hex，storageIdentity、marker SHA 和 HMAC 使用固定
32 字节二进制；目录最多 4095 UTF-8 字节，映射中的同目录对象只存最多 255 UTF-8 字节 basename。
一个 marker 只允许一个正 generation，一个 registry token 只允许一个已授权最高 generation。

解析前先以 `stat`/本地文件大小拒绝超限，读取固定 header 后以溢出安全加法验证 payload length、
HMAC length 与实际文件大小完全相等；超长 length prefix 必须在分配 payload 前失败。SHA/HMAC 使用
有界分块流式计算并常量时间比较，通过后才解析 payload。未知 version/phase、截断、尾随字节、重复
token、generation/字段、重复或冲突映射、非法计数及整数溢出一律 `RECOVERY_UNTRUSTED` 且零 SMB
mutation；不能先按不可信 count 分配数组。有效 registry 已达 256 条或新增后将超过 2 MiB 时，新任务
在远端写入前返回 `TOO_LARGE`。恢复只读取 registry 精确指向的授权 marker，不扫描或降级解析其他
generation。

每个 marker 使用版本化、长度前缀的确定性二进制编码；HMAC 覆盖 rootId、目录、token、epoch、
generation、phase、storageIdentity、映射和文件身份。协议顺序固定为：先建立未授权基础 registry
条目，写并关闭远端唯一 marker，校验其内容，原子更新本地 registry 授权该 generation，之后才允许
对应远端 mutation。未知 token、未登记目录、复制
到其他 root/目录、旧事务重放、内容篡改、HMAC 失败、registry 缺失或损坏时返回
`RECOVERY_UNTRUSTED`，只报告精确残留，不修改 SMB。

任务服务初始化只遍历本地 registry 中的精确目录，不扫描所有 SMB 根。事务清理完成后才移除 registry
条目；卸载或清数据导致 key/registry 消失时，远端 marker 自动变为不可信，必须人工确认，不能猜测
恢复。

registry 的 read-modify-write 由进程内 mutex 与跨进程文件锁共同串行。跨进程锁必须加在同目录、
安装生命周期内永不被 atomic replace 或主动删除的独立 `recovery-registry.lock` 上，禁止锁随后被
替换的 registry 文件 inode。安装级 HMAC key 的首次创建也在该锁内完成。锁覆盖读取最新版本、合并
token 条目、写同目录 temp、`fsync(temp)`、原子替换并 `fsync(parent directory)` 的完整区间；禁止
基于旧快照覆盖整表。压缩、TXT 保存和目录恢复注册到
同一个 `SmbMutationCoordinator(rootId, directory)`。恢复获得目录锁后必须重读 registry；同 session
活动 token 一律跳过。锁顺序固定为目录协调锁优先、registry 文件锁仅短时持有，禁止在 registry 锁内
执行 SMB I/O。

双介质崩溃规则：基础登记后但 marker 前只留下无 mutation 条目；marker 已关闭但未获本地授权时
忽略该 marker；本地已授权但 mutation 未开始时按已授权 phase 恢复；远端清理完成但本地条目未移除
时，验证目录已无本 token 对象后再幂等删除 registry 条目。任一阶段身份不可证都只报 residual。

### 目录路径绑定保护

浏览器显示目录及压缩确认时必须取得 `storageIdentity + targetDirectory IndexNumber`，并把它固化进
不可变选择快照与 COMPRESS execution payload；执行器禁止用队列启动时新看到的目录身份覆盖期望值。
TXT 初读也把相同 parent-directory identity 固化进 `TextEditorSession`，不得进入 Intent、Bundle 或
SavedState；后续保存、重新创建和强制覆盖都必须继续绑定该身份。

新事务或恢复在建立基础 registry、写首个远端 marker 或执行任何 SMB mutation 前，必须从配置根开始，
逐级打开到目标目录的每个目录 handle。handle 仅请求所需属性权限，ShareAccess 允许 READ/WRITE 但
不允许 DELETE；每级在实际 handle 上 `fstat`，确认 DIRECTORY、非 symlink/reparse、IndexNumber 可用，
并使配置根/目标目录身份与不可变 payload/session 或恢复 registry 完全一致。禁止在 guard 获取后才
采纳当前目录为新基线，也禁止只 `stat` 字符串路径后关闭。新任务身份失配返回 `REMOTE_CHANGED`，
恢复身份失配返回 `RECOVERY_UNTRUSTED`；两者都必须发生在基础 registry/首 marker 前且零 SMB mutation。

整条 handle chain 在本次事务的远端 mutation 与 cleanup 停止、终态持久化前持续持有；断线重连后
必须重新取得并逐级验证，才能继续。新任务无法取得拒删共享锁时返回 `FILE_IN_USE`；恢复时任一层
不可取得、身份变化或服务器不支持所需 share-delete 语义时返回 `RECOVERY_UNTRUSTED`，零 mutation
并报告精确 residual。一次操作因残留结束后可释放 guard；后续恢复必须重新取得。Host 和真实 NAS
必须在首个 marker、temp create、old→backup、temp→final、恢复 delete/rename 前后尝试外部 rename
祖先或目标目录并重建原路径，证明路径不会重绑定；真实服务器不遵守时该 mutation 能力保持
对应设备门禁 `BLOCKED`。

## 切片一：SMB 原地 7z 压缩

### 功能范围

- 创建格式仅为 7z；不创建 ZIP/RAR，不更新、追加、修复或删除已有归档内条目。
- 支持当前目录内的单文件、单目录和多选混合；目录递归包含空目录。
- 输出固定在当前 SMB 文件夹，不修改或删除任何源条目。
- 普通模式长按和选择模式工具栏提供“压缩为 7z”；空选择不可提交。
- 目录、刷新或 SMB 根切换会使旧选择快照失效。

### 压缩对话框

1. 归档名称：当前目录的单个 `.7z` 文件名；无后缀时自动补齐。
2. 压缩方式：
   - “快速打包”：7z Copy，适合视频、音频、图片和已有压缩文件。
   - “标准压缩”：LZMA2，固定 `mt=1`、`md=16m`、`solid=off`，总内存预算不超过 128 MiB。
3. 分卷方式：不分卷、100 MiB、500 MiB、1 GiB或 1 至 102400 MiB 的自定义值。
4. 密码：可选；非空时二次确认，默认隐藏，可临时显示，并启用 7z AES-256 头部加密。

单个目录默认 `目录名.7z`；普通单文件默认“去除最后扩展名后加 `.7z`”；多选默认
`archive-YYYYMMDD-HHmmss.7z`。若单文件是 `.7z` 或分卷归档，默认改为
`原族名-archive.7z`。默认名仍与任一源冲突时不自动猜测，要求用户改名。

仅选中已知媒体或归档普通文件时默认“快速打包”；包含目录、文本或未知类型时默认“标准压缩”。
默认值不递归探测目录内部类型。

### 源与输出隔离

- Kotlin 构建请求和 Native 提交前都必须验证全部最终卷路径与全部源路径集合不相交。
- 输出不得等于任何源文件，也不得位于任一选中目录内部。
- 选择 `.7z`、`.7z.NNN` 或同族卷时，同样按整个源族执行隔离检查。
- 源输出冲突属于不可覆盖错误，不能进入普通“覆盖现有目标”确认。
- 对每个已存在输出路径执行服务器 `stat`，只要 FileId 与任一源相同，即使大小写或 Unicode 表示
  不同也按源冲突处理；发布统一使用 SMB2 `ReplaceIfExists=false` 的 `renameNoReplace` 兜底。
- 上述 FileId 实际指 `storageIdentity + IndexNumber`。已存在输出若身份不可用，且可能是源的大小写或
  Unicode alias，直接拒绝覆盖；不能先把它改名为 backup 再判断。
- 覆盖只接受实际 handle `fstat` 仍为 `REGULAR_FILE` 的既有目标；目录、非空目录、symlink、reparse
  point、OTHER 或路径 stat/open 后类型变化均返回 `UNSUPPORTED_TYPE`。Kotlin 在入队前拒绝；Native
  在 PREPARED 授权和任何既有输出 mutation 前复核，失败时只清理身份完整且已授权的本任务 temp，
  既有目录/链接/文件保持逐字节不变。不能把链接目标当普通文件覆盖。

### 分卷限制

- 最终名称为 `name.7z.001` 至 `name.7z.999`，最多 999 卷；`.1000` 不得创建。
- 使用溢出安全的上界估算验证卷数。估算超过 999 时拒绝并显示满足上限所需的最小分卷大小。
- UI 估算只是提前阻断；7z 头、路径和加密开销可能增加实际长度。分卷输出流在创建第 1000 卷前
  必须返回 `TOO_MANY_VOLUMES`，终止写出并按未提交事务清理。
- 不分卷输出为 `name.7z`。覆盖前把非分卷目标和完整同族旧卷都纳入冲突集合。

### 队列内清单

浏览页只校验当前选择并入队不可变选择快照；Activity 代次只约束入队前的对话框和回调。递归枚举
必须在 COMPRESS 任务取得统一串行队列执行权后进行，不能在浏览页同步完成。任务一旦入队，枚举、
排序、Native 写出和终态独立于 Activity，离开目录、旋转或销毁页面都不能取消后台任务。

清单字段为 SMB 源路径、安全归档相对路径、稳定文件类型、大小、高精度修改时间和可用的 change
time。规则如下：

- 深度最多 64，条目最多 20000，单个归档 entry 最多 1024 UTF-8 字节，序列化清单和路径总计
  最多 16 MiB。
- 使用 UTF-8 安全相对路径确定性排序；重复规范路径和文件祖先冲突直接失败。
- 大小累加使用溢出检查；单条最多 512 GiB、总未压缩量最多 1 TiB，与现有解压门禁一致。
- Native 打开前校验路径类型，打开后必须对实际 handle 执行 `fstat` 并再次校验类型、大小和高精度
  时间；实际读取字节数必须等于清单大小。
- SMB 不提供跨客户端快照；同大小、同时间戳的并发篡改无法完全排除，设计不宣称归档读取具备
  分布式快照语义。

### Native 7z 写出

- 使用 `IOutArchive::UpdateItems` 创建新归档；普通文件由 SMB 顺序输入流供给，目录条目不读数据。
- Copy 和固定资源上限的非 solid LZMA2 均需支持空文件、空目录、Unicode 路径和大于 4 GiB 文件。
- 归档 I/O 使用 256 KiB 分块。播放活动时，每个分块返回后执行既有让步策略；阻塞中的
  `smb2_pread/pwrite` 不能被取消 token 抢占。
- `Android.sources.mk` 使用明确的 `SEVENZIP_CREATE_7Z_SRC_FILES` allowlist，只加入 7z 写出和必需
  编码器；不得用目录通配符引入 ZIP/RAR writer、CLI、GUI 或 DLL 入口。
- 临时归档关闭后、PREPARED 前，使用既有 reader 执行同密码 inspect；条目数、路径、单条/总量和
  实际 unpacked/packed 比必须通过现有 `ArchiveSafetyLimits`。任何条目或总膨胀比大于 1000 时放弃
  提交并建议改用 Copy，确保本应用不会创建自己立即拒绝解压的归档。

### 可恢复分卷事务

单卷和多卷统一使用同目录短 token 日志，状态为 `WRITING`、`PREPARED` 或 `COMMITTED`。日志包含
格式版本、进程会话 epoch、单调 generation、长度、SHA-256 校验、token、目标族、每卷
`hadOriginal` 及精确 temp/final/backup 映射。每个新卷还记录写出时增量计算的大小和 SHA-256。
日志不记录密码、凭据或归档内容。

日志采用不可变 generation marker：先写唯一 `.pending`、关闭并校验，再 rename 为唯一 generation；
旧 generation 在新 marker 可读前不得删除。恢复只接受本地 registry 精确授权的 generation、marker
SHA 与 HMAC。该 generation 缺失、截断、零字节或校验失败时返回 `RECOVERY_UNTRUSTED` 且零
mutation；高于本地授权的未授权 marker 可以忽略，低于授权的旧 marker 永不作为回退依据。

1. 创建首个临时卷前发布 `WRITING` generation。临时族固定为短 token 的
   `.<token>.tmp.7z` 或 `.<token>.tmp.7z.NNN`，使既有 reader 可识别；每个计划路径先发布到新
   generation，再创建。
2. temp 创建后立即查询 IndexNumber；身份写入并获授权的新 WRITING generation 前不得开始写数据。
   每个卷完成后记录 `complete=true`、最终大小、mtime 和 SHA。进程死亡后，缺身份或
   `complete=false` 的半写 temp 永不按路径自动删除，只报告精确 residual。
3. 全部临时卷写完并关闭后，使用 reader inspect。对每个 `hadOriginal=true` 目标取得并持续持有
   READ+DELETE、ShareAccess=READ 的 handle；实际 `fstat` 只接受普通文件，并计算
   `storageIdentity + IndexNumber + type + size + mtime + SHA-256`。确认所有短 token backup 路径当前
   不存在后，把 temp 与旧目标完整身份写入并授权 `PREPARED` generation；任一 handle、身份或类型
   不可用时在修改旧目标前失败。
4. 通过步骤 3 持有的同一已校验 handle，把全部冲突旧目标以
   `FILE_RENAME_INFORMATION ReplaceIfExists=false` 改名为短 token 精确备份。backup 路径被并发抢占时
   立即停止后续发布并进入 PREPARED 恢复，绝不覆盖占位对象。
5. 先发布尾卷，最后发布 `.001`；每次都在 temp 的同一已校验 handle 上使用
   `FILE_RENAME_INFORMATION ReplaceIfExists=false`。不分卷归档只有一个最终文件。
6. 全部最终路径发布后发布 `COMMITTED` generation，该状态是提交点。
7. 提交后删除备份、临时文件和日志。清理失败返回 `committed=true` 与精确残留警告，不回滚已经
   提交的新归档。

恢复只能经统一队列和目录事务协调器执行。当前进程启动时生成新的随机 session epoch，并注册所有
活动 token；同 epoch 且仍注册活动的 `WRITING/PREPARED/COMMITTED` 日志必须跳过。目录刷新或重复
进入只能排队恢复，不能与活动任务并行删除。进程重启后 epoch 不同，才把旧日志视为恢复候选。

恢复触发点为任务服务初始化、进入目录和启动同族操作：

- `WRITING`：只对 `complete=true` 且 IndexNumber、大小、mtime、SHA 全部匹配的 temp 使用同 handle
  删除；缺身份、半写或变化的 temp 仅报告 residual。旧目标未被修改。
- `PREPARED`：仅当 final 的大小和 SHA-256 与日志记录的本任务新卷身份相同才允许删除；随后恢复
  `hadOriginal=true` 的精确备份并清理临时文件。
- `COMMITTED`：保留新归档，只清理精确备份、临时文件和日志。

PREPARED 记录每个 temp 发布前的 IndexNumber、大小、mtime 和 SHA-256，也记录每个 hadOriginal 的
storageIdentity、IndexNumber、REGULAR_FILE 类型、大小、mtime 和 SHA-256。恢复前先验证本地
registry/HMAC，再验证根、目录、epoch、token、generation 和映射。对 final/backup 以所需 READ、
DELETE 权限打开同一 handle，ShareAccess 只允许 READ，拒绝其他写/删除；在该 handle 上查询
IndexNumber、fstat 和 SHA。只有全部身份一致时，才在同一 handle 上 SetDisposition/Delete，或以
ReplaceIfExists=false 恢复 rename，禁止校验后再按路径 mutation。外部新建、替换或篡改，身份
不可用或不一致时立即停止并保留所有文件。测试必须在“校验完成—delete/rename”间注入外部替换。

### 任务、取消和进度

- 新增 `FileOperationType.COMPRESS`，与 COPY、MOVE、EXTRACT 共用单串行队列。
- Native 进度按任务 token 隔离；查询必须携带 token，返回已读源字节、总字节、当前条目和完成数。
- UI 接到取消请求后立即显示“正在取消”；实际 I/O 在当前 256 KiB 分块返回或 SMB 超时后停止。
- 进入 PREPARED 后不响应取消，必须完成提交或恢复后报告终态。
- 密码只存在可关闭的 execution payload，普通 `FileOperationTask`、进度和通知不得持有密码。

## 切片二：SMB TXT 查看与编辑

### 文件识别和入口

- 仅大小写不敏感的 `.txt` 进入内部编辑器；`.log`、`.md`、`.json`、Office 和 PDF 不进入。
- `TextEditorActivity` 必须 `exported=false`，不注册 `ACTION_VIEW text/plain`，不增加 FileProvider 或
  外部 APK 转发。
- 浏览器以 Activity Result 接收保存终态，只刷新原目录并保持原滚动位置。

### 读取、指纹和大小

Native 一次读取返回结构化 `TextReadResult`：稳定错误码、原始 `ByteArray` 和远端版本。远端版本为
`PRESENT(TextFileFingerprint)` 或 `ABSENT`；正文不得经过 JSON、Base64、全局 last-error 或日志。
JNI 字节数组创建封装为可注入的薄 adapter，使 Host 能动态覆盖分配失败和 region-copy 异常释放。

指纹至少包含普通文件类型、大小、高精度修改时间、可用的 change time 和 SHA-256。change time 用于
改名前的快速冲突信号；服务器可能因 rename 更新 change time，因此改名后的内容身份比较不单独依赖
该字段。读取流程：

1. 以 READ 权限、ShareAccess=READ 打开并持续持有拒绝其他写/删除的 handle；sharing violation 返回
   `FILE_IN_USE`。在同一 handle 上 `fstat`，确认普通文件且不超过 10 MiB。
2. 通过该 handle 以有限分块读取，累计上限固定 10 MiB；取消时不返回部分正文。
3. 结束时在同一 handle 上重新校验类型、大小和时间并计算实际字节 SHA-256，然后关闭。
4. 提前 EOF、读取中增长、类型变化或超过上限均返回稳定 `REMOTE_CHANGED` 或 `TOO_LARGE`。

原始字节不超过 2 MiB 时可编辑；大于 2 MiB 且不超过 10 MiB 时只读；编码后保存内容也不得超过
2 MiB。边界均按字节而非字符数计算。

### 编码、二进制和换行

- UTF-8 BOM 文件按 UTF-8 解码并记录 BOM；无 BOM 时先严格 UTF-8，失败后严格 GB18030。
- decoder/encoder 使用 `CodingErrorAction.REPORT`，不得插入替换字符。
- UTF-16/UTF-32 BOM、NUL 和除 TAB/LF/CR 外的 C0/C1 控制字符视为不支持文本。
- 保存时拒绝未配对代理项；原 BOM 恰好写一次；空文件按无 BOM UTF-8 可编辑。
- 仅含 LF、CRLF 或 CR 的文件可编辑并原样保持该统一风格；无换行文件新增行时使用 LF。
- 检测到多种换行的文件首版降为只读并明确提示，禁止按“主要风格”静默归一化。

### UI 与生命周期

- 小文件使用编辑控件，并显式设置 `android:saveEnabled=false`。
- 大文件使用分块只读 RecyclerView；单块最多 65536 个 UTF-16 code unit，不能拆分 surrogate pair
  或 CRLF。10 MiB 输入最多产生 161 块；超长单行也必须切段，禁止把完整内容放入单个
  TextView/EditText。
- 非 `SavedStateHandle` ViewModel 仅在进程存活时保存旋转状态；文本不进入 Intent、Bundle 或磁盘。
- `TextEditorActivity` 在任何正文绑定到 View 前取得共享 `SecureWindowLease`，整个查看/编辑生命周期
  保持 `FLAG_SECURE`；正文和未保存编辑不得进入系统截图或最近任务缩略图。销毁时先清正文/编辑
  buffer 再释放 lease，并保留进入前已有或嵌套 secure 状态；返回普通浏览页后恢复原截图能力。
- 进程死亡会丢失未保存编辑，这是首版已接受限制；远端文件保持未变，重启后重新加载。
- 返回时脏内容提供“保存、放弃、取消”；保存中防重复提交，Activity 销毁后迟到回调不得更新 UI。

### Native 事务内冲突校验

Kotlin 保存前的 UI 预检只能用于早提示，不能作为授权依据。权威保存流程在单次 Native 操作内完成：

1. 按原编码、BOM 和换行规则生成字节，校验不超过 2 MiB；此时不触碰 SMB。
2. 建立未授权基础 registry，发布并授权只含计划 temp 路径的 WRITING marker，再 exclusive create
   temp；查询 IndexNumber 后发布并授权新的 WRITING marker，之后才允许写数据。写完关闭后记录
   `complete=true`、大小、mtime 和 SHA；半写或缺身份 temp 在恢复时只报告 residual。
3. 以 SMB2 CREATE 取得 READ 与 DELETE 权限、ShareAccess 只允许 READ 的句柄，拒绝其他 share-write
   和 share-delete，并保持到 backup 清理完成；无法取得时返回 `FILE_IN_USE`。改名前再次读取
   元数据，并通过该 handle 计算 IndexNumber、类型、大小、高精度修改时间和 SHA-256，但尚不 rename。
4. 发布并授权 PREPARED marker，随后在同一 handle 上把原文件 no-replace 改名为任务备份。若改名前
   change time 已变化，或备份的
   类型、大小、修改时间、SHA-256 与期望内容身份不一致，
   恢复备份、删除临时文件并返回 `REMOTE_CHANGED` 和实际冲突指纹。
5. 用户选择强制覆盖时，授权只绑定该次实际冲突指纹；再次变化必须重新提示。
6. 指纹匹配后，通过已校验 temp handle 把临时文件 no-replace 改名为原路径，随后发布并授权
   COMMITTED marker。发布后、删除 backup
   前，在拒写/拒删 backup handle 上再次校验；一致才在同一 handle 上 SetDisposition/Delete 并关闭。
7. 远端 temp/backup/marker 清理完成后，最后幂等移除本地 registry 条目。

TXT 单文件保存复用可信 registry 与 `WRITING/PREPARED/COMMITTED` marker：WRITING 登记 temp，
PREPARED 在 `original -> backup` 前发布，COMMITTED 在新 original 发布后发布。进程重启恢复只处理
registry 授权的 marker，并以原/新 IndexNumber、大小、mtime 和 SHA 判断：PREPARED 恢复已验证 backup 或回滚
本 token 新文件；COMMITTED 保留新文件并清理 backup。外部路径重建、身份不可证或 registry/HMAC
失败时只报告残留，不自动覆盖或删除。

若外部客户端在备份后重新创建原路径，不得覆盖该新文件；返回冲突并保留可恢复的精确备份路径。
若服务器不支持预期共享语义或 backup 在二次校验时变化，新文件已发布则保留 backup 并返回
`committed=true` 的外部修改残留警告，不得删除。SMB 不提供分布式 CAS，因此设计只保证在本事务
持有拒写句柄和二次校验的可观察范围内保护被替换版本。

初始 `PRESENT` 版本在保存前变为不存在时，Native 返回 `REMOTE_CHANGED + ABSENT`。UI 只提供
“重新创建”和“取消/返回目录”；重新创建授权只绑定 `ABSENT`，发布前再次确认路径仍不存在并使用
非覆盖 rename。若路径重新出现，返回新的 `PRESENT` 冲突并再次询问。

保存结果分为：

- `SAVED`：提交并清理完成，刷新指纹、清除脏标记。
- `SAVED_WITH_RESIDUAL_WARNING`：新内容已提交但备份清理失败；刷新指纹、清除脏标记并显示精确残留。
- 未提交失败或冲突：保留编辑内容和脏标记，不把它显示为已保存。

### 测试故障注入隔离

为命中 crash window 使用的暂停/错误注入 seam 只允许存在于专用 debuggable `qa` build type 的
`src/qa`、`src/androidTest` 和 Host test 编译闭包；依赖只用
`qaImplementation`/`androidTestImplementation`。`qa` 必须与 Debug 使用相同 applicationId 和签名，
但不属于发布候选。Android DSL 必须显式设置 `testBuildType = "qa"`、
`testApplicationId = "is.xyz.mpv.test"` 和
`testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"`。Native seam 受专用
`NASPLAYER_TEST_SEAMS` 编译宏保护，只有 qa NDK 构建定义；普通 Debug、默认和 Release NDK 均不定义。
生产 `src/main`/`src/debug` 不得注册可调用的测试 Service、Receiver、Provider、Activity、Intent action、
socket、shell property 或持久开关。

设备 QA seam 同时要求 `BuildConfig.DEBUG`、非导出的进程内入口和 instrumentation 启动时随机生成的
短生命周期 capability。调用只接受当前已授权任务 token、目录身份、预定义 phase 与预定义故障枚举；
禁止传任意路径、marker bytes、HMAC key、密码或通用删除/rename 参数。capability 不落盘、不进日志，
任务终态、instrumentation 结束或进程死亡立即失效。

QA Native 只可生成到忽略的
`app/build/generated/archiveQaJniLibs/qa/x86_64/libplayer.so`，并由 qa source set 显式引用；禁止复制到
`app/src/qa/jniLibs` 或其他源码目录。每次 QaSeam 构建前只清空已验证位于 `app/build/` 下的精确生成
目录，构建后枚举结果，严格只允许 `qa/x86_64/libplayer.so`。QaSeam 前后对仓库所有非 `build/` `.so`
保存规范路径与 SHA-256 快照并要求完全相等，既能发现新增文件，也能发现误覆写已有
`app/src/main/jniLibs`。构建脚本在 `finally` 中删除本轮精确 WSL 临时目录，并断言 `app/src/qa` 下无
`.so`。

仓内唯一 `build_archive_variants.ps1` 必须以全新隔离 NDK 目录顺序产生三个不可混用的工件：

1. `QaSeam`：显式定义 `NASPLAYER_TEST_SEAMS=1`，只写入上述 build 目录，执行 `assembleDefaultQa` 与
   `assembleDefaultQaAndroidTest`；要求预期 seam symbol 存在并程序化核对 WSL/生成目录/QA APK
   三方哈希。manifest 还必须记录 app APK、androidTest APK 的路径与 SHA-256、两个签名证书 SHA-256、
   test applicationId、targetPackage 和精确 test runner；app/test 证书必须相同，targetPackage 必须为
   `is.xyz.mpv`。app APK 必须是该 variant 唯一 `UNIVERSAL`、无 ABI filter 的输出，禁止按目录首项选择
   x86_64 split。仅这一对 APK 执行暂停/注入矩阵。
2. `Candidate`：全新 NDK 构建且不定义 seam，复制普通 jniLibs，执行 `assembleDefaultDebug`；要求 seam
   类、symbol 和字符串零命中并核对三方哈希。QA 后重新 `install -r` 该 APK，复跑全部非注入真机
   功能、secure-window、并发和配置保持门禁；manifest 同样只接受唯一 `UNIVERSAL` 输出，最终设备结论
   绑定 Candidate 哈希。
3. `ReleaseCheck`：沿用已核验的无 seam Native，执行 `assembleDefaultRelease`，扫描 Release APK/DEX、
   merged manifest、字符串及 Native dynamic/static symbols；seam 类、JNI symbol、宏字符串和 intent
   action 必须零命中。本次构建产生的每个 Release split/universal APK 都写入 manifest 数组并逐一哈希、
   扫描，另明确标识唯一 universal 输出；禁止只扫描目录首项。仅运行时 `BuildConfig.DEBUG=false` 不足。

脚本对 WSL/Gradle 任一非零、缺工件、缺/重复 hash sentinel 或三方哈希不一致立即失败，并输出带 mode
和 SHA-256 的机器可读 manifest。含 seam QA APK 只用于授权隔离目录，不得作为发布包、候选包或
提交产物；QA 注入结果与 Candidate 非注入结果必须分栏记录，禁止拿 QA APK 冒充最终包。

设备矩阵由仓内唯一 `run_archive_device_fault_matrix.ps1` 驱动。脚本只接受并严格比较显式序列号
`192.168.192.159:5556`，依次执行 app APK 的 `adb -s ... install -r`、test APK 的
`adb -s ... install -r -t`，再以 `adb -s ... shell am instrument -w -r -e class ...`
调用 `is.xyz.mpv.test/androidx.test.runner.AndroidJUnitRunner`；禁止用会枚举设备的
`connectedAndroidTest`。`src/androidTest/java` 必须提供具体的
`ArchiveFaultInjectionInstrumentedTest`、`ArchiveRecoveryVerifierInstrumentedTest`、
`TextSaveFaultInjectionInstrumentedTest`、`TextRecoveryVerifierInstrumentedTest` 和
`CandidateSeamIsolationInstrumentedTest`；脚本维护显式 `class#method` allowlist，禁止占位类名、通配符
或由外部输入指定任意测试。

runner 在构造首条 ADB 命令前完成序列号与 universal 工件校验。`-SelfTest` 使用注入的命令记录器而非
真实 ADB：传入 5555、空值或其他序列号必须零调用失败；合法场景记录的每条 `adb` argv 必须精确包含
`-s 192.168.192.159:5556`，且禁止 `adb devices`、环境默认设备和 `connectedAndroidTest`。负向自测
不得连接或探测 5555。

每个场景固定为 `INLINE`、`HANDSHAKE_THEN_VERIFY` 或 `KILL_THEN_VERIFY`。`INLINE` 正常执行；
`HANDSHAKE_THEN_VERIFY` 在 READY 后仅接受计划 allowlist 中固定的第二客户端动作/目标，核对真实 SMB
share 结果后正常结束；两者都必须通过完整 runner 汇总。`KILL_THEN_VERIFY` 先异步启动 injector，待
非敏感 READY 包含场景 ID、阶段和已核对目标 PID 后，由脚本
对该 PID 执行预定义 `kill -9`。只有 READY 已验证、kill 命令成功且旧 PID 确认消失时，injector 的中止
才记为 `EXPECTED_INSTRUMENTATION_ABORT`；READY 前退出、PID 不匹配、未死亡或其他退出均失败。随后
启动新进程和独立 recovery verifier，以目录精确清单与 SHA 输出 PASS；不得要求被杀的 runner 自报
PASS，也不得用 Activity 销毁代替进程死亡。跨工件场景在 READY/kill 后覆盖安装 Candidate，再由只调用
生产恢复入口的 verifier 核验。

任何正常结束的 inline/verifier 调用都必须解析 AndroidJUnitRunner 完整输出：精确执行 1 个 allowlist
方法、`INSTRUMENTATION_CODE=-1`、唯一 `OK (1 test)`、0 failure/error/skipped，且不得出现
`FAILURES!!!`、ignored/assumption、abort、crash、`INSTRUMENTATION_FAILED` 或截断输出；ADB shell 退出 0
本身不构成 PASS。每次输出结构化 evidence JSON，绑定 scenario、class#method、QA/Candidate app/test
哈希、旧/新 PID、退出码、runner 汇总、目录清单 SHA 和最终状态。

runner 对连接/快照、install、READY、kill、旧 PID 消失、injector 输出收尾、应用重启和 verifier 分别
设置显式 deadline，禁止无界轮询。任何 deadline 到期先记 `UNKNOWN`，保存 stdout/stderr、当前 PID 与
目录只读取证，再取得已启动本地 adb 子进程的最终退出。每个 instrumentation 的设备内 watchdog 必须
短于对应 host deadline，并在正常/超时 `finally` 撤销 capability；真实 kill 导致整个进程消失时由
进程边界完成撤销。host 超时后必须用显式 5556 查询活动 instrumentation 和目标 PID；如果仍存活，
只允许对本轮记录的 QA package/PID 执行一次精确 fail-safe 终止并复查二者均消失，整轮仍判 FAIL/BLOCKED
并禁止安装 Candidate。必要时可终止本轮精确的本地主机 adb 进程，但这不能替代远端确认。不得反复
kill 应用、卸载、清数据、改 SMB 或静默重试。`finally` 释放进程句柄、流和精确本地临时文件；
UNKNOWN 最终只能收敛为有证据的 FAIL/BLOCKED。

每份构建 manifest 记录 app APK SHA-256；QA 另记录 test APK SHA-256。构建核验和每次安装前都必须从
磁盘重新计算并与 manifest 比较，任何漂移立即失败。每次安装后还必须用显式 5556 的 `pm path` 取得
app/test 实际 base APK，拉取到 `app/build/device-evidence/` 后重新计算 SHA-256，并分别绑定 QA app、
QA test 或 Candidate manifest；路径数量、包名、targetPackage、runner 或签名不符均失败。ReleaseCheck
不安装，但仍在构建门禁中按 manifest 重算本地 APK 哈希。设备 runner 在基线、QA 双 APK 安装后、QA 注入
后、Candidate 安装后和 Candidate 最终验收后获取结构化状态快照；每次检查 ADB 退出码、解析并比较
`firstInstallTime`，能 `run-as` 时解析并比较 `smb_roots_manual.xml` SHA-256。`run-as` 被策略拒绝时保存
原始错误并固定为 `CONFIG_FILE_HASH_NOT_AVAILABLE`，改由 SMB 根页面行数、顺序及逐屏证据人工比较；
禁止只打印输出却不判定。

QA 注入结束后必须全新构建并覆盖安装 Candidate；测试包可以保留，但 Candidate 没有 Native seam，
任何后续 instrumentation mutation 调用都必须失败且零副作用。禁止为切换工件执行 uninstall 或
`pm clear`。

## 测试和完成边界

- 压缩与文本使用两份独立测试计划，各自遵循 RED→GREEN→REFACTOR 和全量回归。
- Native Host 统一由仓内 `run_archive_host_tests.sh` 驱动，固定真实链接闭包，避免手工命令漂移。
- 最终 Native/APK 门禁顺序固定为：NDK 隔离构建 → 明确复制 `libplayer.so` → Gradle assemble →
  核对 WSL、`jniLibs` 和 APK 内嵌三方哈希；禁止先 assemble 再用旧 Native 做哈希结论。
- 注入场景只认 QA 哈希，非注入设备验收和最终状态只认随后全新构建/安装的 Candidate 哈希；Release
  零 seam 扫描缺失时不得完成代码门禁。
- QA 设备证据同时绑定 app/test APK 哈希与 runner；`DEVICE_PASS` 只能绑定 Candidate app/Native 哈希，
  不能绑定 QA app 或 androidTest APK。
- Gradle、Host、NDK 和静态门禁通过只能标为 `CODE_COMPLETE_HOST_PASS`。
- 仅允许向 `192.168.192.159:5556` 使用通用 APK `install -r`；禁止操作 5555、卸载、`pm clear`、
  清理或重配 SMB。
- 5556 真机夹具必须位于用户授权的可丢弃隔离目录，只清理本轮精确路径。
- 压缩需完成真实 SMB 单卷/分卷/密码/解压 SHA 闭环；TXT 需完成真实编码、编辑、冲突和边界矩阵，
  才能分别标记 `DEVICE_PASS`。
- Host/Fake 不替代真实 SMB rename、缓存、NT status、断网或超时；ADB/XML 不替代真实 IME、滚动和
  视觉验收；缺少安全注入或第二 SMB 客户端时相关项标记 `BLOCKED`。
- 未获得用户明确 Git 授权前，不暂存、不提交、不 push。
