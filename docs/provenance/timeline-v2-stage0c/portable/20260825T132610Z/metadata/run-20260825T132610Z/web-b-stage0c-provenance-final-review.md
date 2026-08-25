# Web B 阶段 0C provenance 最终独立只读复核

**修订历史:**

- V1 (2026-08-25): 记录角色精确 Project `redroid_player-Web-B` 对远程提交 `f644918e190b56b1cb314f72ed4d518c5e70180a` 的完整结构化复核。

## 1. 复核身份

| 项目 | 实际值 |
| --- | --- |
| Project | `redroid_player-Web-B` |
| Project memory | `仅限项目记忆` |
| Chat | 普通 Chat |
| Model option | `Pro`（合同映射 `GPT-5.6_SOL_PRO`） |
| Chat URL | <https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3cb6-d0b4-83e8-a0c5-5d540d1851d8> |
| Remote branch | `codex/timeline-v2-stage0c-provenance-20260825` |
| Remote commit | `f644918e190b56b1cb314f72ed4d518c5e70180a` |
| Parent | `13f7c556739becbfb3a6d7e44aaee33a47473520` |
| Remote diff | 54 个文件，全部位于 `docs/`；未修改产品源码、Gradle、第一方 JNI、第三方仓、设备或 SMB |
| Review mode | 只读；未运行 checkout、构建、设备、SMB 或原始二进制复算 |

Web B 读取了远程提交中的四份 V2 核心文档、Local feasibility report、Stage 0B/0C 说明、provenance 声明和当前源码快照。远程提交没有携带 `github/libmpv` clean checkout、工具链可执行文件、225 个 object、269 个 operand、D06 ELF、当前 JNI `libmpv.so`、当前 `libplayer.so` 或 unsigned APK 原始字节。因此下述结果区分远程 Source/Local declaration 与本轮独立 raw-byte verification。

## 2. Remote input integrity

- 远程分支 tip 与指定 commit 完全一致：`f644918e190b56b1cb314f72ed4d518c5e70180a`。
- 54 个变更均在 `docs/`，未把未修改的产品源码误计入本次 diff。
- 四份 V2 文档可读，但架构、计划、测试和 review-resolution 仍是候选，未形成 Freeze。
- Stage 0C JSON、patch、脚本和摘要表可读；原始 source/toolchain/object/operand/binary/APK 不在该 commit 内。
- 因此可独立复核 schema、计数、引用关系、角色和源码静态现状，不能把 Local SHA 声明升级为本轮独立原始字节复算。

## 3. Provenance matrix 结论

| 审计边 | Web B 结论 |
| --- | --- |
| clean source identity | 声明可读；clean source 原始 tree 未随远程 commit 提供，`raw-source verification NOT ESTABLISHED` |
| patch set | patch 字节可读；因 clean source 缺失，`apply --check` 和 patched source 结果未独立重做 |
| toolchain lock | JSON 结构可审；外部工具二进制位于 Local 路径，未独立重算 |
| 225 objects / 269 operands | 可确认摘要表、schema 和计数声明；原始 object/实际 link input 未提供 |
| resolved link trace | 内部引用关系可审；实际链接输入位于 Local 路径，未独立复核 |
| historical replay | “普通 current-prefix 非同一、历史命令另行 replay”的角色边界正确；本轮未重跑命令 |
| replay D06 | 多份文件声明一致；D06 原始 ELF 不在 commit，独立 hash `NOT ESTABLISHED` |
| current JNI input | 与 replay D06 的长度/SHA 声明一致；二进制本体不在 commit，独立 byte identity `NOT ESTABLISHED` |
| current HEAD Gradle | 源码复核确认 Gradle 消费预置 `jniLibs`，不在该进程编译 `libmpv`；构建日志/APK 本体未随 commit 提供 |
| current unsigned APK | APK SHA 声明可读；APK 本体不在 commit，当前 HEAD→APK 原始字节绑定未独立重算 |
| current source → current `libplayer.so` | 当前 ELF 是被忽略的既存输入，Gradle 未重建它；`NOT PROVEN` |

角色限定状态如下，不允许用宽泛的“source→binary→APK chain”替代：

```text
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_REPLAY_D06
= REMOTE-DECLARED PROVEN / INDEPENDENT RAW-BYTE RECOMPUTATION NOT ESTABLISHED

REPLAY_D06_TO_CURRENT_JNI_INPUT
= LOCAL DECLARATION / INDEPENDENT BYTE IDENTITY NOT ESTABLISHED

CURRENT_HEAD_GRADLE_TO_RELEASE_CHECK_UNSIGNED_APK
= LOCAL DECLARATION / INDEPENDENT APK RECOMPUTATION NOT ESTABLISHED

HISTORICAL_REPLAY_TO_RELEASE_CHECK_UNSIGNED_TRANSITIVE_CHAIN
= DECLARATION-ROLE CONSISTENT / END-TO-END RAW-BYTE PROOF NOT ESTABLISHED

SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV = NOT_APPLICABLE
CURRENT_HEAD_SOURCE_TO_CURRENT_LIBPLAYER_BINARY = NOT_PROVEN
CURRENT_HEAD_TO_CANDIDATE_APK = INCONCLUSIVE
CURRENT_HEAD_TO_FINAL_RELEASE = NOT_ESTABLISHED
```

## 4. Packaged libmpv static contract

Web B 复核了当前静态声明：D06 有 54 个已定义 `mpv_*` export，当前 `libplayer.so` 有 19 个未定义 `mpv_*` import，声明的 19/19 名称闭合、缺失 0。第一方 `main/event/property/thumbnail/thumbnail_headless/smb_stream` 调用面也已从远程源码核对。

该证据最多支持：当前声明的 x86_64 `libplayer.so` / D06 对没有观察到缺失的 `mpv_*` 动态符号名称，未发现一个已知的名称级静态阻断。它不能证明当前 Git 源码生成了该 ELF、函数原型/结构布局/ABI runtime 兼容、`mpv_terminate_destroy()` 并发安全、`stream_cb` cancel/read/close 生命周期、callback/owner/session release、Native/SMB settled seam、Pinch/Play resume quiescence 或任何 Runtime/Redroid/SMB/Candidate/Final Release 结果。

```text
PACKAGED_LIBMPV_STATIC_CONTRACT
= CONDITIONALLY SUPPORTED BY REMOTE-COMMITTED LOCAL STATIC EVIDENCE
CURRENT-SOURCE BUILD CONTRACT = NOT ESTABLISHED
ABI / RUNTIME / SETTLED CONTRACT = NOT ESTABLISHED
```

## 5. V2 Local feasibility findings

| 项目 | 静态可行性 | 当前实现/运行证据 |
| --- | --- | --- |
| 唯一 Frame Owner | `FEASIBLE WITH REQUIRED CHANGES` | `NOT IMPLEMENTED / NOT_RUN`；Controller 有递归 `postOnAnimation`，View 另有 zoom callback，coalescer `cancel()` 不撤回已投递 callback，也没有 token/pending-count |
| Pinch quiescence | `FEASIBLE WITH REQUIRED CHANGES` | `BLOCKED / NOT IMPLEMENTED / NOT_RUN`；View 在完整 Gate 前直接调用 `zoomBySpanVelocity()`，手势结束先应用 pending zoom，再通知 Controller |
| Play resume quiescence | `FEASIBLE WITH REQUIRED CHANGES` | `NOT IMPLEMENTED / NOT_RUN`；`endDensityGesture()` 在完整 acknowledgement 之外恢复原播放态，没有 `PlayResumeGate`、request-level `QuiesceResult` 或 active/callback/open 全合取门 |
| Native/SMB settled seam | `FEASIBLE WITH REQUIRED CHANGES` | `NOT IMPLEMENTED / NOT_RUN`；generation、晚结果丢弃和 latch 不是 operation/request/owner identity、active tracker 或 settled envelope；`thumbCancel()` 无 settled result |
| Thumbnail identity / lease | `FEASIBLE WITH REQUIRED CHANGES` | `NOT IMPLEMENTED / NOT_RUN`；当前 key 为 `session / play / size=0 / mtime=0`，cache 存 `Any`，View 持裸 `Bitmap`，无媒体版本、leaseCount 或 owner-reference 线性化 |
| Canvas A | `CONDITIONALLY FEASIBLE` | 只有现有 Canvas，不是 V2 Canvas A；无 `RENDER_OFF_FIXED_LAYOUT`、不可变 SceneModel、tile、active/pending swap 或正式静态/动态层分离；OFF↔A、allocation、jank、video drop 均 `NOT_RUN` |
| RenderNode B | `DEFERRED / CONDITIONAL` | `NOT_IMPLEMENTED / NOT_RUN`；只有 Canvas A 未达标且 trace 指向重复静态绘制时另行 Freeze，当前不得启动 |
| Benchmark / metrics | `CONDITIONALLY FEASIBLE` | `NOT_IMPLEMENTED / NOT_RUN`；`settings.gradle` 只有 `:app`，无 benchmark module，QA 从 debug 派生且可调试，无 Macrobenchmark/JankStats/Tracing 接入 |

```text
STATIC DESIGN DIRECTION = FEASIBLE WITH REQUIRED CHANGES
CURRENT V2 IMPLEMENTATION = NOT IMPLEMENTED
CURRENT RUNTIME EVIDENCE = NOT RUN
```

## 6. Required remediation

Web B 要求在重新争取 Local PASS 前完成以下最小闭环；本轮不创建 Issue、不修改代码、不开始实现：

1. 提供可移植、不可变的 clean source、patch、锁定工具链、225 objects、269 operands、resolved trace、replay D06、当前 JNI binary、unsigned APK 和 APK entry，并由独立 reviewer 逐字节复算。
2. 把当前 `RELEASE_CHECK_UNSIGNED` APK、entry、JNI 输入和 replay D06 放入同一个无歧义 evidence envelope；不得复用历史 2FCA Candidate 绑定角色。
3. 在锁定当前源码和工具链上执行 native build，保存 Android.mk/NDK/命令/输入/object/link/output hashes，并把生成的 `libplayer.so` 绑定到同一审核 APK。
4. 对原始 `client.h`、`stream_cb.h`、D06 exports、`libplayer` imports 和 ELF class/machine/ABI metadata 重新计算；runtime/settled 仍保持独立门。
5. 将架构、计划、测试、provenance 和当前源码身份绑定到精确 freeze candidate，重新执行独立 adversarial 与 Local feasibility review。
6. 只有上述复审通过后，才由授权流程创建并冻结 TL-PERF-01 scope；同时取得明确阶段/slice 授权并确认 `CURRENT HEAD == FREEZE BASELINE`。
7. 实施前只准备 RED 测试和 registry（Frame Owner、Pinch/Resume Gate、settled identity、lease、OFF_FIXED、Canvas A、benchmark），不写产品实现。

## 7. Governance gates

| Gate | 本轮状态 | Fail-closed 结果 |
| --- | --- | --- |
| `ADVERSARIAL V2 REVIEW` | `CHANGES REQUIRED` | 未通过 |
| `LOCAL FEASIBILITY REVIEW` | `CHANGES REQUIRED` | 未通过 |
| `ARCHITECTURE FREEZE` | `NOT FROZEN` | 未通过 |
| `TL-PERF-01 ISSUE` | `NOT CREATED / NOT FROZEN` | 未通过 |
| `USER APPROVAL` | `NOT CONFIRMED`（本次授权仅覆盖只读 Web B 审核） | 未通过 |
| `CURRENT HEAD == FREEZE BASELINE` | `NOT ESTABLISHED` | 未通过 |

## 8. Final verdict

远程 commit 和全部指定文件可读取；本轮独立复核确认历史 replay、当前 JNI 输入和 unsigned ReleaseCheck entry 的声明 SHA-256 角色链内部一致，确认当前 `libplayer.so` 与 D06 的 19/19 名称级静态闭合，确认 Gradle 仅包装预置 native 输入。但原始 source/toolchain/object/operand/D06/JNI/APK 字节没有随远程 commit 提供，当前源码→当前 `libplayer.so` 仍 `NOT_PROVEN`；Frame Owner、Pinch/Resume quiescence、Native/SMB settled seam、thumbnail lease、Canvas A 和 benchmark 均未实现或未运行，所有 Freeze/Issue/授权/基线门均缺失。

```text
ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED
```

本结论是独立只读审核，不是产品代码、Gradle、Issue、Git、设备、SMB、Candidate 或 Final Release 授权。
