# 2026-10-18 JVM Host 执行环境映射补充计划

**修订历史:**

- V1 (2026-10-18): 提出同源码 Linux JVM 执行映射、输入同一性和完整测试门；等待独立审核及 Local C4。
- V2 (2026-10-18): 依据 Sol6.1 xhigh 独立计划审核 0 Critical／0 Required、Luna 精确 Markdownlint 0 问题及主编排 Local C4，冻结执行环境映射；Linux 测试仍未运行，原输入、产品范围和后续门禁不变。
- V3 (2026-10-18): 保留 V2 与 9p 首次运行的环境失败，提出专属 ext4 项目镜像及项目内运行目录映射；本版为 DRAFT，待独立审核、Local C4 和新映射冻结后执行。
- V4 (2026-10-18): 依据 V3 独立计划审核 0 Critical／0 Required、精确 Markdownlint 0 问题和主编排 Local C4，冻结专属 ext4 项目镜像映射；准备后须作者外审核，ext4 测试尚未运行。

```text
DOCUMENT_STATUS: C5_FROZEN_HOST_EXT4_PROJECT_MAPPING
PARENT_FREEZE_REFERENCE: C5-RECOVERY-STARTUP-20261018-32db9a04-V1
IMPLEMENTATION_SCOPE_X: X-RECOVERY-STARTUP-20261018-32db9a04-V1
PREVIOUS_MAPPING_FREEZE_REFERENCE: C5-JVM-HOST-MAP-20261018-32db9a04-V1
MAPPING_FREEZE_REFERENCE: C5-JVM-HOST-EXT4-MAP-20261018-32db9a04-V1
INDEPENDENT_PLAN_REVIEW: SOL61_XHIGH_PASS_PLAN_ONLY_0C_0R
LOCAL_C4: IMPLEMENTABLE_EXT4_PROJECT_MAPPING_ONLY
LINUX_JVM_VALIDATION: V2_9P_ENVIRONMENT_FAILED_0_TESTS_EXT4_NOT_RUN
GATED_CANDIDATE_SHA: NOT_CREATED
RC_AND_FINAL_INTEGRATION: NOT_COMPLETED
```

## 目的与边界

恢复 Android 交付验证主线，只修订 Test V5 的执行环境映射。原冻结 V1、Plan V7、Test V5 保留原字节；产品范围、Registry、Gradle 实现、依赖版本及测试断言均不变。V2 的独立审核及冻结仅覆盖原 E 盘项目内的 9p 快照，不能作为本版 ext4 镜像的执行授权；V3 已通过独立审核与主编排 Local C4，本版据此建立新的 ext4 映射冻结。

已有 Windows 定向 21 项、SMB 相关 187 项通过；完整 171 suite／1155 项中 3 项失败。V2 首次 Linux-on-9p/NTFS 运行在 Gradle 配置期的 Groovy DSL 缓存目录原子移动处发生 `AccessDeniedException`，退出 1、`BUILD FAILED in 16s`，未启动 Test Worker、执行 0 项，输入前后不变；依赖闭包和业务测试均未获验证。本版改用现有 WSL ext4 上的专属项目镜像验证，不重复盲跑 9p，不删断言，不扩展 Windows UAC／ETW／归因或系统设置调查。

V2 原字节已保存于 `tmp/data/delivery-20261018/recovery-startup/jvm-host-map-freeze-01/environment-mapping-plan-v2.md`，SHA-256 为 `064ABD27393ADE988FB7BC5024045D507464F88CB9FD1A682D476DCEE58049DD`。原 Windows 及 `jvm-linux-map-01/` 证据不重写、不转绑 V3；后者的 `linux-matrix-21-01/result.json` SHA-256 为 `3C5734AF537401C826214F6F2F1D9E20B07EEC8F333018E5EEA462A2B0639C8C`，`gradle.log` 为 `83DEA0A739B2AEE6B6ED4F2C18CE0558D4C9C1C2A366E73408E9459ECDE66322`。

## 输入绑定

以下 SHA-256 已于 V1 编写时从当前文件实际计算。执行前重新核对；变化则停止，重新绑定及审核，不能沿用本表身份。

| 输入 | 当前 SHA-256 |
| --- | --- |
| 原冻结 `2026-10-18-recovery-startup-remediation-plan.md` | `E174E4D73883E9C4051F81B41D70320A7836F9C5ED2A9C4F246700F3E2849261` |
| Plan V7 `2026-10-18-recovery-startup-design-draft.md` | `CDDB9A932C198EA897C2CD89B018742A5199A38A3833ECA2BB8BA8CD1FF75A60` |
| `docs/provenance/delivery-20261018/recovery-freeze-01/test-design-v5.txt` | `530EBDEADE8615FC242861B092A2CF166F156A2CBA2FB8646E8C181A4444C59D` |
| `app/src/main/java/is/xyz/mpv/MpvApp.kt` | `20B50B2C50CB6D9EE652C3866EF61C7BF9A77ECDFD13CF7E2D7C972A5DD15289` |
| `app/src/main/java/is/xyz/mpv/smb/SmbRecoveryService.kt` | `31683307AB59708E2054016F82167E901C81F0649670EF777C6031A36178098C` |
| `app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt` | `7487FB165FA1223E1758667A625A6133565AFE25B8952A7DB20B698FE7A2EBF4` |
| `app/src/test/java/is/xyz/mpv/smb/SmbRecoveryServiceTest.kt` | `6A34D96D24A11C1B6D6C57186BF19318C194188CB6B11202D74D8558267B8E06` |

前两份计划文件位于 `docs/superpowers/plans/`；`app/` 路径均相对 `github/mpv-android/`。原分支及 HEAD 由主编排启动基线记录复核，不能以工作区修改文件的摘要冒充提交身份。

## 同源快照与最小准备

1. 新建专属镜像项目根 `/home/huang/build/redroid_player-delivery-20261018-01`，定义为本轮项目目录 `L`；运行根为 `L/tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01`，快照根为运行根的 `snapshot/`。这是对 V2 第 44 行 E 盘限定的显式修订，不把镜像外目录解释成原项目 `tmp/data`。执行前一次核实目标不存在、目标祖先无链接、父目录可写、实际挂载为 ext4 且空间足够；任一不符即停，不覆盖、不使用旧 `/home/huang/build/mpv-android`，不改 Windows／WSL 配置，不安装 OS、不提权、不做 bind mount。E 侧在原项目 `tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-<唯一编号>/` 新建归档目录，保留本轮输入包、清单、命令和回传证据。
2. 快照保留根 `AGENTS.md`、`docs/PROJECT-PROGRESS.md`、`docs/THIRD-PARTY-NOTICES.md` 和 `github/mpv-android/` 祖先布局，避免测试向上寻找根目录时读取真实工作区或旧树。两份文档是现有供应链测试的只读输入；只对本次快照字节作结论，后续文档变化单独绑定。
3. `github/mpv-android/` 仅复制 `app/src/` 全部普通文件、`app/libs/` 下现有五个 JAR，以及 `build.gradle`、`settings.gradle`、`gradle.properties`、`app/build.gradle`、`gradlew`、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar` 和 `gradle/wrapper/gradle-wrapper.properties`。`app/src/` 包含源码、资源、测试、Native 材料及当前本地 JNI 库；逐项归属，不把旧库当 fresh Native。
4. 五个 JAR 精确为 `asn-one-0.6.0.jar`、`bcprov-jdk18on-1.78.1.jar`、`mbassador-1.3.2.jar`、`slf4j-api-1.7.36.jar`、`smbj-0.13.0.jar`。不复制 `.git*`、`.gradle`、`.kotlin`、旧 `build/obj`、旧 XML、应用数据或未知工作；拒绝指向快照外的链接。
5. 复用 `jvm-linux-map-01/` 已独立核对的 1914 个源文件／165607815 字节及逐文件清单，不重新扩展白名单或反复扫描 9p 祖先。E 侧按原清单重核源字节，可一次打包这些源文件、原始 seed 清单中的 396 份缓存和 SDK 34 的 4 份固定 runtime 材料；只包含已绑定输入，不搬首次失败新增的 Gradle 缓存、旧报告、旧 `local.properties` 或未知文件。保存包摘要及精确文件集合、相对路径、字节数、SHA-256、来源和目标映射；不引入依赖或打包框架。Linux 顺序读取该包，只向新镜像运行根解出预期普通文件，拒绝绝对路径、越界、链接和清单外项；复制为独立字节，禁止硬链接。解包后逐项核对集合及摘要，无遗漏、无新增、无换行转换；保存原工作区复制前后及镜像执行前后 manifest，输入变化或读取失败即阻断。原独立校验只能证明旧快照，本次镜像另行核验并由作者外审核者复核。
6. 唯一配置内容映射仍是快照中新建仅含 `sdk.dir=/home/huang/android-sdk` 的 `local.properties`，保存原文件与映射文件摘要及差异；现有 SDK 和 JDK 只读使用。镜像中的源码快照、Gradle 项目缓存及生成的 `build/` 均在 `L/tmp/data` 下；HOME、Gradle／Robolectric 缓存、临时目录、日志、Android 用户目录、XDG 数据和测试应用数据也全部映射到同一运行根内。记录 `HOME`、`GRADLE_USER_HOME`、`ANDROID_USER_HOME`、`XDG_CACHE_HOME`、`XDG_CONFIG_HOME`、`XDG_DATA_HOME`、`TMPDIR/TMP/TEMP` 及 JVM `java.io.tmpdir`、`user.home` 的实际值，确认 Test 原有应用目录也留在镜像 `tmp/data` 内。不得使用系统 `/tmp`、镜像外可写目录或全局缓存，不改真实 Gradle 文件、任务、依赖或测试工作目录语义。
7. 不直接调用 `wsl_gradle_only.sh`、`build_wsl_local.sh`；它们含配置修改、同步或清理行为。运行器只负责路径、缓存、日志和原测试命令，不注入修改测试任务的脚本，不清理全局缓存。

## 工具链与依赖核对

现有只读探测为 Ubuntu running、JDK 17.0.19／25.0.3、SDK platform 35／36、Build Tools 36.0.0、Linux aapt2、Gradle 9.3.1 及 AGP 9.1.1 缓存；执行前重新记录版本、可执行文件摘要和挂载类型。项目 compileSdk=35，Java source／target=VERSION_11。

[AGP 9.1.1 官方兼容表](https://developer.android.com/build/releases/agp-9-1-0-release-notes) 列明 Gradle 9.3.1、JDK 17、Build Tools 36.0.0。优先使用现有 JDK 17，实际 `gradlew --version`、依赖解析及测试能运行才确认；不把 JDK 25 当作 JDK 21 的等价替代，也不把 JDK 17 结果称为 Windows JDK 21 复现。若仍有兼容性问题，先保留首错并技术复核；确需同版本官方 JDK 21 时按普通工具准备放 `D:/Dev/`，不交用户作技术选型。

项目内新缓存复用已绑定的精确 seed，不覆盖或清空 Windows／Linux 全局缓存，不写现有 SDK。允许从 Windows 现有缓存只读精确 seed 相同版本的 Robolectric 4.11.1、SDK 34 的 android-all-instrumented 及其所需材料；先确认 Linux 原生库可用，不能把 Windows 可执行文件当 Linux 工具。每个本地依赖记录坐标、来源路径、字节数及前后摘要，解析后的依赖图和实际加载材料另行绑定。396 份 seed 不代表依赖闭包已通过；首次只允许一次真实离线执行，缺缓存则保留首错停止，再依据实际坐标精确补原版本，重新绑定及审核后才恢复，禁止升级依赖求通过。

Gradle `--offline` 不等于 Robolectric 禁止运行时下载。[Robolectric 官方配置](https://robolectric.org/configuring/) 允许通过 Test JVM 实际生效的 `robolectric.offline=true` 与 `robolectric.dependency.dir` 指向项目内已绑定 SDK jar；只映射缓存位置，不改 SDK 配置，禁止 `robolectric.enabledSdks` 或其他测试过滤。既有 SDK jar／依赖闭包均逐项验证，不能把仅有主 JAR 当作准备完成。

## 审核、资源门与执行顺序

1. V3 独立计划审核已检查新项目目录归属、镜像路径、复制、依赖、断言和证据边界，结论为 0 Critical／0 Required；主编排 Local C4 已裁决 `IMPLEMENTABLE_EXT4_PROJECT_MAPPING_ONLY`，本版建立上述新映射 Freeze reference。V3 原字节另存 `jvm-host-map-freeze-01/environment-mapping-plan-v3.md`，SHA-256 为 `74FBDF6796CC09A655FE5DAA03D3BF7A8BBFBDF017A439739DDCC73B449EFBDA`。本版仅准入创建专属镜像及准备；镜像、工具及运行器核验完成后，仍须作者外审核者确认一次离线首跑条件，才可正式运行 Gradle。
2. 每次重型执行前检查 Windows／WSL 内存、可用磁盘和已有进程，确认容量足够；Gradle 串行 `--max-workers=1`，禁止并发重型构建。资源不足记录阻断，不盲重试。
3. 在同一快照从 `github/mpv-android/` 用 `bash ./gradlew` 依次执行 Test V5 原定向 21 项、SMB 相关 187 项和完整 JVM。定向及相关只沿用 V5 原有 `--tests`；完整入口为 `:app:testDefaultDebugUnitTest`，其实际测试任务须确认为 `:app:testDefaultQaUnitTest`，完整运行不加 `--tests`、testfilter、exclude 或跳过参数。
4. 每轮使用新报告位置／保护前轮原始报告，保留 `--offline --no-daemon --rerun-tasks --no-build-cache --max-workers=1` 及原日志参数，禁止测试结果缓存复用；要求实际测试任务执行，不能以 UP-TO-DATE、FROM-CACHE、旧 XML、单独 exit=0 计通过。保存命令、环境、起止时间、真实退出码、完整日志、原始 XML、首错和 traceback；每轮终态把镜像、工具、执行 manifest 和原始日志／产物按摘要校验回传 E 侧本轮归档，失败也回传，不覆盖 V2／9p 或其他前轮证据。
5. 由原 Windows 完整运行 `r0-jvm-full-01/test-results/` 的原始 XML 提取规范化 `(suite, classname, testname)` 多重集合；Linux 新 XML 逐项比较同一身份及重复次数。目标仍为 171 suite／1155 项，三项原失败断言必须实际执行；定向／相关集合也各自核对。缺失、增加、重复差异或 XML 不完整均先解释，不能只看总数。
6. PASS 同时要求新运行退出 0、零 failure／error／skipped／Ignore、预期身份集合一致及输入前后摘要一致。未运行、超时、无终态和环境失败均不计 PASS；失败保留现场、停在首个未过门，查因后再决定下一步。
7. JVM 门通过后，按原冻结继续相关 Native Host、Debug／QA／无 seam 构建及 fresh Native／APK 来源绑定、独立代码审核和整改；再进入 R1 八笔恢复，随后重建原 S2 入口及其真实 JNI／故障矩阵／设备门。各门独立留证，不合并成一次 Host 通过。

## 结论口径与停止条件

只有实际挂载核实为 ext4 且本版全部 JVM 门通过，才记为 `FULL_JVM_HOST_LINUX_EXT4: PASS`；同时保留 `WINDOWS_FULL_JVM: FAIL`、`LINUX_ON_9P_NTFS: ENVIRONMENT_PREPARATION_FAILED`，两次拒绝的 actor 均未确认。不能称为 Windows／9p 故障修复、物理隔离、Android PASS、R1／S2 PASS 或软件交付 PASS。

本补充不授权设备、SMB／NAS 或 Registry 清理，不改变 R1 的精确八笔、保留配置、一次正常冷启动及终态合同；不绕过原设备、Native、来源、独立审核或发布门。发现必须修改 Registry／测试语义／Gradle 实现、范围外源码、冻结输入或真实数据时，停止并回到相应设计审核；现有 Windows 证据原样保留。

本版 ext4 项目镜像映射已冻结，正式执行仍须通过作者外准备审核；ext4 Linux JVM、Native、构建、R1、S2、RC 和最终集成均未因此通过。提交／推送仍受原冻结与实际交付门约束，本次计划编写不执行 Git 操作。
