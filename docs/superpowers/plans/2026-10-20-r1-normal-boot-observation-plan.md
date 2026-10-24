# R1 单次正常启动观察计划

**修订历史:**

- V3 (2026-10-20): 更新 phaseTwo 的后续授权状态：新 C5 已单独冻结固定四条局部只读诊断范围，接线实施获准推进；行为测试、构建、实现复审与设备门仍待完成，StageOne 原窗口继续为 UNKNOWN。

- V2 (2026-10-20): 补记一次正常启动及 Window02/03 只读观察结果；原启动窗与恢复终态仍 UNKNOWN，冻结范围不变，phaseTwo 尚未 Freeze。

- V1 (2026-10-20): 根据拟稿 V2、独立计划审核和 Local C4/C5 裁定，冻结一次正常启动观察范围。

## 冻结范围与授权

本计划绑定 `FREEZE_REFERENCE=C5-R1-NORMAL-BOOT-OBSERVATION-20261020-32db9a04-V1` 和
`IMPLEMENTATION_SCOPE_X=X-R1-NORMAL-BOOT-OBSERVATION-20261020-32db9a04-V1`。范围仅为
`twoStageFreeze.stageOne / BOOT_NORMAL_OBSERVATION`。

用户确认允许一次原应用正常启动，并接受应用按既有规则自然处理旧四条记录。该授权不包括手工删除或标记记录、
清理配置、强制取消恢复、强制停止应用或重复启动。一次正常恢复可能读取、写入、重命名或删除 NAS 临时对象；
不得把它描述为零 NAS 写入，也不得声称已证明全 NAS 空闲。

App、Native、原诊断 8 个源码文件、数据格式和恢复语义均不在修改范围内。准备工作只限于把既有采集器和一次启动模板
逐字节复制到本次唯一目录，以及实现一次性预算入口和离线行为测试；任何实际启动还须先通过本计划列出的前置门。

`stageTwo / POST_CLASSIFICATION_AND_IF_NEEDED_DIAG_REBIND` 整体仍为待定，不实现伴随判定、诊断 helper 或新 PID 准入。
旧 PID `9073` 的冻结保持不变；新进程身份不能替代该诊断冻结或据此取得附加权限。

## 启动前准入

实际启动前必须同时满足以下条件；任一项无法核实即停止并保留证据：

- 重新绑定已授权的目标实例 `100.66.1.2:5556`、Android `user0`、包 UID、安装路径、实际 APK、签名和身份。
  当前 APK 应为已知 ABC6，大小 `45,380,405` 字节，SHA-256
  `ABC6AA7C0A0921459D5DF5AF8F721BE764C385A616C2732F192644528463080D`。
- 对原 SMB 配置、key/lock 文件身份及稳定性作新鲜只读核验；只记录所需元数据和哈希，不导出 key、配置或凭据正文。
  已知 SMB 配置为 `939` 字节，SHA-256
  `e484bb3362d021e7fb154c03f170ba71b3f3f209a3bcb530faa5b21d64584998`。
- 用已审核的只读采集器真实验证 Registry 的 HMAC/schema 与原四条记录的精确有序摘要。启动前必须是相同的四条：

  1. `6b006a96d6bf709482383ab5ec46f080e85d2e94480744ff1ddaae9da02c5612`
  2. `99b4ae83cade3f49bcae9ea7159c52de4088d0609a06e6b21d5e0d5a904fd8ca`
  3. `c114edb614c4cd25d4d33d84f18a5a5a77789991ec0bb753a1c80a2334a8e81a`
  4. `f35869eefbe51a52846140686eea84a0b1e95537c1fae090a7de150b55ce2ad7`

- 核实 App 当前进程。若已有进程，只观察，不发送 Launcher；不为补齐日志而再次启动。无 PID 只说明本应用没有进程内活动，
  不证明 NAS 全局空闲，也不要求不存在的进程 maps。
- 若启动前快照不是完整、可信且顺序相同的四条，或出现新记录、字段变化、重复、重排、HMAC/schema 错误、配置或身份漂移，
  停止，不启动，不解密旁路，不增加 SMB 探测。
- 在实际启动前完成一次性预算入口的离线失败测试，并由独立 reviewer 审核 driver；本计划和 C5 冻结本身不替代这两项。

## 唯一目录与一次启动预算

本次唯一 campaign 目录为 `tmp/data/delivery-20261020/r1-normal-boot-observation-01`。目录不得因失败、超时或结果不明而更换。

一次性预算文件为 `attempt-consumed.json`。主入口必须在创建启动子进程前以独占方式创建该文件，并固定本次 run 目录；
消费后永久有效。已有文件、创建结果不明、入口异常、启动非零退出、超时或输出丢失都不得再次启动、改目录重试或补发命令。
启动模板 stdout/stderr 和 META 也必须独占创建，禁止覆盖。

正常 Launcher 固定为包 `is.xyz.mpv`、Activity `is.xyz.mpv.home.HomeActivity`，最多一次，等待上限 60 秒。模板只能从
`tmp/data/delivery-20261019/r1-install-recovery-5556-20261019-01/install/launch-home-once.py` 逐字节复制，
模板 SHA-256 必须为 `EAB5D0051E2F4BE797C20045261814BBCDA05302DBBA6B6253B0B53C03760882`。不得覆盖原模板，
不得使用普通 runner、Activity 别名、深链或其他 fallback。禁止 `force-stop`、`clear`、`install` 和重启 fallback。

观察窗口固定为 180 秒；在启动前准入完成后、消费启动预算之前记录 deadline。ADB 只读命令超时上限为 15 秒，
stdout/log 总量上限为 65,536 字节。不得延长 deadline 或反复采样直到得到 PASS。Launcher 的 60 秒只是等待上限，
其退出成功不表示恢复已终态；超时也不证明 App 或远端操作已停止或取消。

## 采集与终态判定

启动前后只允许把既有采集器逐字节复制到 campaign 的独立 pre/post 目录，保留原脚本和历史输出。模板采集器来源为
`tmp/data/delivery-20261020/r1-device-preflight-01/verify_retained_snapshot.py`，SHA-256
`C2C74F2BA6A78FFE795D1E85E65761916B7C421E537DC964C6179EDB893019D7`。采集器固定行为不得改写成另一 serial 或其他命令。

日志仅限经校验的新鲜 PID 和有界 epoch 窗口内的 `SmbRecovery` 标签；先验证 PID、epoch 的数值格式和范围。不得清空 logcat，
不得读取全量日志或其他标签。实际恢复终态必须有明确批次开始、逐条结果及真实 `batch_complete`；每个 Native 调用须有成对
call/return，且无未完成调用、终态后的迟到调用或新批次。还须完成终态后 Registry、key/config/lock、包和进程身份复核。

只有真实证据支持的、由正常机制处理的原记录子集变化才可记录为观察结果。计数、Launcher 退出码或单独的 `batch_complete`
均不足以证明恢复完成。日志缺失或截断、超时、身份变化、迟到调用、新批次、新记录或用户活动均判为 `UNKNOWN` 或 `BLOCKED`；
保存证据并停止，不杀 App、不强制取消、不重试。

若启动后的 Registry 变为 0–3 条，保留旧采集器 `count==4` 总判定为 false 的事实，只可报告经过验证的 crypto/schema 候选；
不得把旧总判定改写为 PASS，也不得由此自动进入 stageTwo。只有实际完整终态及本节全部证据齐备，才可描述本次有界观察的真实结果。

## 实际执行与后续只读观察（2026-10-20）

唯一一次正常 Launcher 于 07:58:49Z 实际执行，`is.xyz.mpv/.home.HomeActivity` 返回 `Status: ok`、`LaunchState: COLD`、exit 0，启动预算永久消耗。该结果只证明 Launcher 调用成功。独立本地裁定指出：最后一项启动前设备事实早于启动约 251 秒；汇总记录时间不代表设备重采，因此 fresh 启动准入未证明。原 180 秒窗口截止 08:01:49.421172Z；正确 post 采集器于 08:01:55.8959879Z 才开始、08:01:58.704387Z 左右结束，迟到约 6.475 秒和 9.283 秒。迟到快照时原四条可信记录、583 字节 Registry、key 与 SMB 配置稳定，但 marker 未读且无完整 batch/native 终态证据；原启动窗判 `UNKNOWN`，不得追认。

Window02 于 08:15:43Z 起在新只读窗口内首末核对到同一 PID `55760`、startTicks `6527092`、UID `10100`、cmdline `is.xyz.mpv` 和 boot ID。其日志命令实际 `-T 1792482821` 为纯整数；exit 0、0 字节，不能证明 epoch 下界，也没有证据证明该参数导致零行。Window03 于 08:35:59.823121Z 起使用 `-T 1792482821.000` 纠正时间格式；5 条命令均 exit 0、未超时/截断，首末身份一致，总原始输出 1,210 字节，日志仍 0 行。其结论仅为该筛选没有可用日志；恢复终态仍 UNKNOWN，NAS idle 为 `NOT_EVALUATED`。没有授权 Window04。

StageOne 状态不变：唯一一次正常 Launcher 的预算永久消耗，原 180 秒观察窗与恢复终态仍为 `UNKNOWN`，不能由后续窗口追认。本文件只记录该已结束阶段，不授权第二次正常启动。

phaseTwo 现由独立 Freeze 单独授权：V2 计划（SHA-256 `3D92D40B28A72E4E67E2DAF9DE434CB955C6B7F53B3EA676B83030DA6C6EA90A`）绑定 C4 时钟澄清后，经作者外复审为 0C/0R；新 C5 reference 为 `C5-R1-EXACT-FOUR-PROCESS-REBIND-20261020-32db9a04-V1`。冻结范围内接线实施在推进，但行为测试、标准构建、实现及工件独立复审 0C/0R 和新鲜组合设备准入未完成；C5 不构成设备 GO。详细范围见 [固定四条只读诊断计划](2026-10-20-r1-exact-four-process-rebind-plan.md) 与 [冻结依据归档](../../provenance/delivery-20261020/r1-phase-two-plan/manifest.json)。新 test APK 尚未安装；旧 V1 草案的 0C/2R 记录及本文件此前“phaseTwo 尚未冻结”的状态均为历史记录，不代表当前阶段。

## 未关闭的门

一次正常启动已发生，但 fresh 启动准入未证明，原 180 秒恢复观察窗与恢复终态均为 `UNKNOWN`。后续两个只读窗口仅形成有限进程身份和日志筛选事实；没有 marker、namespace、ABI、classloader、no-restart 或 instrumentation 结果。configured root/NAS 身份及全 NAS idle 为 `NOT_EVALUATED`。

原启动窗、恢复终态仍为 `UNKNOWN`，configured root/NAS 身份及全 NAS idle 仍为 `NOT_EVALUATED`。phaseTwo 已有独立 C5，
只授权冻结的测试辅助接线；新鲜设备准入还须等行为测试、标准构建、实现独立复审 0C/0R 与单独设备 GO。
`GATED_CANDIDATE_SHA` 仍为 `NOT_CREATED`，RC/final integration 仍未完成，整体交付仍为 `BLOCKED`。
启动和只读观察的脱敏证据与来源绑定见
[归档清单](../../provenance/delivery-20261020/r1-boot-observation/manifest.json)；phaseTwo V1 原始拟稿见
[计划草案](../../../tmp/data/delivery-20261020/r1-process-rebind-plan/phase-two-exact-four-current-process-proposed-v1.json)。

## 来源

本计划来源于作者拟稿 V2、独立计划审核和 Local C4/C5 裁定。原始 JSON 的逐字节副本和 SHA 绑定见
[归档清单](../../provenance/delivery-20261020/r1-boot-plan/manifest.json)：

- [作者拟稿 V2](../../provenance/delivery-20261020/r1-boot-plan/normal-boot-and-conditional-diag-rebind-proposed-v2.json)，
  SHA-256 `5B8E3E104D201E38FB675F86D0575B08010A60E5964BBF7437B60D8791562800`。
- [独立计划审核](../../provenance/delivery-20261020/r1-boot-plan/normal-boot-plan-v2-independent-review-01.json)，
  SHA-256 `8C40F363E369F027C8333C7D15BBB48D09DE1B66BE29C6F1678898EB0BCEBD84`。
- [Local C4/C5 裁定](../../provenance/delivery-20261020/r1-boot-plan/local-c4-and-boot-freeze-v1.json)，
  SHA-256 `292AF50FE343332D49A3450016DF9437B20969EB020265D5A0920D82918613E1`。
