# SMB 原地 7z 压缩与 TXT 编辑设计对抗审核

**修订历史:**

- V1-V3 (2026-08-05): 完成代码基线、设计、安全、事务、UI 和测试可执行性审核，形成中间规格与
  测试计划，持续复核旧输出身份、registry 锁、构建和半写 temp。
- V4 (2026-08-05): 完成 V11 规格及压缩 V8、TXT V6 终审，补齐目录 rebind、入队/会话身份、
  有界恢复解析、secure recent-tasks 和共享安全设备门禁。
- V5 (2026-08-05): 完成 V12 规格及压缩 V9、TXT V7 终审，关闭故障注入 seam 发布面和既有
  解压密码 secure-window 回归缺口。
- V6 (2026-08-05): 完成 V14 规格及压缩 V11、TXT V9 终审，补齐 qa app/androidTest 双 APK、
  仅 5556 instrumentation runner、QA Native build 目录隔离和 Candidate 证据绑定。
- V7 (2026-08-05): 完成 V19 规格及压缩 V15、TXT V11 最终终审，补齐三类场景、具体方法/第二客户端
  动作、universal/已安装 APK 哈希、五快照、runner 汇总和设备/主机双 watchdog 收尾。
- V8 (2026-08-05): 对实现后的共享安全、压缩和 TXT 源码及新鲜 Host/Gradle/NDK/工件证据进行独立
  复核；当前代码 Critical 0、Required 0，真实 5556 Required 因缺少安全夹具保持 `BLOCKED`。
- V9 (2026-08-06): 重跑全量 Gradle、Host runner 和 QaSeam/Candidate/ReleaseCheck 三变体；复核
  畸形恢复 wire、失败结果不清理 registry、三方 Native 哈希和 Candidate/Release seam 隔离，未发现
  新 Critical/Required，5556 真实矩阵继续 `BLOCKED`。
- V10 (2026-08-06): 独立复核最终 Candidate 绑定后的 5556 单卷压缩/解压 UI 证据、分卷入队前阻断、
  TXT 夹具边界和配置保持证据；未发现新的 Critical/Required，未完成项继续按设备边界保留。
- V11 (2026-08-06): 复核恢复目录初始化失败的 fail-closed 修复及最终 Candidate/ReleaseCheck 产物；
  重新绑定 5556 单卷压缩/解压证据，未发现新的 Critical/Required。
- V12 (2026-08-06): 重新对抗审核当前产品源码，关闭压缩终态/取消/进度/分卷及 TXT 生命周期、冲突、
  编码、恢复、稳定错误码和密码清零阻断项；仅复跑代码与工件门禁，不重复既有真机测试。

## 结论

| 对象 | 结论 | 说明 |
| --- | --- | --- |
| 原 V1 设计 | `REQUEST_CHANGES` | 6 个 Critical 与 12 个 Required，不能直接实施 |
| 中间 V2 至 V5 设计 | `REQUEST_CHANGES` | 多轮复核继续发现恢复信任、SMB 身份和 TOCTOU 等阻断项 |
| 最终 V19 设计与 V15/V11 测试计划 | `DESIGN_REVIEW_PASS` | Critical 0、Required 0；阻断项均已转化为可执行、fail-closed 的测试契约 |
| 当前源码 | `CODE_COMPLETE_HOST_PASS / DEVICE_PARTIAL_BLOCKED` | 产品代码阻断项已修复并通过 Host/Gradle/NDK/工件门禁；设备故障注入能力仍未验收 |
| 下一阶段入口 | `CODE_GATE_PASS` | 允许进入下一阶段代码开发；不得把本轮代码复验写成新的真机 PASS |

本结论批准当前代码进入 `CODE_COMPLETE_HOST_PASS` 交付边界，不批准未完成 5556 真实 SMB 矩阵的
设备或发布通过结论。

## 审核范围

- 规格：`2026-08-05-smb-7z-compress-text-editor-design.md` V19。
- 测试计划：`2026-08-05-smb-7z-compress-test-plan.md` V15 与
  `2026-08-05-smb-text-editor-test-plan.md` V11。
- 归档链路：7-Zip bridge、SMB remote ops、单文件事务、JNI 密码桥接和供应链清单。
- Kotlin 链路：文件操作队列、任务状态、SMB 路径策略、浏览器入口和生命周期。
- UI：压缩对话框、进度与取消、2 MiB 编辑、10 MiB 查看、返回和进程死亡。
- 验证：当前归档 JVM 定向回归与 Native 核心 Host 测试。
- 不在范围：修改生产源码、安装 APK、操作 5556、Git 暂存或提交。

## 新鲜基线

### JVM

在 `github/mpv-android` 执行归档和文件操作定向回归：

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest `
  --tests 'is.xyz.mpv.archive.*' `
  --tests 'is.xyz.mpv.fileoperation.FileOperationManagerArchiveTest' `
  --tests 'is.xyz.mpv.smb.SmbRepositoryArchiveTest' `
  --rerun-tasks
```

结果：11 个 XML，28 tests，0 failure，0 error，0 skipped，构建成功。

### Native Host

使用 `-std=c++11 -Wall -Wextra -Werror -pthread` 重新编译并执行：

- `archive_smb_io_test`：PASS。
- `archive_transaction_test`：PASS。

一次旧手工命令尝试只链接 `archive_smb_io.cpp`、`archive_extract.cpp` 和
`archive_7zip_bridge.cpp`，因缺少 7-Zip factory、COM IID 和事务目标而链接失败。该命令早于当前真实
闭包，不是产品回归；为消除这种命令漂移，测试计划要求新增仓内唯一 Host runner。

## 首轮 Critical 发现

以下记录 V1 的原始问题及最初处置方向；最终闭环以“终轮复核”一节和 V19 规格为准。

### C-1 输出可能覆盖源归档

V1 的单文件默认命名会把选中的 `movie.7z` 再命名为 `movie.7z`，覆盖流程会违反“源文件不修改”。
目录源还可能包含用户指定的输出路径。

V2 处置：默认归档源改用 `-archive.7z`；Kotlin 和 Native 双层验证全部源路径、源族与最终卷集合
不相交；输出不得位于选中目录内部。该错误不可通过普通覆盖确认绕过。

### C-2 分卷事务无法跨进程恢复

V1 仅描述逐卷 `rename` 和内存回滚。进程在备份或发布中退出时，会留下半新半旧卷集。现有
`ArchiveSingleFileTransaction` 也只在进程存活时回滚，不能证明断电原子性。

V2 处置：引入 `WRITING/PREPARED/COMMITTED` 短 token 日志；尾卷先发布、`.001` 最后发布；
PREPARED 恢复旧集，COMMITTED 保留新集并清理。提交后的备份删除失败返回
`committed=true + residualPaths`，不得回滚已删除备份。

### C-3 当前密码清零实现确有缺陷

`archive_7zip_bridge.cpp` 的 `password_to_bstr()` 创建 `const value`，随后清零的是复制得到的
`wiped`，实际持密 vector 未被覆盖。`main.cpp` 的 `archive_password_from_java()` 在释放 JNI 数组
前也未覆盖该缓冲。

V2 处置：共享安全前置必须先修复现有解压和新压缩链路；加入 1024 UTF-16 code unit 上限、UI
autofill 禁用、Java/JNI/Native 自有缓冲清零和解压回归。此项在源码修复前仍是实施阻断。

### C-4 TXT 预检与提交之间存在竞态

V1 在 Kotlin 保存前执行 `stat + SHA-256`，之后 Native 仍可覆盖新的远端版本。现有事务提交前不
校验被替换文件身份。

V2 处置：Native 先写 temp，再把实际原文件改名为 backup，并对 backup 计算权威指纹；不匹配就
恢复。强制覆盖只绑定该冲突指纹，再次变化必须再次提示。原路径在事务中被外部重建时禁止覆盖。

### C-5 混合换行会被静默归一化

V1 把所有换行转成 `\n`，保存时恢复“主要风格”，编辑一次就可能改写未触碰行。

V2 处置：LF、CRLF、CR 单一风格可编辑并保持；混合换行首版只读并提示；无换行时新增行使用 LF。

### C-6 编辑内容可能进入系统 SavedState

仅声明“不写 Bundle”不足以阻止 EditText 自动保存大文本，也未冻结进程死亡行为。

V2 处置：编辑控件 `saveEnabled=false`，仅用非 `SavedStateHandle` ViewModel 支持旋转；不落本地
草稿，进程死亡明确丢弃未保存编辑，远端文件不变。

## 首轮 Required 发现及 V2 处置

| ID | 发现 | V2 处置 |
| --- | --- | --- |
| R-1 | 阻塞 SMB I/O 无法保证取消立即停止 | UI 立即进入“正在取消”，实际在当前 256 KiB 分块返回或超时后停止 |
| R-2 | 归档进度是全局状态 | 改为 token 绑定查询，返回当前条目和单调字节进度 |
| R-3 | 1 MiB 分卷对大视频可能生成数万卷 | 最多 999 卷，`.999` 接受、`.1000` 拒绝并提示最小分卷大小 |
| R-4 | 归档通道没有播放让步且 LZMA2 资源未冻结 | 固定 `mt=1`、`md=16m`、内存不超过 128 MiB，分块后让步 |
| R-5 | DTO 不能识别链接和特殊文件 | Kotlin、JSON、Native 统一稳定文件类型枚举并双层拒绝 |
| R-6 | 7-Zip 源码通配符无法证明只加入 7z writer | 明确 writer allowlist，并测试解析后的最终源码集合和 handler 能力 |
| R-7 | V1 在入队前递归枚举，生命周期和串行性不足 | 枚举移入 COMPRESS 队列，和写出共享取消 token |
| R-8 | 清单缺少序列化总量和确定顺序 | 16 MiB 上限，按安全相对路径确定排序 |
| R-9 | 当前路径策略未拒绝控制字符、尾点和尾空格 | V2 冻结双层专用规则、255/4095 UTF-8 字节上限和短临时名 |
| R-10 | 10 MiB 单 TextView/EditText 有 ANR 风险 | 大文件使用每块最多 65536 个 UTF-16 code unit 的 RecyclerView，超长行也切段 |
| R-11 | TXT JNI 字节和错误结果未冻结 | 原始 ByteArray 与结构化 read/save result，禁止 JSON/Base64/全局错误 |
| R-12 | 已保存但 backup 清理失败会被误报失败 | 独立 `SAVED_WITH_RESIDUAL_WARNING`，刷新基线并清除脏标记 |

## 终轮复核

| 复核轴 | V19 与测试计划闭环 |
| --- | --- |
| SMB 对象身份 | 跨进程身份固定为安装级 HMAC 保护的 `storageIdentity` 与 `FILE_INTERNAL_INFORMATION.IndexNumber`；volume serial 与根目录 IndexNumber 必需，server GUID 仅在现有公共 API 可得时加入，禁止误用 client GUID 或越权修改独立 libsmb2。值为 0、不支持、重开不稳定或目录身份变化时 fail closed |
| 旧输出类型和身份 | 覆盖仅接受实际 handle 仍为普通文件的目标；目录、非空目录、链接、reparse、OTHER 和打开后类型变化均不修改。PREPARED 在任何旧目标 mutation 前记录并授权每个 hadOriginal 的 storageIdentity、IndexNumber、type、size、mtime 和 SHA |
| 目录路径与队列身份 | 浏览确认/文本初读时固化 storageIdentity 与 target/parent IndexNumber；执行与保存前逐级持有配置根至目标目录的拒删 handle chain，只能比对不可采纳新目录。入队/读取后 rebind、祖先 rename、断线重取均有 Host 和 5556 第二客户端门禁 |
| 校验与 mutation | final、backup、temp 均在持有 READ/DELETE 且拒绝其他写删的同一 handle 上完成 IndexNumber、fstat、SHA 与 delete/no-replace rename；计划包含校验后外部替换注入 |
| 恢复信任 | 本地 `noBackupFilesDir` registry、安装级 HMAC、精确授权 generation 与 marker hash 构成信任根；未知、复制、重放、篡改、缺失或损坏一律 `RECOVERY_UNTRUSTED`，禁止向较旧 generation 回退 |
| registry 并发与崩溃窗 | 跨进程锁固定在永不被 atomic replace 的独立 `.lock` 文件；锁覆盖 key 首建、fresh merge、temp/parent fsync 与 replace。Host 使用两个真实进程在 replace barrier 并发及 kill，另有共享目录事务协调器和双介质崩溃窗 RED |
| 恢复解析资源 | marker/registry 分别限制 2 MiB，registry 最多 256 token，压缩/TXT 映射最多 999/3；长度在分配前校验，SHA/HMAC 有界流式计算。合法上限接受，恶意超限为 `RECOVERY_UNTRUSTED`，新增容量满为 `TOO_LARGE` |
| 半写临时文件 | temp 路径先获授权，创建后 IndexNumber 再获授权才允许写；只有 `complete=true` 且身份、大小、mtime、SHA 全匹配才自动清理。Host 与 5556 均覆盖身份未授权及 partial-write 后进程退出，只报告 residual |
| 自解压兼容 | writer 与现有 reader 对齐 20000 条目、1024 UTF-8 字节路径、64 段、512 GiB 单项、1 TiB 总量和 1000:1 比率；PREPARED 前必须用正确密码调用现有 reader inspect，5556 另要求真实大于 4 GiB Copy→应用解压→SHA 闭环 |
| TXT 稳定读取 | READ、ShareAccess=READ 的单一 handle 覆盖首次 fstat、分块 read、末次 fstat/SHA；真实第二客户端必须证明 write/delete 被拒，不能以 Host 假对象替代 |
| 屏幕与最近任务 | 新压缩密码、既有解压密码和 TextEditorActivity 使用作用域 `SecureWindowLease`/`FLAG_SECURE`；5556 用内存哨兵验证最近任务与截图遮蔽，退出后普通浏览页恢复截图，证据不得记录哨兵或正文 |
| 故障注入隔离 | seam 仅在专用 qa/androidTest/Host 闭包；Gradle 固定 qa build type、test applicationId/target/runner 与锁定依赖。具体 `class#method` allowlist 覆盖 INLINE、第二客户端握手和真实 kill 两阶段，Candidate 只验证 seam 缺失。Release DEX/manifest/Native symbol 扫描零命中 |
| TXT 保存顺序 | 编码限额无 SMB 副作用；可信 WRITING temp；同句柄锁定并校验原文件；授权 PREPARED 后同句柄备份；同句柄发布 temp；授权 COMMITTED；二次同句柄校验并清理 backup；最后移除 registry |
| 构建产物 | QaSeam Native 只进入清空后严格白名单的 `app/build/generated`；QA 前后全部非 build `.so` 路径/哈希不变。QA/Candidate 唯一选择 universal，Release 本次全部输出逐一扫描；本地和设备已安装 app/test APK、签名、target/runner 与 manifest 绑定 |
| 5556 与 UI | runner 的无设备 SelfTest 证明 5555/默认设备在首条 ADB 前失败；baseline、QA 安装、全部 QA 注入、Candidate 安装和最终五快照比较。正常 runner 汇总、分段 deadline、设备内 watchdog、远端 instrumentation 查询和单次 fail-safe 均 fail closed；Candidate 只安装一次且 `DEVICE_PASS` 只绑定 Candidate |

独立终审为 Critical 0、Required 0。两项 Advisory 不阻断进入 RED：PowerShell runner 实施时统一启用
strict mode/遇错停止；NAS 支持回写 mtime 时补同大小、同 mtime、仅 SHA 变化的设备冲突强化，Host
SHA 回归已作为基础门禁。

终轮未发现新的设计级阻断项。实现阶段任何一项 RED、Host、NDK、全量 Gradle、三方哈希、独立代码
审核或 5556 真实 SMB 门禁缺失，都不得把设计通过升级为代码或设备通过。

## 代码结构审核

当前 `FileBrowserFragment`、`FileOperationManager` 和 `archive_7zip_bridge.cpp` 已经较大。把新逻辑
继续内联会放大共享 WIP 冲突和审查成本。V2 因此要求新增聚焦 policy、executor、create bridge、
volume transaction、text session 和 text Native 模块；既有大文件只保留接线。

当前工作区的 `SmbEntry`、浏览器和播放返回逻辑已有未提交 WIP。压缩和文本实现不得并行抢改这些
文件；必须在 WIP 稳定后由单一集成 Agent 增量接线。

## UI 审核

- 压缩对话框需在提交前阻断源输出冲突、过多分卷、密码不一致和非法名称。
- 取消不是瞬时中断，任务列表必须显示“正在取消”，提交阶段不接受二次取消。
- TXT 大文件只读状态、混合换行只读原因和保存残留警告必须可见，不能只写日志。
- 文本正文、SMB 凭据和归档密码不得进入 Intent、Bundle、通知、截图名或测试工件。
- Activity Result 只刷新原目录并保持滚动；选择模式中的 `.txt` 点击仍应切换选择而非打开编辑器。

## 进入开发前门禁

1. 保留并稳定当前浏览导航 WIP，确认重叠文件由单一 Agent 集成。
2. 先写共享安全前置 RED：密码原缓冲清零、稳定文件类型、路径规则和真实错误码。
3. 压缩和 TXT 各自按独立测试计划 RED→GREEN，不共享开发 Agent 同时修改核心文件。
4. 每个切片完成后运行全量 Gradle、Host runner、NDK 构建、供应链检查和独立代码审核。
5. 未通过 5556 真实 SMB 闭环前，只能标 `CODE_COMPLETE_HOST_PASS`，不能标 `DEVICE_PASS`。

## V8/V9 实施后独立复核（2026-08-06）

### V10 新鲜门禁

- Host 唯一 runner 无过滤执行 10/10：SMB I/O、同 handle 事务、分卷事务、目录 guard、恢复 marker、
  稳定错误码、文本 codec、TXT 文件、7z 创建和密码安全全部通过。
- Android 全量基线退出码为 0：28 个 XML、163 tests、0 failure、0 error、0 skipped；Gradle 执行
  71 个 action。`pwsh` 生成 QaSeam、Candidate 和 ReleaseCheck 均退出码 0；三方 Native SHA-256
  在各工件内一致，Candidate/Release 的 seam 扫描结果为零，QaSeam 明确包含 seam。
- 当前源审查确认：密码、正文、凭据、HMAC key、capability 不进入日志、Intent、通知或证据；错误
  处理使用稳定码；registry/HMAC、独立文件锁、目录 handle chain、同 handle/no-replace、恢复有界解析、
  SecureWindowLease 和 TXT Native SHA 冲突校验均有代码与回归覆盖。未发现新的 Critical 或 Required。
- V9 增量复核确认：残余路径 wire 对 malformed UTF-8、危险路径和尾部字节 fail-closed 返回稳定
  `PROTOCOL`；压缩/TXT 失败或未提交结果不会移除恢复 registry，避免把不可信结果当作完成清理。

### V10 设备边界

- 本轮没有执行 ADB；5555 未触碰，5556 未安装 Candidate，既有 SMB 配置未清理或重建。
- 由于当前没有用户授权的隔离 SMB 目录、第二客户端、真实 NO_SPACE/断网注入和安全进程阶段夹具，
  单卷/分卷/密码/>4 GiB 解压 SHA、覆盖/恢复、TXT 编码/IME/冲突/进程死亡/secure-window、五次配置
  快照均保持 `BLOCKED`。QaSeam、Host 或 Fake 证据不升级 `DEVICE_PASS`。

## V10 最终 Candidate 复核（2026-08-06）

### 新鲜门禁

- Host 唯一 runner 无过滤执行 10/10；完整 Gradle 退出码 0，28 个 XML、163 tests、0 failure、0 error、
  0 skipped。QaSeam、Candidate、ReleaseCheck 均退出码 0；Candidate/Release 无 seam，三方 Native 哈希
  分别为 `CE6925DAC446D8D4CEDC45911C2BC3E39312DE3D6149CCAB3B342DC66D201467` 和
  `CD0926C264B20225BB12AAC1C6E3D3EA3A8A51AD54C7F99570EAACCC50B33070`，Candidate/Release universal
  APK 哈希分别为 `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414` 和
  `060DF53F1DAA4CEADFC22A9E5451C6F3993619FA40CF710900006A2191CF2298`。
- 源码复核保持：密码、正文、凭据、HMAC key 和 capability 不进入日志、Intent、通知或证据；错误处理
  使用稳定 rc/errno/NT status；恢复、7-Zip COM 生命周期、SMB 读写属性和分卷候选过滤的最新修复均有
  回归覆盖。未发现新的 Critical 或 Required。

### 设备边界

- 最终 Candidate（universal APK SHA-256 `7F0465C6A9EB73B0C2BCD4E0ED0DBA60C295946162B0BEF873D3C96A70FAB414`）仅以显式
  `adb -s 192.168.192.159:5556 install -r -t` 安装；在隔离目录
  `v19_20260806_0131` 完成无密码单卷压缩和解压，两条传输记录均为“已完成/100%”，新鲜 logcat 的
  Fatal、ANR 和归档稳定错误筛查为空。
- 100 MiB 分卷点击后停留在提交前目录身份阶段，未进入任务队列，也未产生 `.7z.001` 等输出，记为
  `BLOCKED/NOT_RUN`。此前旧 Candidate 的密码往返不绑定当前最终 Candidate。TXT 本地夹具未进入 SMB，
  `RunQaOnly` 的安全故障注入入口按计划 `BLOCKED`。
- 5555 未触碰，未执行 uninstall、`pm clear` 或 SMB 配置重建；状态快照保存在
  `github/mpv-android/app/build/archive-variants/device-state/`。最终设备结论只能是部分验证，不能写成
  `DEVICE_PASS`；大于 4 GiB、第二客户端、NO_SPACE、断网/恢复、TXT 真机 IME/冲突/进程死亡仍未验收。

## V12 产品代码对抗复核（2026-08-06）

### 已关闭阻断项

- 压缩：提交已完成但清理/复读告警不再落为失败；取消令牌和 7-Zip 进度已接入 Native；分卷路径按
  保守容器余量预授权，实际第 1000 卷仍由 Native fail-closed；非法分卷输入不再静默变成单卷。
- TXT：保存操作跨旋转保留且异常后恢复会话；远端变化可绑定实际版本强制覆盖，远端删除可绑定
  `ABSENT` 重建；提交后残留显示精确警告并禁止重复覆盖；CRLF/CR、UTF-8 BOM 和大文本编辑热路径修正。
- 恢复与安全：WRITING temp 在写入首字节前绑定稳定身份，恢复只清理匹配身份的半写临时文件；归档
  建连保留稳定错误码；7-Zip BSTR 在释放前覆盖密码正文与终止符。

### 新鲜代码门禁

- QA 全量单测：149 个 XML、923 tests、0 failure、0 error、0 skipped。
- Native Host 唯一 runner：10/10 通过。
- QaSeam、Candidate、ReleaseCheck 均退出码 0；Candidate/Release 无 seam，三方 Native 哈希一致。
- 最终 Candidate Native SHA-256 为
  `D47FC68B712F696F94A9547FCD5E64913FC8F21DD90807036A2D787098E97382`，universal APK SHA-256 为
  `2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533`。

### 设备与测试能力边界

本轮遵用户要求不执行 ADB、不重复既有真机测试，历史设备证据不重写为本轮 PASS。现有
`ArchiveFaultInjectionInstrumentedTest`、`TextSaveFaultInjectionInstrumentedTest` 仍为显式 `@Ignore`，
`RunQaOnly` 在缺少授权 capability 时 fail-closed；它们不构成产品代码阻断，但设备故障注入矩阵继续为
`DEVICE_PARTIAL_BLOCKED`，不得以 QA APK 可构建替代真实设备结果。

## 工作区与 Git

- 本轮实现只保留 V1.9 共享安全、压缩、TXT、测试、构建脚本和正式文档范围；未执行 reset、clean 或
  覆盖未知 WIP。
- 本轮未安装 APK、未操作 5555/5556、未清理或重配 SMB；三项本地提交不 push。
