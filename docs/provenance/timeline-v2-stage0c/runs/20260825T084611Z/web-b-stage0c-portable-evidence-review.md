# Web B Stage 0C/0B 独立只读复核记录

**修订历史:**

- V1 (2026-08-25): 记录 Web B 对远程 commit 5de7a060 的 Stage 0C provenance 与 Stage 0B seam 独立复核。
- 审核页面：redroid_player-Web-B Project 普通 Chat，模型显示 Pro。
- 审核输入：codex/timeline-v2-stage0c-provenance-20260825 @ 5de7a060e3be183cbc957ba6be6684f44bda437a。
- 发送并等待：按用户要求最多 30 分钟；输出在同一会话内完成。

## Web B 原始输出

```text
1. REMOTE INPUT INTEGRITY

远程分支 codex/timeline-v2-stage0c-provenance-20260825 的 tip 已核对为：

commit = 5de7a060e3be183cbc957ba6be6684f44bda437a
parent = a2142104340a3c136cedc47c4fddeefce6277b98
tree   = 47dfaa14d1fc6cd331ecccdd0873771897bfa6c3

该 commit 的说明和差异范围均为 Stage 0C 便携证据及审核文档，没有修改产品源码、Gradle、第三方仓、Issue、设备或 SMB。

远程读取分类
输入    本轮状态    证据角色
timeline-realtime-rendering-local-feasibility-review.md，含新增 §8.33    READABLE    远程 Source；§8.33 已实际读取。它明确保留 portable replay NOT_RUN、当前源码→当前 libplayer NOT_PROVEN 以及全部治理门。
Stage 0C README.md    READABLE    远程 Source。
portable README.md    READABLE    远程 Source；用途、目录、结论和排除范围可直接读取。
portable-artifact-manifest.json    READABLE    远程 Source；JSON 内容和 operand bindings 可检索。
metadata/run-20260825T132610Z/ 中的 JSON、Markdown、命令文本    READABLE    远程 Source
四份 V2 核心文档、Stage 0B README、V2 review/resolution、治理文件、相关第一方源码    READABLE    远程 Source / 独立源码复核
portable README 声明的 SHA-256 31F287…    文本可读，但 SHA-256 独立重算 NOT_ESTABLISHED    Local declaration
portable manifest 声明的 SHA-256 4156A9…    文本可读，但 SHA-256 独立重算 NOT_ESTABLISHED    Local declaration

以下文件在 tree 中存在，且可读取路径、字节数和 Git blob ID；但实际打开时未返回二进制或归档内容，因此不得把 manifest 中的 SHA-256 当成本轮独立复算：

文件/归档    本轮状态
source/libmpv-clean-e5486b9.tar.gz    GITHUB_SOURCE_UNREADABLE
source/libmpv-patched-tree-0fc89.tar.gz    GITHUB_SOURCE_UNREADABLE
source/mpv-vaapi-android.patch.gz    GITHUB_SOURCE_UNREADABLE；但 Stage 0B 中同一角色的未压缩 patch 文本可直接读取。
objects/mpv-objects-225.tar.gz    GITHUB_SOURCE_UNREADABLE
operands/ffmpeg-core.tar.gz    GITHUB_SOURCE_UNREADABLE
operands/ffmpeg-secondary.tar.gz    GITHUB_SOURCE_UNREADABLE
operands/support-inputs.tar.gz    GITHUB_SOURCE_UNREADABLE
metadata/run-logs.tar.gz    GITHUB_SOURCE_UNREADABLE
artifacts/replay-libmpv-d06.so    GITHUB_SOURCE_UNREADABLE
artifacts/current-jni-libmpv.so    GITHUB_SOURCE_UNREADABLE
artifacts/current-prefix-libmpv-nonidentical.so    GITHUB_SOURCE_UNREADABLE
artifacts/current-jni-libplayer.so    GITHUB_SOURCE_UNREADABLE
artifacts/source-native-libplayer-nonidentical.so    GITHUB_SOURCE_UNREADABLE
artifacts/current-release-check-unsigned.apk    GITHUB_SOURCE_UNREADABLE；APK ZIP entry 不能独立展开
其他 libva ELF    GITHUB_SOURCE_UNREADABLE

当前根仓 tree 只包含 github/mpv-android，不含松散的 github/libmpv checkout。client.h 和 stream_cb.h 仅存在于不可展开的 source archive 中，因此其本轮实际 header 字节均为 GITHUB_SOURCE_UNREADABLE。

输入完整性裁决：

REMOTE_PORTABLE_ARTIFACT_PRESENCE: ESTABLISHED
REMOTE_TEXT_METADATA_READABILITY: ESTABLISHED
REMOTE_BINARY_AND_ARCHIVE_CONTENT_READABILITY: PARTIAL / GITHUB_SOURCE_UNREADABLE
INDEPENDENT_SHA256_RECOMPUTATION: NOT ESTABLISHED

5de7a060 已修正“远程 tree 中没有这些原始文件”的事实；但没有使本轮审核接口能够展开归档、ELF 或 APK，因此不能进一步改写为“全部原始字节已独立复算”。

2. STAGE 0C PROVENANCE MATRIX
项目    本轮独立结果    证据角色
Clean source commit/tree    manifest 记录 e5486b96… / 0fc89b…，archive 在远程存在；archive 内容不可展开，commit/tree 与成员字节绑定 NOT_ESTABLISHED    远程 Source + GITHUB_SOURCE_UNREADABLE
Android/VA-API patch    未压缩 patch 内容可直接读取；.gz 不可读，声明的原始长度 5739 和 SHA-256 5395CB… 未独立重算；对 clean source 的应用结果未重做    独立文本复核 + Local declaration
Patched tree    archive 存在，内容不可展开；patched tree identity NOT_ESTABLISHED    GITHUB_SOURCE_UNREADABLE
225 objects    manifest 有 225 clean libmpv object files 的 archive 角色，并为 object 提供逐项 binding；object archive 成员不可读取。对象总原始字节 4,597,296 未独立求和    远程 Source；raw members GITHUB_SOURCE_UNREADABLE
269 operands    文本 manifest/operand map 可独立确认 resolvedOperandCount=252、未解析库为空；可检索到 20 个 explicit-file 和 7 个 library-search，与 225 objects 合计 252 个 resolved inputs、27 个非 object 输入。    独立文本复核
Operand 路径、角色、声明 SHA    文本中逐项可读；三个 operand archive 的实际成员和成员字节不可读    远程 Source + GITHUB_SOURCE_UNREADABLE
Toolchain    NDK 29.0.14206865、API 23、x86_64、官方包身份、source.properties 和 toolchain lock 可读；完整约 783 MB NDK 不在 Git    独立文本复核；完整工具链 NOT_ESTABLISHED
Portable replay    README 明确 PORTABLE_REPLAY_FROM_EXTRACTED_BUNDLE: NOT_RUN    远程 Source / NOT_RUN
Replay D06 与当前 JNI libmpv    两个文件均为 8,224,912 bytes，并指向完全相同的 Git blob 59fd78f0…；两文件字节身份独立成立。声明的 SHA-256 D06 未独立重算    独立复核：PROVEN_AT_GIT_BLOB_IDENTITY
普通 current-prefix 输出    8,229,512 bytes，Git blob 与 replay D06 不同；非同字节独立成立    独立复核：NON_IDENTICAL
Unsigned APK    39,778,268 bytes 的远程 Git blob 存在；manifest 声明角色为 RELEASE_CHECK_UNSIGNED。APK 内容和 ZIP entry 不可展开    文件存在：独立复核；entry：GITHUB_SOURCE_UNREADABLE
当前 JNI→APK entry    entry 的 8,224,912 bytes / D06 SHA 仅由文本 manifest 声明；本轮无法提取 APK entry    NOT_ESTABLISHED
Candidate / Final Release    当前工件是 unsigned ReleaseCheck，不是 Candidate 或 Final Release    远程 Source；Candidate INCONCLUSIVE，Final NOT_ESTABLISHED
当前既存 libplayer    2,223,984 bytes，Git blob be2494…    独立文件身份
当前源码直接构建输出    同为 2,223,984 bytes，但 Git blob 为不同的 205f7c…；两者非同字节独立成立    独立反证
当前源码→当前既存 libplayer    构建日志位于不可展开的 run-logs.tar.gz；不同 binary 反而排除了字节闭合    NOT_PROVEN
Native build log 元数据    manifest 一处指向 run-logs.tar.gz#./native-source-libplayer-build.log，另一处指向不存在于已列举 run 目录的松散文件 metadata/run-…/native-source-libplayer-build.log    远程 Source；路径一致性需整改。
来源链正式分类
CLEAN_SOURCE_PATCH_TOOLCHAIN_TO_REPLAY_D06:
NOT_ESTABLISHED
理由：source/object/operand archives 不可展开；完整 NDK 不在包内；portable replay NOT_RUN。

REPLAY_D06_TO_CURRENT_JNI_INPUT:
BYTE_IDENTITY_PROVEN_AT_GIT_BLOB_IDENTITY
理由：同尺寸、同一 Git blob；但声明的 D06 SHA-256 未独立重算。

CURRENT_JNI_INPUT_TO_RELEASE_CHECK_UNSIGNED_APK_ENTRY:
NOT_ESTABLISHED
理由：APK entry 无法实际展开。

HISTORICAL_REPLAY_TO_RELEASE_CHECK_UNSIGNED_TRANSITIVE_CHAIN:
NOT_ESTABLISHED
理由：首边和 APK-entry 边未达到本轮独立 SHA-256 复核标准。

NORMAL_CURRENT_PREFIX_REBUILD:
NON_IDENTICAL

SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV:
NOT_APPLICABLE

CURRENT_SOURCE_TO_CURRENT_LIBPLAYER:
NOT_PROVEN

PORTABLE_REPLAY_FROM_EXTRACTED_BUNDLE:
NOT_RUN

因此，Stage 0C 的远程证据可携带性显著增强；但尚不足以在本轮把整条链标成 PROVEN_AT_SHA256_IDENTITY。

3. STAGE 0B LIBMPV/NATIVE SEAM REVIEW
静态合同
项目    本轮裁决    证据角色
MPV_CLIENT_API_VERSION = 2.5    静态报告如此声明；实际 client.h 不可读    Local declaration；header GITHUB_SOURCE_UNREADABLE
client.h / stream_cb.h SHA    报告声明 159E2B… / 7AE145…；未独立重算    Local declaration
Header 生命周期合同    报告描述 terminate、stream close/cancel 合同；actual header 原文不可直接核对    Local declaration
构建连接    Android.mk 可独立确认：libmpv 是 prebuilt shared library；libplayer 从第一方 JNI 源码编译并链接 mpv    独立源码复核
第一方调用面    main/event/property/thumbnail/thumbnail_headless/smb_stream 的调用点可直接读取    独立源码复核
D06 exports    静态报告声明 54 个定义的 mpv_* export    远程 Source / Local ELF declaration；ELF GITHUB_SOURCE_UNREADABLE
当前 libplayer imports    静态报告声明 19 个未定义 mpv_* import    远程 Source / Local ELF declaration
名称级闭合    报告结论为 19/19，缺失 0；本轮不能重跑 ELF 工具    STATICALLY_CLOSED 仅限 Local static evidence，独立 ELF 复核 NOT_ESTABLISHED

声明闭合的 19 个名称为：

mpv_command, mpv_command_async, mpv_command_node, mpv_create,
mpv_error_string, mpv_event_name, mpv_free, mpv_free_node_contents,
mpv_get_property, mpv_initialize, mpv_observe_property,
mpv_request_log_messages, mpv_set_option, mpv_set_option_string,
mpv_set_property, mpv_stream_cb_add_ro, mpv_terminate_destroy,
mpv_wait_event, mpv_wakeup
静态证据最多支持什么

最多支持：

FIRST_PARTY_CALL_SURFACE: INDEPENDENTLY VISIBLE
ANDROID_MK_PREBUILT/LINK RELATION: INDEPENDENTLY VISIBLE
CURRENT_LIBPLAYER_TO_D06_MPV_SYMBOL_NAME_CLOSURE:
REMOTE-DECLARED 19/19 / CONDITIONALLY SUPPORTED

它不能证明：

当前 headers 的实际 API 2.5 字节与报告一致；

当前源码生成了既存 libplayer.so；

ELF ABI、结构布局、calling convention 或 runtime 行为；

回调线程、错误传播、资源回收或销毁顺序；

Native/SMB settled seam。

仍未闭合的 seam

第一方源码显示：

event.cpp 在独立线程中阻塞调用 mpv_wait_event()；尚无 V2 request/owner/operation identity 与 pending-callback 归零证明。

thumbnail_headless.cpp 使用全局 g_thumb，thumbCancel() 只设置取消标志、发送异步 stop 并 wakeup；thumbLoadFile("") 的同步 stop 没有形成 request-level settled result；mpv_terminate_destroy() 也没有 owner-thread acknowledgement。

smb_stream.cpp 的 cancel_fn 只设置 cancelled 并 shutdown(fd)；存在 close callback，但没有 cancel → read return → close complete → session release 的带身份证明。

Worker 的 generation、queue clear 和旧 callback 抑制只能拒绝晚结果，不能证明 SMB I/O、decode、mpv_wait_event 或 resource-bearing callback 已退出。

releaseSession()/destroy() 捕获并忽略异常，没有 request-level QuiesceResult、owner handoff 或 release failure 终态。

因此仍须具体证明：

mpv_wait_event exit/reply/event ownership
mpv_terminate_destroy owner-thread serialization
mpv_stream_cb_add_ro stream lifetime
cancel_fn → read/seek return → close_fn
pending callback/resource release
session release / owner handoff
SMB I/O and decode exit
PinchActivationGate
PlayResumeGate
Bitmap ownership / ThumbnailLease
single Frame Owner / pending callback zero

证据链变强但 seam 仍未闭合。 Provenance 修复没有改变 Stage 0B settled-seam 结论。

4. V2 LOCAL FEASIBILITY FINDINGS
项目    当前源码/文档事实    静态可行性    运行证据
唯一 Frame Owner    Controller 的播放帧递归、coalescer 和 View zoom 各有 postOnAnimation 路径；coalescer cancel() 只清 action，不移除已投递 callback    FEASIBLE WITH REQUIRED CHANGES；当前 NOT_IMPLEMENTED    NOT_RUN
Pinch quiescence    View 在 listener 通知后自行应用 zoom；手势结束先执行 applyPendingZoomFrame()，再通知 Controller    FEASIBLE WITH REQUIRED CHANGES；当前 BLOCKED / NOT_IMPLEMENTED    NOT_RUN
Play resume quiescence    Controller 当前恢复播放态不消费完整 PlayResumeGate、matching pause ack、request-level quiesce result、active/callback/open 全合取    FEASIBLE WITH REQUIRED CHANGES；当前 NOT_IMPLEMENTED    NOT_RUN
Thumbnail identity/lease    key 固定为 session/play/size=0/mtime=0；memory cache 存 Any，没有 entry state、leaseCount 或 owner release    FEASIBLE WITH REQUIRED CHANGES；当前 NOT_IMPLEMENTED    NOT_RUN
Canvas A    当前 onDraw() 同时规划并绘制 ruler、filmstrip、Bitmap 和 playhead；RENDER_OFF_FIXED_LAYOUT、不可变 Scene、tile、active/pending swap 均不存在    CONDITIONALLY FEASIBLE；当前不是 V2 Canvas A    NOT_RUN
RenderNode B    当前没有 RenderNode 实现；文档要求只有 Canvas A 未达标且 trace 指向静态重绘后才另行启动    DEFERRED / CONDITIONAL    NOT_IMPLEMENTED / NOT_RUN
Benchmark/metrics    settings.gradle 只有 :app；QA 从 debug 派生且 debuggable=true，没有 release-like benchmark module    CONDITIONALLY FEASIBLE    BENCHMARK FOUNDATION: NOT_IMPLEMENTED / NOT_RUN

四份 V2 文档仍分别标为候选、尚未 Freeze、Stage 0 only；portable provenance 没有改变这一状态。

5. REQUIRED REMEDIATION PLAN

仅列未闭合项；本轮不创建 Issue、不修改代码。

未闭合项    关闭要求    所需证据/门
Archive/ELF/APK 内容无法独立读取    提供 Web B 可直接读取的松散成员或支持二进制下载、展开、SHA-256 复算的远程审计入口；不能只提供 manifest 声明    远程归档字节 + 独立复审
Source/object/operand→D06 未独立重放    取得锁定的完整 NDK r29 包，按 manifest 解包 source、objects、operands，从便携包执行隔离 replay，并保存独立输出/hash    原始字节 + 完整工具链 + portable replay
APK entry 未独立核对    独立展开 unsigned APK，核对 APK SHA、entry bytes、entry SHA 与当前 JNI 输入    原始 APK/entry 字节 + 独立复审
Native build log 不可读且路径引用不一致    统一唯一 canonical 路径；提供松散、可读且绑定当前源码/NDK/命令/输出的日志    远程 Source + 独立复审
client.h / stream_cb.h 不可读    提供与 source commit 绑定的松散 header 字节；重算 API 版本/header SHA    原始 headers
19/19 ELF 闭合未独立重算    对远程可读的准确 D06/current libplayer 重新生成 imports/exports 报告，并绑定二进制 Git blob 与 SHA-256    原始 ELF 或独立机器报告
当前源码→既存 libplayer 未证明    不得把非同字节输出解释为闭合；应为新构建工件建立独立 source/toolchain/object/link/APK provenance，或明确替换既存 binary 的实施计划    Local native build + 独立复审
Native/SMB settled seam    实现并证明 request/operation/media/admission/gesture/owner identity、read return、close、callback、session release、owner destroy 和 request-level QuiesceResult    Architecture Freeze + 独立三级风险 slice
Frame Owner、lease、Canvas A、Benchmark    依次建立 RED tests、实现和运行证据；Canvas A 达标前禁止启动 B    Freeze + TL-PERF Issue Freeze + 授权
治理门    完成当前精确输入的 Adversarial/Local PASS、Architecture Freeze、TL-PERF-01 scope Freeze、用户实施授权和 baseline relock    全部 fail-closed Gate
6. GOVERNANCE GATE TABLE
Gate    状态    证据角色    Fail-closed 结果
ADVERSARIAL V2 REVIEW    CHANGES REQUIRED    本轮独立复核    未通过
LOCAL FEASIBILITY REVIEW    CHANGES REQUIRED    当前远程 Local report 仍作同一裁决。    未通过
ARCHITECTURE FREEZE    NOT FROZEN    V2 架构/测试仍明确为候选    未通过
TL-PERF-01 ISSUE    NOT CREATED / NOT FROZEN    独立 GitHub issue 搜索未见开放 TL-PERF-01；当前 commit 未提供 Issue Freeze    未通过
USER APPROVAL    NOT CONFIRMED    本轮授权仅为只读审核，不是实施 slice 授权    未通过
CURRENT HEAD == FREEZE BASELINE    NOT ESTABLISHED    不存在正式 Freeze reference；文档证据 run HEAD、docs audit commit 和当前 review commit 属不同角色    未通过

开发计划要求 adversarial/local review、Freeze、Issue scope、用户授权和 baseline relock 全部成立后才能进入实施；当前远程文档没有新增正式治理证据。

7. FINAL VERDICT

5de7a060 将 source/object/operand/D06/JNI/libplayer/APK 文件作为真实 Git blobs 提交，已纠正“远程 tree 中没有原始工件”的绝对结论。它还允许本轮独立确认：

replay D06 与当前 JNI libmpv 是同一远程 Git blob；

ordinary current-prefix libmpv 与 replay D06 非同字节；

source-native libplayer 输出与既存 JNI libplayer 非同字节。

但归档、ELF 和 APK 内容仍为 GITHUB_SOURCE_UNREADABLE；完整 NDK 不在 Git，portable replay 未运行，APK entry 与 ELF imports/exports 未独立复算，当前源码→当前 libplayer 仍未证明。Stage 0B settled seam、Frame Owner、Pinch/Resume quiescence、lease、Canvas A、Benchmark 和所有治理门也均未闭合。

ADVERSARIAL V2 REVIEW: CHANGES REQUIRED
LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED
DEVELOPMENT ENTRY: BLOCKED

```
