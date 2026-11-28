# 阶段一 JVM 同一性补证与阶段门

范围为现有 [Draft PR #33](https://github.com/YAQINHUANG/redroid_player/pull/33)，本轮起点 `02896a08fe03b2703e22c096d83dcee9aeef3312`。第二轮 6 Pro 已私有取回该提交索引的五份归档，独立核验新批 APK、配对 AndroidTest、实际原生输出、收据和签名，通过这些产物子项。第二轮仍判阶段整体阻断。原始网页全文未在本仓归档，这里记录转交的复审结论。本轮沿用已验产物，`releaseEligible=false`。 [固定产物清单](private-rebuild-20261128.json)

## 留存两轮的证据边界

第二轮 6 Pro 已检查 `unit-first` 和 `unit-retry` 的原始日志和 XML。两次各 180 套件、1,279 项，测试集合相同。首跑与构建并行，`FileBrowserArchiveConflictTest` 两项 UI 等待超时，退出 1。完成构建后复跑退出 0，0 失败、0 错误、0 跳过。两轮结果均保留，超时根因仍未知。

在原云环境中逐件比对两轮共 366 份 XML、日志、命令及退出记录，字节数与 SHA-256 均匹配 `02896a08` 固定清单。留存的两份 `stage01-init.gradle` 当前均为 504 字节，SHA-256 为 `d8173bcbd98ab20c1985201987cca887cc75476a296ff1f7a7e01b9c21098971`。只找到旧命令和事后留存脚本，未找到当时分别采集的源码清单和实际脚本前后摘要。旧两轮的现场输入同一性仍无法补记。[原归档记录](private-rebuild-20261128.md)

更早云任务的原 APK 和原始测试日志/XML 仍缺，已固定的历史首跑和复跑摘要继续保留。 [较早批次记录](resumed-20261128.md)

## 本轮受控验证

在原云环境的新工作目录导出 `39cd0c36e0a804742b695a5e473915d48212c853`，tree `f987151249184c00d297fbaf577dbfdf7ef53faa`，按已有锁验证后置入五个 JVM JAR。初始化脚本直接从该提交的 `stage01-package.py` 生成，字节与留存脚本当前一致。源码文件和脚本去写权限。Gradle 9 必需的两个项目目录和测试指定的三个未跟踪合成夹具目录有写权限，完整清单覆盖原输入、这些目录和任何新增路径。Kotlin 持久状态、Gradle 项目缓存和构建输出放在各轮独立运行目录。

使用已固定的 JDK 21.0.13、Gradle 9.3.1、SDK 35 和已有 Maven/Robolectric 缓存，在隔离目录用 `--offline` 顺序执行 `:app:testDefaultDebugUnitTest`。该入口委派至 `:app:testDefaultQaUnitTest`。每轮分别保存实际 argv、工作目录和选定环境、执行前后的源码清单和初始化脚本摘要、完整 Gradle 日志、退出码、原始 XML 以及按 `classname`、`name` 排序的用例多重集。 [固定证据索引](jvm-source-binding-20261128.json)

| 本轮运行 | 退出码 | 套件 / 用例 | 失败 / 错误 / 跳过 | 源码和初始化脚本前后一致 |
| --- | ---: | ---: | ---: | --- |
| `controlled-01` | 1 | 180 / 1,279 | 2 / 0 / 0 | 是 |
| `controlled-02` | 0 | 180 / 1,279 | 0 / 0 / 0 | 是 |

两次源码清单 SHA-256 均为 `f798b0d15815f9f5158c8898d30c1bd66ecfe7493ee8f9e98f9ec4f0ebab6c59`，覆盖 7,909 个输入文件。两次用例多重集均与旧两轮一致，SHA-256 为 `bfd27f0524852fd24b521c4baf0c5b4609bd44c65b34ebd91f9c44c3f627e0ff`。新首轮失败是 `FileBrowserArchiveConflictTest` 的“确认后销毁视图排队任务仍由真实worker读取原密码”等待超时，以及 `SmbRecoveryServiceTest.rs13CancellationDuringSuspendingDaoPreparationPropagates` 的合成恢复取消断言。第二轮全过。首轮失败原件保留，超时根因仍未确定。

本轮早期也保留了四次降级结果。全目录只读的两次 Gradle 预检均退出 1、0 用例，日志显示 Gradle 配置阶段要求项目目录可写。后续两次源码保护配置尝试各执行 1,279 项、各有 22 项失败。其中各 21 项为合成夹具目录写权限错误，其余分别出现在 `MPVActivityLocalDeleteBehaviorTest` 和 `FileBrowserArchiveConflictTest`。两次源码清单抓到新增的运行目录，既有文件逐字节未变，因此完整清单核对停止了各自后续轮次。这些结果和原始日志/XML 单独保留。

私有归档 `redroid-player-pr33-stage01-jvm-source-binding-20261128.tar.gz` 已保存至用户私有 Library 版本 0。按固定 ID 查询取件，返回的文件名、版本和 7,433,156 字节与保存回执一致。审核方取件后可从本 PR 的 JSON 复算归档 SHA-256，再核对 `bundle-members.json` 和证据文件。归档分别保留新预检（`preflight/`）、两个新环境配置尝试（`initial-controlled/` 和 `intermediate-controlled/`）、补证运行（`controlled/`）和旧轮留存脚本（`historical-retained/`）。新运行的结果只绑定本次命令和快照。

归档中 `replay/verify-jvm-evidence.py` 可在有该 Git 对象的独立工作区复算源码和 XML 身份。检查归档哈希及脚本后运行：

```sh
python3 -B /path/to/verify-jvm-evidence.py \
  --repo . --archive "$private_archive" \
  --index docs/provenance/delivery-20261128/stage-01/jvm-source-binding-20261128.json
```

执行者已用该入口复算 7,909 个输入文件、Gradle 的实际初始化脚本参数和两轮 360 份 XML，结果与清单一致。新增归档的独立取件和复验待完成。

## 未关闭的授权与审核

核对了可见的用户消息、#32 和 #33 的计划与审核记录，以及 #8、#31 的历史冻结。仍未找到同时覆盖本阶段一 Linux Native → Android x86_64 路线的正式用户批准原件及有效 C5 Freeze。#8 的 C5 属于旧 TL-PERF 范围，#31 的 C5 属于旧 Android S1–S4 依赖闭包。项目的 Linux JVM 环境映射冻结只覆盖 Host 环境映射。本轮的 JVM 补证授权限于当前任务。 [总计划 #32](https://github.com/YAQINHUANG/redroid_player/pull/32) · [旧 Issue #8](https://github.com/YAQINHUANG/redroid_player/issues/8#issuecomment-5433375899) · [旧 Issue #31](https://github.com/YAQINHUANG/redroid_player/issues/31) · [历史环境映射](../../../PROJECT-PROGRESS.md)

缺项是用户正式批准原件及其可追溯引用、覆盖该路线的 C5 Freeze 和精确范围、当前提交的阶段复核以及正式 Web A 验收。建议批准范围限 #33 的固定源码和受限 Linux x86_64 云环境、已锁 Native/SDK/Gradle 依赖、Candidate、QaSeam 及配对 AndroidTest、未签名 ReleaseCheck、JVM 和静态复验、私有证据交接。有效 Freeze 还应绑定范围文档版本、commit/tree、签名策略和验收门。该建议尚未获批或冻结。

`releaseEligible=false`，阶段一保持阻断，Web A 尚未取得有效通过。真机及安装、ADB、SMB/NAS、发布和阶段二均未执行。
