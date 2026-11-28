# redroid_player 六阶段PR执行索引

日期：2026-11-28（Asia/Shanghai）。任务状态：`TASK_PLAN_ONLY`。

用户已要求现在建立全部六个阶段PR，并让Codex按阶段开发。每个Draft PR先提交一份完整执行任务书，之后继续在该PR承载本阶段实现、测试、整改和证据。**预建任务PR不是代码完成、Implementation Freeze或阶段PASS。** 本索引不修改现行治理、项目红线或原有冻结范围。

## 1. 总入口与当前起点

- [总审核与交付计划PR #32](https://github.com/YAQINHUANG/redroid_player/pull/32)：六个实际PR编号、链接、状态和当前唯一下一步的导航入口。
- [总阶段计划](2026-11-23-phased-delivery-plan-chatgpt.md)：产品范围、阶段顺序、估算和既有Issue归属。
- [云Codex交接与完整启动提示词](2026-11-28-cloud-codex-handoff-chatgpt.md)：在云工作区接续既有PR，不重新建同阶段分支。
- [项目进度事实源](../../PROJECT-PROGRESS.md)第43节：本次任务安排事实；原审核证据与历史设备结果保持原等级。

本次读回的产品分支是`codex/tl-perf-01-stage1-20260903`，产品HEAD为`ccba27f067d138cd4b6b9cd92bc27125f8aa723f`；总计划更新前HEAD为`85bee47c854792d7f341afc0e5e292df8042d2ed`。这些只标识本次安排输入，不要求后续回退到旧提交。每次接续都读取GitHub实际HEAD、四个治理入口和既有PR状态。

下一步仅为**阶段1的真实环境核实、方案/Freeze核对及已批准范围实施**。阶段2–6先保留任务书，等前阶段当前有效通过才开始生产改动。所有初始实施、测试、正式审核和交付勾选项均未完成。

## 2. 六个阶段与候选分支

实际PR编号由GitHub创建结果确定，见总PR #32的六行列表。下表用唯一分支和任务书标识阶段，避免把PR编号猜成阶段编号。

| 阶段 | 完成后应交出的结果 | 有效工程日 | 唯一候选分支 | 任务书 |
| --- | --- | --- | --- | --- |
| 1 可重复构建 | 当前代码能重新构建成来源清楚、可复核的测试包 | 2–4 | `codex/delivery-stage-01-build-20261128` | [阶段1清单](https://github.com/YAQINHUANG/redroid_player/blob/codex/delivery-stage-01-build-20261128/docs/superpowers/plans/delivery-20261128/stage-01-reproducible-build-chatgpt.md) |
| 2 数据安全 | 文件操作失败、取消或并发变化时不误删误写 | 4–7 | `codex/delivery-stage-02-data-safety-20261128` | [阶段2清单](https://github.com/YAQINHUANG/redroid_player/blob/codex/delivery-stage-02-data-safety-20261128/docs/superpowers/plans/delivery-20261128/stage-02-data-safety-chatgpt.md) |
| 3 播放与时间线 | 暂停恢复、跳转、缩放、换片和重开稳定 | 6–10 | `codex/delivery-stage-03-playback-20261128` | [阶段3清单](https://github.com/YAQINHUANG/redroid_player/blob/codex/delivery-stage-03-playback-20261128/docs/superpowers/plans/delivery-20261128/stage-03-playback-timeline-chatgpt.md) |
| 4 全功能收尾 | 首页、收藏、字幕音轨、文件、压解和TXT操作完整可用 | 2–4 | `codex/delivery-stage-04-functions-20261128` | [阶段4清单](https://github.com/YAQINHUANG/redroid_player/blob/codex/delivery-stage-04-functions-20261128/docs/superpowers/plans/delivery-20261128/stage-04-product-functions-chatgpt.md) |
| 5 综合验收 | 同一候选经长时间播放、网络故障与复杂操作验证 | 3–5 | `codex/delivery-stage-05-runtime-20261128` | [阶段5清单](https://github.com/YAQINHUANG/redroid_player/blob/codex/delivery-stage-05-runtime-20261128/docs/superpowers/plans/delivery-20261128/stage-05-runtime-performance-chatgpt.md) |
| 6 正式交付 | 精确签名候选、保留配置升级、回滚说明和用户验收后发布 | 1–2 | `codex/delivery-stage-06-release-20261128` | [阶段6清单](https://github.com/YAQINHUANG/redroid_player/blob/codex/delivery-stage-06-release-20261128/docs/superpowers/plans/delivery-20261128/stage-06-release-delivery-chatgpt.md) |

合计18–32有效工程日，约4–7工作周，不计外部材料、设备、网络、授权和正式审核等待；阶段1结束后重估。已有实现按当前回归复用，避免重复开发。工具和流程改动只服务于当前构建/交付缺口，不扩写长期编排系统。

## 3. 阶段PR怎样接续

### 3.1 初始结构与唯一写入位置

总PR #32继续以产品开发分支为base，只承载总审核、计划和交接。阶段1以总计划分支为base；阶段2以阶段1候选为base，依次到阶段6。每个阶段初始化提交只新增本阶段任务书，继承原产品代码与前序任务书，不把后续工作预先勾为完成。

阶段实现只写入自己的候选分支，不混入#32。各阶段PR不逐层合回父分支，不预置自动合并，不强推/重写历史。候选之间的普通merge用于承接已审成果，与合并GitHub PR到稳定分支是不同动作；最终稳定目标仍由阶段1核对分叉、阶段6按RC合同确认，不能把阶段6→阶段5误认为正式交付。

### 3.2 阶段1开始

1. 读取GitHub的#32、阶段1PR、产品分支和默认分支最新状态，保护已有WIP。核对四入口及较新治理/进度差异。
2. 检出既有阶段1候选，核对它继承的总计划及产品源码身份。若产品/计划分支已前进，先核对差异、风险和有效审核，不机械使用本索引旧SHA。
3. 完成环境核实和适用正式方案复审、Local可实施性、Freeze。已有有效范围直接复用；缺失项按既定入口补齐，不能用任务书或内部Agent审核冒充正式门。
4. 门齐备后只实施阶段1；在同一PR持续保存已审切片、必要测试与真实阻断，不再创建另一份阶段1PR。

### 3.3 阶段2–6开始

1. 前阶段必须已经完成必需验证，当前Review/Fix SHA取得有效Web B和Web A阶段结论；仅有PR、已推送代码或内部审核不够。
2. 重新读取前阶段候选head与已审SHA、下一阶段Freeze及设备/数据边界。父分支若已前进，先重新判定审核是否仍有效，不能自动把“最新”当成“已通过”。
3. 在下一阶段既有候选分支中，使用保留历史的普通merge承接**精确的前阶段已审SHA**，记录父SHA和接续commit。冲突由负责人处理并做相关回归/独审；不用最初预建的旧代码继续，也不force push。
4. 核对接续结果、影响面和本阶段有效范围，再开始本阶段实现。下游已开始后，上游需补改则停止受影响续行，按原合同复审并重新接续，不能让两条源码事实并行漂移。

## 4. 每个阶段留下哪些结果

任务书给出具体场景，阶段PR正文保持一份短状态表：

| 项目 | 初始状态 | 阶段完成时的证据 |
| --- | --- | --- |
| 任务书与范围 | `TASK_PLAN_ONLY` | 本阶段任务书和有效Freeze引用、产品结果与非目标 |
| 实现 | `NOT_STARTED` | 实际变更、基线/Review SHA、适用Issue；不用自动关闭语句 |
| 必需验证 | `NOT_RUN` | 当前源/包/运行环境、用例集合、结果与失败原件索引 |
| 独立代码审核 | `NOT_RUN` | 作者外审查、整改和复测结果；不替代正式Web B |
| 正式阶段验收 | `NOT_RUN` | 当前SHA有效Web B→Web A；有条件/阻断不得擅自升级 |
| 下一阶段 | `WAITING` | 全部退出门满足且下一阶段有效Freeze可复用后才可实施 |

每个失败记录“已完成什么、缺什么、阻断哪个门、恢复后第一步”。阶段内小问题本地闭环，不逐项重做总体方案；同一阶段完成后集中提交正式审核。前阶段的数据、Native、真实SMB、人工双指等既有硬门不挪到阶段5。

可脱敏文本证据进入GitHub；APK、SDK、凭证、私钥和设备导出物不入源码库。大产物给受控取得位置及摘要。历史原件缺失如实标注，不制造来源或把历史测试包当当前验收。

## 5. 最终交付边界

5555永远只读，5556操作与真实NAS/SMB写入仍须明确范围授权和新鲜准入，不删用户媒体、不清既有配置。JNI/锁/generation/取消/错误码与Pinch红线不变。Host、自动手势、Redroid和Debug各按其实际等级记账。

六个任务PR的建立不触发设备或云任务，不授权额外消费，不创建新的正式缺陷Issue，不进行merge、Tag、Release或Close。新正式问题仍走既定生命周期；现有Issue只在其C15条件全部满足后关闭。

本次是任务组织修订：旧报告、原始证据及2026-11-23计划原件的哈希继续按原提交解释。当前计划与交接的修订身份以本次Git提交为准，不把旧文档独审扩展为本次正式阶段审核。
