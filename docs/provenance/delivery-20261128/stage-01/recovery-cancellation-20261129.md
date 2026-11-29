# 阶段一恢复链路取消交接整改

Quinn 对现有 Draft #33 的恢复路径单项例外明确回复“可以”，并要求梳理配置读取与 Native 登记的交接。授权覆盖此路径整改和既有 JVM 入口的定向复验。阶段一保持阻断，`releaseEligible=false`。Linux Native → Android x86_64 正式路线批准、适用 Freeze、当前差分的独立审核及阶段 Web A 仍待闭合。 [阶段一任务账](../../../superpowers/plans/delivery-20261128/stage-01-reproducible-build-chatgpt.md#5-pr证据和阻断记录)

## 变更及行为边界

目录锁仍先于配置 Gate。持有配置 Gate 时，从最新 DAO 快照装载配置、校验路径并解析密码，再在恢复路径的交接处调用 `ensureActive()`。随后同步登记 Native 根。登记返回后、同步恢复前与同步恢复返回后均观察取消。取消是协作式的。同步调用可以运行至返回，其已产生的副作用不由协程取消回滚。

普通调用仍在既有 Gate 中按原顺序准备并登记，保持密码会话回退、取消传播、JNI 缺失与 Native 错误映射。恢复服务、Registry、JNI 和 Native 接口均沿用既有实现。读取失败、取消时的保留与已确认记录的清退按原语义处理。诊断只记录固定阶段、错误码和计数。

## 实际运行

在原 Linux 云环境用锁定输入离线运行 Gradle 9.3.1 的 `:app:testDefaultQaUnitTest`。测试从父提交 `b2a30c54de1a5ec107ac3c3137aa20da5f24623a`、父 Tree `1be28a2c81d21cc719e1730b57d83632e361cf39` 加两个 Kotlin 文件的改动，固定为测试 Tree `198039c466d68c241a9a048ab14d5b9ebf162352`。最终提交相对测试 Tree 只增加证据文档与任务账记录。定向运行 4 套件、22 项全过，0 失败、0 错误、0 跳过，Gradle 退出 0。

| 边界 | 原始测试观测 |
| --- | --- |
| 文件浏览器 UI | 后台预检完成，打开并点击总确认，排队后销毁视图。worker 读到原合成密码，任务完成后清理载荷密码。最终弹窗隐藏、Fragment 未添加、视图为空，队列三项均完成，其中包括测试占位和队尾屏障。 |
| DAO 确认挂起后取消 | DAO 观察到取消。零根登记、零恢复，记录字节相同，两种锁均可再次取得。 |
| 取消紧邻正常 DAO 返回 | 先发出取消请求，DAO 随后正常返回合成根 17。零根登记、零恢复，记录字节相同，两种锁均可再次取得。 |
| 健康恢复 | 先登记、后恢复，响应码 0，可信旧记录按原语义清退。 |
| 已同步登记后取消 | 替身收到一次登记并返回 0。零恢复，保留记录，两种锁均可再次取得。 |
| 同步恢复返回时取消 | 登记后执行一次恢复，替身返回 0。观察取消时保留两条记录，未执行确认清退，两种锁均可再次取得。随后重试两条均确认清退，重复执行无新增 Native 事件，清退后的字节不变。 |
| 邻近正常行为 | 校验 Gate 最新配置、缺根与恢复缺失标记、解密取消及会话回退、Native 错误和残余结果、确认后的迟到取消、固定诊断字段。另覆盖播放中删除保护、路径查询、根准备与解压密码清理。 |

原始 `defaultQaUnitTestRuntimeClasspath` 记录 137 个实际选定工件，测试 worker 类路径包含 207 项。协程模块 android、core-jvm、test-jvm 均解析为 1.7.3。Robolectric 的 `SdkSandboxClassLoader` 的 `CodeSource` 为空。实际类资源及 JAR 哈希将 `Job`、`Dispatchers`、`CompletableDeferred` 绑定到 core-jvm，将 `TestMainDispatcher` 和 `TestCoroutineScheduler` 绑定到 test-jvm。

## 复验入口

私有 Library 归档 `redroid-player-pr33-stage01-recovery-jvm-20261129.tar.gz` 版本 0 为 9,240,179 字节。SHA-256 为 `e3a1ec64e09ae3145efafc9fb1656ea92ed9c2328d7b5264b623887a729f9050`。使用本 PR 的固定摘要作为信任锚，并从用户私有 Library 取得该版本。归档包含真实命令及环境、完整 Gradle 日志、四份原始 XML、退出码、测试集合、两份实际初始化脚本、逐文件清单、实际 classpath、测试 Tree 补丁及五个本地锁定 JAR。 [机器可读索引](recovery-cancellation-20261129.json)

以有权限的私有 Git clone 为参数，在解包后运行 `python3 -B verify-replay-input.py /path/to/private/clone`。执行者已在临时 Git 目录从固定父提交重建测试 Tree，核对 7,911 个 Git 文件和五个 JAR 的字节，全部与运行时清单相同。源码清单执行前后的 SHA-256 均为 `6b96d304bfe32bb33f1fd5b1a0f08835ccd83e1427f0156e4704a7ac4004acf3`，两份实际 Gradle 初始化脚本的 SHA-256 也分别一致。独立复核方可按归档的 `command.json` 用相同的已核实离线工具与依赖重新执行。Library 已创建并解析到确切版本。本云容器回下载荷时遇到代理 HTTP 403，跨任务实际下载待复核。

旧首跑失败及 1,279 项全过复跑、前次定向失败及其原始证据分别保留。历史 UI 超时根因和历史 RS13 的真实事件时序仍未知。本次仅运行 JVM 合成测试。APK/Native、全量 JVM、真实 SMB/NAS、真机、ADB、部署及阶段二均未执行。已独立验证的旧 APK 批次对应 `39cd0c36e0a804742b695a5e473915d48212c853`。 [历史 JVM 证据](jvm-source-binding-20261128.md) · [前次定向证据](jvm-targeted-20261128.md) · [旧批次产物证据](private-rebuild-20261128.md)
