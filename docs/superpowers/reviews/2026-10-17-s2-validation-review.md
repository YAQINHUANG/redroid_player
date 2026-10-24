# 2026-10-17 S2 验收摘要与剩余门

<!-- 完整证据路径和哈希保留原值，按事实源约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V6 (2026-10-17): 归档 testAPK-only fresh rebuild 与 Astra `PASS_BUILD_ONLY_ARTIFACT`，只关闭测试入口/artifact 窄门；同步 variants-04、成功后 daemon shutdown hook 诊断复发及 root git/WIP checkpoint。设备旧事务数据授权仍待用户答复，未安装、未执行 Git。
- V5 (2026-10-17): 追加 5551/5555 显式 connect 结果和三端口后续安装授权范围；记录 registry 隔离目录外 8 条旧记录仍未获恢复/清理授权、设备门未解除。A415 原静态 PASS 已被后续 Required 撤销，源码修正后 test APK 重编与复审待结束时统一归档。
- V4 (2026-10-17): 追加三端口 fresh 只读状态、5556 已安装包/运行态及 registry 脱敏结构解析；保留 HMAC 未验证和维护门阻断。
- V3 (2026-10-17): 归档当时对 V11 androidTest 静态锁的 PASS/0 Required 结论（后续发现 Required 并撤销），并限定 variants-03 的失败保护证据范围。
- V2 (2026-10-17): 追加当前 V11 androidTest 静态锁与 variants 受控失败夹具 01/02/03 结果，区分实际失败、无效隔离和仅合同级通过；更新证据哈希。
- V1 (2026-10-17): 归档 Astra 分范围终审摘要、对应本地证据哈希及尚未通过的 S2/设备门状态。

## 范围与结论

本文记录 Local 主编排转达的 Astra 三项最终结论摘要，并绑定现存本地 metadata、trace review、日志和保护清单。Astra 原始网页回复未作为本地文件保存；本文不是原文转录，不补充未提供的网页结论。

三项独立验收分别为 logger Required 与计划 V11、related JVM 379 与 Native 56、full Host 16/16。它们各自只关闭对应窄门。它们不构成真实 Samba、JNI 设备 runtime、F-01、S2、candidate、RC 或 Final 通过。

## Astra 最终复核摘要

### Logger Required 与计划 V11

Astra 最终复核为 PASS、0 Required，范围是 `run_smb_real_host_fixture.sh` logger exit contract 与正式计划 V11 接纳。4 组受控 fake 结果为 `0/0→0`、`0/74→74`、`37/0→37`、`37/74→37`，business 非零退出优先于 logger 退出。fixture 摘要明确 `realSamba=false`、`compiled=false`；不能写成真实 Samba 测试或 S2 PASS。计划 V11 的验收只接纳计划内容，不代表后续 androidTest 已编译、运行或通过。

### Related JVM 379 与 Native 56

Astra 对两组终态结果的最终复核为 PASS、0 Required。Related JVM 为 51 类、379 tests、0 failures/errors/skipped、exit 0；19 项输入哈希前后相同，51 份本轮 XML 新鲜。Native target 为 56 cases/0 failures，compile、run 和 overall exit 均为 0；30 项输入哈希前后相同，1,230 个 vendor 文件及 host library 哈希一致，没有 ASan/UBSan 诊断。

Native 原 metadata 的 `classification=PENDING_TRACE_REVIEW` 保持原值；后续伴随文件 `resume-20261017-typed-native-target-01-trace-review.json` 记录 `PASS_NATIVE_TARGET_ONLY`，二者共同保留。深层资源控制用例是 64 级目录链，`peak_dir_handles=65`、`peak_all_handles=67` 表示句柄峰值，不是目录深度。新增 `typed_empty_active_full_source_green_only` 是一条新的 GREEN，不替换或补写旧 RED。56 项包含合法的 `partial_commit_preserves_first` 与 `created_directory_guard_failure_residual` 用例，不能概括成所有用例均零写。

### Full Host 16 项

Astra 对 full Host 终态的独立复核为 PASS。`resume-20261017-typed-host-full-01` 完成 16/16 targets，exit 0；输入文件数 1,315 before/after，逐项 hash 比对为 0 changed。该结果只覆盖本次 full Host 测试集合。

## JVM 旧结果和本轮额外终态

10/15 的 `resume-20261015-typed-jvm-target-01` 仍是有效终态 112/0/0/0、exit 0。恢复核验记录为 `CONFIRMED_COMPLETED_PASS`；19 项原始 before/after/current 输入匹配，4 份目标 XML 的 SHA 与 freshness 检查均匹配。10/14 旧 run 继续保持 `UNKNOWN_INTERRUPTED`；旧 XML 不用于补 PASS 或重写原始归属。

## 实现、设备与总门状态

正式计划 V11 指定的 `ArchiveFaultInjectionInstrumentedTest.kt` 已有实现。初始静态锁 SHA-256 为 `A41502767E8625B5E1398CDEB98386F594C8AEF1F4A0305E4B05ED0157AE8B5D`，含路径别名修正、errorCode-only 不虚构计数及 identity-only 单字段负例。后续发现 JUnit 入口末表达式 `Log.i(...)` 返回 `Int`，该 Required 已用显式 `Unit` 修正；当前源码 SHA-256=`97CCEA33F3FB737C65529B0FB5C4B1D6ECAFF151FFC3D1C38FB75326F113DA06`。testAPK-only rebuild exit 0、48 秒、2,424 项输入前后相同；`javap` 和 Astra 对新 APK `classes4.dex` 的独立检查均确认入口 descriptor 为 `V`、0 参数。Astra 最终复审为 `PASS_BUILD_ONLY_ARTIFACT`，关闭 JUnit entry Required 和该 artifact 门。绑定文件 SHA-256=`6D47EC2A323B6FEBB2D1FF518963C69615E9942C508E21C7939E795A3A3966B7`，对应 app/test/Native/cert SHA 分别为 `B85D87B56AB49CE1DE98CCB0D103C93BA29CB88CE256BAF2E6ADA818526F3640` / `7761C8E733EA0088DF20DFCDB7D9713D102C2241CC78003B9EEE8184E40B63FC` / `534752DA068FF1149D57C0B29194D2406964A55210CF4B6BE8BD7E0B3B605793` / `09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347`。旧 manifest 仍绑定旧 A415 test APK，不得重绑。该结果不代表测试执行、真实 JNI、设备 runtime 或 S2 PASS。正式计划未修改。

### Variants 受控失败夹具

三次尝试不是三次通过：第 01 次在传输 shim 编译准备阶段以 CS1504 找不到 slash 路径退出，目标脚本未运行；第 02 次 PATH shim 未截获由 `ProcessStartInfo` 解析到的系统 WSL，空 NDK 报 “no modules”，Gradle 未运行，结果为 `INVALID_FIXTURE_TRANSPORT_NOT_INTERCEPTED`；第 03 次仅证明受控 fake NDK exit 37 到 PowerShell exit 1 的前段失败保护。03 的 shim 未设 `Console.InputEncoding`、后续 Bash 注释字节乱码，不证明完整脚本字节等价；该历史限制保留。随后 04 以显式 UTF-8 证明生产 Bash、捕获 Bash 字节完全相同，执行版本只更改绝对 NDK 可执行路径到受控 fake exit-37 工具；summary 为 `PASS_CONTROLLED_NDK_FAILURE`，Native exit 37 → PowerShell exit 1，源码 Native 前后哈希同。04 不调用 Gradle、真实 NDK 或设备，只关闭 03 的夹具字节等价证据缺口，不是实际 variants build PASS。

A415 早先静态复核曾报告 PASS/0 Required，之后发现并修正的 JUnit entry Required 已由上文新 test APK 和 Astra 独审关闭。旧 build-02 manifest 仍绑定旧 A415 int-return test APK，该 APK不得安装或作为当前测试证据；新 binding 指向 fresh test APK，不改写旧 manifest。app APK 仍是 BUILD_ONLY/development，未通过运行门；当前没有安装。

5556 只读预检在 `100.89.227.112:5556` 取得 `get-state=device`，Android ID 与历史参考相符；目标应用无进程、Activity、Service 或媒体会话记录。noBackupFilesDir 的 `recovery-registry.bin` 存在，大小 1123 bytes，SHA-256=`196da83e8c8893687b1cfdae8bdd472c58cdb9448b8a799a4f50b9fff2c6fe12`。没有读取密钥、未导出或保存原始注册表字节；下文记录的是通过既有 `su` 在内存中进行的结构解析，HMAC 未验证，因此待恢复状态未被排除。8 条记录均在授权隔离目录外，当前 `DEVICE_MAINTENANCE_GATE=BLOCKED_PENDING_USER_ACTION`；用户尚未授权正常恢复，未恢复或清理，没有设备写入。

### Fresh 多端口与 Registry 结构摘要

后续 fresh 只读 `get-state` 显示：首选 `100.89.227.112:5551`、`:5555` 均 exit 1 / `device not found`；备用 `100.66.1.2:5551`、`:5555`、`:5556` 均 exit 1 / `device offline`；只有首选 `100.89.227.112:5556` exit 0 / `device`。5556 Android ID 仍为 `5df9a59cf37a8375`。当前安装包 versionCode `8046`、versionName `2026-04-25-release`、`DEBUGGABLE`，APK SHA-256=`3bdf3683d0a73f06d9d9dae398eab8401957857a0d802de397ee2dd19a621df0`。目标 PID 不存在（exit 1），Activity、Service、media-session 查询均 exit 0 且无目标记录；全局 audio 查询未重试。

用户授权下通过已有 `su` 对 registry 做只读内存解析，未读 key、未输出 token/路径、未保存原始字节。结构层观察到 8 条候选记录，全部为 `WRITING` / `COMPRESSION`，授权隔离目录布尔分类均为 false。结构有效不等于可信：HMAC 未验证、`registryTrusted=false`，故不能断言这些记录为可信 pending entries，也不能断言 registry 为空；维护门维持 `BLOCKED_PENDING_USER_ACTION`，未进行恢复或清理。详细脱敏结果见 `tmp/data/delivery-20261017/device-preflight/multiport-readonly-20261017-01.json`，SHA-256=`B1AE265C5ADB02752E251923383507BC8D4DAD7F923A087AD9374F0E8BFCC481`。

5551/5555 各一次显式连接：首选 `adb connect 100.89.227.112:5551` 与 `:5555` 的客户端 exit 0，但都输出 Windows 10061 actively refused；随后 get-state exit 1 / `device not found`。首选失败后对备用 `100.66.1.2:5551` 与 `:5555` 各连接一次，客户端 exit 0 / `already connected`，随后 get-state exit 1 / `device offline`。备用身份未确认；未重连 5556。用户已明确授权后续对可连通的 5551/5555/5556 安装同一份 fresh、已审核软件，三端口均为手测实例；没有当前安装行为。registry 的 8 条候选路径分类都在授权隔离目录外，用户尚未授权其恢复或清理，安装授权不扩展数据范围，维护门仍阻断。详细 connect 记录 `multiport-readonly-20261017-02.json` SHA-256=`5F3808C4AE2BAB1B340FE195B1697481160E500257B4871E270FB2CE90F40AFC`。

root 检查点 `tmp/data/delivery-20261017/checkpoint/git-state.json` SHA-256=`87CFA1751AC82C09A2D2C550178AF5B719941EF731ECD0D9E594D7C4E14A917B`：branch=`codex/tl-perf-01-stage1-20260903`，HEAD/upstream/remote ref 同为 `32db9a0440f7a5ba237477dafdacb7399239a961`，remote exit 0、status 90 项、staged 为空、未 commit/push。status 快照 SHA-256=`6CD0874E4AD134C8682DC0B3E3D5B2A4E4524AF1E759D6945B630A64FCBD93C5`。保护快照 `original-work-protection.json` SHA-256=`4ED930A177A9E7B69ADF509F7F9C4D849E835A907EE85E5597D0F492518E5B0A` 记录 527/527 初始 untracked 文件哈希相同、0 difference；unknown worktree 未遍历，PRD SHA-256=`90BB0694E92503102C94C405DDF007D22F438589C655B79F3FAD5F8C5AF571B2`。恢复 8 条外隔离目录 registry 旧任务数据授权仍待用户答复；准入顺序为用户授权→仅正常恢复→fresh maintenance check→安装测试并验证真实 JNI→S2 终审→才可进入 S3。S3 当前仅只读预核可行，未准入；若用户未答复，按外部条件阻断停止，不跨 slice、不执行 Git。`F-01/S2` 未过，`GATED_CANDIDATE_SHA` 未创建，RC/Final 未过。

## 本地证据摘要 SHA-256

以下哈希绑定现存证据文件；不改变各文件内部的原始状态字段。

| 证据 | 路径 | SHA-256 |
| --- | --- | --- |
| 10/15 typed recovery | `tmp/data/delivery-20261013/s2/resume-20261017-typed-jvm-recovery-01.json` | `44A1BA2FD87F46424E26239AFA0BED08DBBF3D3D521508D211961E1F9A2008E7` |
| Related JVM metadata | `tmp/data/delivery-20261013/s2/resume-20261017-typed-jvm-related-01-metadata.json` | `C98B17864ECAED7C231F698633FCD2F45BEF46C77177F46FE6F2C4953E8198D3` |
| Related JVM log | `tmp/data/delivery-20261013/s2/resume-20261017-typed-jvm-related-01.log` | `A82280A679556293A0B7A8A8699BB4EB2DD5C30A4F90E93A51BF1AD64FF4128D` |
| Native metadata | `tmp/data/delivery-20261013/s2/resume-20261017-typed-native-target-01-metadata.json` | `8378BA1E38F7603C10BD30CAF6090603246E3A11AB99F3A62E1C5C172E8664F7` |
| Native trace review | `tmp/data/delivery-20261013/s2/resume-20261017-typed-native-target-01-trace-review.json` | `53A8F8BEE55F2601BEE1F7B89DA006193A287955649E0D6148540F18375A7B7B` |
| Native log | `tmp/data/delivery-20261013/s2/resume-20261017-typed-native-target-01.log` | `3334B57F28C1101D93DB7B48FF9AB4F5154A8B2F1FEF91E823EB28802643E958` |
| Full Host metadata | `tmp/data/delivery-20261013/s2/resume-20261017-typed-host-full-01-metadata.json` | `C8B41E12AACC86631C5F1038F8B00F9477601EEC36B24E386C1040C216418C5F` |
| Full Host log | `tmp/data/delivery-20261013/s2/resume-20261017-typed-host-full-01.log` | `3F09CB21FBDAF2C226D4275AF9EAD03F7CCBA353A5E8A8E52CA65F86F4A83D1F` |
| Run queue snapshot | `tmp/data/delivery-20261013/s2/resume-20261017-test-queue-01.json` | `81802A656AF6F2DC560DF99B5499310C49D91AE2918432D2B13480EF79139634` |
| Logger fixture summary | `tmp/data/delivery-20261013/s2/resume-20261015-smb-logger-contract/green-20261017-01-summary.json` | `0D3F93175745701F1EE0A11525645BD021C126D014E6E6F75FFF6066888285F6` |
| Variants 01 preparation | `tmp/data/delivery-20261013/s2/resume-20261017-variants-ndk-failure-01/preparation-failure.json` | `01FC9D7ADCF107969E0AC4EFF6DF8967C2EE97BCD353B0DA0181014AC2C5DB6A` |
| Variants 02 recovery | `tmp/data/delivery-20261013/s2/resume-20261017-variants-ndk-failure-02/recovery.json` | `13CC2ADEE10982FEB857EE7F77ECC092DA481E763143A53009D586FC48F18C39` |
| Variants 03 controlled failure summary | `tmp/data/delivery-20261013/s2/resume-20261017-variants-ndk-failure-03/summary.json` | `4CB0377F179A5B3FF6157CD609EDAE4ED39BC3442DB218508663B80E339AD6EB` |
| WIP protection summary | `tmp/data/delivery-20261013/resume-02/original-work-protection-20261017.json` | `3DC2D1EA04E0E4086D8E503BE126B5EC59A45218134B2E1B02AE8A1EE92FE9C3` |
| Device preflight | `tmp/data/delivery-20261017/device-preflight/device-preflight-20261017.md` | `67E751D0654C78915C60BD21E546043DDD2657FA3358DE025DBA43A74508F89C` |
| Fresh multiport and registry metadata | `tmp/data/delivery-20261017/device-preflight/multiport-readonly-20261017-01.json` | `B1AE265C5ADB02752E251923383507BC8D4DAD7F923A087AD9374F0E8BFCC481` |
| Explicit 5551/5555 connect attempts | `tmp/data/delivery-20261017/device-preflight/multiport-readonly-20261017-02.json` | `5F3808C4AE2BAB1B340FE195B1697481160E500257B4871E270FB2CE90F40AFC` |
| testAPK-only rebuild metadata | `tmp/data/delivery-20261013/s2/resume-20261017-qaseam-testapk-rebuild-01/metadata.json` | `355A273A279F8F3CAB5DD0ED8367D626FB06D5E746D81DEB0331359960C135F4` |
| Development artifact binding | `tmp/data/delivery-20261013/s2/resume-20261017-qaseam-testapk-rebuild-01/development-artifact-binding.json` | `6D47EC2A323B6FEBB2D1FF518963C69615E9942C508E21C7939E795A3A3966B7` |
| testAPK javap output | `tmp/data/delivery-20261013/s2/resume-20261017-qaseam-testapk-rebuild-01/javap-test.txt` | `FA33AD16F7F6A5661A6341DDA97FA80FE61D1E8856E33705C120EEA057489973` |
| Variants 04 summary / UTF-8 equivalence | `tmp/data/delivery-20261013/s2/resume-20261017-variants-ndk-failure-04/summary.json` / `text-equivalence.json` | `E1C9EDE276B0C61B3F8003AEB4B340E795C62299B8E1C91B2FD578CBBA03007F` / `E70250A80E8D444E49810494AA18E987323DD704CF50B34DBA0293D5267B6BB0` |
| Post-success shutdown diagnostic / full trace | `tmp/data/delivery-20261013/s2/resume-20261017-qaseam-testapk-rebuild-01/daemon-shutdown-diagnostic.json` / `daemon-shutdown-full-trace.txt` | `51160CE74912C232EFE1A93CA7CD4618794643C435B4FE9B25C155A72EEE48DB` / `4DD3FAD6EBE42573697E672CBA2DC2425DD1D0D86EAB3374B4BC0C2705826364` |
| Git state / initial WIP protection checkpoint | `tmp/data/delivery-20261017/checkpoint/git-state.json` / `original-work-protection.json` | `87CFA1751AC82C09A2D2C550178AF5B719941EF731ECD0D9E594D7C4E14A917B` / `4ED930A177A9E7B69ADF509F7F9C4D849E835A907EE85E5597D0F492518E5B0A` |
| Git status checkpoint | `tmp/data/delivery-20261017/checkpoint/git-status-short.txt` | `6CD0874E4AD134C8682DC0B3E3D5B2A4E4524AF1E759D6945B630A64FCBD93C5` |

related JVM、Native 56 与 full Host 的运行日志和明细文件仍保留在对应 `tmp/data/delivery-20261013/s2/` 子目录；本摘要没有改写或删除 RED、UNKNOWN、PENDING 或 NOT_RUN 证据。
