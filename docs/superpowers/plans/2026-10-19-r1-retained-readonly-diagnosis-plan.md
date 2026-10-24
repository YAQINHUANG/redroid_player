# 2026-10-19 R1 保留记录只读诊断计划（C5 Freeze）

**修订历史:**

- V1 (2026-10-19): 根据 V2 独立审核 0 Critical/0 Required 和 Local C4，冻结两级风险的受限只读诊断；保留两版草案及失败/通过原文，所有实现、测试、构建和加载门未运行。

```text
DOCUMENT_STATUS: C5_FROZEN_BOUNDED_READONLY_DIAGNOSIS_PLAN
BASELINE_BRANCH: codex/tl-perf-01-stage1-20260903
BASELINE_HEAD: 32db9a0440f7a5ba237477dafdacb7399239a961
SOURCE_PLAN_V2_SHA256: 49A72FF63727E16424EABB72DEA545AA0FBC05E824EE193880EE38F04968FB89
INDEPENDENT_PLAN_REVIEW: SOL61_XHIGH_PASS_PLAN_ONLY_LIMITED_DIAGNOSIS_SCOPE_0C_0R
LOCAL_C4: IMPLEMENTABLE_BOUNDED_READONLY_DIAGNOSIS
FREEZE_REFERENCE: C5-R1-RETAINED-READONLY-DIAG-20261019-32db9a04-V1
IMPLEMENTATION_SCOPE_X: X-R1-RETAINED-READONLY-DIAG-20261019-32db9a04-V1
RISK_LEVEL: L2_BOUNDED_TEST_INFRASTRUCTURE
IMPLEMENTATION_AUTHORIZED: WITHIN_NEW_SCOPE_X_AFTER_REQUIRED_GATES_ONLY
WRAPPER_HOST_KOTLIN_BUILD_NAMESPACE_LOAD_DEVICE: NOT_RUN
R1_TYPED_JNI_S2: NOT_PASSED
GATED_CANDIDATE_SHA: NOT_CREATED
RC_AND_FINAL_INTEGRATION: NOT_COMPLETED
T01_ORDER_EXCEPTION: NOT_ENABLED
```

## 冻结裁定与风险

主编排已接纳 V2 精确目标和作者外 Sol6.1 xhigh R2 审核（SHA-256
`D187CD76CD813C2A592CB3C1643AE6BD0F4FB64EBB3744BB213E4816E6DC0944`，0 Critical/0 Required），
裁定 `IMPLEMENTABLE_BOUNDED_READONLY_DIAGNOSIS`。本文件据此建立上述独立 C5/X；原 R0/交付 Freeze 仅为背景，
不提供本片授权。本范围仅允许同一 PID 9073/startTicks 的 no-restart 只读四 marker 和经校验 temp 元数据。

本片按二级测试基础设施管理：不修改生产/Native 核心、数据格式或恢复语义；C++ ABI 借用、加载命名空间、
原进程生命周期和文件只读边界仍须通过下文的独立动态门。需要修改生产核心、扩大读取、引入写操作或改变冻结契约时，
停止并返回设计审核，不由本文件追加授权。冻结不是运行通过，也不允许恢复/清退、R1 PASS 或顺序越过。

[原文归档及摘要清单](../../provenance/delivery-20261019/r1-diagnostic-plan/manifest.json)、
[当前源码绑定](../../provenance/delivery-20261019/r1-diagnostic-plan/source-bindings.json) 和
[Local C4/C5 记录](../../provenance/delivery-20261019/r1-diagnostic-plan/local-c4-and-freeze.json)
绑定本次现场；不复制大型 ELF、完整符号表、APK、凭据或用户数据。

## 1. 已核事实与最小目标

V1 SHA `968E58100620C6E4116D97653C156EEEC93BB8A21FBE59EDCD7FF7BF6F2B77FE`、失败独审
`2BE14CF0F359C97AF5526518C719833280896F14B2B79B59E6DF78256FBBB41F` 保持原字节；
`smbReadText` 在 `SmbTextFile.read` 的第一步拒绝非 `.txt`，V2 不放宽过滤、不改名绕过。
`factory-export-feasibility.json` 的实际 SHA 为 `9BB058E75D163F1625B44DF96EF312E9236CC7971D8B44F2000C664EA9AC1133`：
ABC6 包内 x86_64 `libplayer.so` 为 2,315,104 字节、SHA `8A2446D96F3F38B7A328034E96D3B0D60063BBE3DD62D3E45B4A5F25265A44B3`，
factory `_Z27smb_create_archive_file_opsl` 为 GLOBAL DEFAULT defined。符号可见不等于 namespace/ABI 或设备加载已过。

本片仅观察 PID 9073 现存可信四条：Registry 583 字节、SHA
`4cc74259c6c4ba93ea3af5f5d91d51214248b62cd7b65dfe54cd3b1139e728f4`，均 COMPRESSION/WRITING/mappingCount=1。
逐条读取精确 marker（≤2 MiB），验证其授权摘要和 HMAC 后只查询映射 temp 的现状元数据。
首轮不读 temp 正文、不做 temp 哈希；complete/非零 index 若需更多内容证据，明确 UNKNOWN，不扩范围。
若 marker 未变且 complete=false/index=0，则结合已执行恢复 code=20/residual=1，定位 `recover_writing:729–742`
的既定保留分支；当时存在由该调用和分支证据说明，新 metadata 只描述现在，不能追认其他条目的零修改或 unlink 原因。

## 2. 精确新增清单

以下路径相对 `github/mpv-android/`；不修改生产/QA App、生产 Native、第三方库、Gradle 或普通 runner。

| 新路径 | 唯一职责 |
| --- | --- |
| `app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedReadOnlyInstrumentation.kt` | 纯 Instrumentation、原进程准入、D→C、固定输出和 JNI 调用 |
| `app/src/androidTest/java/is/xyz/mpv/archive/R1RetainedMarkerParser.kt` | 不依赖 Android 的小型 marker 校验/解析，供实际采样和 Host 共用 |
| `app/src/androidTest/AndroidManifest.xml` | 独立诊断 component，保留普通 runner |
| `app/src/androidTest/jni/r1_retained_readonly.h` | 本片读取结果/请求及两项受限入口声明 |
| `app/src/androidTest/jni/r1_retained_readonly.cpp` | JNI/加载身份校验、marker 读取、temp 元数据；Host 构建仅排除 JNI/加载胶水 |
| `app/src/test/cpp/r1_retained_readonly_test.cpp` | 对同一核心算法的 FakeOps 行为测试 |
| `app/src/test/kotlinHost/is/xyz/mpv/archive/R1RetainedMarkerParserHostTest.kt` | 同一纯 Kotlin parser 的可执行边界用例 |
| `app/src/test/scripts/build_r1_retained_readonly.ps1` | 固定工具编译、Host/Kotlin 验证、标准 Gradle test APK 与身份归档 |

仅生成 `app/src/androidTest/jniLibs/x86_64/libr1_retained_readonly.so` 供默认 test source set 打包；
新编译目录、镜像、缓存、报告全部在本片 `tmp/data`，未知既有目标不覆盖，二进制不纳提交。
实现和测试基础设施由 Sol6.1 medium 承担，独立代码复审使用作者外 Sol6.1 xhigh。

## 3. 绑定既有实例，不能重建另一套 Native

使用现有 NDK `29.0.14206865`/LLVM21、x86_64/API23、`-std=c++11` 和 `c++_shared`；
绑定实际工具、NDK sysroot、目标构建头文件/选项摘要及 APK 原字节，不以当前同名头文件替代来源核对。
包内现有 `libc++_shared.so` SHA 为 `E28CB9E0F456CAF8498D0E8562B3AC3F73BF78C07555A52B5602396F240ABEC3`，
wrapper 不复制或静态嵌入第二套 C++ runtime，不以 DT_NEEDED 引入 libplayer。

只隐藏编译原字节 `smb_directory_handle_guard.cpp`，其依赖为现有 `archive_smb_io.h` 与 inline `archive_utf8.h`；
不编译 `smb_stream.cpp`、恢复器、事务、SMB 客户端/root 表，不查找 recover/write/remove 符号。
本地 guard 符号隐藏，避免与生产 guard 互相抢占；仅导出 JNI 必需入口。
无需再编译 `archive_sha256.cpp`：Kotlin 对经同一 handle 读取并返回的 marker bytes 计算 SHA/HMAC，避免第二次远端读。

安装前后及加载前后核同 PID/startTicks、target classloader parent、App/Native 文件摘要、maps 的 dev/inode/load bias。
仅对已加载目标实例 `dlopen(..., RTLD_NOLOAD|RTLD_NOW)` 后 dlsym factory，`dladdr` 确认 factory 及返回对象
vtable/删除入口归属同一 libplayer；核 wrapper 的 C++ 依赖解析到同一现存 libc++ 实例，maps 无第二份。
test APK 中 libplayer/libmpv/libc++_shared 条目必须为零，新增 Native 仅本片 wrapper。
namespace 不可见、符号缺失、来源不符或出现重复实例即失败且零 SMB I/O；禁止普通 dlopen、换路径加载目标库、
另造 classloader/namespace、复制依赖或重建 Native 求通过。加载兼容性目前未验证，不能提前写 PASS。

## 4. 只读核心与数据边界

纯 Instrumentation 以 `onCreate→start→onStart→finally finish` 运行；错误以固定码结束，不向框架线程抛未捕获异常。
只用 `--no-restart` 附加当前 PID，不创建 Application、不调用 MpvApp.onCreate、Service/Manager 初始化或任何 recover。
复用现有 Registry/context 和只读 DAO；原 noBackup/key/bin/lock 必须已存在为普通文件，load 的既有 CREATE-lock 路径不得补建文件。
逐条持 `SmbMutationCoordinator.global.withDirectory` 的 D，再持 `SmbConfigRuntimeGate.withExclusive` 的 C，
核可信四条及当前唯一“172”根绑定；factory 使用既有 rootId，不调用 Repo.ensure、decrypt、Keystore、addRoot 或凭据导出。

本片窄只读适配只向借用的 ops 转发 open/pread/stat/stat_handle/close；所有 mutator 直接拒绝、不转发。
文件 open 只允许 READ；guard 保留原精确 READ|WRITE|DIRECTORY 标志，不能随手删 WRITE。
现有 `archive_open_with_share` 的 DIRECTORY 分支实际只申请 LIST_DIRECTORY/READ_ATTRIBUTES，保留原 share/guard 语义；
任何 CREATE/TRUNCATE/DELETE 或普通文件 WRITE 均拒绝。适配只额外记录 close 错误，guard.release 忽略的错误也使结果 UNKNOWN。

marker 路径只由记录派生。guard 从 `/` 到 record.directory 逐级持有目录 handle，按 targetIndexHex/storage 复核。
先 ops.stat 限 regular、0<size≤2 MiB，再 READ 打开；以该 handle 的 fstat 重新核类型/size/index/storage/时间及上限。
最多按 256 KiB 块读取该 size；短读、零读、超报实际长度、错误、前后 fstat 漂移或关闭错误均失败，关闭全部 handle 后再释放 guard/ops。
返回 bytes 的 SHA 必须等于 Registry 授权摘要；SMK1/v2 解析严格校验头/长度/HMAC、全部记录字段、mappingCount=1、
UTF-8/路径长度与安全性、无尾随字节、同目录且正确的 temp/final/backup 角色，验证前不得访问映射路径。
只对核实的 temp 使用 READ→stat_handle→close，返回类型/index/storage/size/时间及 code；不得 pread、打开 final/backup 或列目录。
不输出路径/token/凭据/marker 原文/异常消息；Native 与 Kotlin 的 raw、key、HMAC 缓冲在成功/失败路径均清零。

## 5. 必须真实执行的门

1. V2 作者外 Sol6.1 xhigh 计划审核及主编排 C4 已完成，本文件建立独立 C5/X；实施仍须逐门推进，旧 X 和 V1 不提供授权。
2. Host FakeOps 对同一核心真实执行：精确路径/flags、零底层 mutation、guard 身份/父级变化、超限在读前拒绝、
   大 temp 零 pread、分块/短读/错误、读前后变化、close/release 故障、所有失败清理与缓冲清零；ASan/UBSan 和严格编译告警均过。
   Kotlin 用已绑定现成编译器实际运行共享 parser：有效阴阳控制、坏 SHA/HMAC、截断/溢出/尾随、错字段、越界/角色错配、
   complete/index0；不以源码字符串检查替代执行，也不为此注入 Gradle 过滤/改测试任务。
3. 单独编译 wrapper；核 ELF ABI/依赖/导出/源清单。标准 `:app:assembleDefaultQaAndroidTest --dry-run` 查真实任务图，
   再按图执行同一标准入口；不调用会强制 Native 重建的旧 variant builder，不用 `-x`、自制 APK 打包或削弱门。
   图若包含目标 App packaging，只有实际 UP-TO-DATE 且 QA/APK/全部 Native 原摘要不变才接受；会重建则停止复核。
   保存原 ABC6/QA/test 工件身份与新 test APK 的来源、签名、dex、Manifest、Native 条目，禁止覆盖已封存 R1 来源。
4. 作者外独立复审 Host/Kotlin 原始结果、ELF/APK、只读调用链和 no-restart 命令，Critical/Required 清零后才有一次设备准入。
   必须 fresh idle、旧批次结束/无未结束调用、PID9073/startTicks、ABC6、可信四条和 key/config/lock 稳定。
   仅读 `/system/bin/am`/已知 am.jar 的最小平台证明可保留局限；命令必须显式 `--no-restart`、user0、精确 component、
   expectedPid/startTicks、nonce/deadline/Registry 摘要，无普通 runner/重启 fallback。
5. 只安装新 test APK。安装、附加、结束各核原进程和 App 身份；无新 SmbRecovery 批次/native_call，无用户任务/Activity/Service 操作。
   截止后不启动下一 I/O；已进入同步调用不冒称已取消。无终态记 UNKNOWN，不杀进程或重复恢复。
   后验核 Registry/key/config/lock 原字节稳定、四条不清退、所有 handle 已关闭、无新调用；缺项不得声明诊断完成。

本片完成最多为有范围的只读根因观察，R1、typed JNI、S2、RC/Final 仍未过。资源/构建串行，旧证据不转绑；
新 ABI、namespace、wrapper、Host/Kotlin、APK 和设备门现在均未运行。本次仅完成正式计划冻结与来源归档，V1/V2 和失败/通过独审原样保留；未实施、构建或操作设备，未执行 Git 写操作。
