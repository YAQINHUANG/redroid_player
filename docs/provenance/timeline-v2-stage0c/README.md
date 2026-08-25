# libmpv 阶段 0C 可复算来源链

**修订历史:**

- V1 (2026-08-24): 记录 Stage 0C 受控重放、D06→Candidate APK 绑定及其证据边界；独立只读复核结论追加前不作为 Freeze 事实。
- V2 (2026-08-24): 修复 operand index 的 JSON Boolean 类型混淆，生成并通过最终 run `20260824T124100Z`。
- V3 (2026-08-24): 独立只读第 17 轮复核确认 Critical/Required 均为 0，允许标记 Stage 0C provenance closure；不改变其他治理门禁。
- V4 (2026-08-25): 根据项目 Web B 复审补充当前/历史 APK 身份边界、完整工件输入范围和 packaged API 适用性保守结论；本目录仍不宣称当前 HEAD APK 或运行时通过。
- V5 (2026-08-25): 在当前根仓 HEAD `13f7c556739becbfb3a6d7e44aaee33a47473520` 下重新运行 Stage 0C，明确证据审计根、第三方 source 根和 APK 构建根的身份轴；普通 current-prefix rebuild 仍为 `NON_IDENTICAL`，历史 replay 仍单独标记。
- V6 (2026-08-25): 将当前 run 的身份附录与独立 Web B 复核结果归档；确认 source→D06 仅为历史 replay closure，不升级当前 Candidate/Release、packaged applicability 或治理门禁。
- V7 (2026-08-25): 记录当前根仓 HEAD 的 `defaultRelease` unsigned release-like 构建 envelope；确认当前 HEAD→ReleaseCheck artifact 可证，但不升级 Candidate、Final Release 或同一构建 source→binary。
- V8 (2026-08-25): 将历史 clean source/patch/toolchain→replay D06、当前 JNI 输入和当前 release-check APK entry 按 SHA-256 绑定为传递来源链；明确同一次 Gradle 进程编译 libmpv 不适用，保留 Candidate/Final Release 和 packaged applicability 边界。
- V9 (2026-08-25): 归档 V45 传递来源链的独立 Web B 复核；关闭角色限定的 provenance 子项，但保留 R74 overall、packaged applicability、Candidate/Final Release 和治理门禁未闭合。
- V10 (2026-08-25): 归档远程 `f644918e` 对应的 Web B 完整 1–7 结构化独立只读复核；确认原始字节未随远程 commit 提供、当前源码→`libplayer.so` 未证明，所有实现与治理门仍为 fail-closed。
- V11 (2026-08-25): 增加便携证据包，提供 clean source、patch、patched tree、225 个 object、实际 link operand、D06、当前 JNI 和 release-check APK 原始字节；保留完整 NDK 未入仓、portable replay 未运行、`libplayer` 非同字节和治理门未闭合边界。
- V12 (2026-08-25): 将远程 `5de7a060` 便携证据包交由精确 Project `redroid_player-Web-B` 的普通 Chat/`Pro` 独立复核；网页可读文档与 manifest，但无法展开归档/ELF/APK 成员，Stage 0B seam 与全部治理门仍为 fail-closed。
- V13 (2026-08-25): 归档 Web B 完整输出、Local 报告同步和 docs-only 提交 `ece4c25`；独立复核输入仍精确绑定 `5de7a060`，分支已快进到 `ece4c25`，不改变 `CHANGES REQUIRED` 裁决。
- V14 (2026-08-25): 增加 Web B 可直接读取的 header、ELF、APK 条目和第一方 Native 调用面文本证据；仅提高静态可读性，不升级 ABI、运行时 settled seam 或治理门。
- V15 (2026-08-25): 固化针对提交 `7dce55b` 的 Web B 独立复核提示词；标明未发送和 30 分钟网页等待合同，不改变任何治理门。

## 1. 范围与结论语义

本目录补足阶段 0B 缺少的原子重放工件。历史候选 replay run 为
`runs/20260824T124100Z`，最新根仓审计 run 为 `runs/20260825T132610Z`；两者的根仓审计身份必须分开记录。
历史候选 replay 的根仓 Git 事实为 `main@ac2a299b99b9cd9a655844f47c451003cac1fa1a`，最新审计 HEAD 为
`main@13f7c556739becbfb3a6d7e44aaee33a47473520`。

它证明的是一个**恢复历史构建重放**，不是“当前普通 clean build 可字节复现”：

```text
mpv-player/mpv@e5486b96d7d06dd148337899bfdc46bf25101663
  + tree 0fc89b7685fea3e7cf492824c34fa707a045991c
  + mpv-vaapi-android.patch (SHA-256 5395CB98...D6480)
  + Stage 0B 锁定的 NDK 29.0.14206865 / Clang 21 / API 23 / Meson 1.11.2
  + clean source materialization、225 个 object、269 个 recovery operands
  + 历史 link command 的受控替换与 D06 replay/trace
  → libmpv.so D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D
  → Candidate APK 2FCA6ADFC08FD14993CE596ACD0CDE9743B0DDAC5BAF7360690DB6274E236533
```

普通 current-prefix Ninja 输出为 `NON_IDENTICAL`；只有历史链接重放和 trace 输出为 D06。因此本目录不得用于
宣称可移植重建、Native API 适用性、设备运行时、SMB、Pinch、Benchmark 或 Final Release 已通过。
`PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY` 当前统一为 `INCONCLUSIVE`。run 中的
`rootGitHead` 是证据审计 HEAD，不等于 APK 构建 HEAD；在补齐 `evidenceAuditGitHead`、`apkBuildGitHead`、
`apkSourceTreeIdentity`、`apkRole` 和 `currentHeadApkBindingStatus` 前，历史 Candidate APK 不能作为
当前 HEAD 的 APK 绑定。

当前根仓审计 run 为 `20260825T132610Z`，其身份附录为
`runs/20260825T132610Z/review-identity-amendment.md`。该 run 记录当前根仓 HEAD 为
`13f7c556739becbfb3a6d7e44aaee33a47473520`，普通 current-prefix 输出为
`CD8619FDE2581BF1A0B1DCC51215294EFD1DE3503080577E2552E1AC8DA0A846`（8,229,512 bytes），历史 replay 输出仍为
`D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`（8,224,912 bytes）。因此该 run 加强了当前
审计 HEAD 的 provenance 身份，但没有把 current-prefix clean rebuild 升级为 D06 字节复现，也没有把历史 Candidate
APK 升级为当前 HEAD 构建产物。

该 provenance run 生成后，根仓仅提交了 docs-only 审计提交
`f644918e190b56b1cb314f72ed4d518c5e70180a`；因此 `13f7c55` 是 run 的证据审计 HEAD，`f644918e` 是当前远程文档审计
分支 tip，不能把二者混写为同一构建身份。

## 2. 最终 run 的机器证据

| 工件 | SHA-256 | 作用 |
| --- | --- | --- |
| `mpv-link-replay-log.json` | `DFEC967C4C6D75BB4FC89EBE5113DE4DCD6B4EB10CCA6DFAA2B19A5F343F7349` | 严格 13 字段、21 条命令的受控重放日志。 |
| `mpv-link-operand-map.json` | `CC099E092DD3573FC27B72A80606C526F35FF3D613C29AFEA028969609A279BF` | Stage 0B historical command 与输入清单独立推导的 recovery operand map。 |
| `mpv-object-digests.json` | `6330875563C4300B22EFABE1202F737DFBFCBD9CC4D818E888A9AE9260A06F5E` | 225 个 clean object 与历史对象的逐项摘要。 |
| `mpv-resolved-link-trace.json` | `906FAC01428956C6A58CFFB2569363B3F575E80E153E34C5D2D9BD9F420A1CB8` | driver/trace 实际输入及来源覆盖。 |
| `toolchain-lock.json` | `34BBC6409C530B3F2F21298ED03F947E6C5763291209854431A66968D63A10B7` | 九项 Stage 0B 外生工具记录及 Meson runtime 身份。 |
| `apk-binding-verification.json` | 由验证器生成 | 外部 D06 与 APK entry 的逐字节绑定。 |
| `mpv-provenance-machine-verification.json` | `FC6E150182922179FA8E08F378C78ED589BA3A6B844D670449DFB0629AAF5416` | 最终机器核验报告。 |
| `provenance-evidence-envelope.json` | `0E74F2FF7A3767DD55B1F49A625FED9D5907A16434C6758D5866EDB83475E727` | 无自引用的最终 evidence root。 |

所有 JSON 使用锁定的 RFC 8785 实现 `rfc8785 0.1.4`，其 wheel SHA-256 为
`520D690B448ECF0703691C76E1A34A24DDCD4FC5BC41D589CB7C58EC651BCD48`。

## 3. fail-closed 合同

`stage0c_rebuild.py` 在 run 开始时快照四个本地工具源码，并在结束前再次比较；验证器与 finalizer 都要求快照和
当前工具 4/4 相同。重放日志严格固定顶层、每条 command 和每个输出工件的字段集合，缺失 `cwd`、额外字段和
非零退出码均会拒绝。

Meson 身份链从 Stage 0B 锁定 launcher 的现场 SHA-256 开始：读取 raw shebang 路径保留 venv 导入语义，
同时将其 canonical executable 绑定至 `pythonInterpreter`、`meson-setup` argv 和文件 hash。验证器在无
materialized `PYTHONPATH` 的冻结发现环境中重新定位原始 `mesonbuild`/dist-info，并逐层比较原始、
materialized 和 runtime 目录记录。

operand map 严格固定 schema、run ID、三份命令工件、269 个 operand 和空的未解析库清单。验证器从 Stage 0B
historical link command、link-input manifest 和锁定 target driver 独立重推 recovery command，且要求
generated/historical/recovery 三者的 225 个对象顺序一致。

本轮内存负测均被拒绝：伪造 `/usr/bin/false` Python、伪造原始 Meson module、command 额外字段、伪造
`unresolvedLibraryOperands=["-lbogus"]` 和 `operands[0].index=true`。这些负测不写入 run，不替代最终正向机器报告。

## 4. 验证命令

```powershell
wsl.exe -d Ubuntu -- bash -lc '
  PYTHONDONTWRITEBYTECODE=1 python3 \
  /mnt/e/Qin/ai/redroid_player/docs/provenance/timeline-v2-stage0c/stage0c_verify_apk.py \
  --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260824T124100Z'

wsl.exe -d Ubuntu -- bash -lc '
  PYTHONDONTWRITEBYTECODE=1 python3 \
  /mnt/e/Qin/ai/redroid_player/docs/provenance/timeline-v2-stage0c/stage0c_finalize_evidence.py \
  --root-repo /mnt/e/Qin/ai/redroid_player --run-id 20260824T124100Z'
```

两条命令均退出 0。验证器报告 `RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN` 与
`BINARY_TO_APK_BINDING: PROVEN`；最终封装报告再次绑定同一 run、根 Git SHA 和外部 D06。

最新根仓审计 run `20260825T132610Z` 还按相同顺序执行了 `stage0c_rebuild.py`、`stage0c_verify_apk.py` 和
`stage0c_finalize_evidence.py`，三条命令均退出 0。该 run 的普通 current-prefix 输出为
`NON_IDENTICAL`，历史 replay 仍为 `RECOVERED_HISTORICAL_BUILD_REPLAY: PROVEN`；它不改变历史 Candidate
APK 的 `apkBuildGitHead: UNKNOWN`。

## 5. 不在本证据范围内的结论

以下状态保持不变：

- `NORMAL_CURRENT_PREFIX_REBUILD: NON_IDENTICAL`
- `NATIVE_API_PROVENANCE: INCONCLUSIVE`
- `ACTUAL_PACKAGED_NATIVE_API_APPLICABILITY: INCONCLUSIVE`
- `FIRST_PARTY_SETTLED_SEAM_IMPLEMENTATION: NOT_IMPLEMENTED`
- 设备、Redroid、人工 Pinch、SMB、4K 和 Final Release：`NOT_RUN`

旧 Stage 0C run、脚本和构建临时目录仍是 Local WIP；本次便携证据包属于受控 `docs/provenance` 输入，仍不是 GitHub
Architecture Freeze、TL-PERF-01 Issue Freeze 或实施授权。独立复核允许本目录标记 provenance closure，但项目阶段、唯一
Frame Owner、quiescence、Bitmap ownership、Benchmark 和所有治理门禁仍须分别满足。`mpv-object-digests.json` 自身逐条
schema 与 operand-map 交叉绑定属于非阻断 Optional。

当前根仓 HEAD 下的最新 run 为 `20260825T132610Z`；其身份附录为
`runs/20260825T132610Z/review-identity-amendment.md`。最新 Web B 复核确认
`ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`，因此本目录仍是 Local WIP，不能作为 Architecture Freeze、
TL-PERF-01 Issue Freeze、实施授权或当前 Candidate/Release provenance 的替代物。

当前 HEAD 的 release-like unsigned 构建记录为
`runs/20260825T132610Z/current-head-release-check-apk-provenance.md`：`defaultRelease` 构建 exit code `0`，
该 provenance 文件 SHA-256 为 `EC63E526889FC37207F1C2307E28A78F56AA9B7EF8CC740B4D9C03B33564628A`，
APK SHA-256 为 `3D9D49566E0E3D70183364D801929726DC9E1CA0E1BA965AB5411D333C99993C`，内嵌 D06 entry
SHA-256 为 `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`。该记录的角色是
`RELEASE_CHECK_UNSIGNED`，不是 Candidate 或 Final Release；Gradle 使用预置 `libmpv.so`，同一构建 source→binary
仍为 `NOT_PROVEN`。

本次又新增 `runs/20260825T132610Z/current-head-libmpv-chain-binding.md`，将三条边分开记录：Stage 0C clean
source/patch/toolchain→replay D06 为 `PROVEN`，replay D06→当前 `jniLibs/x86_64/libmpv.so` 为
`BYTE_IDENTITY_PROVEN`，当前 HEAD Gradle→release-check APK entry 为 `LOCALLY_PROVEN`。因此传递来源链在
SHA-256 身份层面为 `PROVEN_AT_SHA256_IDENTITY`。这不是“同一次 Gradle 进程编译 libmpv”；Gradle 只包装预置
native 输入，该表述为 `NOT_APPLICABLE`。Candidate、Final Release、packaged native API applicability 和运行时
结论仍不变。

V45 增量 packet `web-b-v45-libmpv-chain-review-packet.txt` 的 SHA-256 为
`ECF8FC7219E98343FF81D870D0B2ABB05F27BE73DF02166E2EAAC68E350511D0`。独立 Web B 在精确
`redroid_player-Web-B` Project、普通 Chat、页面 `GPT-5.6 Sol` / 推理强度 `Pro` 下复核至回复完成，确认可关闭的
精确子项为：

```text
LIBMPV_HISTORICAL_CONTROLLED_REPLAY_SOURCE_PATCH_TOOLCHAIN_TO_CURRENT_HEAD_RELEASE_CHECK_UNSIGNED_APK_ENTRY_BYTE_IDENTITY_CHAIN
= CLOSED / PROVEN_AT_SHA256_IDENTITY
CURRENT_HEAD_TO_RELEASE_CHECK_UNSIGNED_APK_ARTIFACT_BINDING
= CLOSED / LOCALLY_PROVEN
```

Web B 同时要求保留 `R74 OVERALL: PARTIALLY_RESOLVED / NOT CLOSED`、
`PACKAGED_LIBMPV_STATIC_CONTRACT_APPLICABILITY: INCONCLUSIVE`、
`CURRENT_HEAD_TO_CANDIDATE_APK: INCONCLUSIVE`、`CURRENT_HEAD_TO_FINAL_RELEASE: NOT_ESTABLISHED` 和
`SAME_GRADLE_INVOCATION_SOURCE_TO_LIBMPV: NOT_APPLICABLE`。正式裁决仍为
`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`、`ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`、
`DEVELOPMENT ENTRY: BLOCKED`；详情见报告 §8.31 及聊天
<https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3553-db54-83e8-bd20-8b04fce466fd>。

最新完整 Web B 复核记录为
`runs/20260825T132610Z/web-b-stage0c-provenance-final-review.md`，对应聊天为
<https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3cb6-d0b4-83e8-a0c5-5d540d1851d8>。
该复核确认远程输入可读、19/19 `mpv_*` 名称级静态闭合和声明角色内部一致；其指出的 raw-byte 缺口由
`portable/20260825T132610Z/` 证据包补齐为可下载、可按清单复核的 source/patch/toolchain-lock/object/operand/D06/JNI/APK 输入，
但完整 NDK 未入仓、从解包证据包的 portable replay 仍为 `NOT_RUN`，当前源码→当前 `libplayer.so` 仍为 `NOT_PROVEN`。
唯一 Frame Owner、Pinch/Play resume quiescence、Native/SMB settled seam、thumbnail lease、Canvas A、benchmark 和
Architecture/Issue/授权/基线门仍未闭合；因此 Stage 0C provenance 目录仍不是 Architecture Freeze、TL-PERF-01 Issue Freeze 或开发授权。

针对本次新增便携 evidence envelope，Web B 的唯一复核输入是远程审计 commit
`5de7a060e3be183cbc957ba6be6684f44bda437a`；复核记录随后以 docs-only commit
`ece4c25c4eb000c2af0b607d6b987962ce6d9ed5` 快进发布到同一审计分支。Web B 在精确 Project 普通 Chat/`Pro` 会话中完成第二次独立只读复核。完整原始输出记录为
`runs/20260825T084611Z/web-b-stage0c-portable-evidence-review.md`，对应聊天为
<https://chatgpt.com/g/g-p-6a8cffb0e6dc8191a7f1001af076acf0-redroid-player-web-b/c/6a8d3cb6-d0b4-83e8-a0c5-5d540d1851d8>。
本轮独立结论为：文档、manifest、JSON/Markdown metadata 和第一方源码可读；source/object/operand/log/archive、D06/JNI/
libplayer/APK 成员及 headers/ELF 原始字节无法在网页侧展开，统一标记 `GITHUB_SOURCE_UNREADABLE` 或
`NOT_ESTABLISHED`。文本可确认 `269 operands` 与 `252 resolved inputs`，但 portable replay 仍 `NOT_RUN`、当前源码→当前
`libplayer.so` 仍 `NOT_PROVEN`。Stage 0B 明确“证据链变强但 seam 仍未闭合”，`19/19` 仅为 Local static declaration，
不代表独立 ELF/ABI/runtime proof；Frame Owner、Pinch/Resume quiescence、ThumbnailLease、Canvas A、Benchmark 和治理门
均未闭合。正式裁决仍为 `ADVERSARIAL V2 REVIEW: CHANGES REQUIRED`、`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`、
`DEVELOPMENT ENTRY: BLOCKED`。

便携证据包入口：

`portable/20260825T132610Z/README.md`

清单 SHA-256：`4156A9009DA90A9E6389F67FCCE99B8AB01ACB29A9EF761651F5E7D60F5E5CD2`。

本轮新增 Web B 可读静态证据 run：

`runs/20260825T090101Z/web-readable-static-evidence.md`

机器摘要文本：

`runs/20260825T090101Z/web-readable-static-evidence.txt`

该 run 将 `client.h`、`stream_cb.h` 的关键合同、当前 `libmpv.so` 导出、`libplayer.so` 的 `DT_NEEDED`/mpv `UND` 导入、
Android.mk 的 prebuilt 边界、第一方 `mpv_wait_event`/stream read-close-cancel/thumbnail 调用面和 APK entry SHA-256
绑定转成网页可读文本。其结论仍是 `CURRENT_SOURCE_TO_CURRENT_LIBPLAYER: NOT_PROVEN`、
`NATIVE_SMB_SETTLED_SEAM: NOT_ESTABLISHED`、`LOCAL FEASIBILITY REVIEW: CHANGES REQUIRED`；原始归档/ELF/APK
字节和运行时证据仍需独立复核，不能把该文本包当作 Architecture Freeze 或实施授权。

待发送的 Web B 提示词已固化为：

`runs/20260825T090101Z/web-b-readable-static-review-prompt.txt`

该文件绑定精确 root HEAD `7dce55b1c29736f70b71d9c5dc8de311f53860c4`，要求普通 Chat/`Pro`、30 分钟最大等待、严格区分
可读静态事实与原始字节/运行时声明，并明确标记 `NOT SENT`。它不是网页输出，也不是独立复核结论。
