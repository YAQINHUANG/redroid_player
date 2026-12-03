# 2026-10-11 交付整改设计审核与 C4 裁决

**修订历史:**

- V1 (2026-10-11): 记录 Web A/B 原始裁决、Astra 独立计划审查、Local C4 与 C5 Freeze 决定；区分设计可实施与尚未运行的业务验证。
- V2 (2026-10-11): 记录 C6 已创建且保持 OPEN 的 F-02 Issue #17、S1 RED 测试准备授权及尚未运行状态；补全网页 Project Chat 链接和初始 WIP/Stage0C 证据归属边界。
- V3 (2026-10-11): 将测试状态明确为 C5/C6 时点快照；后续 C7 执行状态按时间另行记录，避免覆盖 Freeze 证据。

## 裁决

```text
C2_WEB_A: APPROVED_OPINION_RETAINED
C3_WEB_B: CHANGES_REQUIRED_RETAINED
LOCAL_WB_B_REQUIRED_01: DESIGN_CLOSED
LOCAL_WB_B_REQUIRED_02: DESIGN_CLOSED
C4_LOCAL_FEASIBILITY: IMPLEMENTABLE
C5_FREEZE_REFERENCE: C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1
SCOPE_X: X-DELIVERY-REMEDIATION-20261011-32db9a04-V1
IMPLEMENTATION_AUTHORIZED: YES_WITHIN_SCOPE_X
BUSINESS_TESTS_BUILDS_DEVICE_ACCEPTANCE_AT_C5_FREEZE: NOT_RUN
TARGET_SHA: NOT_CREATED
GATED_CANDIDATE_SHA: NOT_CREATED
RC_FINAL: NOT_CREATED
```

Web B 的原始 `CHANGES_REQUIRED` 保持不变。Local 按独立审查后的 V6 设计，逐项闭合 WB-B-01 和 WB-B-02；这是本地设计裁决，不改写成 Web PASS。Astra 独立计划审核与 Local C4 判定范围可实施，业务行为仍须在各切片实际执行 RED、最小实现、GREEN 和独立代码审核。

## 基线和审查责任

审查基线为 `codex/tl-perf-01-stage1-20260903`、SHA `32db9a0440f7a5ba237477dafdacb7399239a961`，tree `a817177cceb134744b3e3f517f6ec20c8099526d`；当时 upstream 与基线相同。初始清单记录 528 项：527 个文件合计 30,918,753 字节，另有一个未遍历的 `.worktrees/c7-baseline-4d779f3d/` 目录。PRD V13 是既有修改，按本次交付关系逐项审核归属；不擅改、删除或混入无关工作。完整范围和文件路径见[冻结计划](../plans/2026-10-11-delivery-remediation-plan.md)。

Astra 审查者为本任务内部独立子代理 `plan_safety_review`（GPT-6 Astra/high），未参与本地计划撰写。该审查没有网页 Chat URL 或逐字原文，不提供虚构链接或哈希。主编排 Local Codex 对其审查结论和当前基线作最终技术裁决。网页意见来源为普通 Chat、Project-only 项目和 Pro 模型；其会话引用及原文哈希如下。

| 角色 | 原始结论 | Chat URL | 保留副本 | SHA-256 |
| --- | --- | --- | --- | --- |
| Web A | `APPROVED` | [Project Chat](https://chatgpt.com/g/g-p-6a8e91d47ab881919b40ed865dbff222-redroid-player-web-a/c/6acaef9c-4fb0-83e9-b931-23b129952ea8) | [web-a-design-response.txt](../../provenance/delivery-20261011/web-a-design-response.txt) | `CF94DF5CFB40ABDF6B8E478423CA48C66B011E60FF8722C17304B0C612EE02A6` |
| Web B | `CHANGES_REQUIRED` | [Project Chat](https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6acaf27b-c324-83ea-a0a9-2a2aab889e9c) | [web-b-design-review-response.txt](../../provenance/delivery-20261011/web-b-design-review-response.txt) | `E54507531EB23DC555E6152AF79790B8F0524571EC73906466C7EB6ED6B20D60` |

Web A/B 响应副本是原文的字节级复制，原始 `.ai/handoffs` 文件保持不变。Web B 在精确基线上的完整逐项裁决可由 Chat、响应副本和哈希复核；本地补充不得覆盖其 C3 结果。

## 初始 WIP 与 Stage0C 证据归属

初始未跟踪清单含 525 个 Stage0C 路径项：4 个根脚本、8 个原有 `.pyc`、1 份合同，以及 36 个 run 目录中的 512 项材料；另外两项是 9 月 8 日与 9 月 23 日审核报告。八个 `.pyc` 不纳入提交，未知 worktree 不遍历、不移动、不删除；其余旧项继续原位保护，相关原始差异须审核后再精确纳入，不要求窄修 Freeze 前证明每个旧 run 的业务内容。

当前已跟踪文档/工具直接引用了以下证据，因此这些引用目标必须在最终归属时保持闭合：

- `docs/PROJECT-PROGRESS.md:28` 引用 `docs/provenance/timeline-v2-stage0c/c7-tl-perf-01-hwc-frame-binding-contract.md`。
- `docs/provenance/timeline-v2-stage0c/README.md` 引用 `stage0c_rebuild.py`、`stage0c_verify_apk.py`、`stage0c_finalize_evidence.py`；三者导入 `stage0c_common.py`，所以该模块也是必要依赖。
- `docs/provenance/timeline-v2-stage0c/README.md` 与 `docs/timeline-realtime-rendering-local-feasibility-review.md` 引用 `runs/20260824T124100Z/`；本地评审另引用该目录的 `review-identity-amendment.md`。该 run 初始包含 25 个文件，候选明细如下：

  ```text
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/apk-binding-verification.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/meson-runtime-entry.py
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-driver-plan-operand-map.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-link-operand-map.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-link-replay-log.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-object-digests.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-provenance-machine-verification.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-provenance-manifest.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-recovered-build-manifest.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-resolved-link-trace.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/mpv-source-materialization.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/provenance-evidence-envelope.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/review-identity-amendment.md
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/run-context-identity.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/stage0b-contract.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/stage0c-historical-link-command.txt
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/stage0c-link-command.txt
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/stage0c-recovery-link-command.txt
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/stage0c-run-summary.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/tool-source-snapshot.json
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/tool-sources/stage0c_common.py
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/tool-sources/stage0c_finalize_evidence.py
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/tool-sources/stage0c_rebuild.py
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/tool-sources/stage0c_verify_apk.py
  docs/provenance/timeline-v2-stage0c/runs/20260824T124100Z/toolchain-lock.json
  ```

9 月 8 日、9 月 23 日审核报告是本次交付的历史需求证据，正式计划直接引用它们；报告及必要 Stage0C 文件必须逐项审核原始差异、敏感信息和本次交付归属，再纳入精确提交。其它 35 个 run 未被现有材料直接路径引用，保持原位，只有新增证据证明相关时才补入审核范围。上列是最小引用闭包候选，不是暂存清单；本记录未输出日志或 JSON 中的凭证值。

## Web B 的 Required 与本地闭合依据

### WB-B-01：归档预检身份包

Web B 指出，现有 OVERWRITE 指纹不能证明用户预检后的源归档、分卷和父存储仍是同一对象。静态依据包括 `github/mpv-android/app/src/main/jni/archive_7zip_bridge.cpp:795–797` 未传 `expected_destination`，`github/mpv-android/app/src/main/java/is/xyz/mpv/archive/ArchiveModels.kt:45` 与 JNI `main.cpp:993` / `ArchiveExtractRequest` 缺少目标指纹字段。Local/Astra 接纳的最小设计为：

- UI 的完整 `volumeSet.volumePaths` 经 Repo/JNI 传到 `ArchiveInspectRequest`；inspect 预开每个已枚举卷，用 `RemoteInputStream.handle` 同 handle stat 并读取 `GetSize`/`SeekEND`，不能以 7zip 曾实际请求的卷冒充完整清单。
- 只读枚举所有条目后，按原 `nativeIndex` 排序，逐字段比较完整 entry 元数据，至少含原始 path/type/size。所有分卷在 inspect 和 extract 时都预开并持有，供 OpenCallback 复用；未枚举新卷和惰性请求新卷均拒绝。无需归档内容全文哈希，也不修改 `archive_smb_io` 或扩展其测试。
- 身份包含主归档及全部分卷的 file/storage identity、size、可用 mtime/ctime、entry 元数据、目标 root 和每个已存在父路径前缀的 storage 与对象/index 身份。Native 必须在第一个 `mkdir` 或临时文件之前复核所有快照；源、任一分卷、root、父级或 entry 改变/缺失时，任何 mkdir、临时文件、CREATE、rename/unlink 都为零，并要求重新预检。
- root 与 parent guards 在 Bridge 持有，按精确 path 和 handle 位置核对，使 Host ZIP→Bridge→Transaction 可直接覆盖。`front` 只在 `acquire('/', target)` 对应 share root 时表示 root；非根 `configuration_root` 不可猜测第一个 guard。`ABSENT` 必须是实际 `NOT_FOUND`；mkdir 竞争中目标已出现时拒绝、不认作本次创建，并重新预检；成功创建后记录其对象身份并持 guard。
- OVERWRITE 目标身份仍按 `(nativeIndex, outputPath)` 贯通 Kotlin、Repo、SmbNative、MPVLib、JNI、request、Target 到既有事务；CREATE/RENAME 不继承覆盖授权。目标消失、身份/size/mtime/ctime/type 改变均 fail-closed。Host fake handle 必须绑定对象身份。

该设计直接覆盖 Web B 缺少的源/分卷与目录身份，无需重写现有事务或引入全文哈希。测试行为和精确 allowlist 见冻结计划第 4、5、7 节。设计已闭合；Host/Native/设备测试未运行。

### WB-B-02：媒体实例代次

Web B 指出，只在 URI 字符串改变时递增媒体 generation 会漏掉同 URI reload。Local/Astra 接纳：`TimelineController` setter 比较旧 `commandMediaGeneration`、当前 `MpvCommandGate` 代次与 URI；accepted `START_FILE` 先 invalidate 再调用 setter，因而同 URI 新 load 也失效；同 URI、同 gate 代次重复 setter 保留当前缓存。GET、PUT、hit 统计、迟到结果接收和 View 发布另外核验全局命令代次，以覆盖 setter 尚未在主线程执行的窗口；Controller destroy 后拒绝旧结果。测试覆盖同 URI reload、重复 setter 控制组、A→B 后 A 迟到、B 再次命中、destroy 后迟到和 100-cycle 代次回收。不改 `MPVActivity.kt`，不提前声称 Stage 4 Lease 完成。设计已闭合；测试未运行。

## 其他冻结边界

F-02 先拆开 FileOperationManager 的同步接收确认与等待终态，再由解压和压缩入口接入。`FileOperationManager.kt:138–147` 入队后等待首个暂停/终态，`:163–170` 的取消处理可能关闭已经入队的 payload。接收成功即 Manager 拥有 payload 和秘密；调用方取消、UI dismiss 或销毁不能关闭已接收密码；失败由原 owner 清理，终态由 Manager 清零。保留压缩等待契约和无界 Channel。

冻结范围只含 S1–S8 的 F-01、F-02、F-03、T-01、T-02，相关测试/基础设施、正式文档及按门禁进行的正常阶段 Git 与远程复查。每片 Astra high 独立计划审核，业务 RED 必须来自当前 SHA。旧 Timeline Stage 1 仍为 `BLOCKED`；阶段 2、3、4、5、6、9、10 不自动标为完成，特别 Stage 4 仍含 identity、Repository、Lease。80–100 GB 和 HWC/Composer 保持 `DEFERRED/NOT_RUN`。本 Freeze 不授权设备/NAS 数据写入、第三方仓修改、自动 merge、force push 或越界变更。

阶段本地测试、独立代码审核、文档门、差异归属和 `git diff --check` 全部通过后，可在授权内正常 commit/push；随后使用届时最新网页 Pro 对 exact pushed SHA 做 C9 阶段复查。此后网页复查模型不改写本次 Web A/B 历史合同，也不修改全局治理默认。

## C5 Freeze 时尚未提供的证据

本裁决只覆盖设计和实施可行性。五项整改的 RED/GREEN、Host/JVM/Native、Debug/Release、Candidate/RC、设备/NAS 和人工触控证据均未运行。Target、Review、Fix、Gated Candidate、RC 和 Final 均未创建；Issue 创建状态与 S1 实际测试状态见下节。不得把计划中的验收条件写成测试结果。

## C6 Issue 与 S1 初始状态快照

主编排已创建 F-02 独立 Issue [#17](https://github.com/YAQINHUANG/redroid_player/issues/17)，创建时核实状态为 OPEN。C6 只授权 S1 准备并验证真实 Manager 接收边界的 RED；在 C6 快照时测试尚未运行，没有 RED 结果、实现结果或 PASS 可报告。Freeze 后 C7 进度按时间记录在[临时执行进度日志](../../../tmp/data/delivery-20261011/execution-progress.md)，不改写本设计裁决中的历史状态。Issue 保持 OPEN，不能据此关闭原 Timeline 阶段 Issue 或替代其门禁。
