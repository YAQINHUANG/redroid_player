# 本地整改与版本身份复核归档

**修订历史:**

- V1 (2026-10-25): 归档取消、URI、Core、Native helper、SOURCE_READ 与 S8 身份复核的受限本地证据；列明原始失败、静态兼容及未关闭门。

## 本次状态

本归档记录局部本地结果，不代表产品整体完成、Candidate、RC、正式 Release、设备验收或 NAS 验收。汇总索引与逐项来源映射见[manifest.json](manifest.json)；项目当前状态见[PROJECT-PROGRESS.md](../../../PROJECT-PROGRESS.md)。

- Archive open-cancel：`open-cancel-red-02` 在真实 `pread` 后取消，返回码 8、期待码 12，真实 RED 保留；`open-cancel-green-01` 的 4 个新用例与完整 Host 17 段均通过。作者外代码审核 0R，Root 接纳为 `PASS_LIMITED`。RED、GREEN 命令、退出码、日志和裁决原件均在 `evidence/zcode-audit/open-cancel-*`。
- Local URI：同两方法因果 RED→GREEN；最终 Activity 19 项与 Wiring 23 项共 42 项全绿。`full-qa-01` 有 178 个测试类、1263 个独立方法，0 failure、0 error、0 skipped；同源后验通过。作者外审核 V3 为 0R，Root 接纳 `PASS_LIMITED`。原始测试 XML、方法身份、命令、退出码与后验见 `evidence/zcode-audit/local-uri-tests/`。
- URI 根因勘误：0.163 秒与 0.152 秒不是等待满 3 秒的证据；`ManualExecutor` 不是已证实根因；初始 `!deleteBusy` 提前为真属真实缺陷。阶段计数已加强，原 3 秒超时保留。稳定的“不可写能力”用例仍 `NOT_RUN`。
- Core S1：R04 新裁决确认真实 `build-execution-03` 使用 owned `-05`，53 步有限构建通过；旧 C5 的 `-03` 输出栏和 `-03/-04` 原失败均不回写、不倒造授权。没有 Core 业务行为测试结果。
- Native helper：原 RED 保留 7 失败/3 通过；随后同组 10 项通过，新增 launcher controls 8 项通过，独立审核 V2 为 0R，范围仅 helper/control。产品 Native 构建、自检、S8 配置和新包仍未完成。
- SOURCE_READ：新三级范围与测试草稿独审0R，NativeSourceRead静态代码与GREEN runner前置独审也为0R。真实 `source-read-red-02` 在 ZIP-INSPECT 的真实 `pread` 后将 NETWORK 7 映射为 103；原 FORMAT32、AUTH12、CJK、OpenCancel4 通过，首错后其余 7 项 `NOT_RUN`。child/outer exit 1，最终 guard 通过且 `guardError`/`recordError` 为空。Root 已澄清原 GO 文案误写的 `red-01`，实际获准并运行的是 `red-02`；Root 已授权窄 High 修复；Medium GREEN/full17 后续结果尚未取得。

## Native 来源与包身份

R0 作者外独审允许有限静态兼容接纳：prefix `libmpv` 链接输入 SHA-256 为 `24B8C4F3408469C44F459172A0B814A0BB494A720F6EE06CEA4176817CE42E5C`，APK packaged runtime SHA-256 为 `D06B50B33123E64C54F4190A97EF34E6B24BE2E029383D4AA11595AACEBAB30D`。两者不同；该证据只支持既定静态兼容范围，prefix 的正式历史来源仍未证明。R0 原审见[review](../../delivery-20261019/r0-local-artifact-review-sol61-xhigh.json)及[checkpoint manifest](../../delivery-20261019/r0-local-delivery-checkpoint-manifest.json)。

S8 本轮只绑定该已审依据及当前 QA/Debug 的 Native 身份：Debug `libplayer.so` SHA-256 `8A2446D96F3F38B7A328034E96D3B0D60063BBE3DD62D3E45B4A5F25265A44B3`，QA `libplayer.so` SHA-256 `903D424D3828FED539D87A830CF75D40622107D8B3F250F4BEC3D9F065B81A35`，供有限 QA/Debug 身份判定。状态明确为 `LEGACY_STATIC_COMPAT_ACCEPTED_SOURCE_NOT_PROVEN`；不替换第三方库，不表示 Native 来源闭合或正式 Release。只读预检签名通过，但三个在线安装包仍含 2026-10-19 旧 Native；未安装新包，新 bridge 未进入当前安装包。签名与包身份副本见 `evidence/device-identity-preflight-02/`，不含 APK 本体。

## 历史口径与设备边界

原 Host32 按 `6+8+6+6+6` 分组；03/04 的 `26P1F5NR` 原始失败/未运行归属不被后续独立轮次覆盖。`205` 套件与 `1407` 执行数分别是 Debug 28/163 与 QA 177/1244 的加总，不是独立用例数。旧 Core R04 写 `-03`、实际 `-05` 的修正只以新裁决记录，旧授权不追认。

旧设备证据只按原包和各子项结果解释：G/H/F2 失败与 TXT 阻断保留；H 的 XML `selected=false` 不能单独证明项目不可选，完整复制/移动仍 `UNKNOWN`；ADB 双指不支持设备 PASS。旧 L 用例 PASS 与 `performance NOT_RUN` 的冲突并存保留并待澄清；短 5 秒、启动 `WaitTime`、22% jank 不视作全生命周期性能过门。

旧 `192.168.192.159:5555` 永远只读。新 `192.168.3.65:5551/5555/5556` 的同包安装已获授权，但本里程碑未执行安装；本次身份预检仅只读了在线目标，5555 未在线；5554 在预检中也只读。没有设备业务测试或 NAS 操作。

## 未关闭门

- Home URL 与后台选播问题仍待整改；Home 测试仅准备，未编译、未修复或验证。
- Native helper 的产品级构建、自检、S8 配置、新包和真机/Redroid验证仍待；当前 installed APK 不是新 Native。
- SOURCE_READ 处于真实 RED 后的授权整改阶段，未 GREEN；不能把授权或前置审查写成通过。
- 中文 RAR 样本、Timeline/Core 业务机制、AndroidTest 中 19 个故障占位，以及正式 Candidate/RC/Final 仍未关闭；80–100GB/HWC 保留既有延期决定。
- GATED_CANDIDATE_SHA 仍为 `NOT_CREATED`，RC/Final 未完成，`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。本轮仅完成文档同步，没有 Git 操作。

## 归档规则

manifest 为逐文件精确 allowlist。归档了必要计划、审核、Root GO、命令/退出记录、关键 RED/GREEN 日志、42 项测试对应的 2 份 JUnit XML、完整 QA 178 份 JUnit XML、测试身份及后验。APK、截图 PNG、source ZIP、源码快照、缓存、凭据和重复中间产物未复制；源代码继续保留在原有仓库位置。
