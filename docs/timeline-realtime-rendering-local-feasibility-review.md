# 播放中实时渲染时间线低干扰架构 V2：Local 可实施性审核

**修订历史:**

- V1–V9 (2026-08-21–25): 基于真实 GitHub、本地 HEAD、候选 V2 文档和当前代码完成首次 Local 可实施性审核，记录 provenance、Native/SMB settled、唯一帧 owner、媒体身份/Bitmap lease、Benchmark、R74/R75 Required、历史 APK 身份缺口和 Stage 0B/0C identity amendment。
- V34–V39 (2026-08-25): 补齐 D06 的 ELF/API/第一方调用静态证据，复跑 Stage 0C verifier/finalizer，完成 V34–V38 的本地复算和 V39 的角色精确 Web B 复核；历史 replay、settled seam、Freeze、Issue 和实施授权仍未闭合，正式裁决保持 `CHANGES REQUIRED`。
- V40 (2026-08-25): 在当前根仓 HEAD 下重新执行 Stage 0C 受控重放、APK 绑定 verifier/finalizer，并补充身份轴附录；确认历史 replay 与当前 prefix rebuild、历史 Candidate 与当前 Host Debug 的边界。
- V41 (2026-08-25): 将当前 V40 packet、身份附录和当前工件复算源交由独立 Web B 只读复核；确认身份轴澄清，但 current Candidate/Release provenance、packaged applicability 和治理门禁仍未闭合。
- V42 (2026-08-25): 在当前根仓 HEAD 下完成 `defaultRelease` unsigned release-like 构建并补充 APK/Native entry provenance；确认当前 HEAD→ReleaseCheck artifact 可证，但 Candidate、Final Release 和同一构建 source→binary 仍未闭合。
- V43 (2026-08-25): 将 V42 release-check 增量包交由独立 Web B 复核；确认当前 HEAD→ReleaseCheck unsigned 子项关闭，但 Candidate、Final Release、同一构建 source→D06、packaged applicability 和治理门仍为未闭合状态。
- V44 (2026-08-25): 重新 fetch origin 后确认远端新增提交仅修改治理流程文件；更新 origin 身份和 drift 记录，不改变本地 HEAD、V2 代码重叠判断或 Stage 0 fail-closed 结论。
- V45 (2026-08-25): 将 Stage 0C clean source/patch/toolchain→replay D06、当前 JNI 输入和当前 release-check APK entry 按 SHA-256 绑定为传递来源链，并保留“同一次 Gradle 进程编译 libmpv”不适用、Candidate/Final Release 和 packaged applicability 未闭合的边界。
- V46 (2026-08-25): 将 V45 增量交由精确 Project 的普通 Chat/Pro Web B 独立只读复核；确认两个 provenance 子项关闭，但 R74 总体、packaged applicability、Freeze、Issue、用户授权和开发入口仍未闭合。
- V47 (2026-08-25): 将文档与 provenance 证据发布到远程分支 `codex/timeline-v2-stage0c-provenance-20260825` 的 `f644918e`，并由角色精确 Project `redroid_player-Web-B` 完成完整 1–7 结构化只读复核；确认 remote input 可读但原始 source/toolchain/object/operand/D06/JNI/APK 字节未随 commit 提供，当前源码→`libplayer.so`、settled seam、唯一 Frame Owner、quiescence、lease、Canvas A、benchmark 和全部治理门仍未闭合。
- V48 (2026-08-25): 按提交后的真实工作区重锁 tracked/untracked 分类，并将文档哈希明确标注为当前 checkout 字节；不改变 Web B、Local feasibility 或开发入口裁决。
- V49 (2026-08-25): 将报告顶部当前基线更新为后续 docs-only 提交 `c2d562ea`，并保留 Web B 实际复核对象 `f644918e` 的历史边界；不改变任何治理裁决。
- V50 (2026-08-25): 增加便携 libmpv provenance evidence envelope，提供 clean source/patch/patched tree、225 个 object、27 个实际 link operand、D06、当前 JNI 和 release-check APK 原始字节；独立复核入口仍需重新执行，`libplayer` 非同字节与完整 NDK/portable replay 边界保持 fail-closed。
- V51 (2026-08-25): 将便携 evidence envelope 交由精确 Project `redroid_player-Web-B` 的普通 Chat/`Pro` 独立复核并等待完成；Web B 确认文档和 manifest 可读但归档/ELF/APK 成员不能展开，Stage 0B settled seam 与全部治理门仍未闭合，正式裁决保持 `CHANGES REQUIRED`。
- V52 (2026-08-25): 将本轮 Web B 完整输出和本地裁决同步提交后重锁真实 HEAD 为 `ece4c25`，并确认独立审计分支已快进到同一 SHA；不改变 Web B 输入 `5de7a060` 的裁决。
- V53 (2026-08-25): 将本地 header、ELF、APK entry 和第一方 Native seam 转成 Web B 可直接读取的静态文本证据；仅降低网页不可展开的可读性缺口，不升级 provenance、settled seam 或开发门。
- V54 (2026-08-25): 固化绑定 `7dce55b` 的 Web B 独立复核提示词并标记 `NOT SENT`；明确 30 分钟网页等待和发送前 action-time 确认要求。

> **审核裁决：** `LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`
> **当前实现/运行时：** `NOT_IMPLEMENTED / NOT_RUN`
> **开发入口：** `BLOCKED`
> **范围：** 阶段 0B/0C provenance 证据、V2 候选文档事实同步与独立只读审核。未修改产品代码、Gradle、GitHub Issue、设备、SMB 或 NAS；仅按用户授权提交并推送 docs/provenance 审计记录。
> **证据边界：** Local 裁决只回答锁定架构能否在当前工程实施；第一方 settled seam、唯一 Frame Owner、Bitmap lease 和 Benchmark module 当前仍为 `NOT_IMPLEMENTED`，不能冒充运行时 PASS。治理、Freeze、Issue 和实施授权 Gate 另行判定。

## 1. 真实基线

| 项目 | 实际值 |
| --- | --- |
| repository | `YAQINHUANG/redroid_player` |
| target branch | `main`；题设预期分支为 `codex/playlist-delete-hotfix-20260810`，仅作漂移检测 |
| local HEAD | `ece4c25c4eb000c2af0b607d6b987962ce6d9ed5` |
| remote audit branch tip | `codex/timeline-v2-stage0c-provenance-20260825@ece4c25c4eb000c2af0b607d6b987962ce6d9ed5` |
| origin target branch tip | `origin/main@36fb2343cacf66cbf0cedb08f03d025527896036` |
| working tree | 0 个已跟踪改动；剩余未跟踪项为旧 Stage 0C run 目录、脚本和 `__pycache__` WIP；无产品源码/Gradle 改动 |
| audit time | `2026-08-25T16:51:22+08:00`（完成远程 `5de7a060` 输入核验、Web B Stage 0C/0B 独立终稿、docs-only 提交和远程分支校验） |
| current project stage | `V1.9-SMB-COMPRESS/TEXT`，`CODE_COMPLETE_HOST_PASS / DEVICE_PARTIAL_BLOCKED` |

已重新查询本地与 origin tracking；当前本地 `main@ece4c25c4eb000c2af0b607d6b987962ce6d9ed5`，upstream/origin 为
`origin/main@36fb2343cacf66cbf0cedb08f03d025527896036`，origin/main 仍领先 2 个治理提交；本地与题设预期分支/`2631571`
不同，且 docs-only 审计提交已另行推送到 `codex/timeline-v2-stage0c-provenance-20260825`。未执行 checkout、reset、pull、merge 或回退。新增两个远端提交为 `0793302` 和 `36fb234`，其差异仅包含
`AGENTS.md`、`docs/AI-BROWSER-RELAY.md` 和 `docs/AI-ENGINEERING-WORKFLOW.md`（327 行新增、29 行删除），未发现
时间线、播放器、SMB、诊断、构建或测试源码重叠。因此不触发“V2 架构重叠漂移”的
`BASELINE REVALIDATION REQUIRED`；但该治理-only 远端漂移使当前 origin/Freeze 相等性失效。历史 `13f7c55` 只保留为旧
run 的证据窗口；本轮最新 Web B 输入已绑定远程审计 tip `5de7a060`，任何新的正式门禁仍必须绑定当前 origin、角色精确
Project 和完整输入重新复审。

V2 四件套、Local report、Stage 0B/0C README、当前 run 的选定 provenance 和本轮 Web B 终稿已进入本地 HEAD
`ece4c25`（前序 `5de7a060`、`c2d562ea`、`f644918e`、`09e7592c`）并推送到独立审计分支；origin/main 的两个治理提交未自动合并。剩余未跟踪项是旧 run 目录、脚本和
`__pycache__` WIP，不能冒充 GitHub Freeze 基线。用户对本任务给出的严格顺序仍优先：provenance 和独立复核之后，
才能重新争取 Local PASS、Architecture Freeze、Issue Freeze 和明确实施授权。

### 1.1 工作区分类

| 分类 | 文件 | 结论 |
| --- | --- | --- |
| 当前任务候选 WIP | `timeline-realtime-rendering-*-v2.md` 四件套 | 已进入独立审计分支追踪；仍是 `CANDIDATE — NOT FROZEN`，不能冒充 Architecture Freeze。 |
| 原始研究候选 WIP | `deep-research-report.md` | 一级标题与任务指定的原始研究报告一致；已进入审计分支，但仍是历史研究输入。 |
| 当前任务关联、角色未声明 WIP | 三份无 `-v2` 的时间线文档及 `timeline-realtime-rendering-docs-v2.zip` | 未覆盖、不整理、不作为冻结事实。 |
| 当前审核产物 | `timeline-realtime-rendering-local-feasibility-review.md` | 已进入本地 HEAD 和独立审计分支；只记录 Local 事实，不替代 `PROJECT-PROGRESS.md`。 |
| 阶段 0B/0C provenance 证据 | `docs/provenance/timeline-v2-stage0b/`、`timeline-v2-stage0c/` 与 `runs/20260824T124100Z/review-identity-amendment.md` | 选定审计工件已进入独立审计分支；Stage 0C final run 证明的是历史 source→binary→Candidate APK，普通 current-prefix rebuild、当前 HEAD→Candidate、设备和 Release 仍不在结论内。 |
| 当前 HEAD 治理变更 | `AGENTS.md`、`docs/AI-BROWSER-RELAY.md`、`docs/AI-ENGINEERING-WORKFLOW.md` | 本地 `f644918e` 未自动合并 `origin/main@36fb234` 的 2 个治理-only 提交；差异未与 V2 架构源码重叠，本轮不把它们计作当前任务实施。 |

候选 WIP 已满足“不得进入实施”的停止条件；它们不妨碍本次阶段 0 只读审核。

## 2. 文档集与治理门禁

### 2.1 已解析的候选输入

| 文档 | SHA-256（当前 checkout 字节） | 本地状态 |
| --- | --- | --- |
| `docs/timeline-realtime-rendering-architecture-v2.md` | `19816DD29987462CEF6A43E3C506885E4DB1B254AF0479F2366A63A760745318` | V11；当前审计分支 tip `c2d562ea`；`REVISION CANDIDATE — NOT FROZEN`；远端治理-only 漂移未重叠。 |
| `docs/timeline-realtime-rendering-development-plan-v2.md` | `E7C5AAB2A58C636192E10724417259E270892BEB8A95A4B52063BB43FCA3C44C` | V11；当前审计分支 tip `c2d562ea`；阶段 0/1 仍是候选路线；远端治理-only 漂移未重叠。 |
| `docs/timeline-realtime-rendering-test-plan-v2.md` | `51FD65BB8703B09EC9C292E4C1A9A3E9DA09BDB07059F2FDD456110A2A1A7CB7` | V11；当前审计分支 tip `c2d562ea`；`REVISION CANDIDATE — NOT FROZEN`；远端治理-only 漂移未重叠。 |
| `docs/timeline-realtime-rendering-v2-review-resolution.md` | `EE118FF10DD2D88D1152756B29996EB3F91388406BF6C6E3A3452E2253CE6850` | V11；已进入独立审计分支；当前尾部为 `CHANGES REQUIRED`。 |
| `docs/provenance/timeline-v2-stage0b/README.md` | `17C8BAFB34D6F9A8664ACD78EDA63CCC4B8642B546DB7CE33298C90ECCB4CD45` | V3；已进入独立审计分支；历史 Stage 0B 证据说明。 |
| `docs/provenance/timeline-v2-stage0c/README.md` | `013C2C8DFB6599158CD2FFB1510F66A2A023F9B9966797EB01375CB9D82019A9` | V11；补充便携 raw-byte provenance 包入口和边界；仍不是 Freeze 或实施授权。 |
| `docs/provenance/timeline-v2-stage0c/portable/20260825T132610Z/README.md` | `31F28742BC69B86DA44265447E9AA9ED65F73E3F520E06AECA4157392A931A99` | V1；便携证据包使用说明、工具链和 replay 边界。 |
| `docs/provenance/timeline-v2-stage0c/portable/20260825T132610Z/portable-artifact-manifest.json` | `4156A9009DA90A9E6389F67FCCE99B8AB01ACB29A9EF761651F5E7D60F5E5CD2` | V1；49 项原始/元数据工件的字节清单和 operand member 映射。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/review-identity-amendment.md` | `748078F6EE9692F642EECC67D20DF262B4C2EF4279BDF3586B26DC21C99243A8` | V1；已进入独立审计分支；历史 APK/审计 HEAD 身份补充。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T111629Z/current-head-host-debug-apk-provenance.md` | `F33552E7912901E72DCE01685172A16FCD2593E19612C54C55FF3F13EF067EA1` | V1；已进入独立审计分支；当前 Host Debug APK 身份补充，不覆盖 Candidate、Benchmark、Final Release 或设备。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T111629Z/packaged-libmpv-static-contract.md` | `91738B76EAC0C6BCA519871FE3F547ECC1F8C8931FDE33E4067F03DE30EAF674` | V1；已进入独立审计分支；实际 D06 ELF/API/第一方调用点静态合同，不覆盖 settled runtime。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/review-identity-amendment.md` | `56C15C7E8AF97C959D1B202DB742A8899FA399D8A47EB47B0009F3B8F6C12EBB` | 已进入独立审计分支；当前根仓 HEAD/历史 APK 身份轴附录。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/current-head-release-check-apk-provenance.md` | `EC63E526889FC37207F1C2307E28A78F56AA9B7EF8CC740B4D9C03B33564628A` | 已进入独立审计分支；当前 `defaultRelease` unsigned ReleaseCheck envelope，不覆盖 Candidate/Final Release。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/current-head-libmpv-chain-binding.md` | `4BA5CB938D906315321FCAF7BFAB8F05D7268BAB96C7BCA4DB3354269E2CA1EF` | V45 传递来源链；角色限定的 SHA-256 provenance 绑定；已进入远程审计分支。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/packaged-libplayer-mpv-static-applicability.md` | `20059FCC2B28215D61F5023705DDC355A12426622CE64CAE3828A5C3966A6830` | 当前 x86_64 `libplayer.so`/D06 的 19/19 名称级静态闭合；不覆盖源码构建、ABI、settled 或运行时。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/web-b-stage0c-provenance-final-review.md` | `C1C1BA031A0DAA223142E27564D574FCA66D6DBBF8B68D92C6A389EB844009B7` | Web B 完整 1–7 结构化终稿；独立只读，最终裁决为 `CHANGES REQUIRED / BLOCKED`。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/web-b-v45-libmpv-chain-review-packet.txt` | `ECF8FC7219E98343FF81D870D0B2ABB05F27BE73DF02166E2EAAC68E350511D0` | 已进入独立审计分支；V45 Web B 增量输入包。 |
| `docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/web-b-v42-release-check-review-packet.txt` | `1AB34AE77CEE2DCC24F574D0015B90EA66C0944DA653B1BF5D207E9EDFD88E92` | 已进入独立审计分支；V42 Web B 增量输入包，不等于网页独立 raw-byte proof。 |
| `docs/deep-research-report.md` | `A5D08ABAB6BB7B8222E7D429178D4D85B43E055F5FF6289C576E510F146166FC` | 已进入独立审计分支；找到的原始研究报告。 |

已读取当前 HEAD 下的 `AGENTS.md`、`docs/AI-ENGINEERING-WORKFLOW.md`、
`docs/AI-BROWSER-RELAY.md`、`docs/PROJECT-PROGRESS.md` 和 `docs/PROJECT-AGENT-OVERLAY.md`。
治理文件优先于候选文档：当前项目仍在 V1.9 设备 Required 未闭环阶段；新时间线性能架构尚未获得阶段批准。
新治理提交允许在用户明确冻结范围并显式启用 `FULL_DELIVERY_DELEGATION` 后执行完整交付，但本任务没有这两个
前置事实，故当前仍是审核后提交模式和阶段 0 边界。

### 2.2 Gate 结论

| Gate | 证据 | 结论 |
| --- | --- | --- |
| `ADVERSARIAL V2 REVIEW: PASS` | 当前 V34 快照的 focused Web B 1–7 复核已完成，但正式裁决为 `CHANGES REQUIRED`；原始工件重算、settled seam 和治理 Gate 仍未闭合。 | `NO` |
| `LOCAL FEASIBILITY REVIEW: PASS` | 本文当前裁决为 `CHANGES REQUIRED`；Web B 终稿确认静态方向可实施但正式证据包未闭合。 | `NO` |
| `ARCHITECTURE FREEZE: FROZEN` | 架构和测试候选文档均明确 `NOT FROZEN`。 | `NO` |
| `TL-PERF-01` Freeze/Open | 既有本地记录曾检索到零个开放 `TL-PERF-01` Issue；本轮 GitHub API 返回 403 rate limit，网页 Issues 入口返回 404，当前状态无法重新确认。 | `INCONCLUSIVE / MISSING NOT RECONFIRMED` |
| 用户批准 TL-PERF-01 实施 | 用户只批准“方案 A 文档修订并发起独立复审”；这不是切片实现授权。 | `NO` |
| 当前 HEAD 等于 Freeze 基线 | 本地 `main@13f7c55` 落后 `origin/main@36fb234` 2 个治理-only 提交；没有 Architecture Freeze reference，且当前 Web B 输入绑定的是本地证据窗口。 | `NO / NOT ESTABLISHED` |

此前本地读取记录曾显示开放的 #6、#7、#8，分别涉及 Pinch 前 queued seek、in-flight headless thumbnail quiescence 和当前 HEAD provenance；
本轮 GitHub API/网页入口均不可读，因此这些编号只保留为历史读取结果，不能当作当前 Issue 状态，也不能替代 TL-PERF-01。

### 2.3 项目阶段与 Issue 边界

`PROJECT-PROGRESS.md` 的当前事实仍是 `V1.9-SMB-COMPRESS/TEXT`，设备侧 Required 未闭环；没有“时间线性能新阶段已批准”的记录。直接并行启动 TL-PERF 会引入新的三级风险、构建入口和设备验收面，与当前阶段竞争同一播放器、SMB、诊断和目标设备证据，因此本轮只能形成 Local 结论，不能创建或修改 Issue。

候选 TL-PERF-01～10 的依赖方向总体可用，但不能按类名机械拆分：测量基础、真实 quiescence、唯一 Frame Owner、媒体身份/lease、Canvas A 和条件式 RenderNode B 分属不同根因；其中 Native/SMB settled 必须是单独三级风险切片。Canvas A 达标后必须停止，不能为了完成 Issue 序号继续 B。现有 #6/#7 可作为根因证据，但不是新路线的 Freeze/授权载体。

## 3. 当前代码架构与调用链

```text
MPVActivity 属性回调
  └─ time-pos/full（无 full 时才用 time-pos）
       └─ updatePlaybackPos → TimelineController.onPlaybackTime
            ├─ TimelineUiFrameCoalescer → 可见条带 postOnAnimation
            │    └─ TimelineStripView.onDraw（标尺、槽位、缩略图、播放头）
            └─ 暂停补图
                 └─ FilmstripThumbnailWorker
                      └─ MpvHeadlessFilmstripFrameSource
                           └─ MPVLib.thumbLoadFile / thumbSeekAndGrab
                                └─ thumbnail_headless.cpp → 第二 mpv → nassmb/SMB

双指事件
  TimelineStripView → TimelineController.beginDensityGesture
    → MpvCommandGate epoch + worker cancel → callback acknowledgement
    → TimelineController.endDensityGesture（当前会先恢复播放）

browser → timeline headless handoff
  FileBrowserFragment.onPause
    → BrowserVideoThumbnailLoader.closeAndWait(2s)（返回 false 被忽略）
    → MPVActivity 创建 timeline source
      → thumbnail_headless.cpp 的单个全局 g_thumb（无 owner token）
```

### 3.1 现有能力复用矩阵

| 当前类/机制 | 已有能力 | V2 应复用的职责 | 审核结论 |
| --- | --- | --- | --- |
| `MPVActivity.kt`、`TimelinePlaybackSync.kt` | 优先 `time-pos/full`，缺失才退 `time-pos`；Host 提供 pause、speed、position。 | 可信位置锚点的输入适配层。 | 可复用。 |
| `TimelineController.kt` | `SystemClock.elapsedRealtime()` 外推、seek/scrub、暂停补图、release、现有 gesture epoch 接线。 | 继续作为编排入口，但不能继续承载新的平行状态机。 | 需拆清状态快照和准入职责。 |
| `TimelineUiFrameCoalescer.kt` | 同一已排队 UI 帧只保留最后 action。 | 第一版唯一 Frame Owner 的合并器。 | 可复用，需补生命周期取消。 |
| `TimelineStripView.kt`、`TimelineZoomFrameCoordinator.kt` | `postOnAnimation`、缩放同帧取最新速度、provisional bitmap fallback。 | 可见 View 的单一渲染入口和 Pinch 临时 transform。 | 可复用；不得另起 Choreographer。 |
| `TimelineCoordinateModel.kt` | 坐标、密度、visible range。 | Canvas A geometry 输入。 | 可复用。 |
| `TimelineProvisionalFrameIndex.kt` | 弱引用的最近帧复用。 | Pinch 静态画面的暂时 fallback。 | 可复用，但不是 ownership/lease。 |
| `MpvCommandGate.kt`、`TimelineSeekCoordinator.kt` | gesture epoch 的校验和 command 在 `gestureExecutionLock` 内；media generation 只作原子读取。 | queued command 准入拒绝。 | gesture 可线性化；media invalidation 可与 command 交错，且 UI 的 epoch invalidation 可能等待在途 command 持有的锁。 |
| `FilmstripThumbnailWorker.kt`、`MpvHeadlessFilmstripFrameSource.kt` | 单 worker、generation、队列清空、迟到 UI 回调抑制、`cancelAndWait`。 | 后续 Repository 的执行后端。 | generation check 到 `decode()` 前存在再准入窗口；需要 permit/tracker、Native acknowledgement 和显式 headless owner handoff。 |
| `ThumbnailMemoryCache.kt`、`ThumbnailDiskCache.kt`、`ThumbnailCacheKey.kt` | LRU、配额模型、通用 key 可含 size/mtime。 | Repository 的基础缓存实现。 | 实际 timeline key 未带媒体版本，不能直接承接 Scene。 |
| `DiagnosticSnapshot.kt`、`DiagnosticsHudController.kt` | decoder/VO cumulative drop、FPS、缓存状态、SMB 文案。 | MPV 辅助诊断。 | 无可信总帧分母，视频 drop rate 只能 `INCONCLUSIVE`。 |

### 3.2 位置锚点与失效

`TimelineController.onPlaybackTime()` 用 `time-pos/full` 输入更新 `playheadAnchorT` 和单调时间；`schedulePlayheadPaint()` 在正常播放时按当前 speed 外推。暂停会停止持续外推，Seek 有协调器和确认路径。媒体 URI 变化会取消填图并清两个 View 的 bitmap map，但不会清 `memoryCache`；该缓存只在 Controller release 时清理。

但是当前没有显式的 buffering、倍速变化、Activity long suspension 或同 URI 媒体替换的 `TimelineDiscontinuity`/重锚模型。倍速变化可能在下一次位置回调才被重置，且 URI 变化没有把播放头锚点作为独立状态失效。结论：**锚点机制存在但只部分正确；V2 不应重写它，而应补失效原因、一次性快照和重锚规则。**

## 4. 关键可实施性裁定

### 4.1 唯一 Frame Owner：`STATICALLY FEASIBLE WITH REQUIRED CHANGES`

正常播放路径是 `TimelineController.ensurePlayheadFrames()` 的递归 `postOnAnimation`；普通 UI 刷新另经 `TimelineUiFrameCoalescer` 合并。Pinch 时 `TimelineStripView.scheduleZoomFrame()` 也直接 `postOnAnimation`。状态上二者试图互斥：Controller 在 `densityGestureActive` 时停止，View 在 Pinch 才启动缩放帧。

这足以说明第一版应演进现有 coalescer/View 路径，**禁止再增加独立 Choreographer loop**；但尚不能证明全生命周期“只有一个持续显示帧循环”：

- `ensurePlayheadFrames()` 总是优先取得 mini strip，即使详情打开后 mini strip 已隐藏；没有可见性/attach/detach ownership。
- `TimelineUiFrameCoalescer.cancel()` 仅清除 action，不从 View 移除已投递 callback；其 `scheduled` 在 callback 真正执行前仍为 true。
- `TimelineStripView` 没有覆盖 attach/detach/window visibility 生命周期来取消 zoom callback；Controller release 也只能让已投递 callback 早退，不能令 pending callback 数归零。
- 当前没有 `RENDER_OFF_FIXED_LAYOUT`，因而也没有“OFF/hidden/stopped/released 后持续 callback=0”的可验证合同。

第七版候选合同已经明确“演进现有路径、不得新增第二循环”的设计语义。现有 coalescer、Controller 和 View
提供了可收敛的单一调度边界，不需要引入第二个 frame loop，也没有发现平台或依赖阻止 callback 显式移除。
目标 owner 因而在当前工程静态可实施；当前源码尚未实现可归零 owner，状态为
`CURRENT FRAME OWNER: NOT_IMPLEMENTED`。获批后仍须先写 hide、detach、Activity stop、release 和两种 OFF 的
callback-count RED，再把现有路径收敛为带 `requestFrame`、`cancelPendingFrame`、visible 和 release 状态的唯一 owner。

### 4.2 Pinch 与播放恢复真正 quiescence：`STATICALLY FEASIBLE WITH REQUIRED CHANGES`

当前八层链路如下：

| 层级 | 当前事实 | 为什么不足 |
| --- | --- | --- |
| queued | `FilmstripThumbnailWorker.cancel()` 清空队列并增 generation。 | worker 在 generation check 后先取 slot、再调用 `decode()`；两者之间的 cancel 仍可能被旧任务越过。 |
| admitted command gate | `MpvCommandGate` 只把 gesture epoch 校验与 command 放在同一 `gestureExecutionLock`；media generation invalidation 不持该锁。 | media generation 可在校验后或 command 中变化；该 Gate 也不覆盖已进入 headless mpv 的工作。 |
| issued seek | JNI `thumbCancel()` 设置 cancel flag、异步发 `stop`、调用 `mpv_wakeup()`。 | 没有 seek 完成/stop 完成 acknowledgement。 |
| disk read | 当前 timeline 路径没有实际 disk thumbnail read 实现，只有抽象配额 cache。 | 阶段 2 必须定义真实 read 进入/退出计数。 |
| SMB read | 第二 mpv 的 `nassmb` 读发生在 Native 内；没有 OperationPermit 或 SMB read exit acknowledgement。 | `thumbCancel()` 返回不代表 socket/read/Native 回调已退出。 |
| decode | worker 在 slot 出队后没有最终准入复核；`thumbLoadFile()` 和 `thumbSeekAndGrab()` 又会无条件 reset cancel state。 | cancel 若落在 generation check 与 `decode()` 之间，旧任务可抹掉取消并重新进入 Native seek/decode。 |
| callback pending | generation 防止晚到 bitmap 写 UI。 | 丢弃 callback 不是 I/O 静默证明。 |
| session release | worker 退出路径调用 `thumbLoadFile("")`；JNI 使用同步 `stop`，错误被 Kotlin catch 丢弃；browser/timeline 共用单个全局 `g_thumb`。 | 无显式 session-release settled signal；browser 只等 2 秒且忽略 false。旧 handle 尚存时，timeline 的 `thumbCreate()` 返回 `-1`，得到空帧而非复用旧 handle；后续重试与旧 owner destroy 仍无确定性 handoff。 |

当前还存在三个独立于“ack 缺失”的确定性风险：

1. `beginDensityGesture()`/`endDensityGesture()` 在 UI 路径调用 `invalidateGestureEpoch()`；executor 却持有同一锁执行完整同步 command/grab。Pinch 起止因此可能等待在途媒体命令，当前不能证明 `UI blocking wait == 0`。
2. worker 在第 196 行检查 generation、204～209 行取 slot，直到 241～242 行才调用 `decode()`；并发 cancel 可落入该窗口。Native 随后 reset cancel state，使旧任务重新准入。
3. Native 只有一个 `g_thumb`；browser 的 `closeAndWait(2s)` 返回值被忽略，播放器随后尝试创建 timeline source。
   若旧 handle 仍存在，`thumbCreate()` 返回 `-1`，timeline 不初始化并返回空帧；当前仍没有 owner token、handoff
   acknowledgement、重试边界或 session 级确定性 fallback。

更早的 `PinchActivationGate` 绕过发生在 View：`startDensityGesture()` 只同步通知 Controller，下一次
`postOnAnimation` 就调用 `model.zoomBySpanVelocity()`；`finishDensityGesture()` 还会先执行
`applyPendingZoomFrame()`，之后才通知 Controller 结束。也就是说 pause/quiescence acknowledgement 前已经
可能产生第一帧有效缩放，`ACTION_UP/CANCEL` 也可能提前提交 pending zoom。现有
`TimelineStripViewZoomHotPathTest` 明确断言挂接 Controller 后、Gate 尚未成立时 density 已变化；后续
实现必须先把这些断言写成 RED 的新合同，而不是把历史 GREEN 当作 V2 证据。

播放恢复的直接合同冲突在 `TimelineController`：

1. `beginDensityGesture()` 先创建 `densityQuiescencePending`，再取消 fill；
2. `cancelPausedAdjacentFill(... onQuiesced)` 在 worker 认为 quiesced 后才调用 acknowledgement；
3. 但 `endDensityGesture()` 不等待这个 acknowledgement，只要原先在播放就立即 `host.setPaused(false)`；
4. 这允许 `PLAYING` 早于 `activeMediaOperationCount == 0`。现有 `TimelineDensityQuiescenceTest` 只验证“ack 前不启动下一次 fill”，测试 Host 初始即 paused，未断言“原先播放时不得恢复”。

因此当前 `densityMediaQuiesced` 不是 V2 要求的 active-operation 真值。第七版候选合同已定义
`OperationPermit`、`ActiveMediaOperationTracker`、per-operation acknowledgement、request-level
`QuiesceResult`、`PinchActivationGate` 和 `PlayResumeGate`；三路静态复审确认这些定义内部闭合。

阶段 0B 检查第一方 JNI/stream 边界后，形成无需修改 `github/libmpv` 或 `github/libsmb2` 的静态 seam：
在 Kotlin/JNI 入口引入 owner token 和最终 permit，在第一方 `smb_stream.cpp` 为每个 cookie 记录 read
进入/返回、close 完成和 operation owner，只在 JNI 调用返回、对应 SMB read 已返回、stream close 完成且
session release 结果成功后发出 acknowledgement；timeout 时保持 operation active 并 quarantine，禁止并发
destroy。独立只读复核确认该第一方 seam 在源码层面可实施；Stage 0C 已把实际 APK binary 追溯到同一组
对象和解析后的链接输入，但这仍不等于第一方 settled seam 已实现或运行时已通过，故当前分层裁定为：

```text
FIRST_PARTY_SETTLED_SEAM: STATICALLY FEASIBLE WITH REQUIRED CHANGES
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
CURRENT QUIESCENCE: BLOCKED / NOT_IMPLEMENTED
```

这不是当前行为或目标设备运行时 PASS。UI 锁等待、worker 再准入和全局 owner handoff 仍须在单独获批的三级
quiescence/Native owner 切片按 TDD 实现并验证。

### 4.3 Thumbnail identity 与 Bitmap ownership：`STATICALLY FEASIBLE WITH REQUIRED CHANGES`

通用 `ThumbnailCacheKey` 本身可带 connection、share、redacted path、size 和 mtime；但实际时间线 `TimelineThumbnailKeys.forBucket()` 固定使用：

```text
connectionId = "session"
share = ""
path = "play"
sizeBytes = 0
mtimeMs = 0
```

因此同路径文件替换、同 URI 重载、远端版本/ETag 变化以及相同 size/mtime 的替换均不能建立真实媒体身份。更严重的是，`setPlaybackUri()` 在 URI 字符串改变时只清 View map，不清 `memoryCache`；刷新又按相同固定 key 从该缓存读取，所以不同 URI 的 A→B 切换也可能发布 A 的旧缩略图。

所有权也未定义：`ThumbnailMemoryCache` 存 `Any`，两条 `TimelineStripView` 的 map 直接持同一个 `Bitmap`，provisional index 只是 `WeakReference`。LRU eviction 和 `clear()` 只删除 map；View 清空也没有 recycle/lease；缩放路径会把 raw bitmap recycle 后再把 scaled bitmap 同时交给 cache 和 View。当前测试只覆盖抽象 LRU/size/mtime，未覆盖 active/pending scene 共享、media replacement、eviction、release 与 callback 并发。

第七版候选合同已经定义 `MediaInstanceKey`、`MediaContentVersionKey`、typed `ThumbnailKey`、Repository
单一所有权和 `ThumbnailLease/refcount`。现有 cache/View 边界可以外科式迁移到该 owner，没有发现要求手工
跨层 recycle 或第二套 cache 状态机的硬阻断，故目标合同静态可实施。当前源码仍是弱 key、共享裸 Bitmap 和无
租约释放，状态为 `CURRENT IDENTITY/LEASE: NOT_IMPLEMENTED`。获批后必须覆盖不同 URI A→B、同 URI reload、
root rebind、eviction/release/callback 竞态；完成前不得实现 SceneModel、tile 或 RenderNode。

### 4.4 Canvas A：`CONDITIONALLY FEASIBLE`

当前 `TimelineStripView.onDraw()` 一次绘制静态标尺、标签、filmstrip 和动态播放头；正常播放每帧仍会重新规划 slots、格式化 label/badge 并绘制全部内容。它适合后续拆为“预计算的静态 scene geometry/label cache/thumbnail slots”和“播放头 overlay”，也天然保持 API 23–28 Canvas 兼容。

`RENDER_OFF_FIXED_LAYOUT` 当前不存在，但可在不改变根布局、时间线占位尺寸或视频 Surface 区域的前提下由现有 View 引入无绘制模式。Canvas A 可保持 API 23–28、使用水平 tiles、只读内存缩略图，并独立进行 `OFF_FIXED ↔ Canvas A` 验收；A 达标时必须停止 B。它仍须排在真正 quiescence、唯一 Frame Owner 和 identity/lease 之后，不能借由 SceneModel 绕开这些阻断。

### 4.5 RenderNode B：`DEFERRED / CURRENT IMPLEMENTATION BLOCKED`

构建锁定为 `compileSdk=35`、`minSdk=23`、`targetSdk=35`，因而 B 必须以 API 29 guard 隔离，不能让 API <29 类加载。官方 `RenderNode` 文档确认它是公开 API，API 29 引入；`beginRecording/endRecording` 形成 display list，draw 前应检查 `hasDisplayList()`，系统也可能丢弃 display list。更关键的是官方明确：RenderNode 非线程安全；自定义 View 使用的节点只能由 UI 线程使用。

当前没有 RenderNode 调用，这是安全的；但 `TimelineStripView` 尚无 attach/detach、Activity recreation、
display-list loss、record/install failure、software Canvas fallback 或 UI-thread-only owner。公开 API 路线本身
没有发现必须使用隐藏 API或未证明跨线程用法的硬阻断，但当前实现前提未建立，不能承诺后台 record 或 GPU 收益。
B 必须保持为“Canvas A 未达标后的独立 Issue”；当前 B 的 `NOT_IMPLEMENTED/BLOCKED` 不否定 Canvas A，也不构成
TL-PERF-01 或 Local 技术可实施性的前置阻断。

### 4.6 Benchmark 与指标：`CONDITIONALLY FEASIBLE`

当前版本为 AGP `9.1.1`、Gradle `9.3.1`、Kotlin `2.2.21`、compile/target SDK `35`、min SDK `23`。仓库没有 `com.android.test` benchmark module、`profileable` 设置、`ProfilerInstaller` 或 JankStats 依赖；现有 `qa` build type 从 debug 派生且 `debuggable=true`，不能作为 release-like benchmark 证据。

Android 官方 Macrobenchmark 文档要求独立 `com.android.test` module，并要求 target app profileable、
non-debuggable 且尽量与 release 一致。当前 AGP `9.1.1` 与 Gradle `9.3.1` 正好是官方兼容组合；
Benchmark `1.4.1` 的 Kotlin 插件最低要求为 2.0，当前 `2.2.21` 满足。稳定候选依赖为
`androidx.benchmark:benchmark-macro-junit4:1.4.1`、`androidx.metrics:metrics-performance:1.0.0`，
如需跨 API 的 trace enabled guard，可评估稳定版 `androidx.tracing:tracing:1.3.0`。不采用 Benchmark 1.5
预发布版本，也不在 TL-PERF-01 使用其针对 AGP/R8 9.1 修正的 `ArtMetric`。

最小方案是新增独立 `:benchmark` 测试 module，并在 app 增加一个从 release 派生、non-debuggable、
profileable 的 benchmark build type；OFF_FIXED 与当前 Canvas 必须使用同一个 target APK，只由受控参数切换模式。
目标 Redroid Android 13/API 33 不能依赖 API 34+ 的 compilation-state persistence，应使用
`CompilationMode.Ignore` 或在 run 外单独固定编译状态。JankStats 回调会复用 `FrameData`，若接入只能立即复制
必要 primitive；trace 使用预定义常量 section，不能在帧路径拼接字符串。该接入在结构上是局部构建改动，
**不需要升级 AGP、Gradle 或 Kotlin**；正式兼容性仍须在获批 TL-PERF-01 中通过真实 compile 证明。

现有 diagnostics 能读取 `frame-drop-count`、`decoder-frame-drop-count`、FPS、缓存状态，却没有可信视频总帧分母。因此当前和阶段 1 都只能记录累计 drop 或 drops/min；`VIDEO_DROP_RATE` 必须为 `INCONCLUSIVE`。现有结果也没有 Git SHA、APK SHA-256、device/sample ID、actual renderer/quality state 或 mode drift 的完整身份包。Benchmark APK 只能作为测量工件；即使以后通过，也不能替代同 SHA 的 Final Release 证据。

阶段 0B 裁定为 `BENCHMARK FOUNDATION: LOCALLY FEASIBLE / COMPILE NOT_RUN`。它不是 PASS，也不能用于
启动阶段 1；若最小 module 的真实编译暴露广泛迁移，必须改判 `BENCHMARK FOUNDATION BLOCKED` 并停止。

### 4.7 架构与计划冲突

| 候选合同 | 当前真实工程 | 裁定 |
| --- | --- | --- |
| 一个可取消且 pending 可归零的 Frame Owner | Controller、View、coalescer 各自持有 callback，release 多为早退 | 目标 `STATICALLY FEASIBLE`；当前 `NOT_IMPLEMENTED`。必须演进现有 owner，禁止第二循环。 |
| 第一帧有效 Pinch 必须等待完整 Gate | View 在 start 通知后的下一帧直接改 model，UP/CANCEL 先提交 pending zoom | 目标合同静态闭合；当前行为 `BLOCKED`，获批实现时先形成 RED。 |
| request-level quiescence 只由完整 target set 归约 | generation、queue clear 和 callback 丢弃仍是主要取消机制；cancel→decode 可重新准入 | 第一方 seam 与实际 libmpv 2.5 静态适用性已建立；当前 `NOT_IMPLEMENTED`。 |
| UI 不阻塞等待 media quiescence | UI 的 gesture invalidation 会等待 executor 持有的 command lock | 统一串行 owner 和异步请求可实施；当前行为 `BLOCKED`。 |
| browser/timeline 显式 headless owner handoff | 单个全局 `g_thumb`；browser 2 秒 close 失败被忽略；旧 handle 存在时新建失败 | owner token、settled handoff 和确定性 fallback 可由第一方实现；当前 `NOT_IMPLEMENTED`。 |
| 媒体版本和 Bitmap lease 单一所有权 | timeline key 固定弱身份，View/cache 共享裸 Bitmap | 目标 owner/lease 已定义且静态可实施；当前 `NOT_IMPLEMENTED`，不得先做 Scene/RenderNode。 |
| TL-PERF-01 只做测量与最小 OperationOrigin | 当前没有 benchmark module、actual renderer、mode drift 或完整 result identity | 结构上可局部实现，但 Local/Governance Gate 未满足，不能进入。 |
| RenderNode B 仅在 A 未达标后获批 | 当前 View 无 B 生命周期/线程/fallback seam | `DEFERRED / CURRENT BLOCKED`；不影响 Canvas A 或阶段 1。 |
| 新时间线性能阶段 | 项目事实源仍是 V1.9，Required 未闭环 | `DEVELOPMENT ENTRY BLOCKED`；须先获阶段批准，不能并行启动。 |

## 5. V2 修订结果、阻塞与外部条件

第七版已关闭此前文档合同中的确定性缺口；但第七版 PASS 只绑定旧哈希，不能覆盖当前 V10/V11 候选。
Stage 0C final run 另由第 17 轮独立只读复核确认 provenance closure。当前必须把证据状态与实现状态分开：

- per-operation acknowledgement 只进入冻结 target set 的 reducer，Gate 只消费匹配且成功的 request-level `QuiesceResult`；
- `TimelineGateSnapshot` 由单一串行 owner 在线性化点捕获，并以 `snapshotVersion` CAS 防止跨时刻拼真；
- owning-stage 工件、runner、seam 或 task 缺失不能把 required case 降为 optional；
- RFC 8785、原始 patch 字节、无自引用 provenance evidence envelope 和跨 case 同一 hash 对已贯穿 Freeze、停止条件和 DoD；
- V7 三路精确哈希复审曾均为 PASS；当前 V10/V11 四件套需以新哈希重新复审。原测试合同的 226 个自动化定义
  加 22 个 RT 矩阵共 248 个唯一 ID 仍作为历史候选统计，不是当前运行 PASS。

剩余问题不是继续扩写抽象，而是必须按 Gate 分层关闭，不能要求“先实现再取得 Local PASS”：

| 当前阻塞事实 | Local PASS 前只读/来源/方案证据 | Freeze 与用户切片授权后的实现 |
| --- | --- | --- |
| 实际打包 libmpv provenance | Stage 0C final run 已独立闭环：225 个对象摘要、269 个 operand、解析 trace、replay log、clean source、patch、toolchain 和 D06→2FCA APK 均可复算；普通 current-prefix rebuild 为 `NON_IDENTICAL` | provenance 前置缺口已关闭；仍须在当前四件套新哈希中统一引用结果根，不得把历史重放写成当前可复现编译。 |
| packaged libmpv 静态 API 适用性 | `client.h` API 2.5、`stream_cb.h` cancel/close/terminate 合同与第一方 seam 可形成审查路径，但当前 project source 未提供完整可复算的所有被引用工件 | `PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE`；不等于 settled seam 已实现或运行通过。 |
| Native/SMB read、decode、close、release 无 settled ack | 阶段 0C 证明的是构建/打包来源，不证明第一方运行时 settled；第一方 owner token、final permit、per-cookie read/close tracker 和 owner-thread destroy seam 仍未实现 | 按单独批准的 quiescence/Native owner 子切片实现 permit/tracker/ack 与 timeout fail-closed；不属于 TL-PERF-01。 |
| media invalidation 可与 command 交错，UI 可能等 command lock | 明确统一串行 owner、非阻塞 UI 请求和线性化边界，证明可复用现有 command gate 而非复制状态机 | 先写 UI lock wait/media-generation RED，再最小改造准入与失效。 |
| worker cancel→decode TOCTOU，Native 重置 cancel | 锁定每个 side effect 前的最终 permit/admission seam 和取消后禁止再准入合同 | 先写竞态 RED，再在获批 quiescence 切片实现。 |
| browser/timeline 共用 `g_thumb` 且 handoff 失败被忽略 | 证明第一方 owner token、release settled、失败终态和 fallback 可落地 | 在单独批准的 Native owner 子切片实现并覆盖返回 Browser。 |
| View 先缩放、Controller 先恢复播放 | 明确现有 View/Controller seam 如何只缓存 raw sample，并只由完整 Gate 提交状态 | 在获批 Gate 切片反转旧 hot-path 测试，覆盖 UP/CANCEL、迟到 ack 和 timeout。 |
| Frame owner、媒体身份和 Bitmap lease 未实现 | 已证明现有 coalescer/View/cache 可演进为单 owner，不需第二循环或双 cache 状态机；记录为当前 `NOT_IMPLEMENTED`，不反向阻断 Local feasibility | 分别按根因切片实现；identity/lease 未通过前不得做 Scene/RenderNode。 |
| Benchmark module/工具版本未建立 | 当前锁定构建链存在局部最小接入方案；真实 compile 是 TL-PERF-01 RED/GREEN 证据，不是 Local PASS 前置实现 | 仅在 TL-PERF-01 获批后创建最小 module/variant 和结果身份；若暴露广泛迁移则停止。 |
| 当前阶段、Freeze、Issue、用户授权缺失 | 从项目事实源确认时间线性能阶段尚未批准；该事实不阻止只读 Local 审核，但阻止进入 Stage 1 | 先取得 Local PASS；再取得阶段批准、Architecture Freeze、TL-PERF-01 Issue Open/scope Frozen、用户 slice 授权并重锁基线；全部成立后才可实施。 |

两个独立复审 Optional 不阻断合同：Native sub-slice 局部句子没有重复列出全局停止条件中的“重复、字段互换”；R57 的历史 per-operation 描述已在整改对照 V8 标为被 R66/R71 取代。

## 6. 阶段 0B/0C 证据闭环

### 6.1 libmpv source→build→binary→APK

阶段 0C 在阶段 0B 工件之上生成了原子重放 run，并由验证器重新绑定 clean source、patch、toolchain、对象、
operand、link trace、replay log 和既有 Candidate APK。最终 run 为
`docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z`；它证明恢复历史构建重放，不把普通 current-prefix
重建误写成可复现：

第 17 轮独立只读复核：`Critical=0`、`Required=0`，允许对该精确 run 标记
`STAGE 0C PROVENANCE CLOSURE: ALLOWED`。`mpv-object-digests.json` 自身逐条 schema 与 operand-map 交叉绑定
仍是非阻断 Optional；operand map 已逐个现场复算 225 个 object。

| 工件 | SHA-256 / 结果 |
| --- | --- |
| clean source | `mpv-player/mpv@e5486b96d7d06dd148337899bfdc46bf25101663`；tree `0fc89b7685fea3e7cf492824c34fa707a045991c`。 |
| raw patch | 4 文件、57 insertions、9 deletions、5,739 bytes；`5395CB982C8F9941F74CD701BB0C849B59141AEA560E1DEB2FF4B5B5719D6480`；`git apply --check` 退出 0。 |
| source materialization | 920/920 preserved tracked files 原始字节一致；21 个缺失项均为非构建 metadata。 |
| toolchain | NDK `29.0.14206865`、Android Clang/LLD `21.0.0`、API 23、Meson `1.11.2`、Ninja `1.13.2`；binary 和输入 hash 见 build/link manifests。 |
| clean compile | 920 个 build-relevant source files、225 个 clean object 与历史对象逐项摘要均落盘；普通 current-prefix 输出仍为 `NON_IDENTICAL`。 |
| historical link replay | Stage 0B historical command 与 input manifest 独立推导 recovery；269 个 operand、225 个对象顺序、resolved trace 和 replay log 均通过。 |
| external `libmpv.so` | `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`；8,224,912 bytes。 |
| V1.9 Candidate universal debug | APK `2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533`；entry `lib/x86_64/libmpv.so` 解压后为同一 D06。 |

最终 run 使用锁定 RFC 8785 `0.1.4` wheel（SHA-256
`520D690B448ECF0703691C76E1A34A24DDCD4FC5BC41D589CB7C58EC651BCD48`）。机器报告 SHA-256 为
`FC6E150182922179FA8E08F378C78ED589BA3A6B844D670449DFB0629AAF5416`，无自引用 envelope SHA-256 为
`0E74F2FF7A3767DD55B1F49A625FED9D5907A16434C6758D5866EDB83475E727`。Stage 0C 工具源码 4/4 快照一致；
外部大体积输入仍由路径、长度和 SHA-256 绑定，没有复制进文档目录。项目 Web B 收到的证据源只含根 JSON
和摘要，不含全部被引用的 object/operand/trace/replay/toolchain/build manifest 与 APK/lib 字节，因此
Web B 对该 run 的端到端重算仍为 `UNVERIFIED`，不能覆盖 Local 本地文件核验。

裁定：

```text
SOURCE_TO_BINARY_BINDING: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
REMOTE_ARTIFACT_PORTABILITY: INCONCLUSIVE
```

所选 APK 是既有本地 V1.9 Candidate，本轮未重新 assemble、安装或运行，也不代表当前 HEAD 的 Final Release。

### 6.2 Native/SMB settled 与 owner seam

当前第一方 Native 实现的关键事实为：

- `thumbnail_headless.cpp` 只有一个无 mutex、无 owner token 的全局 `g_thumb`；
- `thumbCancel()` 只设置 cancel flag、异步发出 `stop` 并 `mpv_wakeup()`，随后立即返回；
- `thumbLoadFile(nonempty)` 和 `thumbSeekAndGrab()` 在进入各自命令前重置 cancel，可能抹掉刚发生的取消；
- `thumbLoadFile("")` 只同步发出 `stop`，没有 stream close 或 session settled acknowledgement；Kotlin release 路径吞掉异常；
- `smb_stream.cpp` 的 cancel callback 会原子标记取消并对缓存 fd 执行 `shutdown`，read 仍须真正从同步
  `smb2_pread` 返回；close callback 随后在 cookie mutex 下关闭 fd、断开并销毁 context；
- Host cancel 测试的 fake mpv 会直接调用 fake SMB cancel，因此证明的是受控 seam 能让阻塞 read 退出，不能证明
  实际打包 mpv 在目标时刻一定调用 cancel/close；
- browser 的 `closeAndWait(2s)` 在 UI 生命周期路径同步等待且忽略 false；旧 `g_thumb` 尚存时，timeline
  的 `thumbCreate()` 返回 `-1`，后续为空帧/重试，而不是复用旧 handle。新建失败、旧 owner destroy 和后续重试
  之间没有 mutex、token、ack 或 session 级 fallback。

上游公开合同提供了可用的确定边界：stream callback 的资源存活到 `close_fn`；`cancel_fn` 用于中断当前和后续
read/seek，必须非阻塞；`mpv_terminate_destroy()` 返回后才保证该 context 的 stream 已关闭且不会再回调，但它
不能与同一 context 的其他 client API 并发。mpv 的 `stop` 只结束当前播放，`loadfile` 命令返回也不保证旧媒体
已 unload 或新媒体已 load，因此 command return、generation 变化和 UI callback 丢弃均不能作为 settled。

可实施的第一方 seam 必须同时满足：

1. browser/timeline 通过单一 arbiter 获取 `HeadlessOwnerToken`，handoff 失败时 timeline 禁用 headless fill 并保留占位，不得启动第二 owner；
2. 先关闭 admission，再在每个 Native side effect 前做最终 permit；取消不能被后续 reset 重新准入；
3. `ActiveMediaOperationTracker` 覆盖 queue admitted、JNI call、SMB read、callback 和 release，操作 ID/owner ID 贯穿第一方 Kotlin/JNI/stream；
4. 只在 JNI 调用已返回、对应 read 已返回、`close_fn` 已完成且 release 结果成功后发 `NativeSettledAcknowledgement`；
5. timeout 时 operation 保持 active 并进入 quarantine；只有 owner worker 在自身调用全部返回后才可 destroy；
6. UI 只接收异步状态回调，不等待 command lock、worker、Native 或 SMB。

上述 seam 可在本仓第一方 Kotlin、JNI 和 `smb_stream.cpp` 内实现，不要求修改第三方独立仓，也不需要隐藏 API。
独立只读审核确认静态 seam 结论；Stage 0C 已关闭 source→D06 的 provenance 缺口，因此当前分层裁定为
`FIRST_PARTY_SETTLED_SEAM: STATICALLY FEASIBLE WITH REQUIRED CHANGES`、
`PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE`，以及
`FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED`。这仍不构成运行时 settled PASS。

当前源码尚未实现该 seam，所以 `PINCH QUIESCENCE: BLOCKED`、`PLAY RESUME QUIESCENCE: BLOCKED` 仍是当前行为
事实；它们是 Freeze 后实现与运行验证目标，不再作为要求“先实现再取得 Local PASS”的循环前置条件。

### 6.3 Benchmark/metrics 最小接入

官方兼容性核验未发现必须广泛升级构建链的前置冲突：当前 AGP/Gradle/Kotlin/minSdk 可采用稳定
Benchmark `1.4.1`、JankStats `1.0.0` 和可选 Tracing `1.3.0`。候选结构是独立 `:benchmark` module 加
release-like target build type；Benchmark APK 与 target APK 必须分层，OFF_FIXED/Canvas 使用同一 target APK，
实际 renderer、quality 和 mode drift 进入 run identity。API 33 的编译状态必须显式固定或使用
`CompilationMode.Ignore`。

本阶段没有修改 Gradle，也没有执行 benchmark compile，所以只能记录：

```text
BENCHMARK FOUNDATION: LOCALLY FEASIBLE
BENCHMARK MODULE COMPILE: NOT_RUN
FINAL RELEASE PERFORMANCE: NOT_RUN
```

## 7. 测试与静态证据

### 7.1 已运行

```text
命令：git fetch origin；git rev-parse HEAD/origin；git log -1 --oneline --decorate；
      git diff --name-only ac2a299b99b9cd9a655844f47c451003cac1fa1a..HEAD -- <timeline/player/SMB/diagnostics/build/tests>
退出码：0
结果：该次核验时 local `main@13f7c55`、origin/main `13f7c55`；相对题设预期分支/`2631571` 有漂移，未执行回退；相对上一轮 Web B 基线的过滤差异为空，完整差异仅为三份治理文件，产品范围未变化。当前 origin 已在 8.29 重新复核。

命令：clean source materialization + Meson setup + Ninja clean build + 225-object byte compare +
      libmpv-historical-link-command.txt 重放
退出码：0
结果：Stage 0C final run 已原子保留 920/920 source、225 个 objects、269 个 operands、解析 trace 和 replay log；
      普通 current-prefix 输出为 NON_IDENTICAL，历史重放输出为 D06

命令：git -C github/libmpv apply --check
      ../../docs/provenance/timeline-v2-stage0b/mpv-vaapi-android.patch
退出码：0
结果：4 文件 patch 可干净应用到 e5486b96；raw patch SHA-256 为 5395CB98...

命令：RFC 8785/JCS 规范化复算 + SHA-256 引用图校验 + ZipArchive/zipinfo 提取 Candidate APK entry
退出码：0
结果：当前 build/machine/manifest/run/envelope 引用一致；2FCA6ADF APK entry 精确等于 D06B50B...；
       source→binary 恢复历史重放和 binary→APK 均为 PROVEN；packaged libmpv 静态 API 适用性由组合只读证据支持，
       第一方 settled seam 仍为 NOT_IMPLEMENTED

命令：Stage 0C `stage0c_verify_apk.py` + `stage0c_finalize_evidence.py`（run `20260824T124100Z`）
退出码：0 / 0
结果：Meson launcher/shebang/source package/materialized/runtime、operand map 独立推导、21 条 command schema、
      225 objects、269 operands、D06→2FCA APK 全部通过；四工具源码快照 4/4 一致

命令：Stage 0C 内存负测（伪 Python、伪 sourceModule、command/outputArtifact extra、unresolved library、index=true）
退出码：0
结果：全部 `REJECTED`；未写入 run，不替代正向证据

命令：`$env:JAVA_HOME='D:\\Dev\\Tools\\MicrosoftOpenJDK21\\jdk-21.0.11+10'`；
      `$env:ANDROID_HOME='D:\\Dev\\Android\\sdk'`；`$env:ANDROID_SDK_ROOT='D:\\Dev\\Android\\sdk'`；
      `github/mpv-android/gradlew.bat :app:assembleDefaultDebug --rerun-tasks --no-daemon --console=plain`
退出码：0
结果：当前 `main@13f7c55` Host Debug assemble 成功（39 actionable tasks）；输出
      `app-default-universal-debug.apk` 45,267,665 bytes，SHA-256
      `D35C11FFAD4E4508E3C4A1A19F8433FC7820720C20C9B578B7A2CF49803CC26E`；其中
      `lib/x86_64/libmpv.so` 为 8,224,912 bytes，SHA-256
      `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`。
      这是当前 HEAD 的 Host Debug 构建身份，不是 Final Release、设备或 Redroid 证据；构建仅产生 ignored 输出，未修改产品源码或 Gradle。

命令：只读检查 thumbnail_headless.cpp、smb_stream.cpp、Host cancel seam、browser/timeline handoff、
实际 packaged mpv client/stream/input seam 和 provenance 工件
退出码：0
       结果：第一方 settled seam 静态可实施但有 Required changes；D06→APK 已绑定；packaged libmpv 静态 API
       适用性由组合只读证据支持；当前 quiescence 实现仍为 NOT_IMPLEMENTED

命令：markdownlint-cli2（四份 V2 文档；最终再包含本报告）
退出码：0
结果：0 issues

命令：markdownlint-cli2 "docs/**/*.md"
退出码：1
结果：203 files；仅未触碰的原始研究 WIP `deep-research-report.md` 有 3 个既存问题：
      1036/1070 行 MD036，1121 行 MD047；未越权整理该 WIP

命令：markdownlint-cli2 --no-globs docs/timeline-realtime-rendering-local-feasibility-review.md
退出码：0
结果：1 file；0 issues

命令：UTF-8/BOM 与 Markdown 尾随空白检查（本轮 5 份文档）
退出码：0
结果：均为 UTF-8、无 BOM；只存在合法双空格硬换行，无非法尾随空白

命令：测试 ID registry 静态解析
退出码：0
结果：226 个自动化定义 + 22 个 RT 矩阵 = 248 个唯一 ID；0 重复；0 序号缺口；
      15 个前缀全部存在 group defaults

命令：V7 文档 SHA-256 复算与此前三路只读精确哈希复审
退出码：0 / review PASS（历史候选哈希）
结果：V7 架构、治理/provenance、测试合同无 Critical/Required；本轮 V8 factual update 必须使用新哈希复审，
      不得复用旧 PASS
```

本轮没有实现产品代码，因而没有 RED→GREEN 或 Gradle 产品测试结果。上述文档/registry 证据只证明候选合同内部一致，不能证明 Native/SMB 真正静默、播放恢复 Gate、lease 所有权、Benchmark 可运行或目标设备性能。

### 7.2 未运行或不能替代

| 项目 | 状态 | 原因 |
| --- | --- | --- |
| RED/GREEN 定向测试 | `NOT_RUN` | 阶段 1 未进入，没有产品实现。 |
| 全部 timeline JVM / `:app:testDefaultDebugUnitTest` | `NOT_RUN` | 本轮仅 Stage 0 文档整改；不能复用 2026-08-21 历史 Host PASS。 |
| Host Debug assemble | `PASS（仅本地构建）` | 当前 HEAD 强制重建成功；不代表设备、Redroid、SMB 或 Final Release。 |
| Android lint、benchmark compile | `NOT_RUN` | 产品和构建文件未改，且 benchmark module 仍未实现。 |
| instrumentation device run | `NOT_RUN` | 未获设备授权。 |
| target Redroid 5555/5556 | `NOT_RUN` | 5555 永远只读；本轮没有 5556 授权。 |
| manual Pinch | `NOT_RUN` | ADB 不能替代人工双指。 |
| SMB/4K/Final Release performance | `NOT_RUN` | 本轮禁止访问 SMB/NAS/设备，且尚无 benchmark variant。 |

## 8. Web B 网页独立复审回执

本轮按用户授权使用内置浏览器，在 ChatGPT 普通“聊天”页面发送了独立只读对抗性审核提示词，并在发送后持续监控输出。页面模型身份已核对为
`GPT-5.6 Sol`，推理强度为 `Pro`；没有切换到“工作”模式，也没有创建 Issue、修改代码、操作设备或访问 SMB/NAS。

| 项目 | 结果 |
| --- | --- |
| chat URL | [`https://chatgpt.com/c/6a8c7ed2-de84-83e8-9e35-4ab71d8e2319`](https://chatgpt.com/c/6a8c7ed2-de84-83e8-9e35-4ab71d8e2319) |
| 发送内容 | 当前真实基线、V10/V11 四件套哈希、Stage 0C 根哈希、R74/R75、Frame Owner、quiescence、identity/lease、Canvas A、RenderNode B、Benchmark 和固定分层裁决格式 |
| 网页可观察过程 | 远端确认 `main@0fb3dd2` 与本地 `ac2a299` 不同；继续审阅 `MpvCommandGate`、取消→解码竞态、缩略图缓存键、Android 配置、治理冻结和指标计划 |
| 可观察的过程性结论 | 候选四件套正文及 Stage 0C 引用无法由远端复算；源码暴露 quiescence/播放恢复 TOCTOU 与媒体身份/Bitmap lease 缺口；只能证明后续方案有实施落点 |
| 终稿状态 | 收束提示后取得完整结构化裁决；网页最终明确 `WEB B REVIEW: CHANGES REQUIRED` |
| Web B 对 R74 | `Critical=0`；`Required=3`：审核对象不可读取、旧 Stage 0B 结论清除缺少机器化证明、provenance 字段必须保持单一语义；`Optional=1`：object-digests 额外交叉绑定 |
| Web B 对 R75 | `Critical=0`；`Required=2`：三层状态必须显式分离、后续实现切片不得倒置为 Local PASS 前置；建议增加静态可实施/当前实现/运行时矩阵 |
| Web B 技术裁定 | Frame Owner 静态可实施但当前未实现；Pinch/Play quiescence 方向可实施但 settled seam 未实现；媒体 identity/Bitmap lease 不足；Canvas A pass-capable；RenderNode B 条件可实施；Benchmark locally implementable、compile 未运行 |
| 输入一致性限制 | 收束提示沿用了第一次提示中的旧 Local 报告哈希 `2E0C1E90C1697AAFD74C2249D905684A3C857865506DD6E90C45944E0B920889`；本报告随后又更新为 V13，且不在自身正文嵌入自引用哈希，因此该 Web B 终稿不能视为对当前 V13 报告的精确哈希复审 |
| 证据等级 | 这是完整但受输入不可读限制的独立裁决，不是 PASS；四件套和 Stage 0C 工件仍为 `UNVERIFIED`，不能升级当前哈希复审、Local PASS 或 Freeze |

### 8.1 当前哈希摘要复审尝试

V14 重新计算并发送了当前五份文档和 Stage 0C 根对象的哈希摘要，使用新的普通“聊天”会话；页面核对为 `GPT-5.6 Sol`、推理强度 `Pro`。由于文件选择器上传接口在内置浏览器中连续失败，本次没有原文件附件，提示词明确要求把摘要声明与可独立复算事实分开。

网页先返回“将区分摘要声明与需原件/机器复算事实”的过程性答复，随后长时间保持生成状态，未输出要求的第 1–7 节结构化终稿；前一次收束请求还出现 `Internal Server Error`。因此本次只能记为 `WEB B REVIEW: INCOMPLETE`，不能关闭 R74/R75，不能替代 V13 对不可读输入的 `CHANGES REQUIRED`，也不能升级 Local PASS 或任何 Freeze/Issue/授权门禁。

因此 R74/R75 的当前哈希独立复审结果为 `CHANGES REQUIRED`，而不是 `PASS`。由于本报告在每次修订后都会更新外部计算哈希，下一次复审必须使用本报告当次外部计算哈希，并提供可读取的五份文档及 Stage 0C 根对象；在此之前所有 Freeze、Issue、实施授权和阶段切换状态保持原值。

### 8.2 当前原文附件复审尝试

本轮将以下 16 个本地原文按 `BEGIN FILE`/`END FILE` 边界拼接为一个 Markdown 文本附件并提交到普通 ChatGPT 聊天：四份 V2 核心文档、V15 Local report、Stage 0B/0C README，以及 Stage 0B/0C 的 context、manifest、machine、envelope 和 Stage 0C summary。网页显示附件已接收，并先返回“以当前可读原文为唯一基线”的过程性答复；随后长时间停留在“检查 Markdown 文件/检索文档状态/识别语义冲突”，未生成要求的第 1–7 节终稿。

因此该附件传输只能证明**页面接收了一个文本附件**，不能证明 Web B 已完成内容核验，也不能把其旧 V13 `CHANGES REQUIRED` 或本轮未完成输出升级为当前文件的 PASS。该轮状态保持 `WEB B REVIEW: INCOMPLETE`；V2 文档、provenance、Local report 仍是未跟踪候选 WIP，所有治理门禁保持原值。

### 8.3 当前 V18 六文件原文复审尝试

为避免继续依赖旧报告摘要，本轮重新发送了当前 V18 Local 报告、当前架构 V2、测试计划 V2、review-resolution V10、Stage 0B README 和 Stage 0C README 六个文件的原文拼接附件。页面已确认附件接收，并返回“仅依据附件原文核对 R74/R75、缺失的开发计划和独立 JSON 工件保持 `UNVERIFIED`”的过程性前言；在约 45 秒后仍处于生成状态，未出现第 1–7 节结构化裁决，随后由本地停止生成并标记会话交接。

这次传输仍只能证明普通聊天接收了文本附件，不能证明 Web B 完成了当前输入的独立核验；因此记录为 `WEB B REVIEW: INCOMPLETE`。缺失开发计划、Stage 0B/0C 独立 JSON 原件和结构化终稿均保持 `UNVERIFIED`，不得升级 `ADVERSARIAL V2 REVIEW`、`LOCAL FEASIBILITY REVIEW`、Architecture Freeze、TL-PERF-01 Issue 或实施授权。

### 8.4 redroid_player 项目内精简快照复审尝试

根据用户新增要求，本轮先在 ChatGPT 网页侧展开并进入项目 `redroid_player`，确认页面仍是普通“聊天”而非“工作”，模型菜单显示 `GPT-5.6 Sol`、推理强度 `Pro`。随后在项目中新建聊天，发送 3.5KB 的当前快照提示词，内容包含当前 branch/HEAD/origin、五份候选文档 SHA、Stage 0C provenance、真实代码热点、R74/R75 修订状态和所有治理门禁，并要求直接输出第 1–7 节及严格最终裁决。

网页已创建项目内聊天并接收提示词，过程状态先为 `Pro 思考中`，后为“汇总审查状态”；在有界监控窗口内没有产生任何第 1–7 节、Critical/Required/Optional 表或严格最终行。随后停止生成并标记交接。因此本次只能证明项目选择和提示词传输成功，不能证明项目内 Web B 完成独立审核；记录为 `WEB B REVIEW: INCOMPLETE`，所有治理门禁保持原值。

### 8.5 项目内结构化复审终稿

对项目内收束提示进行一次重试后，网页返回了完整的 1–7 节结构化结果，聊天地址为
[`redroid_player / 对抗性架构复审`](https://chatgpt.com/g/g-p-6a79b9bf6b28819188c860957a523060-redroid-player/c/6a8cef56-8834-83e8-ac43-8edf25a0f2eb)。页面模型仍为 `GPT-5.6 Sol`、推理强度 `Pro`，普通“聊天”模式保持选中。

结构化结果的关键结论如下：

- 输入完整性：repo/branch/HEAD 和文档 SHA 只能 `PARTIALLY VERIFIED`；Local Report 原文、四件套正文、原始 provenance、构建日志和原始报告未提供，因此可复算性为 `INCONCLUSIVE`。
- R74：Stage 0C 只能 `PARTIALLY ACCEPTED`；当前 HEAD APK 等价性 `NOT PROVEN`，current-prefix rebuild 为 `NON_IDENTICAL`，第一方 settled seam `NOT_IMPLEMENTED`，runtime `NOT_RUN`。
- R75：三层拆分正确，但当前 `LOCAL FEASIBILITY=CHANGES REQUIRED`、`CURRENT IMPLEMENTATION=NOT_IMPLEMENTED`、`CURRENT RUNTIME=NOT_RUN`、`DEVELOPMENT ENTRY=BLOCKED`。
- Critical：Freeze 基线不存在；Pinch→quiescence 合同未闭合；Thumbnail identity/lease 未完成。
- Required：继续演进唯一 Frame Owner 并证明 hidden/detach/stop/release callback 归零；Canvas A 可继续、RenderNode B deferred；Benchmark module/profileable/compile/JankStats/drop-rate 分母均不足。
- 正式裁决：`LOCAL FEASIBILITY: CHANGES REQUIRED`、`ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`；Architecture Freeze、TL-PERF-01、用户实施授权和 HEAD 对齐均未满足。

该终稿使用的提示词仍携带上一版 Local 报告外部 SHA `CAA4C0B6D94386F2379C1D935CFA4A3C5B4CFD7456DB6B1CF220D03B2C063560`（V19），而本报告在此之前已更新为 V20。因此它是当前候选状态的独立 `CHANGES REQUIRED` 证据，但不是对当前 V20 文件的精确哈希复审；不得把它升级为 PASS。

### 8.6 Local 报告 SHA 纠正确认

为消除 8.5 的输入身份偏差，向同一 `redroid_player` 项目聊天发送了短纠正：上一轮提示词中的 Local Report SHA 为 V19 `CAA4C0...C063560`，发送时实际 Local 报告已经是 V20 `72136645D62CD25B6682A7F6DC68185CA47A792E273CBF237041CAA40A83EE56`，其它输入不变。网页在 12 秒内给出三行明确结果：

```text
INPUT IDENTITY CORRECTION: ACCEPTED
VERDICT CHANGE: NO
FINAL: ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
```

因此，结构化 Web B 结论对该身份修正保持稳定，仍不能升级为 PASS；当前 Local、Freeze、Issue、授权和 HEAD 门禁继续保持原值。纠正消息本身不提供四件套正文或当前 HEAD APK，不能替代完整可读取审核包。

### 8.7 项目内六源精确复审与整改清单

随后在同一 ChatGPT 项目 `redroid_player` 中，以普通“聊天”模式、`GPT-5.6 Sol / Pro` 重新提供以下六个文本源：四件套、当前 Local 报告、Stage 0B/0C provenance README 及最终 run 根 JSON 的证据束。网页确认六个源可读，并重新计算四件套、Local 报告和 Stage 0C 根 JSON 的 SHA-256；根对象 hash 与本地值一致。

该终稿给出严格的：

```text
R74 DOCUMENT SYNCHRONIZATION: ACCEPTED
R74 ROOT HASH IDENTITY: VERIFIED
R74 END-TO-END CURRENT REVIEW CLOSURE: UNVERIFIED
R74 OVERALL: REQUIRED REMAINS
R75 THREE-LAYER SEPARATION: ACCEPTED
R75 DEADLOCK REMOVAL: FAILED
R75 OVERALL: NOT CLOSED
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
```

Required 事实：

1. 旧 R75 仍把“第一方 settled seam 未实现”写成不能 Freeze 的条件，形成“未 Freeze 不能实现、未实现不能 Freeze”的循环。整改为静态 Architecture Freeze 与 implementation/runtime 分层；当前文档已修订，但必须以新哈希重新复审。
2. project source 证据束没有包含全部 225 个 object digest、269 个 operand、resolved link trace、replay log、toolchain lock、recovered build manifest 及 APK/lib 字节，只验证了根对象和内部引用一致性；端到端重算不能标记完成。
3. `SUPPORTED_BY_COMPOSITE_READ_ONLY_EVIDENCE` 与机器 JSON 中的 `INCONCLUSIVE` 语义冲突；当前四件套和 README 已统一为 `INCONCLUSIVE`。
4. 历史 Candidate APK 与审计 HEAD 没有分开字段；需补 `evidenceAuditGitHead`、`apkBuildGitHead`、`apkSourceTreeIdentity`、`apkRole`、`currentHeadApkBindingStatus`。在补齐前，current HEAD→APK 绑定保持 `INCONCLUSIVE`。
5. review-resolution 尾部曾写 `INDEPENDENT REVIEW PASS`，与正文 `CHANGES REQUIRED` 冲突；当前已改为 `CHANGES REQUIRED — REVISION CANDIDATE / NOT FROZEN`。
6. zero-target 必须是规范空 target set；只有“适用 session 已成功 release，或本请求没有适用 session/owner”才可产生 `ALREADY_QUIESCED`。当前架构、计划、测试已补齐该条件。

该次 Web B 仍不是 PASS，也没有产生 Architecture Freeze、TL-PERF-01 Issue Freeze 或实现授权。修订后的 V10/V11 文档目前只完成本地整改，尚未重新发送最新 hash 的精确复审。

### 8.8 V10/V11 完整输入束复审收束

将 V10/V11 四件套、V23 Local 报告、Stage 0B/0C README、完整 Stage 0C JSON 输入束和身份修订说明加入
项目 `redroid_player` 后，再次以普通“聊天”模式和 `GPT-5.6 Sol / Pro` 发送精确复审。网页完成了以下可观察步骤：

- 根仓、四件套和 Stage 0C 四个根对象的身份核对；
- 225 个 object、269 个 operand 和 replay 记录的内部引用核对；
- R74/R75、历史 APK 身份、Freeze 语义和技术合同的多轮检索。

网页随后明确显示：`Stage 0C 四个根对象及引用图已独立复算一致，225 对象、269 操作数和重放记录内部闭合；但输入束缺少机器报告引用节点及底层实际字节，不能升级为端到端独立重算。` 随后在没有输出规定的 1–7 节和严格最终行的情况下停止生成。

因此本轮严格记录：

```text
WEB B REVIEW: INCOMPLETE
ROOT OBJECT IDENTITY: VERIFIED BY WEB B
REFERENCED GRAPH: INTERNALLY CONSISTENT BY WEB B
END-TO-END ARTIFACT RECOMPUTATION: UNVERIFIED
ADVERSARIAL V2 REVIEW: NOT ESTABLISHED
```

这不是 `ADVERSARIAL V2 REVIEW: PASS`，也不能替代 Local PASS、Architecture Freeze、Issue Freeze 或用户实施授权。

### 8.9 当前治理-only 基线漂移与 Project 复核失效

网页复审停止后重新执行了真实基线锁定：`main@13f7c556739becbfb3a6d7e44aaee33a47473520` 与
`origin/main` 一致。该提交相对网页提示使用的 `ac2a299b99b9cd9a655844f47c451003cac1fa1a` 只修改
`AGENTS.md`、`docs/AI-BROWSER-RELAY.md` 和 `docs/AI-ENGINEERING-WORKFLOW.md`，未发现时间线、播放器、SMB、
诊断、构建或测试源码差异，因此是治理-only 漂移，不是 V2 架构重叠漂移。

但是，最近网页提示的 `Baseline SHA` 已过期，且该轮使用的是项目名 `redroid_player`。当前治理合同要求
Web B 使用角色精确 Project `redroid_player-Web-B`、普通 Chat、Project-only memory 和 `Pro`。因此该轮只能
保留为项目内过程性证据，严格记为：

```text
WEB B REVIEW: INCOMPLETE
WEB B INPUT BASELINE: STALE (ac2a299)
WEB B PROJECT IDENTITY: NOT FORMAL (redroid_player != redroid_player-Web-B)
V2 SOURCE OVERLAP: NOT FOUND
REVALIDATION BEFORE ANY GATE: REQUIRED
```

该记录不改变已取得的根对象/引用图内部一致性事实，也不提供当前 HEAD 的端到端 provenance 重算、
`ADVERSARIAL V2 REVIEW: PASS` 或 `LOCAL FEASIBILITY REVIEW: PASS`。

### 8.10 角色精确 Web B Project 复审尝试

根据当前治理合同，已创建并进入角色精确 Project `redroid_player-Web-B`（Project ID
`g-p-6a8cffb0e6dc8191a7f1001af076acf0`），确认 Project-only memory、普通 Chat（不是 Work）和页面
`Pro` 选项。该 Project 已接收当前四件套、Local report、Stage 0B/0C README、身份修订说明及完整
Stage 0C 文本输入束共 9 个 Sources；网页端确认 9 个源的 SHA-256 与本地值匹配，输入束含 42 个有边界
文本工件，四个根 JSON 可恢复。

在同一 Project 内进行了三次受控提交：第一次长提示在核对输入身份后长时间生成，未输出 1–7 终稿并停止；
第二次重试直接返回 `Something went wrong while generating the response`；第三次精简提示在 `Pro 思考中`
超过两分钟仍无正文，随后停止。当前会话地址为
`https://chatgpt.com/c/WEB:f4b61ca4-152c-4912-8de9-f18f910bebee`。

因此本轮严格记录：

```text
WEB B PROJECT: redroid_player-Web-B
WEB B MODE: ORDINARY CHAT / Pro
WEB B SOURCE IDENTITY: VERIFIED (9 source SHA-256 values)
WEB B REVIEW: INCOMPLETE
END-TO-END ARTIFACT RECOMPUTATION: UNVERIFIED
ADVERSARIAL V2 REVIEW: NOT ESTABLISHED
```

Project 选择错误已纠正，但网页没有给出正式结构化裁决；不能把来源 SHA 确认、思考状态或错误页升级为
`ADVERSARIAL V2 REVIEW: PASS`，也不能关闭 Local、Architecture Freeze、TL-PERF-01 Issue、用户授权或
当前 HEAD 对齐门禁。

### 8.11 角色精确 Project 的完整 Web B 结构化终稿

在同一 `redroid_player-Web-B` Project、普通 Chat、`Pro` 下，继续向已完成来源核验的对话发送“停止工具调用、
直接输出 1–7”收束提示。网页先显示 `Pro 思考中`，随后通过“立即回答”完成输出；本次不是错误页或过程性前言，
而是完整包含 1–7 节、Required/Optional、Gate Table 和严格最终行的结构化终稿。会话地址为：

[`redroid_player-Web-B / 执行对抗性复审`](https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0/c/6a8d008e-c434-83e8-85ce-a5e43be2ca46)

网页终稿确认：

- `ROOT IDENTITY: VERIFIED`；
- `PROVIDED GRAPH CONSISTENCY: VERIFIED`；
- `END-TO-END ARTIFACT RECOMPUTATION: NOT ESTABLISHED`；
- R74 静态分层成立，历史 Candidate APK 的 `binary→APK` 绑定成立，但 `CURRENT_HEAD_TO_APK_BINDING` 仍为 `INCONCLUSIVE`；
- R75 三层语义已分离，Architecture Freeze 不再以 settled seam 已实现为前置，但当前 Local 仍为 `CHANGES REQUIRED`、实现为 `NOT_IMPLEMENTED`、运行时为 `NOT_RUN`；
- 唯一 Frame Owner、Pinch/Play Resume quiescence、zero-target、Thumbnail identity/lease、Canvas A、RenderNode B 和 Benchmark 的静态合同没有发现新的确定性冲突，但实现/运行验证仍未完成；
- 最小 Required 仍包括端到端工件/当前 HEAD→APK 证据边界、第一方 settled seam、Runtime 验证和正式 Freeze。

网页明确没有把历史 provenance、静态合同或 Host 证据升级为 Device、SMB、Pinch、Benchmark 或 Release PASS。
因此当前正式独立复审结果为：

```text
WEB B PROJECT: redroid_player-Web-B
WEB B MODE: ORDINARY CHAT / Pro
WEB B REVIEW: COMPLETE
ROOT IDENTITY: VERIFIED
PROVIDED GRAPH CONSISTENCY: VERIFIED
END-TO-END ARTIFACT RECOMPUTATION: NOT ESTABLISHED
CURRENT HEAD TO APK: INCONCLUSIVE
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
```

本次网页输入使用的是已上传的 Local report V25（SHA-256
`0939D4BFCF673C87CD90A53E72E8EFB5FEB53A515649A411DEACDCF4F8DA801F`）；网页完成的是该输入快照的独立复审，
不能把本报告随后新增的 V26/V27 网页回执内容反向算入其输入。因此它关闭了“角色错误/终稿缺失”这两个交接问题，
但没有关闭端到端 provenance、当前 HEAD→APK、实现、运行或 Freeze Required。

### 8.12 当前 V27 Local report 快照复审尝试

为消除 8.11 中 Web B 使用 V25 Local report 的输入偏差，已将当前 V27 Local report（SHA-256
`162C50B711FE5B14E6A5A05C681DE9F0B6E76A0D83C4BAB63D4AB86191E4CFB4`）上传到同一角色精确 Project。
Project 因此暂时同时保留 V25 和 V27 两个 Local report source；提示词已明确要求只读 V27、忽略 V25。

随后在 Project 首页以普通 Chat、`Pro` 发送当前哈希收束提示，网页第一次返回
`Something went wrong while generating the response`。点击重试后页面回到普通全局新聊天，提示词仍在输入框中，
只显示 `Add to Project: redroid_player-Web-B` 建议，并没有发送到 Project，也没有生成结构化终稿。该提示未继续发送，
避免把全局聊天误记为 Web B Project 复审。

本轮严格记录：

```text
CURRENT V27 INPUT REVIEW: INCOMPLETE
FORMAL PROJECT OUTPUT: NOT ESTABLISHED
PROJECT IDENTITY: PRESERVED FOR FORMAL EVIDENCE
GATE CHANGE: NONE
```

8.11 的角色精确 Project 完整终稿是此前的正式 Web B 输出，其 `ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`
裁决不被失败重试覆盖；当前 V31 哈希的正式回执已在 8.16 记录并以 `NOT ESTABLISHED` 收束。

### 8.13 漂移前当前哈希正式 Web B 复审

收到用户对上传和发送的明确确认后，将当时的 Local report
`timeline-realtime-rendering-local-feasibility-review.md`（SHA-256
`C265E72EC8FF50E0AE1457075B8690764337649855C96B7AF77087F7A98239BF`）上传到角色精确 Project
`redroid_player-Web-B`，并在同一 Project 内创建新 Chat 发送当前哈希复审提示。

网页身份与过程证据：

- Project：`redroid_player-Web-B`；Project 设置显示“仅限项目”记忆。
- Chat：普通 Chat；页面模型选项显示 `Pro`，按网页合同记录为预期 `GPT-5.6 Sol Pro`；模型回复中出现的 `GPT-5.6 Pro` 文字不作为 provenance 或技术证据；没有切换到工作模式、临时全局 Chat 或其他 Project。
- Chat URL：`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d0c41-3198-83e8-a284-036d5ef05b5a`
- 生成过程：网页显示 `Pro` 思考约 8 分钟 2 秒；完整输出 1–7，未调用工具、未访问设备或 SMB/NAS。

正式回执：

```text
INPUT INTEGRITY: PASS（当前报告已读取；V25/V27 旧报告排除；Project、普通 Chat、Pro、Project-only memory 正确）
ROOT IDENTITY: PROVEN
PROVIDED GRAPH CONSISTENCY: PROVEN
END-TO-END ARTIFACT RECOMPUTATION: NOT ESTABLISHED
HISTORICAL source→binary: PROVEN（仅历史恢复重放）
HISTORICAL binary→APK: PROVEN（仅历史 2FCA Candidate）
CURRENT HEAD→Host Debug APK: PROVEN，角色受限（D35，embedded libmpv D06）
CURRENT HEAD→历史 Candidate APK: INCONCLUSIVE
PACKAGED LIBMPV STATIC CONTRACT APPLICABILITY: INCONCLUSIVE
LOCAL FEASIBILITY: CHANGES REQUIRED
CURRENT IMPLEMENTATION/RUNTIME: NOT_IMPLEMENTED / NOT_RUN
DEVELOPMENT ENTRY: BLOCKED
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
```

技术分层没有新增确定性冲突，但全部仍停留在静态可实施或 Required changes：Frame Owner、Pinch/Play
quiescence、Native/SMB settled seam、Thumbnail identity/lease 均为 `NOT_IMPLEMENTED` / `NOT_RUN`；Canvas A 为
`CONDITIONALLY FEASIBLE`；RenderNode B 为 `DEFERRED / CONDITIONALLY FEASIBLE` 且当前不可实施；Benchmark/metrics
为结构上可行但 module、compile、目标环境运行均未完成。

本次正式 Web B Required 仍未关闭：独立端到端原始 artifact bytes 重算、packaged D06 API/lifecycle 适用性、
冻结后目标 APK role provenance、Local PASS、Architecture Freeze、TL-PERF-01 Issue scope freeze、用户 slice 授权和
Freeze baseline relock。该终稿关闭了“漂移前报告哈希尚未正式复审”的输入问题，但没有改变任何治理 Gate；
复审后发现 origin 又前进一个治理-only 提交，故该终稿不得冒充当前 origin/Freeze 对齐复审。

### 8.14 复审后 origin/main 漂移

在 8.13 正式 Web B 终稿完成后，再次执行 `git fetch origin` 并读取真实引用：

```text
local branch: main
local HEAD: 13f7c556739becbfb3a6d7e44aaee33a47473520
upstream/origin/main: 0793302383d20662f8d735e88f34edaff173692f
left/right count: 0 1（local 落后 1）
remote commit time: 2026-08-25T11:33:42+08:00
remote subject: 治理：补齐无人值守事务化最终集成合同
```

`git diff HEAD..origin/main` 仅包含 `AGENTS.md`、`docs/AI-BROWSER-RELAY.md` 和
`docs/AI-ENGINEERING-WORKFLOW.md`，统计为 177 行新增、2 行删除；未触及时间线、播放器、SMB、诊断、构建或
测试源码。因此这是治理-only 漂移，不触发 V2 架构重叠的 `BASELINE REVALIDATION REQUIRED`，但会使当前 HEAD 与
任何未记录 reference 的 Freeze 不相等。未执行 checkout、pull、merge、reset、rebase 或其他 Git 写入；候选 WIP
保持原样。

8.13 的正式 Web B 输入、Project Sources 和完整 1–7 回执是在 `13f7c55` 本地/远端一致时取得的；其结论是历史
`ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`，不能证明当前 `origin/main@0793302` 的 Freeze 对齐。该前置复审要求已在
8.16 执行；当前精确输入结论以 8.16 为准。

### 8.15 GitHub Issue 当前刷新限制

本轮通过 GitHub REST API 读取 `YAQINHUANG/redroid_player` 开放 Issue 时，服务返回 `403 rate limit exceeded`；
随后通过网页 Issues 入口读取时返回 `404 Not Found`。这两项均为当前读取失败，不是 Issue 不存在的证明。此前报告中
关于开放 #6、#7、#8 以及没有开放 `TL-PERF-01` 的记录保留为历史读取结果；本轮不把它们升级为当前事实，也不创建、
修改或关闭任何 Issue。故 `TL-PERF-01` Issue 状态、Architecture Freeze reference 和当前 GitHub 门禁均保持
`INCONCLUSIVE / NOT ESTABLISHED`。

### 8.16 当前 V31 报告 Web B 终稿

在确认当前报告来源已重新上传到角色精确 Project 后，于普通 Chat、页面 `Pro` 选项和
`redroid_player-Web-B` Project 内发送当前基线复审提示。浏览器侧独立观察到 Project 名称、`仅限项目记忆`、普通
Chat 和页面 `Pro`；这些 UI 事实与 Web B 的 Source-only 证据边界分开记录，不能把网页模型自述当作后端 provenance。

网页过程证据：

- Project：`redroid_player-Web-B`；Project-only memory 已在项目设置中显示为“仅限项目记忆”。
- Chat：普通 Chat；页面模型按钮显示 `Pro`，按合同记录为预期 `GPT-5.6 Sol Pro`。
- Chat URL：`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0/c/6a8d11a2-f3ec-83e8-8bc6-59edbd27e15f`
- 生成耗时：网页显示 `思考了 6m 52s`；输出完整 1–7；未调用工具、未访问设备、SMB/NAS 或真实媒体。
- Sources：当前文件已重新上传；同名旧来源仍保留，故提示要求按 V31、origin `0793302`、§8.14/§8.15 正文选择当前输入。

正式回执：

```text
INPUT INTEGRITY: NOT ESTABLISHED
R74: END-TO-END_RAW_ARTIFACT_BYTES_RECOMPUTATION NOT ESTABLISHED
R74: RECOVERED_HISTORICAL_BUILD_REPLAY PROVEN
R74: BINARY_TO_HISTORICAL_CANDIDATE_APK_BINDING PROVEN
R74: CURRENT_HEAD_TO_HOST_DEBUG_APK_BINDING INCONCLUSIVE
R74: CURRENT_HEAD_TO_CANDIDATE_APK_BINDING NOT ESTABLISHED
R74: PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY INCONCLUSIVE
R75: Frame Owner STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75: Pinch quiescence NOT_IMPLEMENTED / NOT_RUN / BLOCKED
R75: Play resume quiescence NOT_IMPLEMENTED / NOT_RUN
R75: Native/SMB settled seam STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN / BLOCKED
R75: Thumbnail identity/lease STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75: Canvas A CONDITIONALLY FEASIBLE / NOT_IMPLEMENTED / NOT_RUN
R75: RenderNode B DEFERRED / CONDITIONAL / NOT_IMPLEMENTED / NOT_RUN
R75: Benchmark/metrics CONDITIONALLY FEASIBLE / NOT_IMPLEMENTED / NOT_RUN
LOCAL FEASIBILITY: CHANGES REQUIRED
ADVERSARIAL V2 REVIEW: NOT ESTABLISHED
DEVELOPMENT ENTRY: BLOCKED
```

Web B 指出的当前 Required：报告 SHA/原始字节可验证身份、Stage 0C 原始 artifact bundle 端到端重算、packaged
libmpv API/lifecycle 适用性、当前 HEAD→Host Debug 精确 artifact/source-tree 绑定、当前 origin 基线重锁、有效的
当前哈希独立复审、Local PASS、Architecture Freeze、可读且冻结的 TL-PERF-01 Issue、用户实施授权和 Freeze baseline
相等性。网页终稿特别说明：同名 Sources 虽能按 V31 正文排除 V25/V27，但不能由可见正文证明自哈希、精确 §8.14/§8.15
标号或页面后端模型映射；因此必须 fail-closed。

### 8.17 当前 HEAD Host Debug provenance 补充

为回应 Web B Required 4，已在本地补充
`docs/provenance/timeline-v2-stage0c/runs/20260825T111629Z/current-head-host-debug-apk-provenance.md`，SHA-256 为
`F33552E7912901E72DCE01685172A16FCD2593E19612C54C55FF3F13EF067EA1`。该 manifest 固化了：

- root HEAD `13f7c556739becbfb3a6d7e44aaee33a47473520` 与 root tree `55c1fb987b2abe83f5a438836e565ba2a907b688`；
- `github/mpv-android` tracked tree `eab90ca5c3f017a992ab92dc83f348e7521da913`；
- clean `github/libmpv` commit `e5486b96d7d06dd148337899bfdc46bf25101663`；
- `app-default-universal-debug.apk` 45,267,665 bytes，SHA-256 `D35C11FFAD4E4508E3C4A1A19F8433FC7820720C20C9B578B7A2CF49803CC26E`；
- `lib/x86_64/libmpv.so` 8,224,912 bytes，SHA-256 `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`；
- 角色为 `HOST_DEBUG`，未运行设备、Redroid、SMB、Candidate、Benchmark 或 Final Release。

本地静态/字节检查已闭合该 manifest 的 Host Debug 角色身份；它不改变此前 Web B 终稿对当前报告哈希、端到端原始 artifact bundle、packaged libmpv API/lifecycle、Freeze、Issue 或用户授权的裁定。由于该补充使 Local report 产生新哈希，V32 Web B 回执只绑定补充前的 V31 报告快照，不能冒充当前新哈希的复审。

### 8.18 packaged libmpv 静态合同补充

为回应 Web B Required 3，已在本地补充
`docs/provenance/timeline-v2-stage0c/runs/20260825T111629Z/packaged-libmpv-static-contract.md`，SHA-256 为
`91738B76EAC0C6BCA519871FE3F547ECC1F8C8931FDE33E4067F03DE30EAF674`。对实际打包 D06 的 `x86_64` ELF、锁定
`github/libmpv` headers 和第一方调用点完成只读核对：

- `client.h` API version `2.5`；`client.h` SHA-256 为 `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530`；
- `stream_cb.h` SHA-256 为 `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1`；
- 实际 D06 导出 `mpv_terminate_destroy`、`mpv_initialize`、`mpv_stream_cb_add_ro`；
- `thumbnail_headless.cpp` 使用 initialize/terminate，`smb_stream.cpp` 使用 stream registration；
- header 合同要求 terminate 生命周期、close callback、非阻塞 cancel 和 stream cookie 资源所有权。

本地静态结论收束为：

```text
PACKAGED_BINARY_SYMBOL_SURFACE: LOCALLY PROVEN
HEADER_TO_FIRST_PARTY_CALL_SURFACE: LOCALLY PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: CONDITIONALLY SUPPORTED BY LOCAL STATIC EVIDENCE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
```

该补充降低了“实际 D06 是否包含声明 API/第一方调用面”的不确定性，但没有证明 settled seam、线程安全、
Pinch/Play quiescence、设备或 SMB 行为；此前 Web B 对 V31 快照的 `INCONCLUSIVE` 仍保留。由于补充使 Local report
产生新哈希，当前仍不能把 V32 Web B 回执当作本次新哈希的复审结果。

### 8.19 当前 V34 快照 Stage 0B/R74 focused Web B 复核

在补齐 8.17、8.18 后，将当时的 Local report V34 快照（声明 SHA-256
`A6E15364A623D9FA5EC48ED9078078E2A9DED0F9F3144D9AEE06A59C6940E208`）以及两份 manifest 重新放入角色精确
Project `redroid_player-Web-B`，创建普通 Chat 并选择页面 `Pro`，发送只读 Stage 0B/R74 focused 复核提示。该提示
明确要求只使用 V34、Host Debug manifest 和 packaged libmpv static contract，禁止工具、设备、SMB/NAS 和代码修改。

网页过程证据：

- Project：`redroid_player-Web-B`；浏览器页面直接观察到精确项目名和项目设置“仅限项目记忆”。
- Chat：普通 Chat；页面模型按钮显示 `Pro`，按网页合同记录为预期 `GPT-5.6 Sol Pro`；未切换工作模式或全局临时 Chat。
- Chat URL：`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d1605-d010-83e8-ab66-b4e1ca5a178f`
- 生成耗时：网页显示 `思考了 8m 31s`；输出完整 1–7；未调用工具、未访问设备、SMB/NAS 或真实媒体。
- Sources：V34 报告、`current-head-host-debug-apk-provenance.md` 和 `packaged-libmpv-static-contract.md` 均已上传；同名旧来源仍存在。

Web B 的正式 1–7 收束如下（网页模型未独立读取原始字节，因此页面 Project/Pro/Project-only 事实在其
source-only 视角中仍标为 `PAGE EVIDENCE NOT ESTABLISHED`；这不覆盖本地浏览器对 UI 的直接观察）：

```text
INPUT INTEGRITY: 正文可按 V34 与旧 V25/V27 区分；三份声明 SHA 均未独立重算
R74: clean source / raw patch / toolchain / 225 objects / 269 operands / link replay / D06 / D35 = LOCALLY PROVEN 或 INCONCLUSIVE
R74: 2FCA Candidate APK = HISTORICAL ROLE
R74: CURRENT_HEAD_TO_CANDIDATE_OR_RELEASE_APK = NOT ESTABLISHED
PACKAGED_BINARY_SYMBOL_SURFACE = LOCALLY PROVEN
HEADER_TO_FIRST_PARTY_CALL_SURFACE = LOCALLY PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY = CONDITIONALLY SUPPORTED BY LOCAL STATIC EVIDENCE
R75 Frame Owner = STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Pinch quiescence = STATIC CONTRACT COHERENT / FEASIBLE WITH CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Play resume quiescence = STATIC CONTRACT COHERENT / FEASIBLE WITH CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Native/SMB settled seam = CONDITIONALLY STATICALLY SUPPORTED / NOT_IMPLEMENTED / NOT_RUN
R75 Thumbnail identity/lease = STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Canvas A = CONDITIONALLY FEASIBLE / NOT_IMPLEMENTED / NOT_RUN
R75 RenderNode B = DEFERRED / CONDITIONAL / NOT_IMPLEMENTED / NOT_RUN
R75 Benchmark/metrics = CONDITIONALLY FEASIBLE / NOT_IMPLEMENTED / NOT_RUN
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED
```

本轮 Web B 还列出以下未闭合项：从原始字节重算 V34 报告及两份 manifest；独立复算 Stage 0C 的 clean source、
patch、toolchain、225 objects、269 operands、link trace/replay、D06、2FCA APK 和 D35 APK/ZIP entry；重新读取
`client.h`、`stream_cb.h`、D06 ELF 和第一方调用点；完成唯一 Frame Owner、Pinch/Play quiescence、Play resume、
Native/SMB settled、Thumbnail lease、Canvas A、RenderNode B、Benchmark/metrics 的实现/运行验证；并重新进行带精确
hash 输入的独立复审。

Web B 输出的 `5.4 必须 Freeze / Issue / 用户授权` 小节中出现了“ARCHITECTURE FREEZE: FROZEN”“TL-PERF-01
Issue 实际 Open”“用户明确批准当前单一 slice”等无独立证据断言，但同一回复的 Gate Table 明确把三项判为 `NO`，并将
`TL-PERF-01` 记为 `INCONCLUSIVE / MISSING NOT RECONFIRMED`、用户授权记为 `NO`。这些互相冲突的句子不能作为治理事实，
按 fail-closed 规则以 Gate Table、当前本地文档和 GitHub 可复核证据为准，故本报告仍保持：

```text
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
ARCHITECTURE FREEZE: NO
TL-PERF-01 ISSUE: INCONCLUSIVE / NOT ESTABLISHED
USER-APPROVED SLICE: NO
CURRENT HEAD == FREEZE BASELINE: NOT ESTABLISHED
DEVELOPMENT ENTRY: BLOCKED
```

该复核绑定的是发送前 V34 报告快照；本节写入后报告会产生新的 SHA，不能把本节的网页回执冒充当前报告哈希的
重新复核。它把前一轮 `ADVERSARIAL V2 REVIEW: NOT ESTABLISHED` 收束为当前证据下的 `CHANGES REQUIRED`，但没有
把任何 Local、Runtime、Redroid、SMB、Pinch、Benchmark、Candidate 或 Release Gate 升级为 PASS。

### 8.20 当前工作区原始工件字节复算

为关闭 8.19 中仍可由 Local 完成的 byte-level Required，执行了只读复算并将结果写入
`docs/provenance/timeline-v2-stage0c/runs/20260825T122739Z/current-artifact-byte-recomputation.md`。该记录本身的角色是当前
工作区 WIP 证据，不是 Freeze 或 Issue 事实。

本地直接复算结果：

- V35 审核报告：`88574` bytes，SHA-256
  `E246ADF71CFBE9727070BA7B6DBEF09BCAA4203EE244A4B2D590417CC6B65CAD`；
- Host Debug manifest：`2432` bytes，SHA-256
  `F33552E7912901E72DCE01685172A16FCD2593E19612C54C55FF3F13EF067EA1`；
- packaged libmpv static contract：`2807` bytes，SHA-256
  `91738B76EAC0C6BCA519871FE3F547ECC1F8C8931FDE33E4067F03DE30EAF674`；
- 外部 D06：`8224912` bytes，SHA-256
  `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`；
- D35 Host Debug APK：`45267665` bytes，SHA-256
  `D35C11FFAD4E4508E3C4A1A19F8433FC7820720C20C9B578B7A2CF49803CC26E`；
- 历史 2FCA Candidate APK：`45219890` bytes，SHA-256
  `2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533`；
- `client.h` 与 `stream_cb.h` SHA 分别为
  `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530` 和
  `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1`。

D35 和 2FCA APK 的 `lib/x86_64/libmpv.so` 条目均为 `8224912` bytes，并与外部 D06 逐字节一致。D06 的
`readelf`/`nm` 导出和第一方调用点也已重新核对。Stage 0C verifier 与 finalizer 均在当前工作区复跑 exit code `0`，
再次得到：

```text
RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
```

这关闭了 Local 可执行的原始字节复算缺口，但不能把 `20260824T124100Z` 的历史恢复重放改写成当前普通 clean
build，也不能证明当前 D35 的构建过程可由 origin/main 重现。当前 root HEAD 仍为 `13f7c55`，origin/main 仍为
`0793302`，本地落后 1 个治理-only 提交。

因此必须使用 V36 报告和新复算清单作为一组全新 Sources，重新进行 Web B 独立复审；在新的复审完成前，
`ADVERSARIAL V2 REVIEW`、Local PASS、Architecture Freeze、TL-PERF-01 Issue Freeze 和用户实施授权仍不得升级。

### 8.21 当前 V36/原始工件复算清单 Web B 复核

在 8.20 完成后，使用当前报告 V36 的本地声明哈希和
`docs/provenance/timeline-v2-stage0c/runs/20260825T122739Z/current-artifact-byte-recomputation.md`
的本地声明哈希，重新创建角色精确 Project 内普通 Chat 并发送 Stage 0B/R74 只读复核。由于浏览器文件选择器未能建立可复核的
Project Source 上传，本轮没有把这两个新文件冒充为网页 Source；提示中明确要求 Web B 将所有哈希、字节数和命令输出标为
`Local declaration/Local evidence`，不得当作独立 raw-byte proof。

网页过程证据：

- Project：`redroid_player-Web-B`；本地浏览器直接观察到项目名和项目设置“仅限项目记忆”。
- Chat：普通 Chat；页面模型按钮为 `Pro`，按网页合同记录为预期 `GPT-5.6 Sol Pro`。
- Chat URL：`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d1b77-7c4c-83e8-a4aa-921934d3bc81`
- 生成耗时：网页显示“思考了 7m 6s”；输出完整 1–7；未调用工具、未访问设备、SMB/NAS 或真实媒体。
- 输入身份：网页侧没有对 V36、复算清单、APK、ELF 或 headers 做独立 SHA-256 复算；旧 V34/V35 同名 Source 不能代替当前文件。
- 当前本地写回身份：V37 报告在本节写回前为 `95079` bytes、SHA-256 `03B30EDAD6C19271A6E4B50B515BD66C538102A97331121DA3745AF49EA5476E`；复算清单 V3 为 `8498` bytes、SHA-256 `ED566FEA78202AA9C509521D897DF64FE7511B444FA138B6C31EA7D994995E39`。这些值是 Local evidence，不是 Web B 独立 raw-byte proof。
- 复核后再次按官方 file chooser 流程尝试上传这两个文件；浏览器未产生可接管的 chooser，等待超时并重置页面连接，上传后也没有出现文件芯片或 Project Source 变化。因此不能记录“已上传”，也不把这次尝试升级为网页证据。

Web B 终稿的可接受收束如下（其“LOCALLY PROVEN”只承认 Local 声明和既有 Project Source 记录，不能升级为网页独立复算）：

```text
R74 clean source/patch/toolchain/225 objects/269 operands/link replay: LOCALLY PROVEN / HISTORICAL ROLE
D06、D35、2FCA 及 APK entry: LOCALLY PROVEN；2FCA 仅为 HISTORICAL ROLE
CURRENT_HEAD_TO_CANDIDATE_OR_RELEASE_APK: NOT ESTABLISHED
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: LOCALLY PROVEN — STATIC ONLY
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
R75 Frame Owner: STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Pinch/Play quiescence: FEASIBLE WITH CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Native/SMB settled seam: STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Thumbnail identity/lease: STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED / NOT_RUN
R75 Canvas A: CONDITIONALLY FEASIBLE / NOT_IMPLEMENTED / NOT_RUN
R75 RenderNode B: DEFERRED / CONDITIONAL / NOT_IMPLEMENTED / NOT_RUN
R75 Benchmark/metrics: CONDITIONALLY FEASIBLE / NOT_IMPLEMENTED / NOT_RUN
VIDEO_DROP_RATE: INCONCLUSIVE
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED
```

Web B 明确指出：静态 API 表面最多支持第一方增加 owner token、read/close/release acknowledgement 和 owner-thread destroy
的后续设计，不能证明 cancel/close/SMB read/decode 已退出，不能证明 `mpv_terminate_destroy()` 无并发，不能证明
settled seam、Pinch、播放恢复、Redroid、SMB、Benchmark、Candidate 或 Final Release。其 Gate Table 同时将
`LOCAL FEASIBILITY REVIEW` 标为 `NOT ESTABLISHED`、`ARCHITECTURE FREEZE` 标为 `NOT FROZEN`、
`TL-PERF-01 Issue` 标为 `NOT ESTABLISHED`、用户 slice 标为 `NOT AUTHORIZED`、
`CURRENT HEAD == FREEZE BASELINE` 标为 `NO / NOT ESTABLISHED`；这些结论与本地报告的
`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED` 一致，不能由网页正文中的任何宽泛措辞覆盖。

本节只完成一次新的独立只读复核，不改变产品代码、Gradle、Issue、设备、SMB/NAS 或 Git 状态。复核绑定的是发送前的
V36 报告快照（`183295...D033`）和当时的本地复算声明；本节写回后报告成为 V37 新哈希，不能冒充 V37 已被网页重新读取。
由于新文件仍不是网页 Project Source，当前复核关闭了“需要重新发起角色精确复核”的动作记录，但没有关闭“需要原始
Source/工具复算”的证据等级，也没有满足 Local PASS、Architecture Freeze、TL-PERF-01 Issue Freeze、用户实施授权或
Freeze baseline 相等性。

### 8.22 Stage 0C manifest 指针再核验

为继续收束 Local provenance，在不运行构建、不访问设备或 SMB 的前提下，对历史 Stage 0C run 的 manifest 引用做了再次只读
核验。`mpv-provenance-machine-verification.json` 中的 15 个 `evidenceArtifacts` 均能按记录路径找到，字节长度和 SHA-256
全部匹配；`toolchain-lock.json` 中的 9 个工具链记录通过 WSL 直接读取并全部匹配。

```text
evidenceArtifacts: 15/15 exists, 15/15 byteLength match, 15/15 SHA-256 match
toolchain records: 9/9 exists, 9/9 byteLength match, 9/9 SHA-256 match
mpv-object-digests.json: 225 objects
mpv-link-operand-map.json: 269 link operands, unresolvedLibraryOperands = 0
mpv-driver-plan-operand-map.json: 287 argv tokens, 261 resolved input records
```

这项核验加强了“历史证据节点未被当前工作区静默损坏”的 Local 结论，但 manifest 本身仍明确：

```text
rootGitHead = ac2a299b99b9cd9a655844f47c451003cac1fa1a
normalCurrentPrefixRebuild = NON_IDENTICAL
recoveredHistoricalBuildReplay = PROVEN
builtOutputMatchesExpected = false
```

因此仍不能把历史 source→binary→APK replay 宣称为当前 root HEAD 或 `origin/main` 的 clean build provenance；也不能由此
升级 Native/SMB settled seam、Pinch/Play quiescence、设备、SMB、Benchmark、Candidate 或 Final Release 门禁。

### 8.23 GitHub Issue 只读状态核验

按 GitHub 唯一事实源规则尝试只读读取 `YAQINHUANG/redroid_player` 的 Issue 列表，未执行任何写操作：

```text
git fetch origin: 成功
GitHub Issues API: HTTP 403
网页 Issues 路径: 404 Not Found
```

这些结果不能证明仓库没有 Issue，也不能证明 `TL-PERF-01` 不存在；它们只说明当前会话没有获得可接受的 Issue 内容、状态、
scope 或 Freeze 证据。因此 `TL-PERF-01 ISSUE: NOT ESTABLISHED` 保持不变，未创建、修改、关闭或评论任何 Issue。

### 8.24 当前 V38/V3 Project Source Web B 独立复审

在当前 V38 report packet 和 V3 provenance 文本源完成 Project Source 交接后，使用角色精确的
`redroid_player-Web-B` Project 新建普通 Chat，页面模型保持 `Pro`，执行独立只读对抗复审。复审 Chat URL 为：

`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d23c2-2574-83e8-9dcb-3af8e0d352b5`

本轮优先来源明确为：

- `V38-current-local-feasibility-report-packet.txt`；
- `current-artifact-byte-recomputation-V3-Local-evidence-20260825.txt`；
- 已有 Stage 0C manifest/provenance 与 V2 架构、计划、测试资料。

Project 中仍存在多个历史同名 report source。提示词要求 Web B 以 V38 packet 作为当前 Local report 窗口、以
V3 文本源作为当前 provenance 原文窗口；两个新增文本源是 Local transcript/evidence packet，不是 Web B 对当前
checkout、原始字节、APK、设备或运行时的独立读取。终稿页面记录长度为 26,013 个字符，停止回答按钮已消失，且包含
完整 1–7 结构和正式终局行。

Web B 的独立只读结论如下：

1. **输入与 provenance**：R74 为 `OPEN / CHANGES REQUIRED`；V38/V3 仍是 Local transcript，V38 自身原始字节
   身份未在网页侧建立；同一 Stage 0C run 的 manifest/machine/envelope 结果根分叉，必须先统一规范根。15/15 evidence
   artifact、9/9 toolchain record、225 objects、269 link operands 只能按 Local transcript 记录，不能升级为 Web B
   独立重算。
2. **真实基线与治理**：网页只接受 `main`、local HEAD `13f7c556739becbfb3a6d7e44aaee33a47473520`、
   `origin/main` `0793302383d20662f8d735e88f34edaff173692f`、local behind one governance commit、未跟踪 V2/Stage
   证据 WIP 和 V1.9 项目阶段作为 Local transcript 声明；Architecture/Test Plan 未 Freeze，当前 HEAD 与 Freeze
   无法相等。网页 Issues/API 无法提供 `TL-PERF-01` 当前存在与 scope Freeze 的可接受证据。
3. **现有能力与唯一 Frame Owner**：时间锚点、`elapsedRealtime`、coalescer、View `postOnAnimation`、worker、
   cache 基础、diagnostics 和 API 23–28 Canvas 是可复用 seam；Controller、View 和 coalescer 仍有多个投递面，
   callback 归零和唯一 owner 尚未实现。网页裁定为 `STATICALLY FEASIBLE WITH REQUIRED CHANGES / NOT_IMPLEMENTED`，
   不得新增并行 Choreographer loop。
4. **Pinch/Play quiescence**：generation、cancel、queue clear、stale callback 抑制都不等于真实退出；需要
   `OperationPermit`、`ActiveMediaOperationTracker`、request-level `QuiesceResult`、Native/SMB read/close/release
   settled acknowledgement、异步 Pinch/Play gate 和 timeout quarantine。当前均为 `NOT_IMPLEMENTED / NOT_RUN`，不能宣称
   Pinch 或播放恢复 PASS。
5. **Thumbnail identity/lease**：当前 timeline key 和裸 Bitmap 共享不足以区分媒体替换、远端版本和 active/pending
   scene；需要 `MediaInstanceKey`、`MediaContentVersionKey`、Repository owner、幂等 `ThumbnailLease` 和禁止手工
   `recycle()`。当前 `MEDIA IDENTITY`、`THUMBNAIL LEASE` 和 Scene/RenderNode entry 均为 `NOT_IMPLEMENTED` 或
   `BLOCKED`。
6. **Canvas/RenderNode/Benchmark**：Canvas A 是可独立验收的优先路线，必须先具备 OFF_FIXED、静态/动态分层和真实
   目标测量；RenderNode B 只能在 Canvas A 不达标且 trace 指向静态 UI 成本时另行 Freeze。OFF_FIXED、统一 metrics
   identity、release-like benchmark、renderer/quality drift、可信 drop-rate 分母均未实现或未运行；
   `VIDEO_DROP_RATE_GATE: INCONCLUSIVE`。
7. **治理门**：`LOCAL FEASIBILITY REVIEW: PASS`、`ARCHITECTURE FREEZE: FROZEN`、`TL-PERF-01 ISSUE: OPEN /
   SCOPE FROZEN`、实施授权和 Freeze baseline equality 均为 `NO` 或 `NOT ESTABLISHED`。Host Debug、历史 Candidate、
   D06/ELF/header 静态证据不能替代 Benchmark、Redroid、SMB、人工 Pinch、Candidate 或 Final Release 证据。

网页正式终局原文为：

```text
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED
```

该结果是当前 V38/V3 交接窗口的独立 Web B 复审，不是产品代码实现授权，也不是对 `LOCAL FEASIBILITY REVIEW`
的 PASS。发送提示词的用户授权只覆盖本次网页复审动作，不覆盖阶段 1 产品代码、Gradle、Issue、设备、SMB 或 Git
写入。当前正式裁决保持：`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`。

### 8.25 当前根仓 HEAD 下 Stage 0C 重放与身份轴复核

为继续闭合 Local provenance，在不修改第三方仓、不访问设备/SMB、不安装 APK 的前提下，使用当前根仓 HEAD
重新运行现有受控工具：

```text
wsl.exe -d Ubuntu -- bash -lc 'PYTHONDONTWRITEBYTECODE=1 python3 stage0c_rebuild.py --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260825T132610Z --jobs 8'
exit code: 0
wsl.exe -d Ubuntu -- bash -lc 'PYTHONDONTWRITEBYTECODE=1 python3 stage0c_verify_apk.py --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260825T132610Z'
exit code: 0
wsl.exe -d Ubuntu -- bash -lc 'PYTHONDONTWRITEBYTECODE=1 python3 stage0c_finalize_evidence.py --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260825T132610Z'
exit code: 0
```

当前 run 的关键结果：

| 项目 | 结果 |
| --- | --- |
| 根仓证据审计 HEAD | `13f7c556739becbfb3a6d7e44aaee33a47473520` |
| 根仓 tree | `55c1fb987b2abe83f5a438836e565ba2a907b688` |
| libmpv source commit/tree | `e5486b96d7d06dd148337899bfdc46bf25101663` / `0fc89b7685fea3e7cf492824c34fa707a045991c` |
| clean source/patch/toolchain 历史 replay | `RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN` |
| 历史 replay binary | D06，8,224,912 bytes，`D06B50B3...BAB30D` |
| 普通 current-prefix rebuild | `NON_IDENTICAL` |
| 普通 current-prefix binary | 8,229,512 bytes，`CD8619FD...A846` |
| objects / link operands | 225 / 269，未解析库 operand 为 0 |
| packaged libmpv applicability | `INCONCLUSIVE` |
| settled seam | `NOT_IMPLEMENTED` |

`stage0c_verify_apk.py` 和 finalizer 绑定的是既有 2FCA 历史 Candidate APK：binary→APK 为 `PROVEN`，但 APK role
仍为 `HISTORICAL_V1.9_CANDIDATE_UNIVERSAL_DEBUG`，`apkBuildGitHead` 为 `UNKNOWN`。当前 Host Debug APK D35 的
root HEAD、APK SHA 和嵌入 D06 仍由独立的 Host Debug 构建记录支持，但该记录不能反向证明 D06 是该次 Gradle 构建
从 clean libmpv source 产生。

本次同时新增身份附录：

`docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/review-identity-amendment.md`

它明确区分：

- 根仓 `evidenceAuditGitHead`；
- 第三方 `mpvSourceCommit/mpvSourceTree`；
- 历史 Candidate APK 的 `apkBuildGitHead`；
- 当前 Host Debug APK 的独立构建身份。

因此对 Web B 所指出的“结果根分叉”做出本地事实澄清：根仓审计 HEAD 与第三方 source commit 是预期的不同身份轴，
不是应当强行合并的同一 SHA；真正仍未闭合的是普通 current-prefix rebuild 与 D06 不同，以及历史 Candidate APK 没有
当前根仓 build HEAD 绑定。该澄清降低了术语歧义，但不把 `CURRENT_HEAD_TO_CANDIDATE_APK_BUILD_PROVENANCE`、
`PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY` 或任何运行时门禁升级为 PASS。

### 8.26 当前 V40 packet 的独立 Web B 复核

本轮按浏览器中继合同，在精确 Project `redroid_player-Web-B` 的普通 Chat 中使用 `Pro` 模型完成只读复核。
网页只读取当前 Project Sources 中的文本证据包；网页侧没有读取 checkout、重新计算原始字节、重新运行构建或访问设备/SMB，
因此网页结论是对 Local 证据包的独立治理与逻辑复核，不冒充新的 raw-byte proof。

| 项目 | 记录 |
| --- | --- |
| Project | `redroid_player-Web-B` |
| Chat | [V40 Stage 0B provenance seam review](https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d2985-2dfc-83e8-be3c-daf330cfcf7f) |
| 页面模式/模型 | 普通 Chat / `Pro`（合同映射 `GPT-5.6 Sol Pro`） |
| 优先输入 | `V40-current-local-feasibility-report-packet.txt`、`stage0c-current-head-identity-amendment-20250825.txt`、`current-artifact-byte-recomputation-V3-Local-evidence-20250825.txt` |
| Web B 输出长度 | 14,118 字符；停止回答按钮归零后读取 |
| Web B 最终裁决 | `ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`；`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`；`DEVELOPMENT ENTRY: BLOCKED` |

Web B 明确确认：

- R74 所指的“结果根混淆”已由身份附录解决；根仓审计 HEAD、第三方 source、历史 replay、current-prefix、历史 Candidate 和当前 Host Debug 是不同身份轴。
- `CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_BINARY` 只能关闭为 `RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN`；普通 current-prefix 到 D06 仍为 `NOT_PROVEN (NON_IDENTICAL)`。
- D06→历史 2FCA binary→APK 为 `PROVEN`，13f7c55→D35 Host Debug 为独立 Local 记录；不能非法传递为当前 HEAD→2FCA Candidate/Release。
- 当前仍缺同一 Candidate/Release 构建 envelope（root tree、`apkBuildGitHead`、APK role、variant、APK SHA 和 entry SHA），`PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY` 仍为 `INCONCLUSIVE`。
- settled seam、唯一 Frame Owner、request-level quiescence、Thumbnail lease、Canvas A、Benchmark 和运行时证据均未实现或未运行；Architecture Freeze、TL-PERF-01 Issue/scope Freeze、用户实施授权和 Freeze baseline equality 均未建立。

该结果是独立只读复核，不是产品代码授权、Issue 授权、Git 授权、设备/SMB 授权，也不改变阶段 0只读范围。

### 8.27 当前 HEAD release-like unsigned 构建 envelope

为补齐 Web B 指出的当前构建身份缺口，在不修改产品源码、Gradle、第三方仓、设备或 SMB 的前提下，执行：

```text
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
github/mpv-android/gradlew.bat :app:assembleDefaultRelease --rerun-tasks --no-daemon --console=plain
exit code: 0
BUILD SUCCESSFUL in 5m 3s
51 actionable tasks: 51 executed
```

新增 provenance 文件：

`docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/current-head-release-check-apk-provenance.md`
（SHA-256：`EC63E526889FC37207F1C2307E28A78F56AA9B7EF8CC740B4D9C03B33564628A`）

关键结果：

| 项目 | 结果 |
| --- | --- |
| root HEAD / tree | `13f7c556739becbfb3a6d7e44aaee33a47473520` / `55c1fb987b2abe83f5a438836e565ba2a907b688` |
| variant / role | `defaultRelease` / `RELEASE_CHECK_UNSIGNED` |
| APK | 39,778,268 bytes；SHA `3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C` |
| embedded entry | `lib/x86_64/libmpv.so`，8,224,912 bytes；SHA `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| root HEAD → release-like unsigned APK | `LOCALLY_PROVEN` |
| root HEAD → Candidate APK | `INCONCLUSIVE` |
| root HEAD → Final Release | `NOT_ESTABLISHED` |
| same Gradle build source → D06 | `NOT_PROVEN` |

APK entry 与当前 `app/src/main/jniLibs/x86_64/libmpv.so` 及 D06 逐字节一致，但 Gradle 路径消费的是预置 Native
输入。该构建补齐了当前 HEAD→ReleaseCheck unsigned artifact 的 envelope，不把预置 D06 反向解释为同一次 Gradle 构建
从 clean libmpv source 编译的结果，也不把 unsigned ReleaseCheck 升级为 Candidate、Final Release 或设备证据。

### 8.28 V42 release-check 增量的独立 Web B 复核

在同一角色精确 Project `redroid_player-Web-B` 的普通 Chat、`Pro` 模型中，使用以下最新来源完成独立只读复核：

- `V42-release-check-review-delta-20250825.txt`，本地 SHA-256：`1AB34AE77CEE2DCC24F574D0015B90EA66C0944DA653B1BF5D207E9EDFD88E92`
- `current-head-release-check-apk-provenance-20250825.txt`
- `stage0c-current-head-identity-amendment-20250825.txt`
- `V40-current-local-feasibility-report-packet.txt`
- `current-artifact-byte-recomputation-V3-Local-evidence-20250825.txt`

复核聊天：[V42 release-check provenance seam review](https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d2f74-6ee8-83e8-8238-ad9c0ec111d9)

| 项目 | Web B 结论 |
| --- | --- |
| 输出长度 | 15,802 字符；停止回答按钮归零后读取 |
| 当前 HEAD → `RELEASE_CHECK_UNSIGNED` | `LOCALLY_PROVEN`；关闭对应精确子项 |
| 当前 HEAD → Candidate | `INCONCLUSIVE` |
| 当前 HEAD → Final Release | `NOT_ESTABLISHED` |
| clean source/patch/toolchain → D06 | `RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN`；不是同一 Gradle build source→D06 |
| packaged libmpv static applicability | `INCONCLUSIVE` |
| 当前实现/运行时 | `NOT_IMPLEMENTED / NOT_RUN` |
| Web B 正式裁决 | `ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`；`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`；`DEVELOPMENT ENTRY: BLOCKED` |

Web B 明确关闭的只有：当前根仓 HEAD/tree、`defaultRelease` 命令和 exit 0、release-check unsigned APK 的 variant/role/字节数/SHA、
以及 APK 内预置 D06 entry 的字节绑定。它没有把 unsigned ReleaseCheck 升级为 Candidate 或 Final Release，也没有把历史
source→D06 replay 传递为本次 Gradle 构建的 source→binary。当前 packaged applicability 的最小缺口仍是：在同一角色绑定、可独立
复算的 evidence envelope 中，把精确 D06、精确 headers/API/ABI/source tree 和第一方调用/生命周期实现面连成可验证链。

本轮 Web B 仍确认 Architecture Freeze、TL-PERF-01 Issue/scope Freeze、用户实施授权和 Freeze baseline equality 未建立，不能进入阶段 1。

### 8.29 远端治理-only drift 复核

本轮重新执行 `git fetch origin` 后得到：

```text
local HEAD: 13f7c556739becbfb3a6d7e44aaee33a47473520
origin/main: 36fb2343cacf66cbf0cedb08f03d025527896036
commits ahead: 2
```

新增提交：

- `0793302`：补齐无人值守事务化最终集成合同；
- `36fb234`：修复 P 阶段网页项目初始化门禁。

`git diff HEAD..origin/main` 仅包含 `AGENTS.md`、`docs/AI-BROWSER-RELAY.md` 和
`docs/AI-ENGINEERING-WORKFLOW.md`，没有时间线、播放器、SMB、诊断、构建或测试源码重叠。因此不触发
`BASELINE REVALIDATION REQUIRED`，但当前本地 HEAD 与最新 origin/Freeze reference 不相等，不能把本轮本地报告或
Web B 结果写成已绑定最新远端治理 SHA 的 Freeze 事实。重新读取远端治理文件后，新增的 P/Relay Preflight 与 C5 `X` 门也
继续要求：在 C5 Freeze 和完整 Relay Preflight 前不得进入产品实现、Issue、commit 或 push。

### 8.30 当前 HEAD libmpv 传递来源链绑定

为回应 V43 Web B 所指出的“来源链未连接到当前 release-check artifact”缺口，本轮没有改动产品源码或 Gradle，重新
核对了 Stage 0C run `20260825T132610Z` 的 replay 输出、当前 JNI 预置输入和 `defaultRelease` unsigned APK：

| 边 | 证据 | 结论 |
| --- | --- | --- |
| clean source/patch/toolchain → replay D06 | Stage 0C `mpv-link-replay-log.json`、`mpv-recovered-build-manifest.json`、source materialization、toolchain lock；replay `8224912` bytes / D06 | `PROVEN`（历史受控重放） |
| replay D06 → 当前 `jniLibs/x86_64/libmpv.so` | 两端均为 `8224912` bytes / D06，本轮重新计算 | `BYTE_IDENTITY_PROVEN` |
| 当前 HEAD Gradle → release-check APK entry | `assembleDefaultRelease` exit `0`；APK `3D9D...9993C`；entry `lib/x86_64/libmpv.so` 为 `8224912` bytes / D06 | `LOCALLY_PROVEN` |
| 三边传递来源链 | SHA-256 身份连接，不把 Gradle 当成 libmpv 编译器 | `PROVEN_AT_SHA256_IDENTITY` |

新增证据文件：

`docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/current-head-libmpv-chain-binding.md`

该文件明确：Gradle 只包装 `app/src/main/jniLibs/x86_64/libmpv.so`，所以“同一次 Gradle 进程从 clean libmpv source
编译 native”是 `NOT_APPLICABLE`，不是可伪造的 PASS。该传递链关闭的是 provenance 子项，不关闭以下边界：

```text
CURRENT_HEAD_TO_CANDIDATE_APK: INCONCLUSIVE
CURRENT_HEAD_TO_FINAL_RELEASE: NOT_ESTABLISHED
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
```

它不能替代独立 Web B 的复核；复核完成后的角色限定结论见 §8.31，整体 `ADVERSARIAL V2 REVIEW` 和 Local 裁决仍未升级。

### 8.31 V45 增量的独立 Web B 复核

V45 packet SHA-256 为 `ECF8FC7219E98343FF81D870D0B2ABB05F27BE73DF02166E2EAAC68E350511D0`。在精确
Project `redroid_player-Web-B` 的普通 Chat、页面显示 `GPT-5.6 Sol`、推理强度 `Pro` 下发送并监控至
`回复完成`：

`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3553-db54-83e8-bd20-8b04fce466fd`

Web B 只基于本次 packet 作增量判断，明确不是新的 checkout、底层字节复算、设备运行或发布验收。正式结论：

| 项目 | Web B 结论 |
| --- | --- |
| clean source/patch/toolchain → replay D06 | `PROVEN`，语义限定为 `HISTORICAL_CONTROLLED_REPLAY` |
| replay D06 → 当前 JNI 输入 | `BYTE_IDENTITY_PROVEN` |
| 当前 HEAD Gradle → ReleaseCheck unsigned APK | `LOCALLY_PROVEN` |
| provenance 精确子项 | `LIBMPV_HISTORICAL_CONTROLLED_REPLAY_SOURCE_PATCH_TOOLCHAIN_TO_CURRENT_HEAD_RELEASE_CHECK_UNSIGNED_APK_ENTRY_BYTE_IDENTITY_CHAIN = CLOSED / PROVEN_AT_SHA256_IDENTITY` |
| 当前 HEAD → Candidate | `INCONCLUSIVE` |
| 当前 HEAD → Final Release | `NOT_ESTABLISHED` |
| same Gradle invocation source → libmpv | `NOT_APPLICABLE`（Gradle 包装预构建 `jniLibs`） |
| packaged libmpv static contract applicability | `INCONCLUSIVE` |
| R74 overall | `PARTIALLY_RESOLVED / NOT CLOSED` |
| Local feasibility | `LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED` |
| V2 adversarial review | `ADVERSARIAL V2 REVIEW: CHANGES REQUIRED` |
| development entry | `DEVELOPMENT ENTRY: BLOCKED` |

Web B 特别要求不要使用不带角色限定的泛化名称 `TRANSITIVE_SOURCE_TO_BINARY_TO_APK_CHAIN`，以免误读为当前
普通 clean build、Candidate 或 Final Release；正式记录采用
`HISTORICAL_CONTROLLED_REPLAY_SOURCE_PATCH_TOOLCHAIN_TO_CURRENT_HEAD_RELEASE_CHECK_UNSIGNED_APK_ENTRY`。
同时确认 Architecture Freeze、TL-PERF-01 Issue Freeze、用户实施授权和 baseline relock 均未建立；设备、Redroid、
SMB、Pinch、Benchmark 和 runtime 仍为 `NOT_RUN`。

### 8.32 远程 docs-only commit 的完整 Web B 结构化独立复核

为使 Web B 直接读取 GitHub 上的文档和静态适用性证据，本轮将审核文档和 provenance 证据发布到远程分支
`codex/timeline-v2-stage0c-provenance-20260825`，commit 为
`f644918e190b56b1cb314f72ed4d518c5e70180a`（parent `13f7c556739becbfb3a6d7e44aaee33a47473520`）。远程变更共 54 个文件，
全部位于 `docs/`；没有修改产品源码、Gradle、第一方 JNI、第三方仓、设备或 SMB。随后在角色精确 Project
`redroid_player-Web-B` 的普通 Chat、Project-only memory 和 `Pro` 下完成完整 1–7 结构化只读终稿：

`https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3cb6-d0b4-83e8-a0c5-5d540d1851d8`

详细逐项记录见
`docs/provenance/timeline-v2-stage0c/runs/20260825T132610Z/web-b-stage0c-provenance-final-review.md`。

Web B 的远程输入完整性裁决为 `READABLE`，但它明确指出：远程 commit 不含 clean source、锁定工具链可执行文件、225 个
object、269 个 operand、D06 ELF、当前 JNI `libmpv.so`、当前 `libplayer.so` 或 unsigned APK 原始字节。因此原始字节的独立
复算仍为 `NOT ESTABLISHED`；Local 文档中的 SHA 只能作为声明，不能升级为 Web B raw-byte proof。Web B 同时复核同一 commit
tree 的实际产品源码，确认：

- 当前 `libplayer.so` 与 D06 的 19/19 `mpv_*` 名称级静态闭合有 Local evidence；这不证明当前源码生成该 ELF、ABI/runtime 或
  settled 生命周期。
- Gradle 只包装预置 `jniLibs/libmpv.so`，`SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV = NOT_APPLICABLE`；当前源码→当前
  `libplayer.so = NOT_PROVEN`。
- 唯一 Frame Owner、Pinch quiescence、Play resume quiescence、Native/SMB settled seam、thumbnail identity/lease、Canvas A
  和 Benchmark 均为 `NOT_IMPLEMENTED` 或 `NOT_RUN`；RenderNode B 只能延后到 Canvas A 未达标并重新 Freeze 后。

Web B 要求的下一轮关闭动作是：提供可移植不可变的 source/patch/toolchain/object/operand/D06/JNI/APK evidence envelope，
在锁定当前源码与工具链上实际构建并绑定 `libplayer.so`，独立重算 headers/ELF/API/ABI，随后重新执行 adversarial 与 Local
review；在此之前不得创建/冻结 TL-PERF-01 Issue，不得实施产品代码。

本轮 Web B 最终输出：

```text
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED
```

### 8.33 便携 libmpv provenance evidence envelope 与 native 反证

针对 §8.32 指出的“远程 commit 不含原始字节”缺口，本轮只在本地生成并校验便携证据包，没有修改产品源码、Gradle、第三方仓、设备或 SMB。入口为：

`docs/provenance/timeline-v2-stage0c/portable/20260825T132610Z/README.md`

清单为 `portable-artifact-manifest.json`，SHA-256 为
`4156A9009DA90A9E6389F67FCCE99B8AB01ACB29A9EF761651F5E7D60F5E5CD2`。它包含：

- clean `github/libmpv` source archive（commit `e5486b96`）、Android/VA-API patch、patched tree `0fc89`；
- 225 个 `libmpv.so.p/*.o`、历史 recovery link command 和 27 个实际 resolved link operand（总原始输入约 119 MB，按 FFmpeg/support 分档归档）；
- NDK `29.0.14206865` 的官方包身份、SHA-1、`source.properties` 和逐工具 SHA-256 lock；完整官方 NDK 包不入 Git；
- replay D06 `8,224,912` bytes、当前 JNI `libmpv.so`、`libva` inputs、当前 prebuilt `libplayer.so` 和 `defaultRelease` unsigned APK；
- 当前普通 prefix `libmpv` 输出与 D06 的非同字节反证，以及当前源码直接构建 `libplayer.so` 与既有 JNI input 的非同字节反证。

本地复核结果：

```text
PORTABLE_MANIFEST_VERIFY: PASS
REPLAY_D06 == CURRENT_JNI_LIBMPV: BYTE_IDENTITY_PROVEN
CURRENT_JNI_LIBMPV == RELEASE_CHECK_APK_ENTRY: BYTE_IDENTITY_PROVEN
NORMAL_CURRENT_PREFIX_REBUILD: NON_IDENTICAL
CURRENT_SOURCE_TO_CURRENT_LIBPLAYER: NOT_PROVEN (direct output FE7E... != prebuilt 963C...)
PORTABLE_REPLAY_FROM_EXTRACTED_BUNDLE: NOT_RUN
```

这次提交把 Web B 要求的原始 source/operand/D06/JNI/APK 字节放到远程可读取的受控路径，但不把“可下载”写成“独立复核已 PASS”。下一轮必须在精确 Project、普通 Chat、`Pro` 下重新提交该路径并等待网页回复完成；网页复核期间使用 30 分钟超时预算。重新复核前，`ADVERSARIAL V2 REVIEW`、Local PASS、Architecture Freeze、TL-PERF-01 Issue Freeze、用户实施授权和 Freeze baseline equality 仍为 `NO`。

### 8.34 远程 `5de7a060` 的 Web B provenance 与 Stage 0B seam 独立复核

便携 evidence envelope 已在远程审计分支 `codex/timeline-v2-stage0c-provenance-20260825` 的
`5de7a060e3be183cbc957ba6be6684f44bda437a` 中提交，并在精确 Project `redroid_player-Web-B` 的普通 Chat/`Pro`
会话中重新发送、持续监控至网页输出完成。完整原始输出归档于
`docs/provenance/timeline-v2-stage0c/runs/20260825T084611Z/web-b-stage0c-portable-evidence-review.md`；对应聊天为
<https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3cb6-d0b4-83e8-a0c5-5d540d1851d8>。

Web B 的独立输入分类如下：

- 当前 commit、V2 文档、Local report、Stage 0B/0C 文档、portable README、manifest 和 JSON/Markdown 元数据可读；`§8.33`
  已实际核对（证据角色：远程 Source）；
- `source/*.tar.gz`、`objects/*.tar.gz`、`operands/*.tar.gz`、`metadata/run-logs.tar.gz`、D06/JNI/libplayer/APK
  二进制或归档成员在网页侧无法展开，故为 `GITHUB_SOURCE_UNREADABLE`，manifest 中的 SHA 只能作为 Local declaration，不能
  升级为本轮独立 SHA-256 复算；
- 文本 metadata 可独立确认 `269 operands`、`252 resolved inputs`，但 225 objects、ELF exports/imports、headers、APK entry
  的原始字节未独立复算；完整 NDK 未入 Git，`PORTABLE_REPLAY_FROM_EXTRACTED_BUNDLE: NOT_RUN`；
- Web B 复核到的静态上限是第一方调用面可见、Android.mk 的 prebuilt/link 关系可见，以及 Local 声明的 `19/19 mpv_*` 名称级闭合；
  实际 `client.h`/`stream_cb.h` 字节、ELF ABI、calling convention、运行时回调与生命周期仍未证明。

Stage 0B seam 的独立复核没有升级结论：`mpv_wait_event`、`mpv_terminate_destroy`、`mpv_stream_cb_add_ro`、cancel→read
return→close、callback/resource release、session owner handoff、SMB I/O/decode 退出、PinchActivationGate、PlayResumeGate、
Bitmap/ThumbnailLease 和唯一 Frame Owner 仍缺 request-level settled 结果或 pending-callback 归零证明。Web B 明确指出：
“证据链变强但 seam 仍未闭合”。

本轮 Web B 的门禁表全部 fail-closed：

| Gate | Web B 结论 |
| --- | --- |
| `ADVERSARIAL V2 REVIEW` | `CHANGES REQUIRED` |
| `LOCAL FEASIBILITY REVIEW` | `CHANGES REQUIRED` |
| `ARCHITECTURE FREEZE` | `NOT FROZEN` |
| `TL-PERF-01 ISSUE` | `NOT CREATED / NOT FROZEN` |
| `USER APPROVAL` | `NOT CONFIRMED` |
| `CURRENT HEAD == FREEZE BASELINE` | `NOT ESTABLISHED` |

因此便携 provenance 已纠正“远程 tree 完全没有原始工件”的绝对缺口，但没有关闭 Stage 0B settled seam、Frame Owner、
quiescence、lease、Canvas A、Benchmark 或治理门；不得进入阶段 1、创建/冻结 TL-PERF-01 或实施产品代码。

### 8.35 Web B 可读静态证据增量（待独立复核）

为回应上一轮 Web B 的 `GITHUB_SOURCE_UNREADABLE`/`NOT_ESTABLISHED` 分类，本轮在当前根仓 HEAD
`7452f152031fd12158023ab5a1af8fce3ae57a02` 下，只读提取 header、ELF、APK entry 和第一方 Native seam 的文本证据。
新增文件为：

- `docs/provenance/timeline-v2-stage0c/runs/20260825T090101Z/web-readable-static-evidence.md`
- `docs/provenance/timeline-v2-stage0c/runs/20260825T090101Z/web-readable-static-evidence.txt`

本地重新计算的关键身份为：

| 项目 | 本地结果 |
| --- | --- |
| clean libmpv | commit `e5486b96d7d06dd148337899bfdc46bf25101663`，tree `0fc89b7685fea3e7cf492824c34fa707a045991c` |
| `client.h` | 88169 bytes，SHA-256 `159E2B0B924239932E36D244BF56B59D79AAF116E662D4394242C67513A80530` |
| `stream_cb.h` | 9836 bytes，SHA-256 `7AE14573FEDD735B56B8A891D219CC51E6DEAB9AAF06255146DB1292176DB9F1` |
| 当前 `libmpv.so` | 8224912 bytes，SHA-256 `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D` |
| 当前 `libplayer.so` | 2223984 bytes，SHA-256 `963C144B2F71F0247B07DCA3C087E479F8EDA5CCF125C2E5A52312D345B45202` |
| release-check unsigned APK | 39778268 bytes，SHA-256 `3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C` |
| APK entry | `lib/x86_64/libmpv.so`，8224912 bytes，SHA-256 与当前 JNI 输入一致，CRC32 `BD34FB4F` |

静态文本确认：`libmpv.so` 导出 `mpv_wait_event`、`mpv_terminate_destroy`、`mpv_stream_cb_add_ro` 等符号；
`libplayer.so` 通过 `DT_NEEDED: libmpv.so` 导入这些名称；Android.mk 将 `libmpv` 声明为
`PREBUILT_SHARED_LIBRARY`，`libplayer` 才由第一方 Native 源构建。第一方源级调用面同时明确：
`event.cpp:83` 阻塞等待事件，`main.cpp:651-656` 执行 wakeup/join/terminate，`smb_stream.cpp:883/979/1004`
分别执行 read/close/cancel，`thumbnail_headless.cpp` 维护第二个 mpv 实例。

这些文本降低了“网页无法展开 header/ELF/APK 成员”的可读性缺口，但没有改变证据上限：

- `CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_REPLAY_D06` 仍只带角色限定的 `HISTORICAL_CONTROLLED_REPLAY: PROVEN`；
- `CURRENT_SOURCE_TO_CURRENT_LIBPLAYER` 仍为 `NOT_PROVEN`；
- ELF 文本符号名不等于 ABI、结构体布局、调用约定或运行时适用性；
- cancel→read return→close、SMB I/O/decode exit、callback/resource release、session owner handoff 仍没有
  request-level settled 结果；
- Pinch/Play resume quiescence、Bitmap/ThumbnailLease、唯一 Frame Owner、Canvas A、Benchmark 和治理门仍未闭合；
- 设备、Redroid、SMB、人工 Pinch、Candidate、Final Release 均未运行。

该增量需由精确 Project `redroid_player-Web-B` 的普通 Chat/`Pro` 独立只读复核；复核前不升级
`ADVERSARIAL V2 REVIEW`、Local PASS 或开发入口。

### 8.36 待发送的 Web B 复核输入

为避免网页端遗漏边界，本轮将待发送 Prompt 固化在：

`docs/provenance/timeline-v2-stage0c/runs/20260825T090101Z/web-b-readable-static-review-prompt.txt`

该 Prompt 精确绑定当前审计分支提交 `7dce55b1c29736f70b71d9c5dc8de311f53860c4`，要求网页端只读检查新增可读静态证据，
并分别裁决 header/ELF/APK 文本、历史 controlled replay、当前源码→`libplayer.so`、Stage 0B settled seam、Frame Owner、
quiescence、ThumbnailLease 与治理门。文件末尾明确 `NOT SENT`；在浏览器 action-time 确认前不得发送。

## 9. 官方资料核验

访问日期均为 2026-08-24，只使用官方 Android、AndroidX 和锁定上游项目资料：

- [RenderNode API reference](https://developer.android.com/reference/android/graphics/RenderNode)：API 29、非线程安全、custom View 仅 UI thread、`hasDisplayList()`、`discardDisplayList()` 和 record/end-recording 合同。
- [Macrobenchmark setup](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview)：独立 `com.android.test` module、profileable、non-debuggable release-like variant 和可导出的 JSON/trace。
- [AndroidX Benchmark releases](https://developer.android.com/jetpack/androidx/releases/benchmark)：稳定版 `1.4.1`、Kotlin 插件最低要求及 1.5 预发布差异。
- [Android Gradle Plugin compatibility](https://developer.android.com/build/releases/about-agp)：AGP `9.1` 与 Gradle `9.3.1`、JDK 最低版本的官方兼容表。
- [JankStats Library](https://developer.android.com/topic/performance/jankstats) 与 [Metrics releases](https://developer.android.com/jetpack/androidx/releases/metrics)：Window 生命周期、复用的 `FrameData` 和稳定版 `1.0.0`。
- [Android Trace API](https://developer.android.com/reference/android/os/Trace) 与 [Tracing releases](https://developer.android.com/jetpack/androidx/releases/tracing)：同线程 section 配对、API 29 `isEnabled()` 和稳定版 `1.3.0`。
- [mpv v0.41.0 client API header](https://github.com/mpv-player/mpv/blob/v0.41.0/include/mpv/client.h)：多数 client API 可跨线程调用，但同一 context 的 `mpv_terminate_destroy()` 不能与其他 API 并发；该 tag 资料不能替代实际 APK 的 provenance。
- [mpv v0.41.0 stream callback header](https://github.com/mpv-player/mpv/blob/v0.41.0/include/mpv/stream_cb.h)：stream 的 close/cancel 生命周期、cancel callback 非阻塞和 terminate 后关闭保证。
- [mpv v0.41.0 input command reference](https://github.com/mpv-player/mpv/blob/v0.41.0/DOCS/man/input.rst)：`stop` 与 `loadfile` 命令语义；命令返回本身不是旧 stream 已关闭的证明。

## 10. 最终裁决与停止点

当前代码可复用：可信位置输入、单调时间外推、coalescer、执行时 gesture epoch、worker generation、provisional frame 和现有 Canvas View。候选 V2 的新抽象必须围绕这些 owner 演进，不能机械重建第二套状态机或 frame loop。

Stage 0C 已补齐恢复历史 source→binary→Candidate APK 的证据链，并在当前工作区完成 D06、D35、2FCA、当前
release-like unsigned APK、APK entry、headers 和 ELF 符号的本地字节复算；这些证据仍是历史重放或 Local evidence，
不能把当前行为升级为 PASS。阶段 0B 对
第一方 Native/SMB settled seam 和最小 Benchmark 接入的结构性判断仍有效。当前真实代码的 `densityMediaQuiesced`
仍不是 read/close/release 真值，实际 PLAYING 顺序冲突，Frame callback 无法证明归零，Bitmap identity/lease 未实现；
第一方 settled seam 尚未实现，benchmark compile 也未运行。项目阶段、Freeze、Issue 与用户切片授权同样未满足。

当前 V40 report packet、身份附录、V42/V45 增量和最新 Stage 0C provenance 文本源已在角色精确 Project
`redroid_player-Web-B` 的普通 Chat 中完成独立只读复核；页面保持 `Pro` 和项目范围。V47 的完整 1–7 终稿见 §8.32，
正式裁决仍为 `ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`，Local 仍为 `CHANGES REQUIRED`。当前
HEAD→release-like unsigned artifact 已由 Local 构建 envelope 绑定，但普通 current-prefix rebuild 仍为 `NON_IDENTICAL`，
历史 replay D06→当前 JNI→ReleaseCheck entry 只在角色限定的 SHA-256 声明层闭合；历史 Candidate 没有当前根仓 build HEAD
绑定，packaged libmpv 适用性仍为 `INCONCLUSIVE`。Architecture Freeze、TL-PERF-01 Issue/scope、用户实施授权和 Freeze
baseline equality 仍未建立，不能进入阶段 1。即便之后进入 TL-PERF-01，也只能做 OFF/Canvas 测量基础、低开销 metrics/trace
和最小 OperationOrigin；不得自动进入 permit/quiescence、Canvas A 优化或 RenderNode。

当前停止原因是证据和治理门未闭合，而不是 V2 源码重叠冲突：针对远程 `5de7a060` 的 Web B 复核已完成但为 `CHANGES REQUIRED`；Local 仍为
`CHANGES REQUIRED`，且没有 Architecture Freeze、TL-PERF-01 Issue Freeze、用户实施授权或 Freeze baseline 相等性。
产品代码、Gradle、Issue、设备、SMB/NAS 未执行；本轮仅提交并推送 docs/provenance 审计记录，commit/push 详见最终报告。

`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`

`STAGE 0 COMPLETE — WAITING FOR REVIEW/FREEZE/AUTHORIZATION`
