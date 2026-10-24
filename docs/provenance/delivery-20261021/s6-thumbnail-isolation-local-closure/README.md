# S6 缩略图隔离本地闭环证据归档

**修订历史:**

- V1 (2026-10-23): 建立 S6/T02 有限本地代码、JVM、Debug 与独立终审的薄归档索引；Root 本地接纳待完成。
- V2 (2026-10-23): 纳入 Root 有限本地接纳原件并更新实际载荷计数；整体交付仍阻断。

本归档只证明 S6/T02 的本地代码、JVM、Debug 和独立终审结果，不代表设备、NAS、人工验收、候选、RC、最终集成或整体软件交付通过。总索引见 [manifest](manifest.json)，原运行汇总见 [validation-summary-v1.json](evidence/summary/validation-summary-v1.json)，独立终审见 [final-evidence-review-v1.json](evidence/review/final-evidence-review-v1.json)。Root 已完成 S6/T02 有限本地软件接纳，原记录副本见 [local-acceptance-final-v1.json](evidence/acceptance/local-acceptance-final-v1.json)；接纳范围不涵盖正式 Stage 4 或整体交付。

## 输入与运行结果

S6 输入绑定为 1928 个文件、166,342,409 bytes。原源集身份 SHA-256 为 21991d7427e477af13eed431e486523995b3db8ec4781e5b7532c134e2cf9a39，最终 source package SHA-256 为 39a375f47990cfd99928cad1efb7b76280da5fd79c55bf3fe51a71b022d9bbff。归档复用原有源绑定，没有再次计算完整 1928 项向量。绑定清单副本见 [final-source-before.json](evidence/source-binding/final-source-before.json)，测试集合增量见 [test-identity-delta-v1.json](evidence/scope/test-identity-delta-v1.json)。

| 运行 | 用例结果 | Exit | 归属 |
| --- | --- | --- | --- |
| red-media-switch-03 | 1 / 1F / 0E / 0S | 1 | 真实行为 RED |
| green-target-01 | 1 / 0F / 0E / 0S | 0 | 修正 scheduler 前的单例 PASS，不是最终候选 |
| five-target-01 | 37 / 2F / 0E / 0S | 1 | Idle scheduler 跨媒体受旧 lastAttempt 节流 |
| five-target-02 | 37 / 0F / 0E / 0S | 0 | 修正后目标集 PASS |
| timeline-jvm-01 | 267 / 0F / 0E / 0S | 0 | Timeline JVM PASS |
| full-jvm-01 | 1223 / 0F / 0E / 0S | 0 | 完整 JVM PASS；旧 1208 项增加 15 项，无删除 |

red-media-switch-03 在 A 完成填充后切到 B，再走公开 refresh，观察到 A 的内容回流；B 补图后的断言未运行。red-media-switch-01/02 是夹具初态失败，不属于产品 RED。原分类、失败详情、命令、exit 记录和 XML 保存在 [RED-03 运行目录](evidence/runs/red-media-switch-03/)。修正前单例结果另见 [green-target-01](evidence/runs/green-target-01/)。

five-target-01 暴露跨媒体 Idle scheduler 仍使用旧 lastAttempt 节流。最终修改只在 TimelineController 重建自身 scheduler，并在真实 mediaChanged 时重置观察桶；五个测试文件未改。定向前后运行分别见 [five-target-01](evidence/runs/five-target-01/) 与 [five-target-02](evidence/runs/five-target-02/)。完整 JVM 的 1223 项相对旧 1208 项精确增加 15 项、没有删除。

## Debug 与独立终审

android-debug-01 的 Gradle 和终端均 exit 0。APK 身份为 defaultDebug、x86_64、versionCode 4046，大小 45,384,084 bytes，SHA-256 为 86d6b3cce87a7229e32c6cf563d4a29c26afa74171f200797dfd47a36fc41af9；Debug 证书 SHA-256 为 09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347。17 个 SO 闭合 S4 carry，libplayer SHA-256 为 5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2；S6 没有新建 Native 库。APK 与大体积二进制未复制到此归档，身份见 [android-debug-01 build input delta](evidence/runs/android-debug-01/build-input-delta.json)。

独立终审结论为 PASS_S6_LOCAL_CODE_JVM_AND_DEBUG_ONLY，0 Critical、0 Required、0 Optional，原件副本已归档。该结论只针对 S6 本地代码、JVM、Debug 与绑定证据。可复现 RED 与最终代码的选定源文件节选见 [reproduction](evidence/reproduction/)，它们按原 source-before 清单逐项绑定；没有复制源 ZIP。

## 薄归档内容与未完成门

归档载荷现为 295 个文件、共 1,074,070 bytes，含 231 个原始 XML、Root 接纳原件、必要 JSON、命令和失败分类，以及选定源文件节选。完整源 ZIP、APK、SO、SDK、Gradle 缓存和大日志不复制；manifest 只索引原路径、大小和可复用的已有摘要。原 294 个载荷一次自检通过，新增 Root 接纳原件另做一次 byte-exact 核对。源 ZIP 的摘要来自原 package-binding 记录，没有重算。Debug 原始 Gradle 命令可能含签名参数，因此归档的是去除签名参数的命令记录。

ArchiveFaultInjectionInstrumentedTest 中的 19 个 Ignore 是 AndroidTest 占位，不属于本次 JVM；Text 和 recovery verifier 等仍有其他占位，不能表述为全项目只有 19 项。UI 仍是当前交付主线；UI plan V2 独立审核为 0 Required，但 Root C4/C5 待创建。02C R01/P01 尚未关闭、plan-v3 未创建；Stage 3 仍处于计划，Stage 4 RepositoryLease 未由 S6 实现。透明 UI、ZIP/RAR、文件故障、正式 Stage 4、设备、NAS 和人工触控验收仍未完成。网页工具预检仅记录本地初始化错误，不能归因账号、Cloudflare 或 Project，也不阻断本地 S6。

GATED_CANDIDATE_SHA 为 NOT_CREATED，RC 与最终集成未完成，Git 未执行；UNATTENDED_MULTI_ENDPOINT_DELIVERY 仍为 BLOCKED。整体软件交付未通过。
