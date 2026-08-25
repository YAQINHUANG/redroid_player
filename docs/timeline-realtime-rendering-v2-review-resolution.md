# 时间线低干扰方案 V2：对抗性审核问题整改对照

**修订历史:**

- V1–V2 (2026-08-21—2026-08-24): 汇总 V1 对抗性审核问题并完成第二轮整改，补齐 Native settled、active 范围、帧 owner 生命周期和媒体身份置信度。
- V3 (2026-08-24): 记录三路独立复审的 CHANGES REQUIRED，并完成请求/owner/callback、Scene、Bitmap、Benchmark 与治理 Gate 的第三轮文档整改。
- V4 (2026-08-24): 整改第三版复审残留，统一 Pinch Gate、暂停真值、owner 类型、provenance schema、registry 完整性和 runner 终态。
- V5 (2026-08-24): 整改第四版复审的新时序与证据缺口，加入交互令牌、播放恢复 Gate、完整 Native ack、可复算 provenance 和 registry 防降级。
- V6 (2026-08-24): 整改第五版复审残留，加入 request-level 归约、原子 GateSnapshot、RFC 8785 和外部 provenance evidence root。
- V7 (2026-08-24): 整改第六版测试合同残留，关闭 owning-stage 工件缺失降 optional、Gate 绕过 request-level 结果和 evidence root 未贯穿计划的问题。
- V8 (2026-08-24): 记录第七版精确哈希三路独立复审 PASS、关闭 R71～R73，并保留非阻断 Optional。
- V9 (2026-08-25): 记录 Stage 0C closure 后的跨文档事实同步要求，并明确当前 V9 候选必须重新独立复审。
- V10 (2026-08-25): 明确 R74 表格中的 Stage 0B `INCONCLUSIVE` 是修订前问题记录，不是当前候选结论；当前状态仍以 Stage 0C closure、当前哈希复审和治理门禁表为准。
- V11 (2026-08-25): 记录项目 `redroid_player` Web B 精确复审的六项 Required，统一 packaged API 适用性、修正 Freeze 死锁、zero-target 语义、历史 APK 身份和文档尾部状态。

> **用途：** 记录 V1 架构、开发计划、测试方案在独立对抗性审核中发现的问题，以及 V2 的具体整改位置。
> **状态：** 第七版精确哈希复审只适用于 V7 旧哈希；Stage 0C closure 后形成的 V10/V11 文档候选仍待当前精确哈希独立复审，不等于 Architecture Freeze、Local PASS、Issue Freeze、阶段批准或开发授权。

---

## 1. 整体裁定变化

| 项目 | V1 | V2 |
|---|---|---|
| 产品路线 | 默认完整开发 Canvas A 与 RenderNode B | **Canvas A 先行；A 达标即停止，B 条件启动** |
| OFF | 时间线隐藏 | **固定布局 OFF + 产品 GONE OFF 分离** |
| Pinch | 第二指到抬手统一窗口，取消后等待 | **请求、主播放器 pause ack、Native/SMB settled、有效缩放、提交分阶段** |
| Frame 调度 | 新 Scheduler 与现有 coalescer 关系不清 | **现有 coalescer/postOnAnimation 演进为唯一 Frame Owner；全部 strip 合计一个 pending callback** |
| Scene | 倾向单个静态场景 | **水平 tiles，局部 record/失效** |
| Bitmap/媒体身份 | 未定义 owner | **Repository entry + ThumbnailLease/leaseCount，无手工 recycle；MediaInstanceKey/MediaContentVersionKey + SESSION_ONLY** |
| Guard | 半屏 | **基于 build/record/install p99、速度和 px/sec 动态计算** |
| 降级 | Full→NoThumb→30Hz→Minimal→Canvas→OFF | **性能、fill、renderer fault 三条策略分离** |
| 证据 | Redroid 与实体机边界偏绝对 | **目标 Redroid 是产品证据；人工 Pinch 与 Release 单独门禁** |
| Issue | 单个正式 Issue 倾向 | **按根因拆成十个候选 Issue** |
| Benchmark | 同 APK 与 Release 边界不清 | **Benchmark variant 与 Final Release 分层** |

---

## 2. Required 问题整改矩阵

| ID | V1 问题 | 风险 | V2 整改 | 文档位置 | 状态 |
|---|---|---|---|---|---|
| R1 | Pinch“零副作用”与允许 in-flight 继续执行矛盾 | 可能假通过 | 第二指只发起请求；关闭准入；active==0 后才允许第一帧有效缩放；timeout 拒绝激活 | 架构 §4.4；计划阶段2；测试 §12 | 已修订 |
| R2 | Pause fill 后先恢复播放再等待 worker，违反 PLAYING 零副作用 | 播放中仍有 decode/SMB | 新增 PLAY_RESUME_REQUESTED→QUIESCING→PLAYING Gate | 架构 §4.3；计划阶段2；测试 §13 | 已修订 |
| R3 | RenderNode 只按 API 版本分派 | software Canvas/display-list 失效 | 加入 hardware acceleration、init、hasDisplayList、session fault 门禁 | 架构 §8；计划阶段7；测试 RN 系列 | 已修订 |
| R4 | 对 RenderNode GPU 收益表述过强 | 未实测即冻结性能结论 | 改为“绘制命令复用的待验证假设”，必须 OFF/A/B/trace 证明 | 架构 §8/20；测试 §18 | 已修订 |
| R5 | 新 FrameScheduler 可能与现有 postOnAnimation 双循环 | 一帧两次更新、泄漏 | 冻结唯一 Frame Owner；第一版复用现有 coalescer/postOnAnimation | 架构 §6；计划阶段3；测试 FRAME 系列 | 已修订 |
| R6 | frame time 晚帧策略未决定 | 播放头滞后或跳动 | 稳态外推，大 discontinuity 重锚/冻结，不无限追赶 | 架构 §6.2/7；计划阶段3；测试 CLOCK/FRAME | 已修订 |
| R7 | Scene 只是移出 frame path，仍可能无界抢 CPU/GPU | 后台重活仍影响视频 | pure model 单 worker/有界/latest-wins；公共 active/pending/swap 前移 Canvas A，B 只增 record/install | 架构 §11；计划阶段5/8；测试 SCENE | 已三次修订 |
| R8 | 单个巨型 Scene 一张图变化就全量重录 | 周期 spike | L/C/R 水平 tiles，局部 record 和 lease | 架构 §9；计划阶段5/7；测试 CANVAS/RN | 已修订 |
| R9 | Bitmap 所有权、recycle 和 active/pending 共享未定义 | 崩溃或泄漏 | Repository entry + ThumbnailLease/leaseCount；生产路径禁止手工 recycle；RenderNode 持 renderer lease | 架构 §10；计划阶段4；测试 LEASE | 已三次修订 |
| R10 | 多种正交状态压成单一状态机 | 组合缺失/状态爆炸 | 拆为 Playback/Interaction/Scene/Worker/Quality/Lifecycle 六轴 | 架构 §5；测试状态覆盖 | 已修订 |
| R11 | Pinch 期间 zoomBucket/SceneKey 可能连续变化 | 隐藏重绑、缓存爆炸 | ACTIVE 仅临时 density；抬手只提交一个 committed zoom bucket | 架构 §4.4/13；计划阶段2/5；测试 PINCH | 已修订 |
| R12 | OFF=GONE 改变布局和视频 Surface，因果不干净 | 无法证明 renderer 收益 | 增加 RENDER_OFF_FIXED_LAYOUT；PRODUCT_OFF_GONE 独立 | 架构 §3/8；计划阶段1；测试 §2 | 已修订 |
| R13 | 正式 B benchmark 可能中途自动降级 | 标称 B 实际是 A/OFF | 正式窗口固定 renderer/quality；mode drift run 无效 | 架构 §15；计划阶段1/9；测试 §5/16 | 已修订 |
| R14 | 视频掉帧率无可信分母 | 0.1pp 不可重复计算 | 定义可信总帧、派生积分、仅 drops/min 三层证据；不足时 INCONCLUSIVE | 测试 §4.3 | 已修订 |
| R15 | 50ms clock error 冒充屏幕视频帧一致性 | 循环验证 | 分离 clock model 与烧录时间码视觉证据 | 测试 §4.4/4.5 | 已修订 |
| R16 | Seek 250ms 无起止事件 | 结果不可复现 | 起点 current-generation request；终点 restart+位置+新锚点+可用时视频帧确认 | 测试 §4.6 | 已修订 |
| R17 | Jank/FrameTiming 跨 API 直接比较 | 指标不等价 | 只在同设备/API/工具版本比较并记录 metric/version | 测试 §4.1/4.2 | 已修订 |
| R18 | Benchmark APK 与 Final Release 边界不清 | benchmark PASS 冒充发布 | Benchmark variant 与 Final Release 双状态、双复验 | 架构 §15/19；计划阶段10；测试 §8 | 已修订 |
| R19 | 当前项目阶段不是时间线新架构阶段 | 越权推进 | 三份 V2 文档顶部明确新阶段候选、不改变 PROJECT-PROGRESS | 全部文档首页 | 已修订 |
| R20 | 整个路线塞入一个 Issue | 根因和验收混杂 | 父路线 + 10 个根因 Issue | 架构 §18；计划 §4 | 已修订 |
| R21 | 阶段依赖反向：Scene 先于 identity/lease/quiescence | 临时实现后大改 | 重排为 metrics→permit→frame→lease→Canvas→A裁定→B | 开发计划 §5 | 已修订 |
| R22 | 默认一定开发 B | 过度设计 | 阶段6 Canvas A 停止门 | 架构 §3.1；计划阶段6；测试 §17 | 已修订 |
| R23 | 降级链不单调，Canvas 未必更轻 | 降级反而加重 | 性能链、fill 链、renderer fault 分离 | 架构 §14；计划阶段9；测试 §19 | 已修订 |
| R24 | 半屏 guard 被当成固定正确值 | 4×/高 zoom 来不及 | p99 build/record/install + speed + px/sec 动态 guard | 架构 §12；计划阶段8；测试 SCENE | 已修订 |
| R25 | Redroid 证据被过度降级 | 当前产品主环境无法验收 | 目标 Redroid 为有效产品证据；人工 Pinch/Release/hash 独立要求 | 架构 §19；测试 §6/15 | 已修订 |

### 2.1 Local 可实施性第二轮 Required 整改

| ID | Local 发现 | 确定性风险 | 第二轮整改 | 文档位置 | 状态 |
|---|---|---|---|---|---|
| R26 | `activeMediaOperationCount` 未定义范围 | 若包含主播放器持续解码永远不为零；若过窄会漏计 | 冻结为 timeline admission 域离散副作用；主播放器 pause 另设 acknowledgement；UNKNOWN 阻止正式 PASS | 架构 §4.3/13.4；计划阶段1/2；测试 §3/10/12/13 | 已二次修订，待独立复审 |
| R27 | `thumbCancel()`、generation 和 worker callback 被混作 settled | 在途 SMB/decode 仍可能运行 | 冻结 cancel→stream cancel/read return→decode return→stream close→checked release→Native ack 完成链 | 架构 §13.4；计划阶段2；测试 QUI-10～17 | 已二次修订，待独立复审 |
| R28 | 超时后强制 destroy 的线程安全未冻结 | libmpv 明确禁止与同 context 其他 API 并发 destroy | timeout 保持 fail-closed；只允许 owner 在 context 调用结束后安全 destroy | 架构 §4.3/13.4/16；计划阶段2；测试 QUI/RESUME | 已二次修订，待独立复审 |
| R29 | Frame callback 只能早退，不能证明归零 | hidden/detach/release 仍有 pending runnable | 单 owner、单 host、`removeCallbacks`、mini/detail 迁移与 pending=0 测试 | 架构 §6；计划阶段3；测试 FRAME-01～11 | 已二次修订，待独立复审 |
| R30 | 实际 timeline key 固定为 session/play/0/0 | 同 URI 或弱远端版本会误命中 | 每次 file-loaded 递增 mediaLoadGeneration；跨会话按 STRONG/MEDIUM/SESSION_ONLY 决定是否允许 disk hit | 架构 §13.3；计划阶段4；测试 LEASE-01～15 | 已二次修订，待独立复审 |
| R31 | Bitmap 从 decoder 到 cache/View 的所有权转移不明确 | stale/release/swap 可 double recycle 或泄漏 | Repository 单次接收/转移 OwnedBitmap；View/Scene/worker 禁止直接 recycle；lease close 幂等 | 架构 §10；计划阶段4；测试 LEASE-02～15 | 已二次修订，待独立复审 |
| R32 | 阶段1尚无 tracker/Scene 却要求输出对应计数 | 数值0会冒充已测量 | 所有未实现指标输出 `available=false/NOT_IMPLEMENTED`，关键 UNKNOWN/不可用字段阻止 complete | 计划阶段1；测试 §5/22/24 | 已二次修订，待独立复审 |
| R33 | TL-PERF-02 未显式纳入第一方 Native settle 范围 | 后续实现会越界或再次绕过真实静默 | TL-PERF-02 定为单独三级风险；可改第一方 headless/JNI/stream settle 适配，严禁混入 TL-PERF-01 或第三方仓 | 计划 §3/4/阶段2 | 已二次修订，待独立复审 |
| R34 | 当前 mpv 下载未 pin，checkout 无对应源码 | 上游 `master` 合同可能不等于 APK 内实际 `libmpv` | 已被 R52/R55 收敛：完整 `MPV_PROVENANCE_MANIFEST` 缺失时阻断整体 Architecture Freeze，不只阻断 Native 切片 | 架构 §13.4/Freeze；计划阶段0/2；测试 §5/21/24 | 已被 R52/R55 取代 |

### 2.2 三路独立复审第三轮 Required 整改

2026-08-24 的架构、治理和测试合同三路只读复审分别裁定
`ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`、`LOCAL FEASIBILITY REVIEW: BLOCKED` 和
`TEST CONTRACT REVIEW: CHANGES REQUIRED`。第三轮整改如下；“已整改”只表示候选文档已改，
仍须以新哈希重新复审，不能自行升级 PASS。

| ID | 独立发现 | 确定性风险 | 第三轮整改 | 状态 |
|---|---|---|---|---|
| R35 | callback pending 未进入成功条件，`finally active--` 与 Native settle 冲突 | callback/Bitmap 滞留时假静默 | 加入 resource-bearing callback token/count；撤回/消费并释放前不得 quiesced；close 仅由匹配 settled ack 调用 | 已整改，待复审 |
| R36 | pause ack、Scrub、Native result 缺同一请求身份 | 旧/乱序事件放行新请求 | 冻结 request/operation/media/admission/gesture/owner identity 与带来源 pause ack；Scrub 单独 settle | 已整改，待复审 |
| R37 | Native settled ID 未绑定 Host/QA 可执行 seam | 只证明 read 返回却冒充完整 release | 冻结 phase-barrier Host runner、QA JNI seam、ack payload 和 Candidate/Release seam-absence sentinel；当前 runner 明记 NOT_IMPLEMENTED | 已整改，待复审 |
| R38 | availability、invalid 与 FAIL 无逐 case 合同 | 0 冒充测量或合同失败被排除 | 指标结构化；prefix defaults + per-ID registry；FAIL/required invalid 均非零并保留结果 | 已整改，待复审 |
| R39 | Test ID 无 layer/class/command/observable/terminal 映射 | 清单不可执行 | 冻结 Test Contract Registry；真实 JVM filter task 为 `testDefaultQaUnitTest`，未来 task 未创建前不得写 PASS | 已整改，待复审 |
| R40 | 旧测试依赖源码字符串、poll/sleep 或相反 immediate-resume 合同 | 历史 GREEN 假通过 | 要求先转 RED，改用 virtual clock/fake executor/main queue/Native barrier；watchdog 不作正确性事件 | 已整改，待复审 |
| R41 | Frame cancel 只早退，无 scheduler token/pending 观测 | 生命周期后仍有 runnable | 可注入 scheduler + token + posted/removed/executed/pending/host snapshot | 已整改，待复审 |
| R42 | Bitmap/RenderNode 释放线性化点不清 | use-after-recycle/double release | 全时间线禁止手工 recycle；entry state/disposer 一次性；RenderNode 停止未来 draw/discard 后释放 renderer lease | 已整改，待复审 |
| R43 | OFF_FIXED 只测尺寸 | Surface/composition 污染因果比较 | LayoutFingerprint + MPV Surface bounds/crop/z-order/visible area + 目标 composition；漂移使整组 invalid | 已整改，待复审 |
| R44 | actual renderer 可回显请求参数 | mode drift 假证据 | 只由真实 draw/install 写 renderer generation/implementation/frame；首尾、transition、缺样本可追溯 | 已整改，待复审 |
| R45 | mode/state/result 多套名称与自由文本 | 跨文档/机器结果漂移 | 架构增加规范枚举域；结果 verdict 固定枚举 | 已整改，待复审 |
| R46 | QA/Candidate/ReleaseCheck/Benchmark 无本路线工件闭环 | archive Debug 工件冒充 benchmark/release | 冻结四类产物与 manifest；`:timelineBenchmark` 未创建前明确 NOT_IMPLEMENTED | 已整改，待复审 |
| R47 | 阶段2 Pinch Gate 未修改 View，ACTION_UP 可抢先应用 zoom | ack 前已改变模型 | `TimelineStripView` 前移阶段2输入门；只缓存 raw samples；早结束/timeout 丢弃并恢复基线 | 已整改，待复审 |
| R48 | browser/timeline 共用全局 headless，无 owner handoff/永久卡住终态 | 错归属、复用未 settled context | owner token + 独占 handoff + `STUCK_QUARANTINED`；失败只允许 placeholder/禁用 fill | 已整改，待复审 |
| R49 | 公共 SceneWindow/swap 延后到条件式 B | Canvas A 无法独立满足合同/停止 | 有界 latest-wins、active/pending/swap/lease handoff 前移 Canvas A；B 仅 record/install/guard | 已整改，待复审 |
| R50 | generation 与跨会话 key 混合，MEDIUM 规则矛盾 | 永久 miss 或旧图误命中 | 拆 MediaInstanceKey/MediaContentVersionKey；root binding；当前 SMB 固定 SESSION_ONLY | 已整改，待复审 |
| R51 | 技术阶段顺序可能被当自动授权 | 越过外环4 | 每阶段统一六项 Gate；当前明确 STAGE 0 ONLY；所有“进入”改为提请且停止 | 已整改，待复审 |
| R52 | mpv provenance 与工具版本作用域不明 | TL-PERF-01 绕过或死锁、结果不可复现 | 明确 mpv provenance 阻断整体 Architecture Freeze；工具/schema/query 版本未锁定则 UNRESOLVED | 已整改，待复审 |

### 2.3 第三版独立复审残留整改

第三版精确哈希复审仍裁定三路 `CHANGES REQUIRED`；第四轮只收敛以下残留，不扩大实现范围：

| ID | 独立发现 | 确定性风险 | 第四轮整改 | 状态 |
|---|---|---|---|---|
| R53 | pause ack 有 Boolean 但成功谓词未要求 true | `pause=false` 可能放行 Pinch/Resume | 有效 ack 必须身份/来源/时间匹配且 observed=true；当前身份 false 只作失效事件，并增加 false-only/true→false/旧 false 测试 | 已整改，待复审 |
| R54 | 所有 operation 被要求携带 headless token | Scrub 只能伪造 owner 或在无 headless 时失效 | owner 改为 `MAIN_PLAYER`/`HEADLESS(token)`/`REPOSITORY(ownerId)`/`NOT_APPLICABLE` tagged identity；origin/owner mismatch 为稳定 FAIL | 已整改，待复审 |
| R55 | mpv provenance 字段在正文、Freeze 与阶段间强弱不一 | 可漏 patch set 或 APK-entry hash 后误判满足 | 架构定义唯一 `MPV_PROVENANCE_MANIFEST`；计划、测试、Freeze 与本表只引用该 schema；R34 明记被取代 | 已整改，待复审 |
| R56 | Benchmark 版本同时写成“当前锁定”和 UNRESOLVED | deadline metric 看似已冻结 | 改为 TL-PERF-01 Freeze 后使用届时锁定版本；当前明确 UNRESOLVED/unavailable | 已整改，待复审 |
| R57 | Pinch 成功条件在架构流程与最终摘要不一致 | 实现可能选择漏 Native/callback/open 的较弱谓词 | 定义唯一 `PinchActivationGate`；其早期 per-operation Native 描述已被 R66 的 request-level 归约和 R71 的 Gate-only 输入合同取代 | 已被 R66/R71 取代 |
| R58 | Registry 无 issue/stage 的 expected required ID 反向集合，且缺 CANVAS/DEG/LIFE defaults | 缺失、重复或旧结果仍可聚合 PASS | 增加 `requiredForGate`、expected ID set/hash/run-context identity；每个必需 ID 必须恰有一个本轮结果，并补齐三组 defaults | 已整改，待复审 |
| R59 | requested/actual 域、NOT_IMPLEMENTED、非 PASS 退出和 leaseCount 名称仍漂移 | 机器结果歧义或假绿 | 分离模式域；CaseVerdict 纳入 NOT_IMPLEMENTED；required case 仅 PASS 为零退出；稳定 FailureReasonCode；统一 leaseCount | 已整改，待复审 |

### 2.4 第四版独立复审残留整改

第四版精确哈希复审仍裁定三路 `CHANGES REQUIRED`；第五轮只收敛以下时序、provenance 和
runner 合同，不进入实现：

| ID | 独立发现 | 确定性风险 | 第五轮整改 | 状态 |
|---|---|---|---|---|
| R60 | Pinch Gate 无交互存活条件，ACTIVE 后 pause=false 无迁移 | 抬手后迟到 ack 激活；播放中继续缩放 | 增加不可复用且可撤销的 `PinchInteractionToken`、双指存活条件和 ACTIVE 失效回 QUIESCING；补迟到 ack 与 pause=false 测试 | 已整改，待复审 |
| R61 | 播放恢复仍复制多个较弱子谓词 | headless open/callback 未归零也可能恢复 | 定义唯一 `PlayResumeGate`；架构、计划和测试只引用完整合取条件 | 已整改，待复审 |
| R62 | Native ack/QA sentinel 漏 origin、gesture 和 operation identity | 错误 ack 无法被 runner 区分 | 定义唯一 `NativeSettledAcknowledgement` schema；Host/QA/report/registry 只引用它，并补 wrong identity 测试 | 已整改，待复审 |
| R63 | provenance 只有不透明 hash，工件和 external→APK 绑定不可复算 | 形式完整但来源无法验证 | 规定 SHA-256/canonical JSON、patch/build manifest 与 artifact、packaging transform chain 和机器验证报告 | 已整改，待复审 |
| R64 | `MET-12` 复制较弱 provenance 字段子集 | 完整 manifest 缺失仍可单测 PASS | 改为只引用经完整 schema、工件和绑定校验通过的 `MPV_PROVENANCE_MANIFEST` | 已整改，待复审 |
| R65 | requiredForGate 可临时降 optional，聚合器本身无反例证据 | 困难 case 被移出 expected set 后假绿 | applicable ID 默认 required；optional 只能由 Freeze 前谓词产生；任意执行 FAIL 非零；新增 MET-13～21 与结果 hash/集合核对 | 已整改，待复审 |

### 2.5 第五版独立复审残留整改

第五版精确哈希复审仍裁定三路 `CHANGES REQUIRED`；第六轮继续只修候选合同：

| ID | 独立发现 | 确定性风险 | 第六轮整改 | 状态 |
|---|---|---|---|---|
| R66 | Gate 只要求存在一个成功 Native ack，zero-target 又无合法 operation identity | 多操作一成一败仍放行；零目标伪造 ID | 保留 per-operation ack，新增绑定冻结 target set 的 request-level `QuiesceResult`；失败粘性压过成功，zero-target 用空集 `ALREADY_QUIESCED` | 已整改，待复审 |
| R67 | Gate 必需操作数未进入同一不可变 snapshot | 多次分读可拼出虚假 true | 扩展为完整 `TimelineGateSnapshot`，同一串行线性化、纯函数判定、提交时校验 snapshotVersion；补 TOCTOU 测试 | 已整改，待复审 |
| R68 | 自定义 canonical JSON 未冻结完整字节规则 | 独立实现语义相同但 hash 不同 | 采用 RFC 8785；冻结 patch 路径 NFC/分隔/排序与 raw byte hash；增加 golden fixture | 已整改，待复审 |
| R69 | provenance manifest 无外部不可变 root | 不同 case 可混用不同 manifest/report 后聚合 | 新增无自引用 `provenance-evidence-envelope.json` 和外部 hash；run-context 明确排除 envelope 以避免循环；所有 provenance case/APK 必须同一 hash 对 | 已整改，待复审 |
| R70 | optional predicate 输入域与初始 applicable→required 反例不完整 | 冻结前仍可把困难 case 声明 optional | 限定 API/环境/获批路线和稳定 reason；记录 predicate 输入；MET-29 拒绝 applicable=true/required=false；artifact 输入已由 R72 进一步移除 | 已被 R72 收紧并复审关闭 |

### 2.6 第六版独立复审残留整改

第六版精确哈希复审中，治理与 provenance 视角通过，但架构/测试合同视角仍发现三个
Required；第七轮只修这些执行层绕过点：

| ID | 独立发现 | 确定性风险 | 第七轮整改 | 状态 |
|---|---|---|---|---|
| R71 | `RESUME-11`/`PINCH-16` 仍复制 per-operation Native 条件 | reducer 单测通过时，Gate runner 仍可绕过 request-level 失败粘性和 target set | 两个 case 只引用完整 Gate 与匹配成功的 request-level `QuiesceResult`；明确 per-operation ack 仅是 reducer 输入 | 第七版独立复审关闭 |
| R72 | `NOT_PRESENT_ARTIFACT` 可令本应 required 的 owning-stage case 变 optional | 缺 runner/seam/artifact 可从 expected set 消失并假通过 | 从 applicability 输入/原因域删除 artifact 缺失；缺失仍保留 required ID，以非零 `NOT_IMPLEMENTED`/`NOT_RUN`/`BLOCKED` 结束；增加 MET-32 | 第七版独立复审关闭 |
| R73 | evidence envelope/hash 对未贯穿开发计划 Freeze、停止条件和 DoD | 执行者可只补 manifest 而遗漏防跨 case 混用的外部根 | 在阶段 0、Native sub-slice、强制停止和 DoD 统一要求 envelope/hash 对；缺失、漂移或跨 case 混用非零终止 | 第七版独立复审关闭 |

### 2.7 第七版精确哈希独立复审结论

2026-08-24，三个互相独立的只读视角核对以下第七版精确 SHA-256：

| 文档 | 独立复审输入 SHA-256 |
|---|---|
| 架构 | `182903340E6DC668E6F86E04D8D04FDEF31B8E16203B2C47A9C23CCC0D2E2EB2` |
| 开发计划 | `A9FD7CCD709D2496BCC6220FE516B4EA3F653ADC188E55479C9B9CEF299C752A` |
| 测试计划 | `AC41EBDA8D6ADC1D8AA0BF2DAEB64F763B237A019E751ED23733455C947F44C5` |
| 整改对照 V7 | `70C5B1828A06ABB6F28AD7DA37F12D430C003BA367778F3F885EEC7D2CE44FEB` |

复审结果：

- 架构视角：R71 关闭，无 Critical/Required，`ADVERSARIAL V2 REVIEW: PASS`。
- 治理/provenance 视角：R73 关闭，无 Critical/Required，`ADVERSARIAL V2 REVIEW: PASS`。
- 测试合同视角：R71～R73 关闭；226 个自动化定义和 22 个 RT 矩阵共 248 个唯一 ID，
  无重复、无序号缺口、15 个前缀均有 group defaults；`TEST CONTRACT REVIEW: PASS` 和
  `ADVERSARIAL V2 REVIEW: PASS`。

保留两个非阻断 Optional：Native sub-slice 局部句子没有重复列出全局停止条件中的“重复、字段
互换”；这不改变全局 fail-closed 合同。R57 的历史 per-operation 描述已在本版标记被 R66/R71
取代。未发现新的高置信度假通过路径。

正式裁决：

```text
ADVERSARIAL V2 REVIEW: PASS
```

此 PASS 只针对上述精确哈希候选合同的静态复审，不等于 Architecture Freeze、Local 可实施性
PASS、Issue Open/scope Frozen、阶段批准、用户 slice 授权、实现授权或任何运行证据 PASS。

---

### 2.8 Stage 0C closure 后的当前 V9 复审整改

Stage 0C final run `20260824T124100Z` 已由第 17 轮独立只读审核确认
`STAGE 0C PROVENANCE CLOSURE: ALLOWED`。该结论改变了 provenance 事实状态，但没有自动改变
四件套的当前复审状态；V7 的 PASS 不能跨哈希复用。

| ID | 当前发现 | 风险 | 最小整改 | 状态 |
|---|---|---|---|---|
| R74 | 架构/计划/测试及 Local 报告仍同时保留旧 Stage 0B `INCONCLUSIVE` 与 Stage 0C `PROVEN`，且没有统一结果根 hash | 已关闭的 provenance 缺口继续错误阻断，或旧 PASS 被误用于新候选 | 四件套和 Local 报告统一 run、manifest、machine report、context 与 envelope hash；旧 Stage 0B 只保留历史标记；当前结果必须保守记录 packaged API 适用性与当前 HEAD→APK 身份 | 文档同步已完成；端到端独立重算仍未闭合 |
| R75 | Local feasibility 把“当前目标机制尚未实现”与“当前工程/API 是否可实施”混成一个 verdict | 形成“Local PASS 前禁止实现、实现前拒绝 Local PASS”的流程死锁 | 分列 `LOCAL FEASIBILITY`、`CURRENT IMPLEMENTATION/RUNTIME`、`DEVELOPMENT ENTRY`；Architecture Freeze 只冻结静态合同，不要求 seam 先实现；当前分别为 `CHANGES REQUIRED`、`NOT_IMPLEMENTED/NOT_RUN`、`BLOCKED` | 三层分离已完成；Freeze 死锁解除仍待本版复审 |

说明：R74 行中的“旧 Stage 0B `INCONCLUSIVE`”是本轮整改前的问题记录，用于解释为什么需要 Stage 0C；它不表示当前候选四件套仍采用该旧结论。当前 provenance 状态只能按上面的 Stage 0C 分层结果读取，四件套和 Local 报告是否通过仍须以当前精确哈希的独立复审为准。

Stage 0C 还应与静态 API 适用性分层记录：

```text
SOURCE_TO_BINARY_BINDING: RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN
BINARY_TO_APK_BINDING: PROVEN
PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE
FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED
RUNTIME_SETTLED_BEHAVIOR: NOT_RUN
```

当前 V9 候选正式状态：

```text
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
ARCHITECTURE FREEZE: NOT FROZEN
TL-PERF-01 ISSUE: NOT CREATED / NOT FROZEN
USER SLICE AUTHORIZATION: NOT CONFIRMED
```

---

## 3. 文档质量问题整改

| 问题 | V2 处理 |
|---|---|
| 章节编号重复/错序 | V2 重新编号；计划阶段为 0–10，后续通用章节单独编号 |
| `DiscontinuityReason` 重复 | 统一为 `TimelineDiscontinuity` 候选 |
| 测试 ID 重复 | V2 使用分组前缀，所有 ID 唯一 |
| NoThumb/NoThumbnail 命名混用 | 不再作为性能主链；统一为 fill enable/disable 独立状态 |
| “掉帧率相对增量”含义不清 | 统一为“百分点增量”，并定义分母层级 |
| 缺少术语和迁移映射 | 架构加入状态、模式、现有组件迁移表 |
| 缺视觉测试 | 测试加入 Visual Golden / Pixel Diff |
| 路径普通哈希可能反查 | 使用每次 run 随机 salt 的 HMAC 标识 |
| 环境控制不足 | 固定 locale/font/theme/动画/刷新率/power/host load |
| Redroid 宿主变量缺失 | 记录镜像、kernel、cgroup、CPU/GPU、显示/scrcpy 路径 |

---

## 4. V2 仍然不能自动解决的事项

以下必须由 Local 可实施性或目标环境数据确认，V2 没有伪造答案：

1. 当前 MPV 是否能提供可信总帧分母；否则视频掉帧率 gate 只能 INCONCLUSIVE。
2. 当前 SDK/AGP 下 RenderNode record 的安全 owning thread 和生命周期。
3. 目标 Redroid 的自然 jank/thermal/host 噪声范围。
4. Pinch 和播放恢复 quiescence 的真实 p95/max 延迟。
5. Canvas A 是否已经足够。
6. B 是否真的优于 A。
7. 动态 guard 的初始和最终标定值。
8. allocation slope 的具体硬阈值。
9. Benchmark variant 与正式 Release 的最终构建签名方案。
10. headless stream cancel→read return→close→release 的目标 Redroid p95/max，以及超时后的产品提示。
11. 当前第一方 Native settle 适配能否在不修改第三方 mpv/libsmb2 仓的情况下通过 Host、Native 和目标 Redroid 门禁。
12. 当前 `mpv v0.41.0-UNKNOWN` 二进制对应的完整 `MPV_PROVENANCE_MANIFEST`。
13. Macrobenchmark/JankStats/Tracing/Perfetto 的兼容版本、schema 和 query hash。
14. headless owner 永不返回时是否存在不依赖进程终止的可控上限；否则保持 BLOCKED。

这些不是“待用户做技术选择”，而是需要工程验证的数据问题。

---

## 5. 下一次独立复审入口

复审者应优先主动推翻：

- Pinch 请求和有效窗口是否仍有语义漏洞；
- play resume 是否可能死锁或造成不可接受延迟；
- permit/active tracker 是否覆盖 Native/SMB 真正执行边界；
- active count 范围是否既不包含主播放器持续解码，也没有漏掉 timeline-origin side effect；
- timeout fail-closed 是否存在无法退出播放页的产品死锁，owner-thread settle 与 UI 恢复是否解耦；
- request/operation/media/admission/gesture/owner identity 是否在所有 ack 上一致；
- resource-bearing callback 是否在成功结果前真正撤回/消费并释放；
- stream `cancel_fn/read return/close_fn` 的 acknowledgement 是否真实绑定当前 headless origin；
- 唯一 Frame Owner 是否能在真实代码中实现；
- 无手工 recycle 与 renderer lease/display-list release 顺序是否可证伪；
- 同 URI 重载、根重绑、同 size/mtime 和 `SESSION_ONLY` 是否仍可能错误复用；
- Canvas A 停止门是否可被真实执行；
- OFF_FIXED 是否真的保持 composition 不变；
- actual renderer 是否只来自真实 draw/install，availability/FAIL/INVALID 是否有机器终态；
- drop rate 分母是否可实现；
- B 条件启动是否仍有隐性默认承诺；
- Issue 拆分是否过细或仍混根因。

最终裁决必须选择：

```text
ADVERSARIAL V2 REVIEW: PASS
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
ADVERSARIAL V2 REVIEW: BLOCKED
```

文档状态：`V2 REMEDIATION STATUS: CHANGES REQUIRED — REVISION CANDIDATE / NOT FROZEN`
