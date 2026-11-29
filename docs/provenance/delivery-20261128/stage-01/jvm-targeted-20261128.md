# 阶段一 JVM 定向复验

范围为 [Draft PR #33](https://github.com/YAQINHUANG/redroid_player/pull/33)。独立 6 Pro 对 `a5261b79a84c9dcf97092c96f84c5c98ad81698f` 的 JVM 裁决为 **CHANGES REQUIRED**。上一轮已经独立复验通过的五份 APK/Native 私有归档继续沿用。阶段一仍阻断，`releaseEligible=false`。 [原产物证据](private-rebuild-20261128.md)

## 历史结果

| 运行 | 观察 | 可核边界 |
| --- | --- | --- |
| 已绑定的全量首跑 `controlled-01` | 1,279 项，两项失败，退出 1 | UI 在 `FileBrowserArchiveConflictTest.kt:196` 等解压总确认框超时。未点总确认、未销毁视图、未观察 worker 密码交接。RS13 在 `SmbRecoveryServiceTest.kt:462` 的零事件断言失败，已取消断言通过，记录与锁断言未执行。历史事件内容和先后顺序未采集。 |
| 同组全量复跑 `controlled-02` | 1,279 项全过，退出 0 | 首跑原件仍保留。未定位当时 UI 超时根因，也无法从后续试验补记当时的 RS13 事件。 |
| 更早 JVM 旧两轮 | 首跑两项 UI 超时，复跑 1,279 项全过 | 既有原始报告已核。执行前后的源码与实际初始化脚本摘要未找到。 |

详细记录和旧私有归档摘要见 [JVM 同一性补证](jvm-source-binding-20261128.md)。

## 本轮定向执行

测试从固定输入 `39cd0c36e0a804742b695a5e473915d48212c853`、tree `f987151249184c00d297fbaf577dbfdf7ef53faa` 导出，在隔离目录叠加两个测试文件的差分。实际 Gradle 入口为离线 `:app:testDefaultQaUnitTest`，只选三个明确方法。命令、受限环境、两份实际 Gradle 初始化脚本、前后源码清单、运行时依赖和原始日志/XML 均在私有归档。 [固定摘要](jvm-targeted-20261128.json)

两次定向执行各三项，两项通过、一项失败，退出 1，0 错误、0 跳过。最终执行 SHA-256 源码清单为 `99fb503b41384818f77dfc29d6039fec7d81aaba5d6c151e472f4f79963c423e`。两次输入差分及原始结果分开固定。

| 用例 | 最终结果 | 实际阶段 |
| --- | --- | --- |
| UI 解压排队及密码交接 | 通过 | 密码框确认后等后台密码预检返回。在根身份替身暂停时，总确认未显示且只有阻塞任务。释放后推进主 Looper，总确认出现并点击，实际任务入队。同步移除 Fragment，确认未添加且视图为 null，再释放队首。worker 读到原合成密码，任务完成且载荷密码清理。最终总确认已隐藏，三个任务均为 `COMPLETED`，第三个是队尾测试屏障。 |
| RS13 已挂起后取消 | 通过 | 单线程 DAO 执行器在现场等待挂起后发信号。随后取消，DAO 观察到取消，任务已取消，事件为 `[]`，记录不变，目录锁与配置锁均可取。 |
| RS13 紧邻正常 DAO 返回时取消 | 失败 | 取消已生效，DAO 随即正常返回合成 rootId `17`，替身随后收到 `addRoot(17)` 并返回 `0`。实际事件为 `[addRoot]`，无 `recover`。任务已取消，记录不变，两种锁均可取，原零事件断言失败。 |

运行中记录真实 `defaultQaUnitTestRuntimeClasspath` 的 137 个已选工件及 Test worker classpath 的 207 项。已选 `kotlinx-coroutines-android`、`core-jvm`、`test-jvm` 均为 1.7.3。Robolectric 的实际类加载器为 `SdkSandboxClassLoader`，这些类的 `CodeSource` 为空。实际类资源 URL 和 JAR 字节 SHA-256 将 `Job`、`Dispatchers`、`CompletableDeferred` 绑定到 core-jvm，将 `TestCoroutineScheduler` 和本次 Main 对象 `TestMainDispatcher` 绑定到 test-jvm。Android JAR 仅记录已选工件。具体摘要和原始类路径均在索引及归档。

三项测试使用本地合成替身。紧邻 DAO 返回的失败保留原零事件断言。生产代码最小提案是只在恢复根准备路径中，在 DAO 正常返回之后、同步 `addRoot` 调用之前重新检查取消状态，保留现有的 `addRoot` 返回后取消检查和锁顺序。本轮未实施该提案。

## 独立输入复验

本轮对原云环境保留的历史导出只读核对 7,904 个 Git 文件和五个锁定 JAR。逐路径字节数、SHA-256 和 JAR 来源写入归档中的 `fixed-input-comparison.json`。执行定向测试的 7,909 个文件与其比较，差异仅为两个目标测试文件，运行前后清单相同。

有仓库访问权限的复核方可在另一个私有工作目录从现有 Git 对象复原完整文件。归档包含五个固定 JAR、两份测试源、`test-only.patch`、逐文件清单及验证器。旧 APK 只随原 Git 对象保留，本次归档未另行打包。执行者已用此方法从私有归档和 Git 对象重放，7,909 个文件均与最终执行清单一致。私有 Git 对象须由有权限的复核方取得。

```sh
mkdir -p "$snapshot/github/mpv-android/app/libs"
git -C "$private_repo" archive --format=tar 39cd0c36e0a804742b695a5e473915d48212c853 \
  | tar -xf - -C "$snapshot"
cp "$evidence/jars/"*.jar "$snapshot/github/mpv-android/app/libs/"
python3 -B "$evidence/verify-inputs.py" --repo "$private_repo" --source "$snapshot" \
  --jars "$evidence/jars" --output "$verified_input_report"
(cd "$snapshot" && git apply --check "$evidence/test-only.patch" && git apply "$evidence/test-only.patch")
```

私有 Library 归档为 `redroid-player-pr33-stage01-jvm-targeted-evidence.tar.gz` 版本 0。先用 Git 固定摘要验归档 SHA-256 和 `archive-members.json`，再比较新验证报告及两份改动后的测试源码摘要。复跑参数取自 `evidence/targeted-01/command.json`，第一版定向尝试另存于 `first-targeted/`。复核须使用相同锁定依赖及来源可核的 Gradle/JDK/SDK，测试数应为三项。

本轮定向证据待独立复核。正式路线、Freeze 和 Web A 门禁没有推进。Native/APK、全量 JVM、真机、ADB、SMB/NAS、部署及阶段二未执行。
