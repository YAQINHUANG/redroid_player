# V1.9 SMB TXT 查看与编辑独立测试计划

**修订历史:**

- V1-V2 (2026-08-05): 建立文本读取、编码、分块查看、编辑生命周期、事务冲突与 5556 计划，并增加
  可信恢复、拒写锁、PRESENT/ABSENT、JNI、UTF-16 分块、wire 和构建证据。
- V3 (2026-08-05): 同步 V6 的 IndexNumber/storageIdentity、同 handle 恢复、registry 并发与崩溃窗、
  全量 Host、UI 原型逐屏和可执行 5556 配置保全证据。
- V4 (2026-08-05): 同步 V7 的 storageIdentity 可实现边界，并增加 TXT 读取全程拒写/拒删共享锁与
  第二客户端并发读取门禁。
- V5 (2026-08-05): 同步 V10 的不可变 parent-directory identity、逐级目录 handle guard、
  marker/registry 有界解析及 TXT 独立 5556 共享安全门禁。
- V6 (2026-08-05): 同步 V11 的 TextEditorActivity secure window、最近任务正文防泄露门禁，并修正
  shared registry 与单次 TXT 持久增量的证据口径。
- V7 (2026-08-05): 同步 V12 的 debug/androidTest/Host seam 隔离与 release 不可达门禁。
- V8 (2026-08-05): 同步 V13 的专用 qa build type、QA seam/Candidate/ReleaseCheck 三工件构建、
  哈希、安装与证据绑定顺序。
- V9 (2026-08-05): 同步 V14 的 qa androidTest APK、5556 定向 instrumentation runner、build 目录
  QA Native 隔离及 Candidate 拒绝残留测试调用门禁。
- V10 (2026-08-05): 同步 V17 的具体 Text injector/verifier、两阶段 kill、全工件与设备 APK 哈希、
  QA Native 快照、universal/签名/targetPackage、配置五快照及 5555 负向门禁。
- V11 (2026-08-05): 同步 V19 的完整 marker/第二客户端动作映射、runner 汇总、设备内 watchdog 与
  超时远端 instrumentation 单次 fail-safe 收尾。
- V12 (2026-08-05): 记录 V1.9 TXT 实现的 RED→GREEN→REFACTOR、Host 全量、Gradle、
  QaSeam/Candidate/ReleaseCheck 三工件和 Native 三方哈希；真实 5556 编码、IME、冲突和进程死亡矩阵
  因缺少安全夹具保持 `BLOCKED`。
- V13 (2026-08-06): 重跑最终 Gradle、Host 和三种变体，更新三方 Native/APK 哈希；补充 wire 畸形
  残余路径以及失败/未提交结果保持恢复 registry 的 fail-closed 回归，真实 5556 矩阵继续
  `BLOCKED`。
- V14 (2026-08-06): 在 5556 仅保留时间戳隔离的本地 TXT 夹具并确认应用没有本地到 SMB 的上传入口；
  夹具未用于伪造 SMB 验收。Candidate 安装后保留配置快照，真实 TXT 编码、边界、IME、冲突和进程死亡
  继续明确为 `BLOCKED/NOT_RUN`。
- V15 (2026-08-06): 共享安全复核补上恢复目录初始化失败即返回 `PROTOCOL` 的 fail-closed 契约；
  Candidate/ReleaseCheck 重新构建，TXT 真实 SMB 证据边界不变。
- V16 (2026-08-06): 最终 Candidate 5556 只读探针确认隔离目录 `list_dir` 可用，但视频属性 `smb_stat`
  无完成/失败终态；根目录 `172` 搜索 `txt` 返回“无匹配项目”。新增 Text 状态快照，真实 TXT 夹具、
  编辑和 IME 门禁继续保持 `BLOCKED/NOT_RUN`。
- V17 (2026-08-06): 继续 5556 只读探针时点击既有隔离 SMB 视频触发应用 ANR；系统 ANR 栈显示主线程
  与多个目录/stat worker 均在 `smb_add_root` 全局锁等待，未取得打开完成或稳定错误终态。进程被系统结束后
  仅以显式 `am start` 恢复到 Home/SMB 根；真实 TXT 入口仍无安全副本，编辑、保存、IME、冲突和返回滚动
  不执行、不升级为通过。
- V18 (2026-08-06): 针对共享 Native 根配置锁等待增加 `generation` 回归和锁边界修复。最终 Gradle 为
  28 个 XML、163 tests、0 failure、0 error、0 skipped，Host 10/10，Candidate Native 三方为
  `7AFF3341534B6BB118C0816A0267C99D2D54CB2E89D2FAA4DC77C1362DE1D7D9`，Candidate universal APK 为
  `E09A3E999ACEC1ABB49F2B7607B34762B01CF5737314C5A993256EA103B4F0D6`。最终 Candidate 5556 视频入口复测打开 SMB
  文件并命中 VAAPI，未出现本次新的 ANR；没有安全 TXT 副本，编码、2/10 MiB、编辑、IME、冲突、进程死亡和返回滚动
  继续 `BLOCKED/NOT_RUN`，不把入口探针升级为 TXT `DEVICE_PASS`。

> **执行要求:** 按 `docs/agent-workflow/PHASE-WORKFLOW.md` 的切片内环 ①→⑧ 执行。每个行为先有
> 可解释 RED，再做最小实现；禁止用替换字符、弱化大小边界或 Kotlin 预检绕过 Native 权威校验。

## 目标和状态边界

目标是在应用内部打开真实 SMB `.txt`：原始文件不超过 2 MiB 时可编辑和安全保存，大于 2 MiB 且
不超过 10 MiB 时分块只读查看；支持严格 UTF-8、UTF-8 BOM、GB18030 和统一换行文件。

| 状态 | 必须满足 |
| --- | --- |
| `RED_CONFIRMED` | 新测试只因缺少目标行为失败，现有基线仍绿 |
| `CODE_COMPLETE_HOST_PASS` | JVM、Native Host、NDK、APK、静态和相邻归档事务回归全绿 |
| `DEVICE_PASS` | 5556 真实 SMB 编码、边界、编辑、冲突、生命周期和大文件 UI 闭环通过 |
| `BLOCKED` | 缺少第二 SMB 客户端或安全网络注入时，明确保留对应真机项 |

Robolectric、Fake SMB、ADB XML 和历史截图都不能替代真实 IME、滚动、外部冲突和 SMB 事务验收。

## 开工前门禁

1. 压缩切片已达到 `CODE_COMPLETE_HOST_PASS` 并释放共享核心文件；压缩真机 `BLOCKED` 项可独立保留。
2. 稳定文件类型、路径/wire、真实错误码、可信 registry 和密码修复均直接复用，不在本切片另起实现。
3. 当前浏览导航 WIP 已稳定；`SmbEntry`、`FileBrowserFragment` 和滚动恢复只由一个集成 Agent 修改。
4. 新跑全量 JVM、Debug APK 和现有 Native Host 测试，记录数量、退出码和哈希。
5. 保存前复制一份用户授权隔离 TXT 夹具，禁止直接编辑唯一文件。
6. 未获用户明确授权时不执行 Git 暂存、提交或 push。

## 测试文件清单

### 新增 JVM/Robolectric 测试

- `app/src/test/java/is/xyz/mpv/text/TextFilePolicyTest.kt`
- `app/src/test/java/is/xyz/mpv/text/TextCodecTest.kt`
- `app/src/test/java/is/xyz/mpv/text/TextReadOnlyChunkerTest.kt`
- `app/src/test/java/is/xyz/mpv/text/TextEditorSessionTest.kt`
- `app/src/test/java/is/xyz/mpv/text/TextSaveCoordinatorTest.kt`
- `app/src/test/java/is/xyz/mpv/text/TextEditorActivityTest.kt`
- `app/src/test/java/is/xyz/mpv/text/TextEditorManifestContractTest.kt`
- `app/src/test/java/is/xyz/mpv/smb/SmbRepositoryTextFileTest.kt`
- `app/src/test/java/is/xyz/mpv/browser/FileBrowserTextOpenWiringTest.kt`

### 新增 androidTest

- `app/src/androidTest/java/is/xyz/mpv/text/TextSaveFaultInjectionInstrumentedTest.kt`
- `app/src/androidTest/java/is/xyz/mpv/text/TextRecoveryVerifierInstrumentedTest.kt`
- 复用 `app/src/androidTest/java/is/xyz/mpv/archive/CandidateSeamIsolationInstrumentedTest.kt`。

使用既有 `androidTestImplementation` AndroidX Test runner/JUnit；test applicationId 固定为
`is.xyz.mpv.test`，instrumentation targetPackage 固定为 `is.xyz.mpv`，禁止另建 runner。

### 复用构建配置

- `app/build.gradle`：必须已由共享/压缩切片建立 `buildTypes.qa`、`testBuildType="qa"`、固定
  testApplicationId/runner、`sourceSets.qa.jniLibs` 指向 `app/build/generated/archiveQaJniLibs/qa`，以及
  锁定的 `androidTestImplementation` JUnit 4.13.2、runner 1.5.2、rules 1.5.0、ext:junit 1.1.5。

TXT 切片不重复修改这段 DSL，只以 Gradle model/variant 任务测试证明
`assembleDefaultQa`/`assembleDefaultQaAndroidTest` 仍存在、qa 与 Debug 无 applicationId suffix 且签名
相同；配置缺失时先回到共享安全切片修复，禁止在 TXT 业务实现中临时另建 build type。

### 修改现有测试

- `SmbNativeSafetyWiringTest.kt`
- `SmbPathPolicyTest.kt`
- `SmbErrorCodeContractTest.kt`
- `ArchiveRecoveryRegistryTest.kt`
- `ArchiveTestSeamIsolationTest.kt`
- `BrowserScrollRestoreWiringTest.kt`
- `archive_transaction_test.cpp` 保持全绿，不改弱既有断言。
- `smb_directory_handle_guard_test.cpp` 复用压缩切片的目录 rebind 契约并保持全绿。
- `app/src/test/scripts/build_archive_variants.ps1` 复用并扩展 TXT Native/符号扫描目标。
- `app/src/test/scripts/run_archive_device_fault_matrix.ps1` 复用并增加 `-Suite Text` 场景过滤。

### 新增 Native Host 测试

- `app/src/test/cpp/smb_text_file_test.cpp`
- 统一注册到 `app/src/test/cpp/run_archive_host_tests.sh`，允许 `--filter smb_text`，禁止第二套 runner。

Host runner 把 JNI 源码复制到 WSL 本地临时目录，显式列出编译闭包，并使用：

```text
-std=c++11 -Wall -Wextra -Werror -pthread
-fsanitize=address,undefined -fno-omit-frame-pointer
ASAN_OPTIONS=detect_leaks=1
```

它必须同时执行 `archive_transaction_test`，证明文本事务改动没有破坏既有解压保存语义。

## Task 1：文件入口和字节边界 RED

`TextFilePolicyTest` 与浏览器接线测试覆盖：

- 仅大小写不敏感的 `.txt` 打开编辑器；`.TXT` 接受。
- `.log`、`.md`、`.json`、Office、PDF 和无扩展名即使共享文档图标也不进入。
- 选择模式点击 `.txt` 只切换选择；普通模式才打开。
- Activity 只接收 `rootId` 和共享内相对路径，不接收正文、凭据或密码。
- 初次 Native read 从配置根到 parent 逐级取得 ShareAccess=READ|WRITE、拒绝 DELETE 的目录 handle，
  每级验证 DIRECTORY、非 reparse 与 IndexNumber；相对层级 64 接受、65 在正文读取前拒绝。
- read result 把 `storageIdentity + parentDirectory IndexNumber` 固化进仅内存 `TextEditorSession`；不得
  写入 Intent、Bundle、SavedState 或本地草稿。保存/重新创建/force 只能比对该身份，不能采纳保存时
  路径的新目录身份。
- `REGULAR_FILE` 接受；目录、SYMLINK、OTHER 在 Kotlin 和 Native 两层拒绝。
- wire 类型固定 OTHER=0、REGULAR=1、DIRECTORY=2、SYMLINK=3；未知整数按 OTHER 拒绝。
- 时间使用 availability 加 1601 epoch 的 100 ns ticks；文件身份使用 storageIdentity 加
  `FILE_INTERNAL_INFORMATION.IndexNumber` 的 availability/16 位小写 hex。SMB2 CREATE handle
  FileId、0 和 JSON 数值型拒绝。共享向量覆盖 Kotlin→JSON→JNI→Native。
- storageIdentity 至少绑定规范 host、port、share、配置 root、volume serial 与根目录 IndexNumber；
  server GUID 仅在当前 libsmb2 公共 API 可可靠取得时加入，client GUID 不得替代。必需卷/根身份缺失
  时恢复 fail closed，且不得修改独立 `github/libsmb2` 仓补接口。
- 2 MiB - 1、等于 2 MiB 可编辑；加 1 字节只读。
- 10 MiB - 1、等于 10 MiB 可查看；加 1 字节在分配正文前拒绝。
- 保存上限按编码后字节数，不按 Kotlin 字符数。
- 负大小、Long 溢出、畸形类型和路径在 JNI 前拒绝。

预期首轮 RED：缺少 `TextFilePolicy`、`TextEditorActivity` 和浏览器 `.txt` 分支。

## Task 2：Native 原始读取和指纹 RED

`smb_text_file_test.cpp` 使用可故障注入 RemoteOps，覆盖：

- read result 为 `code + raw bytes + fingerprint`，正文不经过 JSON、Base64 或全局 last-error。
- 初读目录 guard 保持到目标文件 handle 成功打开并完成首次 fstat；之后由文件 handle 的拒写/拒删
  share 保护读取，不能在目录身份校验后重新按未绑定路径 open。
- 读取以 READ、ShareAccess=READ 打开单一 handle，拒绝其他 write/delete，并从首次 fstat、分块 read、
  末次 fstat/SHA 到关闭始终使用该 handle；sharing violation 在返回正文前映射为 `FILE_IN_USE=10`。
- 指纹包含稳定类型、大小、高精度 last-write time、可用 change time 和 SHA-256。
- 指纹的存储/文件身份还包含 storageIdentity 与 IndexNumber；真实 NAS 必须验证 rename、close、reopen
  和断线重连后稳定，0/变化时恢复 fail closed。
- 10 MiB 整成功；10 MiB + 1 在 open/read 分配前拒绝。
- short read 循环读取；未到 EOF 的 zero read 为协议错误。
- 提前 EOF、读取中增长、读取中缩短、结束时类型或时间变化返回 `REMOTE_CHANGED`。
- 读取同步点尝试第二 handle 写入、truncate、rename 或 delete 必须因 share-write/share-delete 被拒；
  路径替换不能让读取切换到另一对象。同大小、伪造相同时间戳的并发写也不得产生混合正文。
- 读取中取消不返回部分正文；关闭句柄后只返回稳定取消码。
- AUTH、PERMISSION、TIMEOUT、NETWORK 分别保留，不统一折叠。
- 超限累计、`size_t/jsize/jbyteArray` 转换和分配失败不崩溃、不截断成功。
- JNI byte-array 薄 adapter 的 Host fake 分别使 allocate、region-copy 和 exception-check 失败，动态
  断言 Native 缓冲释放；5556 JNI smoke 再覆盖真实 10 MiB 数组。纯 RemoteOps 测试不能冒充 JNI。

`SmbNativeSafetyWiringTest` 静态检查：

- JNI 方法签名和 Kotlin 结构化 DTO 一致。
- 文本字节不进入 `jstring`、日志、异常消息或 Intent。
- Native 和 Repository 都执行 10 MiB 二次上限。
- 静态接线断言 CREATE ShareAccess 只允许 READ，禁止为了兼容失败而退化为 share-write/share-delete。

预期首轮 RED：当前无文本 Native 入口，现有 SHA 失败只返回空值且不能表达稳定错误。

## Task 3：严格编码、二进制和换行 RED

`TextCodecTest` 使用固定字节夹具，覆盖：

### 编码

- UTF-8 无 BOM 严格解码和保存。
- UTF-8 BOM 打开后正文不含 BOM，保存时 BOM 恰好一次。
- 无 BOM 的非法 UTF-8 回退到严格 GB18030。
- GB18030 中文、ASCII 和四字节字符往返一致。
- UTF-8 与 GB18030 均失败时返回不支持编码，不插入 `U+FFFD`。
- UTF-16LE、UTF-16BE、UTF-32LE、UTF-32BE BOM 在普通解码前明确拒绝。
- 空文件按 UTF-8 无 BOM 可编辑。
- 保存时未配对高/低代理项失败，远端不写入。

### 二进制控制字符

- TAB、LF、CR 接受。
- NUL、其余 C0 以及 C1 控制字符拒绝，即使 GB18030 decoder 可以产生字符。
- 拒绝结果不包含原始正文或敏感字节摘要。

### 换行

- 全 LF、全 CRLF、全 CR 分别可编辑并逐字节保持。
- 无换行文件新增行时使用 LF。
- 混合 LF/CRLF、LF/CR、CRLF/CR 和三者混合均只读，显示稳定原因。
- 末尾有换行与无换行在保存后保持。
- 未修改内容不触发编码或远端保存。

预期首轮 RED：缺少严格 `TextCodec`，V1 的“主要换行风格”行为被新测试明确否定。

## Task 4：大文件分块查看 RED

`TextReadOnlyChunkerTest` 覆盖：

- 大于 2 MiB 且不超过 10 MiB 只产生只读 chunk model，不创建编辑 model。
- 单块最多 65536 个 UTF-16 code unit；总内容可无损重组为原解码文本。
- 恰好 65536、加一、surrogate pair 和 CRLF 落在边界处的分块结果固定。
- 一个 10 MiB 无换行长行必须被切成多个块。
- CRLF 不被错误切成两个可见字符；UTF-16 surrogate pair 不在块边界拆开。
- 10 MiB 大量短行和单长行最多 161 块，块数、索引和滚动定位稳定。
- RecyclerView 只绑定可见块；静态接线禁止把完整大文本传给单个 TextView/EditText。
- Activity 销毁后 chunk 构建迟到结果被代次门禁丢弃。

Robolectric 性能数字只作回归参考；5556 的首屏和滚动才是 UI 性能门禁。

预期首轮 RED：当前没有 chunk model 或只读 RecyclerView。

## Task 5：编辑会话和进程生命周期 RED

`TextEditorSessionTest` 与 Activity 测试覆盖：

- 可编辑文本只存在非 `SavedStateHandle` ViewModel，`saveEnabled=false`。
- Intent、Bundle、saved instance state 和 task snapshot 不含文本。
- Activity 在正文绑定前取得 `SecureWindowLease` 并设置 `FLAG_SECURE`；销毁时先清 View/ViewModel
  引用再释放。预先存在或嵌套 secure flag 不得误清，返回普通浏览页后恢复原截图能力。
- 旋转后在同一进程恢复内容、光标、滚动和脏标记。
- Activity 后台/前台保持进程内状态，不自动保存远端。
- 进程死亡后不恢复未保存内容；重新打开从 SMB 读取，远端 SHA 不变。
- 加载代次使 Activity 销毁后的迟到 read 失效。
- 保存中返回不重复发起 save；完成结果只交付当前 Activity 代次。
- 只读返回直接关闭；脏内容返回提供“保存、放弃、取消”。
- 保存失败保留编辑内容和脏标记；放弃只丢本地内存，不写 SMB。
- 连续点击保存只产生一个 Native transaction。

预期首轮 RED：缺少 `TextEditorSession`，且没有显式 SavedState 禁止契约。

## Task 6：事务内冲突校验 RED

### 6.1 指纹契约

`TextSaveCoordinatorTest` 冻结：

- 初次 read 指纹绑定当前编辑 baseline。
- baseline 远端版本为 `PRESENT(fingerprint)` 或 `ABSENT`，不能用空 fingerprint 表示删除。
- Kotlin `stat/SHA` 只允许做提前提示，Native 仍必须执行权威比较。
- change time 在 rename 前用于快速变化信号；rename 后内容身份以类型、大小、last-write time 和
  SHA-256 为准，避免服务器因 rename 更新 change time 造成假冲突。
- force authorization 只绑定 Native 返回的实际冲突指纹，不能是布尔永久开关。
- PRESENT 在保存前变为 ABSENT 时只提供“重新创建”和“取消/返回目录”；重新创建授权只绑定
  ABSENT。发布前路径再次出现时返回新的 PRESENT 冲突。

### 6.2 Native 保存顺序

`smb_text_file_test.cpp` 逐步断言：

1. 编码后字节不超过 2 MiB，此时不触碰 SMB。
2. 先从配置根重新取得完整目录 guard，并与 session 固化的 storageIdentity/parent IndexNumber 比较；
   失配以 `REMOTE_CHANGED` 在零 SMB mutation 下失败。匹配后才创建未授权基础 registry，发布并授权
   含计划路径的 WRITING marker，exclusive create temp；查询并授权 IndexNumber 后才写数据。关闭后
   授权 `complete=true`、大小、mtime 和 SHA。
3. 通过 SMB2 CREATE 取得 READ+DELETE、ShareAccess=READ 的原文件 handle；sharing violation 返回
   `FILE_IN_USE=10`。在同一 handle 上读取改名前元数据与 SHA，尚不 rename。
4. 发布并授权 PREPARED，随后在同一 handle 上把 `original -> backup` no-replace rename。
5. 版本不匹配则通过已校验 backup handle no-replace 恢复，清理已验证 temp，返回
   `REMOTE_CHANGED + actualVersion`。
6. 匹配后通过已校验 temp handle no-replace 发布 original，再发布并授权 COMMITTED。
7. 在同一拒写/拒删 backup handle 上二次校验并 SetDisposition/Delete；远端清理完成后最后移除
   registry 条目。身份变化只保留 residual，不按路径 unlink。

### 6.3 并发矩阵

- 大小变化、last-write time 变化、SHA 变化但大小相同。
- Kotlin 预检后、Native rename 前发生变化。
- 初读后、保存/force 前 parent 被 rename 并在原路径重建时，session 目录身份失配；基础 registry、
  marker 和 temp 均不得创建，force 指纹不能绕过目录 rebind。
- 事务开始前已有写句柄时拒写 CREATE 必须失败为 FILE_IN_USE，原文件不变。
- 目录 guard 持有期间，在首 marker、temp create、original→backup、temp→original 和恢复 mutation 前
  尝试 rename target/祖先目录，必须被 share-delete 拒绝；模拟断线后先重取整条 chain。
- 在首次 hash 前/中和最终复核前的可控同步点修改 backup，必须检测；若新文件已发布，保留 backup
  并返回 `committed=true` 外部修改残留警告。
- 首次冲突提示后再次变化，旧 force 指纹失效并重新提示。
- 冲突文件变为 ABSENT；一次性“重新创建”只在路径持续不存在时成功。
- 原路径在 backup 后被外部重建时 no-replace 发布失败，外部文件保留。
- 重新加载前二次确认，取消重新加载保留编辑内容。
- 精确 force 指纹未再变化时允许保存，成功后授权立即销毁。

原路径被外部重建时不得覆盖新文件；backup 作为精确 residual 返回，并显示人工恢复提示。

测试只承诺拒写句柄持有及最终复核覆盖的可观察事务窗口；不宣称 SMB 提供跨客户端 CAS。若服务器
忽略共享语义，最终复核异常必须 fail closed 或 committed-warning，不能删除 backup。

预期首轮 RED：当前事务只记录“目标是否存在”，提交前不验证被替换内容身份。

## Task 7：保存故障矩阵和终态 RED

### 7.0 可信进程死亡恢复

TXT 复用 `ArchiveRecoveryRegistryTest` 和统一 Native transaction marker：

- 新保存和恢复都必须先取得从配置根到 parent 的目录 handle chain；新保存与 session 固化身份失配
  返回 `REMOTE_CHANGED`，恢复与 registry 身份失配返回 `RECOVERY_UNTRUSTED`。两者在基础 registry/
  首 marker 前失败且零 SMB mutation。
- 远端首个 WRITING marker 前只创建 rootId/dir/token 的未授权基础 registry 条目；marker 写闭并校验后，
  才原子写入 authorized generation 与 marker hash，之后才允许 mutation。
- 远端 marker 使用安装级 HMAC，状态为 WRITING、PREPARED、COMMITTED；marker 获本地授权后才
  允许对应 mutation。
- 未登记、复制、重放、篡改、HMAC 失败、registry 缺失或损坏均返回
  `RECOVERY_UNTRUSTED=20`，不修改 SMB。
- registry 与 marker 绑定 storageIdentity 和目标目录 IndexNumber；rootId 复用、share/端点/卷或目录
  替换均 fail closed。
- registry 使用进程 mutex 与独立 `recovery-registry.lock` 跨进程锁；`.lock` 在安装生命周期内不被
  atomic replace 或删除，禁止锁 registry inode。HMAC key 首次创建也在该锁内。
- 锁覆盖 fresh read/merge、temp fsync、registry atomic replace 和 parent-directory fsync；两个真实
  进程在 replace barrier 并发授权/删除不得丢 token。分别在持锁进程 replace 前、replace 后
  `kill -9`，重启后只能看到完整旧版或完整新版，不能只用线程或进程内 mutex 代替。
- TXT 保存、压缩和恢复进入同一目录事务协调器；registry 锁内不得执行 SMB I/O。
- PREPARED/COMMITTED 恢复以 temp/original/backup 的 IndexNumber、大小、mtime 和 SHA 证明归属。
  恢复通过同一 READ+DELETE、ShareAccess=READ handle 完成校验与 SetDisposition/Delete 或 no-replace
  rename；外部重建、身份不可用或变化时保留所有文件并报告精确 residual。
- registry 精确授权的 marker 缺失/损坏时零 mutation；只忽略更高未授权 pending，绝不回退旧代次。
- WRITING marker 获授权后才 exclusive create temp；取得并授权 IndexNumber 后才写数据。半写、无
  身份或内容变化的 temp 永不按路径删除。
- marker raw 上限 2 MiB、TXT mapping 上限 3；registry raw 上限 2 MiB、token 上限 256。固定 header
  先以实际大小和溢出安全 length 校验，raw bytes 有界流式 SHA/HMAC 并常量时间比较，通过后才按
  count 分配和解析。
- 有效 3 mappings 与 256-token registry 接受；恶意磁盘中的 4 mappings、257 entries、2 MiB+1、
  截断、尾随、未知 version/phase、generation 0、重复 token/generation/字段、映射冲突、length 回绕
  或 HMAC 错误均 `RECOVERY_UNTRUSTED` 且零 SMB mutation。
- 已合法达到 256 token 或新增序列化后超过 2 MiB 时，第 257 个新任务以 `TOO_LARGE=14` 在首个远端
  写入前失败；不能把合法边界误判为不可信，也不能扫描/降级其他 generation。
- TXT 暂停/故障注入 seam 只来自专用 debuggable `src/qa`、`src/androidTest`、Host test 和
  `qaImplementation`/`androidTestImplementation`；Native 仅在 `NASPLAYER_TEST_SEAMS=1` 的 qa 构建中
  存在，普通 Debug/Release 不定义。Android DSL 显式设置 `testBuildType = "qa"`、
  `testApplicationId = "is.xyz.mpv.test"` 和 `AndroidJUnitRunner`。设备入口同时要求
  `BuildConfig.DEBUG`、非导出进程内
  API 与 instrumentation 随机 capability，只接受当前 token/目录和预定义 phase/error，拒绝任意路径、
  marker bytes、key、正文及通用 mutation 参数。
- QA Native 只生成到 `app/build/generated/archiveQaJniLibs/qa/x86_64/` 并由 qa source set 引用；禁止
  写入 `src/qa/jniLibs`。每次 QA 构建前清空经解析确认位于 `app/build/` 的精确生成目录，构建后只允许
  `qa/x86_64/libplayer.so`；QaSeam 前后全部非 `build/` `.so` 的规范路径与 SHA-256 快照必须完全相同，
  能发现已有 `app/src/main/jniLibs` 被误覆写，并在 `finally` 删除本轮精确 WSL 临时目录。
- capability 不落盘、不进日志并在任务/进程/instrumentation 结束时失效。seam-free Debug/Release NDK
  与 `assembleDefaultRelease` 后扫描 DEX、merged manifest、字符串及 Native symbols，seam 类、JNI
  symbol、宏字符串和 intent action 必须零命中；含 seam QA APK 不得作为 Candidate、发布包或提交产物。
- `build_archive_variants.ps1` 必须为 TXT 改动重新生成 `QaSeam`、`Candidate`、`ReleaseCheck` 三份
  manifest；QaSeam 定义宏并执行 `assembleDefaultQa assembleDefaultQaAndroidTest`，manifest 记录
  app/test APK 路径与 SHA-256、签名、test applicationId、targetPackage、精确 runner、唯一
  `UNIVERSAL` output type 与空 ABI filters；Candidate 全新无宏 NDK 后执行
  `assembleDefaultDebug`，ReleaseCheck 执行 `assembleDefaultRelease`。每份检查退出码、唯一 hash
  sentinel、工件和 WSL/jniLibs/APK 三方哈希；QaSeam 要求 symbol 存在，后二者要求零命中。ReleaseCheck
  必须列出并逐一扫描本次生成的全部 split/universal APK，不能只取目录首项。

Host runner 用父子进程同步后 `kill -9`，逐点覆盖：本地基础登记后/远端 marker 前、marker 已验证但
registry 未授权、registry 已授权但 mutation 未开始、temp 创建后身份未授权、temp 部分写入、
PREPARED 后、`original -> backup` 后、`temp -> original` 后、COMMITTED 后、backup 清理前、远端
清理完成但 registry 条目未移除。前述握手窗口必须零越权 mutation；每次由全新恢复进程核对精确
目录与 SHA，不得用析构或普通 Activity 销毁代替。

- 另测两个 TXT、TXT+压缩并发 registry 更新，更新中 kill 后所有其他 token 条目仍完整；活动 TXT
  保存时目录刷新/恢复必须跳过同 session token。
- 在身份校验完成与 delete/rename 间注入外部路径替换，必须因 share-delete 被拒或保留外部对象。

Native 与 Coordinator 对每个位置注入 AUTH、PERMISSION、TIMEOUT、NETWORK、NO_SPACE、取消和协议错误：

- temp open、short write、zero write、close。
- rename 前 stat、`original -> backup`、backup read/hash。
- mismatch 后 `backup -> original` 恢复。
- `temp -> original`、backup unlink、temp unlink。
- 事务写入中取消与进入 rename 提交边界后的取消。

必须断言：

- 未提交失败：原文件 SHA 不变，编辑内容和脏标记保留。
- rollback 失败：不覆盖任何外部新文件，精确列出 backup/temp 残留。
- `temp -> original` 已成功而 backup 删除失败：结果为
  `SAVED_WITH_RESIDUAL_WARNING`，刷新 baseline、清除脏标记，不提示用户再次保存。
- 成功：返回新指纹，清除 dirty 和一次性 force authorization。
- `residualPaths` 只包含本 token 精确路径，禁止 glob 或其他目录。
- Activity 销毁后的终态不会更新旧 UI，但 committed 结果可由浏览器回传刷新原目录。

预期首轮 RED：当前 UI/Repository 不能区分 committed warning 与未保存失败。

## Task 8：Manifest、浏览器和 UI RED

### Manifest

`TextEditorManifestContractTest` 断言：

- `TextEditorActivity` 已注册且 `exported=false`。
- 不声明 `ACTION_VIEW text/plain`。
- 不新增 FileProvider、URI grant 或外部应用 chooser。
- Activity 使用与浏览器隔离的浅暖蓝主题。

### 浏览器回传

- `.TXT` 普通点击只传 rootId/path；选择模式不打开。
- 保存 `SAVED` 或 committed warning 后只刷新原目录。
- 未提交失败、取消或只读返回不做无关根刷新。
- 返回保持原目录和滚动；若原条目仍存在，优先保持其可见位置。

### 可见状态

- 可编辑、文件较大只读、混合换行只读、不支持编码和超过 10 MiB 的提示互不混淆。
- 保存按钮只在可编辑且 dirty 时可用；保存中禁重复提交。
- 返回三选项、冲突三选项和 committed 残留警告文案有 Robolectric 断言。
- 错误详情显示脱敏相对路径和稳定类别，不显示正文、凭据或英文底层错误字符串。
- `SmbErrorCodeContractTest` 断言 0 至 20、99 与 Native 数值完全一致；`ENOSPC/EDQUOT`、disk full、
  quota exceeded 映射 NO_SPACE=13，大小/冲突/编码/二进制分别为 14/15/17/18。

### UI 原型与逐屏门禁

- 冻结 `docs/design/ui-prototype-v3.html` 的屏③浏览器普通态、屏④选择态和 V3.5 路径/返回布局；
  `.txt` 入口不得改变屏④的选择语义或浏览器滚动。
- `TextEditorActivity` 使用隔离的 `AppTheme.Browser` 浅暖蓝上下文，保持
  `ui_acc=#185FA5`、`ui_acc2=#85B7EB`，不修改播放器和 Preference 主题。
- 5556 只保存浏览器 TXT 入口、secure-block 结果和返回浏览器且原条目仍可见的设备截图。
  `TextEditorActivity` 因 `FLAG_SECURE` 不保存正文、编辑器、IME 或冲突对话框截图/XML。
- 编辑、10 MiB 只读、混合换行、编码错误、PRESENT/ABSENT 冲突、保存失败、committed warning 与
  横屏布局使用无真实正文的 Robolectric 渲染证据，并在 5556 人工检查文件名、状态、保存按钮、
  IME 遮挡、滚动和对话框按钮不裁切、不重叠；自动证据不能替代人工可读性验收。

## RED 执行命令

在 `github/mpv-android`：

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'

.\gradlew.bat :app:testDefaultDebugUnitTest `
  --tests 'is.xyz.mpv.text.TextFilePolicyTest' `
  --tests 'is.xyz.mpv.text.TextCodecTest' `
  --tests 'is.xyz.mpv.text.TextReadOnlyChunkerTest' `
  --tests 'is.xyz.mpv.text.TextEditorSessionTest' `
  --tests 'is.xyz.mpv.text.TextSaveCoordinatorTest' `
  --tests 'is.xyz.mpv.text.TextEditorActivityTest' `
  --tests 'is.xyz.mpv.text.TextEditorManifestContractTest' `
  --tests 'is.xyz.mpv.archive.ArchiveRecoveryRegistryTest' `
  --tests 'is.xyz.mpv.archive.ArchiveTestSeamIsolationTest' `
  --tests 'is.xyz.mpv.smb.SmbRepositoryTextFileTest' `
  --tests 'is.xyz.mpv.smb.SmbErrorCodeContractTest' `
  --tests 'is.xyz.mpv.smb.SmbNativeSafetyWiringTest' `
  --tests 'is.xyz.mpv.browser.FileBrowserTextOpenWiringTest' `
  --rerun-tasks
```

首轮必须因目标类、Activity 或行为不存在而 RED。环境、共享 Gradle 产物或旧回归失败不算有效 RED，
需先按系统化调试取得首个真实根因。

## GREEN 与全量门禁

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --rerun-tasks
if ($LASTEXITCODE -ne 0) { throw '全量 Gradle 单测失败' }
```

Native Host 唯一入口：

```powershell
wsl.exe -d Ubuntu -- bash -lc `
  'cd /mnt/e/Qin/ai/redroid_player/github/mpv-android && bash app/src/test/cpp/run_archive_host_tests.sh --filter smb_text'
if ($LASTEXITCODE -ne 0) { throw 'TXT Native Host runner 失败' }
```

定向 GREEN 后还必须无过滤运行同一 runner，回归压缩、解压、registry 和文本全部 Native 测试：

```powershell
wsl.exe -d Ubuntu -- bash -lc `
  'cd /mnt/e/Qin/ai/redroid_player/github/mpv-android && bash app/src/test/cpp/run_archive_host_tests.sh'
if ($LASTEXITCODE -ne 0) { throw '全量 Native Host runner 失败' }
```

最终组装顺序必须是 Host GREEN 后先 NDK、再复制、最后 assemble：

```powershell
$nativeBuildOutput = (@'
set -euo pipefail
workdir=$(mktemp -d /home/huang/build/v19-text-native.XXXXXX)
trap 'rm -rf -- "$workdir"' EXIT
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

最终三工件不得由手工片段拼装，统一执行并核验仓内脚本：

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
if ($LASTEXITCODE -ne 0) { throw 'TXT 归档构建模式失败: QaSeam' }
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
    if ($LASTEXITCODE -ne 0) { throw "TXT 归档构建模式失败: $mode" }
}
$qa = Get-Content -Raw 'app/build/archive-variants/qa-seam/manifest.json' | ConvertFrom-Json
$candidate = Get-Content -Raw 'app/build/archive-variants/candidate/manifest.json' | ConvertFrom-Json
$release = Get-Content -Raw 'app/build/archive-variants/release-check/manifest.json' | ConvertFrom-Json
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
if (-not $qa.seamPresent -or $candidate.seamPresent -or $release.seamPresent) {
    throw '三工件 seam 状态非法'
}
foreach ($item in @($qa, $candidate, $release)) {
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

脚本必须设置 `testBuildType = "qa"`，QaSeam 的 Native 仅位于
`app/build/generated/archiveQaJniLibs/qa/x86_64/`，且构建 app/androidTest 两个 APK。每次 QaSeam 前安全
清空精确 build 生成目录，构建后只有一个白名单 `.so`，前后非 `build/` `.so` 路径/哈希完全相同。
QA/Candidate 通过 Gradle output metadata 唯一选择无 ABI filter 的 universal APK；ReleaseCheck 对本次
全部输出逐一扫描。禁止调用 `connectedAndroidTest`。Candidate 和 ReleaseCheck 必须在 QA 后用无 seam
Native 全新构建。

静态与审核门禁：

- Markdownlint、`git diff --check`、UTF-8 和 CodeGraph sync。
- Manifest 解析，不靠源码字符串猜测 exported/intent-filter。
- 敏感信息扫描覆盖 log、exception、Bundle、Intent、notification 和测试夹具。
- 运行现有全部 archive、SMB、file-operation、browser scroll/return 回归。
- 独立 Agent 审核需求、Native 事务、编码、生命周期、UI、交叉调用和文档。

所有自动化要求 0 failure、0 error；skipped 逐项说明。Host 通过不能替代 NDK/JNI。

## 5556 真实 SMB 闭环

### 安全边界

- 仅使用 `192.168.192.159:5556`，通用 APK `install -r`。
- 禁止操作 5555、卸载、`pm clear`、清空应用数据、删除或重建 SMB 配置。
- 先确认可丢弃目录，例如 `v19_qa_YYYYMMDD_HHmmss/text/`。
- 所有 TXT 都是测试副本；第二客户端只修改本轮 `conflict.txt`。
- 所有 ADB 命令显式 `-s 192.168.192.159:5556`。基线、QA 双 APK 安装后、QA 全部注入后、Candidate
  安装后和 Candidate 最终验收后共五个结构化状态快照必须程序化比较一致，证明没有 uninstall、
  `pm clear` 或重配；禁止只打印命令输出。

```powershell
$serial = '192.168.192.159:5556'
$qa = Get-Content -Raw 'app/build/archive-variants/qa-seam/manifest.json' | ConvertFrom-Json
$candidate = Get-Content -Raw 'app/build/archive-variants/candidate/manifest.json' | ConvertFrom-Json
$deviceRunner = 'app/src/test/scripts/run_archive_device_fault_matrix.ps1'
$stateDir = 'app/build/device-evidence/text-state'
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
& pwsh -NoProfile -File $deviceRunner -Action RunQaOnly -Suite Text -Serial $serial
if ($LASTEXITCODE -ne 0) { throw '5556 TXT QA 两阶段故障矩阵失败' }
& pwsh -NoProfile -File $deviceRunner -Action PrepareCrossArtifact -Suite Text -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'TXT QA 跨工件 PREPARED 注入失败' }
& pwsh -NoProfile -File $deviceRunner -Action CaptureAndCompareState -Serial $serial `
  -Label qa_injection_done -Baseline "$stateDir/baseline.json" -OutputDirectory $stateDir
if ($LASTEXITCODE -ne 0) { throw 'QA 注入后状态变化' }
& pwsh -NoProfile -File $deviceRunner -Action InstallCandidate -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'Candidate 安装或设备 APK 哈希绑定失败' }
& pwsh -NoProfile -File $deviceRunner -Action CaptureAndCompareState -Serial $serial `
  -Label candidate_installed -Baseline "$stateDir/baseline.json" -OutputDirectory $stateDir
if ($LASTEXITCODE -ne 0) { throw 'Candidate 安装后状态变化' }
& pwsh -NoProfile -File $deviceRunner -Action VerifyCrossArtifact -Suite Text -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'TXT Candidate 跨工件恢复验证失败' }
& pwsh -NoProfile -File $deviceRunner -Action VerifyCandidateIsolation -Suite Text -Serial $serial
if ($LASTEXITCODE -ne 0) { throw 'Candidate seam 隔离验证失败' }
```

`-SelfTest` 使用注入命令记录器，不调用真实 ADB：5555、空值或其他序列号必须在首条 ADB 前失败；
合法路径的每条 argv 都必须含精确 `-s 192.168.192.159:5556`，且零 `adb devices`、零默认设备和零
`connectedAndroidTest`。`VerifyLocalArtifacts` 每次安装前重算 QA app/test、Candidate、ReleaseCheck
APK 哈希，并核对 universal output、签名、targetPackage 和 runner。安装后用显式 5556 的 `pm path`
取得 app/test 唯一 base APK，拉取到 `app/build/device-evidence/` 重算并绑定对应 manifest；ReleaseCheck
不安装但全部 split/universal 输出均本地重算和扫描。

`CaptureState` 检查 `dumpsys package` 退出码并解析唯一 `firstInstallTime`；`run-as` 成功时解析唯一配置
SHA，失败时保存 stderr/exit code 并写 `CONFIG_FILE_HASH_NOT_AVAILABLE`。五快照与 baseline 比较；若
两边均无配置哈希，则生成强制人工 SMB root 行数、顺序和逐屏证据清单，不能静默通过。

TXT QA 场景只允许以下 `class#method`：

| 场景 | 模式 | Injector | 第二客户端固定动作/目标 | 新进程 verifier | 工件 |
| --- | --- | --- | --- | --- | --- |
| marker copy | `INLINE` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#markerCopyIsRejected` | — | — | QA |
| marker replay | `INLINE` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#markerReplayIsRejected` | — | — | QA |
| marker tamper | `INLINE` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#markerTamperIsRejected` | — | — | QA |
| 授权 marker 缺失 | `INLINE` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#authorizedMarkerMissingIsRejected` | — | — | QA |
| registry unavailable | `INLINE` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#registryUnavailableIsRejected` | — | — | QA |
| 初读后 parent rebind | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#parentRebindBeforeMarkerIsRejected` | parent rename 到夹具 sibling，并在原相对路径重建 | — | QA |
| 读取中拒写/拒删 | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#readHandleRejectsExternalMutation` | 对当前 TXT 依次 write、truncate、rename、delete，均应 sharing violation | — | QA |
| 首 marker 目录 guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#guardAtFirstMarkerRejectsCurrentAndAncestorRename` | 依次 rename parent 与夹具内直属祖先，均应 sharing violation | — | QA |
| temp create 目录 guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#guardAtTempCreateRejectsCurrentAndAncestorRename` | 依次 rename parent 与夹具内直属祖先，均应 sharing violation | — | QA |
| original→backup guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#guardAtBackupRenameRejectsCurrentAndAncestorRename` | 依次 rename parent 与夹具内直属祖先，均应 sharing violation | — | QA |
| temp→original guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#guardAtFinalRenameRejectsCurrentAndAncestorRename` | 依次 rename parent 与夹具内直属祖先，均应 sharing violation | — | QA |
| recovery mutation guard | `HANDSHAKE_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#guardAtRecoveryRejectsCurrentAndAncestorRename` | 依次 rename parent 与夹具内直属祖先，均应 sharing violation | — | QA |
| temp 身份未授权 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#tempBeforeIdentityReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#tempBeforeIdentityIsPreserved` | QA |
| temp 部分写入 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#tempPartialWriteReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#tempPartialWriteIsPreserved` | QA |
| PREPARED 后 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#preparedReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#preparedRecoveryIsAtomic` | QA |
| backup rename 后 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#backupRenamedReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#backupRecoveryIsAtomic` | QA |
| final 发布、COMMITTED 前 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#finalBeforeCommitReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#finalPublishRecoveryIsAtomic` | QA |
| COMMITTED 后 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#committedBeforeCleanupReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#committedCleanupIsSafe` | QA |
| 远端清理后、registry 移除前 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#remoteCleanupBeforeRegistryRemovalReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#registryCleanupIsIdempotent` | QA |
| PREPARED 跨工件 | `KILL_THEN_VERIFY` | `is.xyz.mpv.text.TextSaveFaultInjectionInstrumentedTest#preparedForCandidateReady` | — | `is.xyz.mpv.text.TextRecoveryVerifierInstrumentedTest#candidateRecoversPreparedState` | Candidate |

`INLINE` 正常结束；`HANDSHAKE_THEN_VERIFY` 在 READY 后由授权第二 SMB 客户端于 deadline 内执行固定
write/delete/rename 尝试，再由同一测试核对 sharing violation 与身份；缺第二客户端则 `BLOCKED`。
`KILL_THEN_VERIFY` 异步启动 injector，先核对 READY 的场景/阶段/PID，再由主机 `kill -9` 该 PID；只有
kill 成功且旧 PID 消失时 runner 中止才是 `EXPECTED_INSTRUMENTATION_ABORT`，随后新进程 verifier 必须
PASS。跨工件行只能在所有纯 QA 场景后由 `PrepareCrossArtifact` 最后准备，拍 QA 注入后快照，再只安装
一次 Candidate 并运行 verifier。Candidate 另运行
`CandidateSeamIsolationInstrumentedTest#qaMutationEntrypointIsAbsent`，确认残留调用零副作用拒绝。

每个正常 inline/handshake/verifier 都必须解析：精确 1 个测试、`INSTRUMENTATION_CODE: -1`、唯一
`OK (1 test)`、0 failure/error/skipped，且无 `FAILURES!!!`、ignored/assumption、abort、crash、
`INSTRUMENTATION_FAILED` 或截断；ADB 退出 0 本身不算 PASS。每场景 evidence JSON 绑定 classMethod、
mode、APK 哈希、旧/新 PID、命令退出码、runner 计数、目录清单 SHA 与判定。

deadline 固定为设备/快照 30 秒、单 APK 安装 180 秒、READY 120 秒、外部 handshake 180 秒、kill
10 秒、旧 PID 消失 15 秒、injector 收尾 30 秒、应用重启 60 秒、verifier 180 秒。设备内 watchdog
分别为 READY 110 秒、handshake 160 秒、inline/verifier 170 秒，先于 host deadline 触发，并在正常或
超时 `finally` 撤销 capability。host 超时先标 `UNKNOWN`、保全输出/PID/只读状态，再以显式 5556 的
`dumpsys activity instrumentation` 与 `pidof` 确认远端；若本轮 QA instrumentation/PID 仍活跃，只
允许一次 `adb -s 192.168.192.159:5556 shell am force-stop is.xyz.mpv` 并复查二者消失，整轮仍
FAIL/BLOCKED，禁止安装 Candidate 或静默重试。终止本地 adb 不替代远端确认；不得卸载、清数据或改
SMB。`finally` 关闭本轮流/进程句柄和精确临时文件。全部 Candidate 矩阵后执行
`CaptureAndCompareState -Label candidate_final`，最终结论只绑定 Candidate app/Native 哈希。

若设备策略拒绝 `run-as`，保存原始失败输出并标记 `CONFIG_FILE_HASH_NOT_AVAILABLE`；改用安装前后相同的
`firstInstallTime`，以及 SMB 根管理页的 root 行数、顺序和逐屏截图/XML 人工对照。任一 root 变化即
失败；禁止为取得哈希而清数据、导出凭据或重配 SMB。

同时记录 volume serial、根目录 IndexNumber 与 server GUID availability；前两项缺失时恢复门禁必须
fail closed。server GUID 不可用只记录能力边界，不修改或重建独立 libsmb2。

### 夹具矩阵

- `utf8-lf.txt`
- `utf8-bom-crlf.txt`
- `gb18030-cr.txt`
- `mixed-newline.txt`
- `empty.txt`
- `invalid-encoding.txt`
- `binary-control.txt`
- `edit-2m-minus1.txt`、`edit-2m.txt`、`readonly-2m-plus1.txt`
- `view-10m-minus1.txt`、`view-10m.txt`、`too-large-10m-plus1.txt`
- `single-line-10m.txt`、`many-lines-10m.txt`
- `conflict.txt`、`network-save.txt`、`process-death.txt`

边界文件按原始字节精确生成，并保存外部 SHA-256、编码、BOM 和换行清单。正文不得复制进报告。

### 编码和编辑

1. UTF-8、UTF-8 BOM、GB18030 分别打开、输入中文与 ASCII、保存、重开。
2. 第二 SMB 客户端核验编码、BOM 恰好一次、统一换行和最终 SHA。
3. mixed newline 明确只读；invalid/binary/UTF-16 BOM 明确拒绝，不显示替换字符。
4. 空文件可编辑，保存后仍符合 UTF-8 无 BOM 契约。
5. 2 MiB 精确值可编辑，加 1 字节只读；保存后编码字节加一被阻断且远端 SHA 不变。

### 大文件 UI

- 10 MiB 单长行和大量短行都使用 chunked RecyclerView，不出现单个巨大 TextView。
- 读取完成后的首屏绑定不超过 1 秒；网络读取耗时单独记录，不混入 UI 指标。
- 对两个 10 MiB 文件各连续真实滚动 30 秒，无 Fatal、ANR、黑屏或超过 1 秒的 UI 冻结。
- 返回、再次进入和方向旋转保持正确只读状态；ADB 滑动可补证轨迹，但不能替代真实手势视觉验收。

### 返回和生命周期

- 真实系统输入法输入、选择、复制、粘贴和基础撤销。
- 脏内容返回的保存、放弃、取消分别闭环。
- 旋转后保持进程内编辑、光标和滚动，不触发远端写入。
- 在内存中生成唯一哨兵文本并输入编辑器，按 Home/最近任务；任务缩略图和
  `adb -s 192.168.192.159:5556 exec-out screencap` 的 app window 必须被 secure 策略遮蔽，不显示正文
  或哨兵。期间禁止导出
  UI XML；logcat、报告、文件名和其他文本工件扫描哨兵零命中，报告不得写出哨兵明文。
- 返回并放弃编辑、退出 TextEditorActivity 后普通浏览页截图能力恢复；进入前已有 secure flag 时仍保留。
- 把 Activity 置后台，先记录 PID，再执行
  `adb -s 192.168.192.159:5556 shell am kill is.xyz.mpv`；确认旧 PID 消失，重启后新 PID 不同。
  未保存内容消失，`process-death.txt` 远端 SHA 不变；配置文件哈希可取时保持，否则使用前述
  `CONFIG_FILE_HASH_NOT_AVAILABLE` 的 root 列表降级证据。
- 保存中返回和连续点击保存只产生一个事务。

### 外部并发冲突

必须由第二 SMB 客户端操作，ADB/Fake 不能替代：

- 用测试 seam 暂停 10 MiB 文件的中段读取；第二客户端对同一路径 write、truncate、rename、delete
  必须被 SMB sharing violation 拒绝。读取完成后正文 SHA 必须匹配单一版本，关闭 handle 后外部写入
  才可成功；服务器不执行该 share 语义时本项为 `BLOCKED`，不得标 `DEVICE_PASS`。

1. 打开 `conflict.txt` 并编辑但不保存。
2. 第二客户端写入同大小不同内容。
3. 应用保存必须提示冲突，远端外部版本不被静默覆盖。
4. 冲突提示后第二客户端再次修改，旧强制授权必须失效。
5. 再次确认精确新指纹后强制覆盖，重开和第二客户端核验最终内容。
6. backup 后外部重建原路径的场景不覆盖外部新文件，UI 报告精确 backup 残留。
7. NAS 若支持测试账号回写 mtime，再做同大小、恢复原 mtime、仅 SHA 变化的冲突，证明不是只比元数据；
   不支持时记录能力边界，保留对应 Host SHA 回归，不把该补充项作为设备阻断。

缺少第二客户端时整组标记 `BLOCKED`。

### 共享安全设备门禁

本组必须在 TXT 切片独立复测，压缩切片的 Host 或历史设备证据不能替代。需要精确阶段暂停、marker
篡改或 kill window 的子项只用 QaSeam app/androidTest，并绑定 QA 两个 APK 哈希；随后安装 Candidate，
独立复跑无 seam 的正常目录 guard、第二客户端冲突、断线恢复、QA 遗留 PREPARED 状态恢复及残留
instrumentation 调用拒绝。最终 `DEVICE_PASS` 只绑定 Candidate app/Native 哈希。任一 Required 子项未
通过时禁止标记 TXT `DEVICE_PASS`：

- 所有暂停/故障只由同签名 instrumentation 通过当前 session capability 调用非导出 qa seam；
  过期 capability、其他 token/目录及普通 ADB/Intent 调用必须被拒且零副作用。
- 初读后暂停保存；第二客户端 rename parent 并在原路径重建，再继续保存。session 固化的 parent
  identity 必须使操作在基础 registry/首 marker 前以 `REMOTE_CHANGED` 失败，两个目录均无新对象。
- 在首 marker、temp create、original→backup、temp→original、恢复 delete/rename 的 seam 暂停；
  第二客户端 rename target/祖先目录必须因 share-delete 被拒。断线重连后先重取并验证完整 handle chain。
- 通过不触碰真实 key/registry 的 qa seam 注入 marker 复制、重放、篡改、授权 marker 缺失和
  registry unavailable；全部返回 `RECOVERY_UNTRUSTED` 且目录逐项零 mutation。
- NAS 不支持目录 IndexNumber、拒删 share 语义或安全注入时，对应子项标 `BLOCKED`，不能改 SMB 配置、
  清应用数据或用 Fake 升级为设备通过。
- Candidate 上再次调用已保留的 androidTest mutation 用例必须因 Native seam 不存在而失败且零副作用；
  正常 guard、冲突与恢复矩阵仍必须通过，不能用 QA 结果替代。

### 网络和事务

- 在隔离目录安全注入写 temp 期间断网，恢复后原文件 SHA 不变。
- 安全命中 rename/commit 边界，验证原文件或精确 backup 可恢复，不出现静默丢失。
- backup 清理失败场景显示“已保存，有残留”，重开显示新内容，不能要求再次保存。
- AUTH、PERMISSION、TIMEOUT、NETWORK 显示不同稳定类别。
- 仅在用户另行授权的低配额测试目录/账号中让 temp write 命中真实 SMB disk-full/quota NT status，
  必须映射 `NO_SPACE=13`，原文件 SHA 不变且无越权 final；无安全配额条件时该子项标 `BLOCKED`，
  禁止填满整台 NAS、改现有 SMB 配置或用 Host 注入冒充真机。
- 无安全注入条件时标 `BLOCKED`；禁止通过清 SMB 配置或断整台 NAS 制造错误。
- 安全命中 temp exclusive-create 后、IndexNumber generation 未授权即 `kill -9`；重启不得按路径删除，
  原文件 SHA 不变并报告精确 residual。
- 安全命中 temp IndexNumber 已授权但 partial-write、`complete=true` 未授权即 `kill -9`；重启不得删除
  或发布半写 temp，原文件 SHA 不变。取证后仅由用户授权的第二 SMB 客户端按精确路径清理。
- 保存事务进程死亡还需安全命中 PREPARED、backup rename、final 发布和 COMMITTED；重启触发可信
  registry 恢复并核对 SHA。无法命中阶段时标 `BLOCKED`，不能用未保存编辑的进程死亡冒充。

### 浏览器回传和视觉

- 保存后回到原目录，元数据刷新且原滚动位置保持。
- 只读或取消返回不跳根、不清选择、不重置 SMB 连接。
- 浅暖蓝主题下检查文件名、只读提示、保存按钮、正文、IME 遮挡和横竖屏布局。
- XML/设备截图只记录浏览器入口/返回和 secure-block；编辑器内部只用无真实正文的 Robolectric 渲染
  与人工目视，禁止采集正文、IME 或对话框 XML/截图。

### 证据和清理

- 保存 APK/Native 哈希、测试汇总、外部 SHA/编码清单、稳定错误码、必要截图和 logcat 摘要。
- 日志与报告不得包含正文、凭据或测试密码。
- 测试前后优先用 shell/root 读取 `/data/user/0/is.xyz.mpv`，其次用 `run-as`，每 5 秒采样应用私有
  目录；不得出现正文或草稿文件，单次 TXT token 导致的 shared registry 序列化增量不得超过 64 KiB，
  不能把合法最高 2 MiB 的整个共享 registry 误算成单 token 失败。任务结束后的总持久增长不得超过
  1 MiB。两种方式都被设备拒绝时标记 `LOCAL_STORAGE_EVIDENCE_BLOCKED`，不能把源码检查冒充真机
  落盘 PASS。
- 删除前逐条确认路径位于本轮授权目录；只清理本轮夹具和精确 residual。
- 禁止通配删除 `.tmp/.bak`，禁止删除 SMB 根、原媒体或配置。

## 本轮执行记录（2026-08-06）

- RED：先以严格 UTF-8 wire、恢复残余有界解析和同 handle 备份清理回归锁定失败边界；备份清理测试
  在接口尚未提供时编译失败，随后以最小事务接口和原句柄操作进入 GREEN。
- 追加 RED→GREEN：畸形 UTF-8、危险残余路径和尾部字节输入先按旧行为失败，再要求结构化 `PROTOCOL`；
  Native 保存失败或未提交时不移除恢复 registry，定向回归通过。
- GREEN/REFACTOR：统一 Host runner 无过滤执行，压缩、解压、恢复、目录 guard、错误码、文本 codec、
  TXT read/save 和密码安全共 10/10 PASS；严格 UTF-8、GB18030、BOM、混合换行、2/10 MiB 限制、
  Native SHA 冲突和浏览器返回接线均由当前测试覆盖。
- Android 基线：`testDefaultDebugUnitTest :assembleDefaultDebug --rerun-tasks` 退出码 0；28 个 XML、
  163 tests、0 failure、0 error、0 skipped，Gradle `71 actionable tasks: 71 executed`。
- 工件：QaSeam 退出码 0，seam 存在，三方 Native SHA-256 为
  `B74AD80513B2040D93FBFDD149AFCDDB8B4D904A5F7FDE2E993C7E4204D5E656`，app/test APK SHA-256 为
  `518DB972F54FF979755FD38A6D2820200D93528831B3BBABE752CA5856307E4A` 和
  `96232E6DE67ADA34596DB1A74FF3FB28C9FD98D1B149D0FD79CC20926A73CEF1`。Candidate 退出码 0、无 seam、
  三方 Native SHA-256 为 `CE6925DAC446D8D4CEDC45911C2BC3E39312DE3D6149CCAB3B342DC66D201467`，
  universal APK SHA-256 为 `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414`。
  ReleaseCheck 退出码 0、无 seam、三方 Native SHA-256 为
  `CD0926C264B20225BB12AAC1C6E3D3EA3A8A51AD54C7F99570EAACCC50B33070`，universal APK SHA-256 为
  `060DF53F1DAA4CEADFC22A9E5451C6F3993619FA40CF710900006A2191CF2298`，x86_64 split APK SHA-256 为
  `A3EDAE59BA9F6CA022612ADFFAF5A01FAEB3747AACB4F91EAA5465683B36B602`；Candidate/Release 均无 seam。
- 5556 设备边界：Candidate 仅通过显式 `192.168.192.159:5556` 安装，保留 `device-state` 快照；
  本地 UTF-8 小文件与略大于 2 MiB 文件只推送到隔离的 `/sdcard/Download` 夹具目录，应用文本入口要求
  SMB `rootId/path`，没有本地到 SMB 的上传入口，因此未把本地夹具当作 TXT 设备通过。
- `RunQaOnly -Suite Text` 按计划返回 `BLOCKED`（没有授权故障注入 capability）；`SelfTest` 和
  `CaptureState` 通过。真实 5556 编码/边界/IME/secure-window/冲突/第二客户端/进程死亡和安全网络事务
  仍为 `BLOCKED/NOT_RUN`，不以 Host/Fake 或 ADB XML 替代设备证据；5555 未触碰，SMB 配置未修改。
- 新鲜 5556 探针：隔离目录刷新和 `list_dir` 多次返回 `OK`，但视频属性触发的 `smb_stat` 只有开始日志，
  等待后没有稳定完成/失败码；根目录 `172` 搜索 `txt` 返回“无匹配项目”。本轮 Text 状态快照为
  `app/build/archive-variants/device-state/20260806-081335486Z-stat-txt-probe/20260806-081336184Z-text-state.json`；
  没有安全 SMB TXT 副本，未执行编辑、保存、IME、冲突或返回滚动验收。
- 后续点击既有隔离 SMB 视频后，`08:22:54` 记录 `is.xyz.mpv/.home.HomeActivity` ANR；ANR 栈显示
  `smb_add_root` 全局锁等待，多个目录/stat worker 同时受阻。系统结束进程后显式启动恢复 PID `57661`，
  Home/SMB 根可见；未重装、未清数据、未修改 SMB 配置，TXT 设备门禁继续为 `BLOCKED/NOT_RUN`。
- 已用最小 Native 根配置代次修复该锁等待：最终 Candidate 在显式 5556 上再次打开隔离 SMB 视频，日志出现
  `253294414` 字节文件和 `vaapi-copy`，PID `57995` 延时仍存活且无新的应用 ANR；最终回到浏览器，不能替代真实 TXT
  编辑器/IME/事务验收。最终 Text 状态快照为 `20260806-090441086Z-text-state.json`；Text QA 注入和跨工件恢复因无安全夹具、
  第二客户端或 capability 为 `BLOCKED`。

## 完成检查表

- [ ] 文件入口、字节边界、原始读取和稳定类型 RED→GREEN。
- [ ] 编码、二进制、换行和大文件 chunk 测试通过。
- [ ] 编辑生命周期、事务内冲突、force 指纹和故障矩阵通过。
- [ ] committed warning、浏览器回传和 Manifest 契约通过。
- [ ] QaSeam app/androidTest、Candidate、ReleaseCheck、全量 Gradle、Host sanitizer、NDK、三方哈希、
  test runner、源码树无 QA `.so` 残留和敏感信息门禁通过。
- [ ] 独立代码、事务、安全、UI 和文档审核无未解决 Critical/Required。
- [ ] 5556 编码、边界、secure window、真实 IME、滚动、目录 guard、进程死亡和浏览器回传通过。
- [ ] 第二客户端冲突及安全网络事务通过，或明确保留 `BLOCKED`。
- [ ] 未清理 SMB 配置，未操作 5555，未把未完成项写成 PASS。
