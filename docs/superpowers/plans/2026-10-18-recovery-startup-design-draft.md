# 2026-10-18 启动恢复补充方案草案

**修订历史:**

- V1 (2026-10-18): 根据 Sol 源码定位和 Astra 候选方案预审形成补充设计；网页审核及冻结待完成，不授权实现或部署。
- V2 (2026-10-18): 根据测试 owner 预审收敛单个新增测试路径，明确旧 API 的行为 RED、真实冷启动门和最小脱敏诊断日志；仍未冻结或执行。
- V3 (2026-10-18): 绑定旧包恢复入口的 DEX 证据，并补齐 JNI 返回后、清退前的取消检查及确定性回归要求；仍未冻结。
- V4 (2026-10-18): 落实 Astra 预审 Required，明确准备链重抛取消、已完成清退的边界及日志脱敏；等待复核。
- V5 (2026-10-18): 绑定旧包 Manifest、启动方法与 Native 库加载证据；记录 V4 合同及测试交接 V3 的静态预审通过，仍不授权实现。
- V6 (2026-10-18): 绑定旧 ELF 的根查找、恢复错误码和 JSON 路径；明确 RED 使用非空 RECOVERY_UNTRUSTED 响应，保留实际八笔执行归因未知。
- V7 (2026-10-18): 根据正式 Web A 的 D1—D4 核对生产接线、同步调用取消边界、可信清退重读和 R1 来源与升级合同；仍待正式独立审核、Local C4 和补充 C5。

```text
P_ID: P-RECOVERY-STARTUP-20261018-V1
BASELINE_SHA: 32db9a0440f7a5ba237477dafdacb7399239a961
DOCUMENT_STATUS: DESIGN_DRAFT_NOT_FROZEN
FREEZE_REFERENCE: pending
IMPLEMENTATION_SCOPE_X: NOT_CREATED
WEB_A_DESIGN: CHANGES_REQUIRED_D1_D4_REVISION_PENDING_REVIEW
WEB_B_REVIEW: NOT_RUN
LOCAL_REVIEW: CANDIDATE_REVIEW_ONLY
IMPLEMENTATION_AUTHORIZED: NO
```

## 事实与待验证项

当前源码的 `MpvApp.onCreate` 直接启动恢复服务；服务在加载可信 Registry、筛选 session 和取得目录锁后直接调用 Native 恢复。该链没有通过 Repository 注册配置根，也没有调用 `SmbNative.Default.smbAddRoot` 所带的恢复目录设置。首次使用 `MPVLib` 会加载 Native 库，不能把没有播放直接解释为库未加载。

当根尚未注册时，目录打开的 NOT_FOUND 会由恢复目录 guard 转为 RECOVERY_UNTRUSTED，服务因此保留记录。正常浏览会注册根，但当前代码没有浏览后再次触发恢复的入口。现有 Home 首屏代码只读本地列表，未发现 SMB 预热；这些是当前源码事实，尚不能替代旧安装包及其实际执行结果。

设备本轮只读复核表明 8 条记录均对应仍存在的 172 配置，缺失根计数为 0，排除了当前 rootId 已删除这一解释。已完整提取并校验旧 APK 的 `classes6.dex`：旧 Service 恢复入口及 Default 恢复方法也直接调用 JNI，没有准备根或恢复目录；根注册方法所需的准备链确实存在，但没有接入恢复入口。

旧 Manifest 指定 `MpvApp` 和 `home.HomeActivity`，未覆盖进程；`classes8.dex` 的真实方法证实 `MpvApp.onCreate` 直接构造并启动 Service，`MPVLib` 静态初始化加载 mpv 和 player。首页及 Adapter 仅执行 UI、本地 DAO 和点击处理；合并 Manifest 的 AndroidX 启动器也未发现 SMB 预热。因此恢复前置准备缺失已绑定旧包启动链，不再仅是当前源码假设。

完整且与设备摘要相符的旧 x86_64 `libplayer.so` 确有恢复、设置恢复目录和注册根三个 JNI 导出。目标函数反汇编证明恢复 guard 使用与 addRoot 相同的根表：查找不到根时 open 返回 3，恢复 guard 转为 20。旧 DEX 常量确认 20 为 RECOVERY_UNTRUSTED，Service 仅允许 0 或 3 且无残留时清退。Native JSON 的 code/residualPaths 字段也与旧解析器一致，排除了这三个接口缺失及对应字段不一致的解释。恢复还依赖 g_recovery_directory 下的 key 路径；前置准备缺失会使恢复被拒并保留记录。

上述是旧包静态缺陷及条件路径的证据。实际八笔的 Registry 加载码、JNI 调用和返回、残留及结束时间未观测，不能宣称唯一运行根因或实测八笔均返回 20。当前终态只读摘要仍为相同的 8 条记录和原配置，无应用进程；进程不存在不能直接判为崩溃。

原始诊断与源码哈希在 `tmp/data/delivery-20261018/resume-02/source-diagnosis.txt`；配置匹配摘要在同批次 `rootid-config-match.json`，旧包字节码诊断为 `old-apk-dex-diagnosis.txt`，提取绑定为 `classes6-dex-extract.json`、`classes8-dex-extract.json` 和 `installed-manifest-salvage-validation.json`。完整 DEX 校验与目标方法反汇编均退出 0；这属于旧包静态证据，不计设备恢复通过。原交付范围与 S2 未通过状态保留。

## 方案比较与选择

| 方案 | 做法 | 裁决 |
| --- | --- | --- |
| A | Repository 增加窄恢复入口，在既有配置 Gate 内准备根并立即调用 Native；Service 保留目录锁和清退规则 | 推荐，复用现有准备链，避免准备与使用之间被另一配置注入替换 |
| B | Service 先独立注册根，释放配置 Gate 后再直接调用 Native | 不采用，准备与使用分离，配置可能在间隙变化 |
| C | 等用户浏览根后再触发恢复，或每次启动重复重试 | 不采用，不能可靠完成启动恢复；重复启动会丢失 Native 映射，不解决前置依赖 |

本草案不改 Native 恢复协议、Registry 格式、签名、对象身份、目录身份或逐文件恢复语义。最终风险等级须由正式审核确认；涉及恢复生命周期和真实数据保护的部分按三级要求准备，不以文件少为由省略审核。

## 实现合同候选

1. 保留已有锁顺序：Service 取得目录锁，再进入 Repository 的配置 Gate。现有压缩已有目录锁到配置 Gate 的调用边，禁止反向获取。
2. 同一个 Gate 内调用 `ensureNativeRootLocked(rootId)`，成功后立即执行恢复 JNI。不得在 Gate 内调用会重新获取 Gate 的 `ensureNativeRoot` 或 `listDir`。必须走 Default 的根注册路径，以保留恢复目录初始化。
3. 准备阶段失败与 Native 执行结果分域。根不存在、解密或注入失败均保留记录，不能包装成 Native marker NOT_FOUND。仅真实 Native 恢复返回现有允许的 OK/NOT_FOUND 且无残留时，才允许原有清退路径运行。
4. Gate 只覆盖遵守它的调用。既有根删除、排序等 DAO 路径并非全部进入 Gate，不宣称整个配置系统已串行化；继续依赖 Native 目录、storage 和 marker 身份保护，不顺手扩改配置 UI。
5. 等锁及可挂起准备步骤响应取消；取得 Gate 后、同步根注册返回后且恢复 JNI 前，以及同步恢复 JNI 返回后均显式检查取消。复用的准备链在 catch(Exception) 前重抛 CancellationException，不能将取消转为普通准备失败或会话 fallback。不把整个恢复改为 NonCancellable，也不依赖相同 dispatcher 的 withContext 返回必然抛取消。同步 addRoot 或恢复 JNI 已进入后，不承诺取消能即时中断调用；返回后检查取消，阻止下一步。Service 在清退前再显式检查；该检查已观察到取消时不调用 remove。最后检查之后、同步清退开始或进行时到达的取消，不承诺阻止或回滚该次清退，以可信重读为准；已完成清退不会因迟到取消恢复。
6. Registry 文件锁不跨挂起或 Native 调用。不新增密钥导出、缓存、格式、凭据持久化或新的 Native 会话所有权。
7. 保留当前 session 跳过行为，增加对应测试；随机 epoch 的理论碰撞不扩成新的设备门或无依据的防护功能。
8. 在已有三条生产路径内增加必要诊断，区分配置准备、Native 返回、残留保留、响应无效、Registry 不可信和清退结果。仅记录固定阶段、错误码与数量，不记录 token、目录、凭据、密钥、完整 Registry、原始响应或异常消息。日志不能代替落盘状态与真实 Native 证据。

## Web A 必要修订与当前源码依据

正式 Web A 完整回复为 `.ai/handoffs/c2-recovery-startup-20261018-web-a-response-v1.md`，SHA-256 为 `9D872B6ED62ED53ECC070BDD2018D630ED291301E6A1E9738B42ECC81829560A`，结论为 CHANGES_REQUIRED。该中继材料不是长期提交附件；后续正式证据摘要须保留正文归属和裁决，不复制秘密。以下是对 D1—D4 的修订候选，不自行将 A 的结论改成 APPROVED。

### D1：真实接线与准备成功的边界

`MpvApp.onCreate` 先创建原有 Registry，再保存相同 Application context；随后显式以 `ManualSmbRootDao(applicationContext)`、`KeystoreCrypto`、`SmbNative.Default` 和该 Registry 构造现有 `SmbRepository`，交给 Service。仅调整原位接线，不增加全应用单例、测试工厂或 Application 框架。Service 的最终可达路径必须通过 Repository，不为兼容 RED 的旧构造保留直接 JNI 旁路。准备和恢复继续在现有 IO 协程中执行，不搬到主线程。

源码依据为 `MpvApp.kt:24`、`SmbRepository.kt:88`、`data/dao/ManualSmbRootDao.kt:12` 和 `data/KeystoreCrypto.kt:16`。生产与测试均由 Repository 持有同一个 Native 实例，避免准备与恢复使用不同实现。

`SmbNative.Default.smbAddRoot` 先调用 `ensureRecoveryDirectory`。没有 Application context、setter 非 OK 或缺 JNI 时返回准备失败，不进入恢复 JNI。Native `main.cpp:618` 的 setter 仅将该 context 的 noBackupFilesDir 设置为恢复路径，不创建、替换或迁移 key；`main.cpp:1645` 的恢复继续读取该目录的既有 recovery-registry.key，`archive_recovery_marker.cpp:938` 在读取失败、长度错误或全零时拒绝。注册根成功不代表远端身份或 marker 校验通过，原 Native 保护继续决定恢复结果。本切片不修改这些 Native、Default 或 Registry 文件。

### D2：确定性的取消验证

Test V4 的 DAO 挂起取消子例保留；同一新增测试文件另加 RS-13 同步 addRoot 子例：等待 fake 已进入 addRoot 并持有 C，取消恢复 Job，再释放 fake 使其返回 OK；必须断言零 recover、可信记录不变，以及 D→C 均可有界重取。它直接验证准备结束后的显式取消检查，不能由挂起函数自己抛取消代替。

同步 recover 的返回后取消子例仍采用先取消、再放行 OK 空残留的顺序。所有失败清理先取消自建任务、再释放 latch 和自建占锁者、最后有界 join。普通解密失败但存在有效会话 fallback 的阳性控制也要保留，证明重抛取消没有破坏原有非取消 fallback。所有新增测试目前未编写、未运行。

### D3：结果分域与清退确认

Repository 仅在现有文件内定义窄结果，明确区分准备失败、实际 Native 响应和 Native 调用失败；不得合成允许清退的 JSON。取消异常传播；普通单条准备、调用或响应失败保留该条并继续后续已加载旧记录，不捕获所有 Throwable 掩盖严重错误。可信性不成立或清退无法确认时中止整批，不能报告批次正常完成。

现有 Registry API 为同步 `load(): SmbRecoveryRegistryRead`、`remove(token): Int`，每次调用各自持有并释放 monitor 与文件锁。Service 持 D、释放 C 后解析响应，仅真实 Native OK/NOT_FOUND 且合法空残留时进入清退；清退前检查取消，然后执行以下步骤：

1. `remove` 必须返回 OK；其他码，包括本地 remove 的 NOT_FOUND，停止整批，不记清退成功。
2. 随后 `load` 必须返回 OK 且该 token 已不存在；锁失败、不可信或仍存在均停止整批，不记成功。
3. 只有这两项满足，才增加已确认清退计数。两次调用不是原子操作；结论仅限可信重读时目标已不存在，不保证没有其他合作任务变化。

`SmbRecoveryRegistry.kt:428` 写临时文件并 force(true)，再原子替换或平台回退替换；IO 异常返回 UNKNOWN。父目录 force 在 `:637` 吞掉 IOException，因此可信重读不等于断电耐久证明；失败也不意味着文件一定未变化。不修改 Registry 的 API、格式或锁，不以重建记录回滚已发生清退。

RS-16 增加真实 Registry 清退不能确认时的负向验证：可在自建 Native fake 返回前破坏自建 Registry 的可信条件，令真实 remove/load 拒绝，验证零成功清退日志、批次中止及不进入下一笔；只恢复自建夹具用于检查原记录，不能给 Registry 增加测试 hook，不能操作真实设备状态。该子例证明失败分类，不冒充底层断电/IO 故障矩阵。

### D4：R1 来源闭合与停止合同

当前混合工作区的 HEAD 不是完整构建身份。进入 R1 前必须逐项归属实际 Kotlin/Java、资源/Manifest、Gradle 配置、依赖与打包 Native 输入，分别标明原冻结 X、本补充实现、无关或未知工作；记录精确路径和摘要及构建前后不变性。未知工作不得进入构建或提交。若必须用隔离输入副本，应从明确白名单建立并保留来源清单，不遍历或清理未知 worktree。来源无法闭合时停在构建来源门，不能用“从当前目录构建”替代。

本补充不改 Native；新包 Native 与旧包不同仍必须独立绑定其既有授权、源码/构建输入及测试审核归属。恢复、key、身份或清退语义如有尚未归属的变化，不因本次三文件修复自动放行。原 S2 空 Registry 的真实 JNI 门不能倒置为 R1 安装前提；R1 专门风险与原 Native 回归证据必须在补充冻结中逐项判定。

升级前核对真实 applicationId、Android 用户、versionCode、签名或平台接受的签名沿袭关系、ABI、包内 Manifest/Native 与保留数据安装条件；原 key 与配置解密依赖保持连续。签名尚未知时不安装；不卸载、清数据、降级绕过或重新初始化恢复状态。若版本/签名修正需要清单外文件，先返回设计修订，不静默扩围。

安装后仅一次受控正常冷启动，不预先浏览根或手工注入。进程退出、超时、未知任务、身份/配置变化、可信性或清退异常均停止后续部署和 S2 推进；不循环重启刷结果，不把强制中断视作 Native 已安全停止，不恢复真实 Registry/key/marker 快照伪装回滚。

## 精确路径候选

生产修改仅拟纳入：

- `github/mpv-android/app/src/main/java/is/xyz/mpv/MpvApp.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRecoveryService.kt`
- `github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`

测试新增路径限定为 `github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRecoveryServiceTest.kt`，在同一文件内覆盖真实 Service/Repo/Registry 的组件行为及并发边界。优先以私有委托 fake 增加状态化恢复行为，不改变共享 `FakeNative` 默认行为。既有 `SmbRecoveryRegistryTest`、`SmbRepositoryTest` 等只作为相关回归入口，暂不修改。不为单测新增复杂的 Application 注入。

不得先写入未冻结测试或借临时测试入口绕过设备维护门。不修改 Native、第三方、Registry、Gate、Gradle 或设备脚本的生产实现。必要测试条件若确实超出此清单，先修订并审核，不以测试为由随意扩大范围。

## 必需验证候选

- 真实 Registry 与可观察 Native fake：旧入口不准备根的 RED；修复后先准备再恢复的 GREEN。不能用默认永远成功的 fake 代替前置状态。
- RED 使用现有可编译的 `SmbRecoveryService(registry, nativeFake).recoverAll()`；fake 在未 addRoot 时返回非空的 RECOVERY_UNTRUSTED（20）与空 residualPaths 响应，对齐已绑定的旧 Native 拒绝语义，不能用 null 或解析失败保留记录代替该前置状态。断言事件顺序为 addRoot 后 recover 且可信记录已清退；旧实现只有 recover，形成预期行为失败。GREEN 只调整新依赖所必需的构造接线到真实 Repo，保留原断言和 fake 状态机，再增加 DAO/准备失败断言。此 RED 不证明旧安装包八笔的实际执行轨迹。
- 根准备 NOT_FOUND、认证、缺 JNI、取消等失败时，Native 恢复调用和记录移除均为零；实际 marker NOT_FOUND 的正常控制组仍可清退。
- 当前 session 跳过、不可信 Registry、空或错误返回、残留、八笔顺序处理、同目录互斥、配置 Gate 覆盖、取消后锁释放。
- 同步 Native fake 以 latch 阻塞，测试先取消恢复协程，再释放 fake 返回允许清退的 OK 与空残留；须证明记录仍在，目录锁与 Gate 均可重新获取。该确定性顺序直接验证返回后的取消检查，不能靠调度巧合或其他失败条件阻止清退。
- 真实启动组合作为 R1 的独立冷启动证据门：绑定新 APK 与进程，在没有先浏览或手动注册根的情况下正常启动，结合阶段日志和可信 Registry 前后状态核对 Application 接线；组件测试不能冒称该门通过。
- 定向及相关完整 JVM、所需构建、独立代码复审后，才可进入新冻结范围内的 R1 部署；超时、未执行及 Ignore 不计 PASS。

## R1 恢复部署合同候选

R1 是解决旧恢复阻断的专用维护切片，必须在补充 Freeze 中单独授权，当前草案不授权安装。

部署前绑定同一已授权 5556 设备、旧 APK 身份、全部 8 条可信记录的完整快照哈希及配置摘要，并确认没有播放或其他活动用户任务。记录增加、身份或配置变化时重新审核，不把未知记录并入授权。新包必须通过本地测试及独立复审，核对源码、Native、签名和保留数据升级条件；不得卸载、清数据或手工移除记录。

R1 的特定部署门允许上述已绑定的 8 条既存记录仍在，否则无法部署修复恢复机制的软件。此条件须由新冻结明确建立，不是默默放宽原 S2 维护门。安装后通过正常启动恢复，观察可信记录及残留事实，不能把清退等同业务压缩成功。

部署前证据必须属于同一维护窗口：实际设备和 Android 用户匹配、旧 APK/四个绑定成员匹配、HMAC 可信且精确八笔集合/1123 字节/快照摘要匹配、配置摘要及 rootId 匹配，并独立确认无播放和其他活动任务。旧 WRITING 字段或没有 App PID 均不能单独证明 idle。观察终态须可信重读为空、原八笔均不存在且无未知新增记录、配置不变、没有未结束调用或未解释中断。分别裁决正常启动恢复链、授权记录清退、可信落盘终态和原压缩业务成功；前三项通过也不能自动认定第四项。

原 S2 仍要求 Registry 可信为空、无播放和活动任务，才运行真实 JNI 测试。只有相应测试与后续交付门通过后，才向身份已核实、可连接的 5551、5555、5556 安装同一份包。新夹具写入仍限已授权隔离目录。

## 尚未通过的门

V6 实现合同候选与测试 owner 交接 V4 已完成 Astra 静态预审，剩余 Critical 0、Required 0；该结论不覆盖本 V7 新修订，也不是正式 Web、C4、C5 或测试通过。测试交接包含 RS-01 至 RS-16 和独立 R1-START，全部未运行；正式送审前须将本次子例纳入唯一有效测试修订。

正式 Web A 已完成且要求修改，工作网页通道已恢复；原 root 会话的运行资源错误和具体缺失路径仍未解决，不能报告已修复某个文件。本 V7 待正式复核、Web B 和 Local C4，补充 C5 尚未建立；实际八笔运行归因、实现、RED/GREEN、构建与 R1 均未完成。

Web A 建议 Web C 在冻结前审查 R1 数据边界。现行中继合同 P 路径仅允许 C2 A/C3 B，Web C 不是所有三级任务的固定节点；Local 不把建议自动变成流程授权。先由 B 独立判断有无重大分歧、数据安全争议或高风险迁移，再由 C4 根据现行合同裁决适用门；如确属必需且自动中继无现行权限，不跳过或冒用旧 X，记录具体硬门后处理。当前未调用 Web C，也不预先声称 A/B 一致。
