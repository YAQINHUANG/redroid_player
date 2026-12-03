# 2026-09-08 代码交付阻断核对报告

**修订历史:**

- V1 (2026-09-08): 核对当前 Git、需求、功能、性能和关键代码路径，记录独立审核发现与环境阻断。
- V2 (2026-09-08): 经反证复核，将 Locale 和 Trace 降为改进建议，仅保留跨窗口测量 P2。

## 结论与范围

**代码审查：CHANGES_REQUIRED。交付流程：BLOCKED。业务代码修复尚未执行。**

当前确认两个文件安全 P1，均有源码调用链。Timeline 测量另有一个 P2，尚待运行复现；
Locale 与 Trace 已经反证校准为改进建议，不列为当前交付阻断。
现有测试和历史设备记录不足以覆盖新发现的两种交互。

本次采用两个相互独立的只读审核上下文，分别检查 Timeline Stage 1/1R1 和文件功能的交付关键路径。
主编排复核了 P1 的浏览器入口、任务提交与 Native 提交链，并检查需求、冻结范围和进度证据归属。
这不是全仓逐行审核，不代表所有文件、生命周期、并发和故障矩阵均已验证。

## 当前基线

| 项目 | 本次核对结果 |
| --- | --- |
| 分支 | `codex/tl-perf-01-stage1-20260903` |
| 基线 SHA / 本轮最后成功读取的 HEAD | `32db9a0440f7a5ba237477dafdacb7399239a961` |
| HEAD Tree | `a817177cceb134744b3e3f517f6ec20c8099526d` |
| 上游 | `origin/codex/tl-perf-01-stage1-20260903`，SHA 与 HEAD 相同 |
| 远程读取 | `git fetch origin` 成功；GitHub Issue #11 仍为 OPEN |
| `origin/main` | `def94cbe363c06415ce07a0daa7307db8ea257d3` |
| 与 `origin/main` 的关系 | 当前分支独有 13 个提交，远端 main 独有 7 个提交，不能直接快进集成 |
| 最新实现 | `40c5113`；其后的 `32db9a0` 只修改两份文档 |
| 当前版本声明 | `versionCode=46`、`versionName=2026-04-25-release`；未核验正式签名或分发资格 |
| 工作区保护 | 保留既有 PRD V13 修改、`.worktrees/` 和 Stage 0C 未跟踪证据；未批量暂存或清理 |

PRD 工作树 SHA-256 为 `90BB0694E92503102C94C405DDF007D22F438589C655B79F3FAD5F8C5AF571B2`，
与既有 C5 Freeze 引用的文本一致，但它仍是未提交修改，不能称已随当前 HEAD 发布。

## 需求、功能和证据对应

下表中的“测试入口存在”只描述当前文件，不代表本轮运行通过。

| 产品能力 | 当前实现与测试入口 | 本次结论 |
| --- | --- | --- |
| 多 SMB 根、目录浏览、搜索和刷新 | `browser/FileBrowserFragment.kt`、`smb/SmbRepository.kt`；刷新/目录计数接线测试 | 实现存在，目录代次及 IO 调度有代码保护；未重测目标设备吞吐和大目录性能 |
| 当前目录队列、点击项播放、删除后顺序续播 | `PendingPlaylistStartController`、`CurrentMediaPlaylistPlanner`、`PlaylistDialog` 及对应测试 | 抽查未新增确认问题；不等于全部播放/删除故障场景通过 |
| 批量删除和明确删除策略 | `BatchDeleteExecutor`、删除入口及对应测试 | 所查路径冻结目标与模式，逐项执行；当前 NAS/设备验证未运行 |
| V1.8 分卷解压与冲突处理 | `ArchiveExtractionPlanner`、`FileOperationManager`、`archive_transaction.cpp` | 存在 P1：浏览器自动授权覆盖，未满足用户冲突决策规格 |
| V1.9 原地压缩 | `ArchiveCompressionExecutor`、压缩对话框、Native 7z 创建链 | 存在 P1：预检期间取消后仍可能提交，密码可能丢失 |
| TXT 查看、编辑、冲突保存 | `TextEditorActivity`、`TextSaveCoordinator`、`smb_text_file.cpp` 及编码/保存测试 | 实现与测试存在；本轮未完成完整生命周期和故障矩阵 |
| Timeline V2 / Canvas A | 已冻结阶段 1、2、3、4、5、6、9、10；Issue #11 为 Stage 1 | 目前交付至 Stage 1/1R1 的本地实现，不是整套 V2 已完成；阶段 7/8 RenderNode B 不在现有范围 |

Java/Kotlin 相对路径均以 `github/mpv-android/app/src/main/java/is/xyz/mpv/` 为起点。

## 必须处理的代码问题

### F-01：解压同名文件未询问就覆盖，P1

- 触发：当前目录与归档中存在同名普通文件，用户点击普通“确认解压”。
- 入口：`FileBrowserFragment.kt:698-706` 查询已存在文件后，把所有普通文件直接设为
  `ArchiveConflictMode.OVERWRITE`。
- 交互：`app/src/main/res/values/strings.xml:267` 的确认文案没有覆盖提示或冲突选择。
- 执行：`FileOperationManager.kt:341` 将预设计划交给 Native；
  `archive_transaction.cpp:270-303` 发布新目标并在成功后删除旧目标备份。
- 影响：原文件内容被替换，临时备份不能作为用户可恢复保障。
- 规格：`2026-08-05-smb-multipart-archive-extraction-design.md:205` 要求复用
  `ConflictResolver` / `ConflictDialogFragment`，提供覆盖、跳过、重命名及当前任务内应用全部。
- 缺失测试：现有规划器测试直接提供 `OVERWRITE`，没有验证覆盖决定是否由用户作出。

最小整改：冲突未决时不提交；先取得明确的逐项/应用全部决策，再生成计划。保留 Native 的
类型检查、no-replace 和提交竞态保护。用本地受控夹具验证取消、跳过、重命名、明确覆盖和目标变化，
未授权覆盖时原文件字节必须保持不变。

### F-02：压缩预检取消失效并可能丢失密码，P1

- 触发：输入密码并确认压缩，等待目录身份查询期间取消、返回或点击对话框外部，随后查询成功。
- 入口：`FileBrowserFragment.kt:554-557` 只禁用确定按钮，等待 `captureDirectoryIdentity`。
- 取消：`:596-599` 只清空密码和释放安全窗口，未取消预检任务或使请求失效。
- 迟到回调：`:564-565` 重新读取已清空输入框，得到空密码，`:591` 仍提交压缩任务。
- Native：`archive_7zip_create.cpp:531-537` 在无密码时返回 `passwordIsDefined=0`；
  随仓 `7zHandlerOut.cpp:751` 仅在密码存在时启用头部加密。
- 影响：用户取消的操作仍可能写入 SMB，原先要求加密的输出可能成为无密码归档。
- 缺失测试：没有覆盖“确认后等待身份查询、关闭对话框、迟到成功回调”的浏览器交互。

最小整改：确认时冻结参数和可清零密码；请求持有预检任务与生命周期标识；取消立即使请求失效。
返回后先验证有效性，再入队，不能再次读取可变输入框。使用延迟身份查询假实现验证取消、返回、销毁和
正常提交，断言取消后零提交、秘密清零，正常提交保留确认时的密码。

上述两项是静态调用链确认，未在真实 NAS 上执行破坏性复现；不声称已发生用户数据丢失。

## Timeline 测量审核

| 编号 | 当前证据 | 必须区分的限制 |
| --- | --- | --- |
| T-01，P2 | `TimelineStripView.kt:326-329` 在 frame 准入前单独记 mode drift；两次调用之间若切换窗口，drift 与 frame 可落到不同窗口。`TimelineMetrics.kt:228-233` 又未拒绝 unavailable renderer，存在错误本地完整结论的时序 | 静态发现，需确定性并发回归；生产默认未注入测量，不代表已发现实际视频卡顿；正式 `complete` 仍为 false |
| T-02，建议 | `TimelineStripView.kt:330,353` 的 trace begin/end 若抛出异常，可跳过 `endFrame`，使已准入 writer 遗留 | 仅证实可注入 sink 的异常契约缺口；默认 sink 使用固定短名称 `Timeline::Frame`，没有找到正常生产异常条件，不列作交付阻断 |
| T-03，建议 | `TimelineMetricRegistry.kt:159-161` 通过默认 Locale 生成固定测试 ID，独立 JVM 使用时可能使用本地数字 | `MpvApp.kt:20,63` 在 `attachBaseContext` 中设置 `Locale.setDefault(ZH_CN)`，未找到更早的生产 Registry 调用；正常目标 App 路径有反证，不列作交付阻断 |

部分 UNKNOWN/mode drift 测试只检查 `complete=false`，而当前正式完整性恒为 false，不能证明对应的
本地门禁有效。应在其余条件均满足时直接断言 `localContractComplete`，并覆盖真实 frame admission。
现有 stop/reset 测试还需证明停止线程实际进入 drain，不能仅依赖短时间没有返回。

## 性能核对

| 性能需求 | 本次证据状态 |
| --- | --- |
| 持续读取至少 300 Mbps | 本轮没有当前 SHA 的目标 NAS 实测，未运行 |
| 80-100 GB 4K Remux 连续 30 分钟 | 既有用户决策延期；未重新授权或运行，不等于通过 |
| 预览命中 100 ms、未命中 500 ms | 需求存在，本轮未取得当前包/媒体/设备的延迟分布 |
| 松手 Seek 一帧以内 | 当前 Scrub 使用 `absolute+exact`；调用方式本身不能证明帧误差，实测未运行 |
| 内存压力不牺牲视频播放 | PRD V13 与 C5 明确仅降低 Timeline/headless 成本；旧性能设计仍冲突，见下文 |
| 视频逐帧呈现与零卡顿 | HWC/Composer 和有效逐帧链路按既有决定延期；本轮未连接设备，保持未证明 |

不能用 EOF、平均 FPS、单元测试、Debug APK 或旧 Perfetto 输出替代上述验收。

## 进度与设计文档的冲突

1. `docs/PROJECT-PROGRESS.md` 最新修订 V252 已描述 Stage 1R1 和已推送状态，正文“当前基线”仍引用旧
   V1.9、旧包和“未 push”；“当前阶段”也没有反映当前分支。
2. 同文 `:604,641` 明确单卷压缩/解压只绑定旧 Candidate `7F0465…`，但 `:647-648,700-701`
   又称最终 Candidate 已完成，证据归属冲突。
3. 该文仍列 `local.properties` 无效；最新修订已记录本机路径修正。应将历史问题与当前事实分开。
4. `docs/design/12-缓存与4K性能设计.md:27` 仍允许降低主缓存和切软解，冲突于当前 PRD V13 与冻结的视频优先合同。
5. 阶段 1R1 计划中的部分 RED 步骤没有独立失败证据；不能因为当前实现已有测试就补写历史 RED 通过。

本轮只记录冲突，不据此改写冻结契约、用户 PRD WIP 或历史验收结果。

## 本次验证与环境阻断

| 检查 | 结果 |
| --- | --- |
| 根仓状态、分支、HEAD、上游、fetch | 已读取，成功 |
| Issue #11 与开放事项清单 | 已读取，Issue #1-#16 均为 OPEN；OPEN 本身不等于代码尚未整改 |
| 项目初始检查 | 根 `.memory/memory.json` 不存在；`.codegraph/` 存在 |
| CodeGraph | status 可用；`codegraph sync` 返回 Already up to date；索引包含旧 worktree，取证须核对路径 |
| 范围差异空白检查 | 独立审核运行 `git diff --check 4d779f3 32db9a0`，退出码 0 |
| 当前全量单测与 Debug 构建 | 未通过，测试和构建任务未真正进入执行 |
| Markdownlint | 环境故障后未运行，不能报告 PASS |
| Native Host、设备、NAS、长窗口、人工双指、Release | 本轮未运行 |

首次基线命令在项目 Android 目录执行：

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --offline --console=plain
```

退出码为 `1`，首个错误是离线模式缺少 `com.android.tools.build:gradle:9.1.1` 缓存，
同时缺少 `org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.21` 缓存。未进入测试，不是业务测试失败。

按原有在线入口重试时，PowerShell 在命令执行前崩溃，退出码为 `-532462766`：

```text
System.TypeInitializationException: PowerShellConfig
 -> System.TypeInitializationException: DefaultSerializationBinder
 -> System.OutOfMemoryException
 at Newtonsoft.Json.Utilities.ThreadSafeStore`2..ctor(...)
 at Microsoft.PowerShell.ManagedPSEntry.Main(...)
```

此时停止构建与网页尝试，未修改代理、镜像、依赖或系统设置。
既有 V252 的 1028 项通过与旧 APK 哈希只保留历史属性，不作为本次验证。

## 正式网页审核状态

- 应用内浏览器能够加载，已观察到预期账号、精确 `redroid_player-Web-A`、仅限项目记忆。
- 模型菜单实际观察到 `GPT-5.6 Sol` 被选中、`Pro` 为第 5 档。
- 后续控件调用出现 `locator.press: no_matches`，网页读取出现 `Runtime.evaluate` 超时。
- 使用同一浏览器新建干净标签页恢复后，本机又发生上述 PowerShell OOM，未完成完整 Preflight。
- Web B/C 本轮设置核验未完成；没有发送新的 Prompt，没有当前 SHA 的新网页裁决，没有启动生成等待计时。
- 本次创建的两个临时标签页已关闭；没有修改既有会话内容，也没有接管旧 Relay Lock。

## 整改顺序与停止位置

1. 在环境恢复后重新锁定 HEAD、PRD WIP 和网页状态，完成本次 C2 Web A 设计与 C3 Web B 独立审核。
2. 主编排完成 C4 可实施性裁决与 C5 冻结：文件安全 F-01/F-02 不属于旧 Timeline Scope X，不能冒用其授权。
3. 按 F-01、F-02、Timeline 测量三组最小切片执行失败回归、最小修改、定向/全量验证和独立复审。
4. 同步进度正文与性能设计；压缩修订历史但保留可追溯引用，不把旧包证据转给新包。
5. 取得当前 SHA 的正式复审后，再按权限进入 Git 发布和候选门；真实 NAS/设备与最终产品验收保留独立条件。

当前已建立本次产品意图 P，`Freeze reference=pending`；没有为新文件安全修复建立 X。
停止于 C1 核对完成、C2 Preflight 未完成。已确认问题与具体最小整改可供审阅，不能声称修复闭环。

## 交付字段

```text
CODE_REVIEW: CHANGES_REQUIRED
LOCAL_REMEDIATION: NOT_IMPLEMENTED
CURRENT_SHA_TESTS: BLOCKED_BEFORE_TEST_EXECUTION
WEB_PROMPT_SEND_STATUS: NOT_SENT
GATED_CANDIDATE_SHA: NOT_CREATED
RELEASE_CANDIDATE: NOT_CREATED
FINAL_INTEGRATION: NOT_RUN
UNATTENDED_MULTI_ENDPOINT_DELIVERY: BLOCKED
COMMIT: NOT_RUN
PUSH: NOT_RUN
```

本轮新增本报告和被 Git 忽略的本地意图/基线记录。未修改业务代码、原有测试、PRD 或系统配置。
详细启动状态保存在本地 `.ai/handoffs/delivery-audit-20260908/initial-status.txt`；
其中 527 条既有路径记录包含 `.worktrees/` 展开的文件，不能解释为本轮新增文件数。
受 OOM 影响，报告落盘后的最终 Git 状态和 Markdownlint 未再运行，交付状态不升级。
