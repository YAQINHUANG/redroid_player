# 四阶段 Codex 执行提示词（2026-11-30）

**用途：** 产品负责人把对应阶段的提示词整段复制给 Codex 执行。执行者为 Codex，阶段审核为 Claude，合并需产品负责人授权。
**依据：** [四阶段交付计划](2026-11-30-delivery-plan-claude.md)、[全量审核报告](../reviews/2026-11-30-full-audit-claude.md)。

使用顺序：

1. 现在把“阶段 1 提示词”发给 Codex。
2. Codex 完成后会把阶段 PR 从 Draft 改为 Ready 并告诉你。你对 Claude 说“审核阶段 1，PR #42”。
3. Claude 审核通过后，你对 Codex 说“阶段 1 通过，合并并开始阶段 2”，同时发“阶段 2 提示词”。需整改时，把 Claude 的整改清单原样发给 Codex。
4. 阶段 3、4 同理。

**所有提示词的通用约束（2026-12-02 增补）：** Codex 必须遵守 `AGENTS.md`「风险分级与修复尺度」。高风险（丢数据、崩溃、播放卡死、丢配置）必须修；中风险修主路径；低风险（多个罕见条件叠加、只在测试构造中出现、瞬间显示异常）不修、不做防御性编程、不追加审核用例，只在 `docs/STATUS.md`「低风险观察」记一行。每阶段新增审核用例最多两批、每批不超过 20 条。

---

## 阶段 1 提示词

```text
你是 redroid_player 的交付执行者。本任务是“阶段 1：主线收敛与自动出包”。

【必读】
- 仓库 YAQINHUANG/redroid_player，先 git fetch 并确认真实分支与 SHA。
- 交付计划：docs/superpowers/plans/2026-11-30-delivery-plan-claude.md（第 1、2 节）
- 审核报告：docs/superpowers/reviews/2026-11-30-full-audit-claude.md（P1、P2、R1、R3、M4）

【用户已批准的新流程（覆盖 AGENTS.md 中与之冲突的部分）】
- 不执行 Web A/B/C 网页审核、浏览器中继、P/X 范围信封、Freeze、staged tree 哈希绑定、候选测试同一性证明。
- 不再向 docs/provenance、tmp/data 归档证据；不再给 PROJECT-PROGRESS.md 追加版本。证据 = CI 日志 + PR 描述 + 自动构建的 APK。
- 一个阶段只有一个 PR；阶段末由 Claude 审核；未经用户说“阶段 1 通过”不得合并。
- 保留红线：192.168.192.159:5555 只读；设备操作只在 5556 且只用 install -r（不卸载、不清数据、不改既有 SMB 配置）；不删除或改写用户媒体；不修改 libmpv/libsmb2/mpvKt 第三方仓；不 force push、不改写历史、不自动合并。
- 每个修复先写在旧代码上失败的行为测试，再改代码；新增测试禁止读取源码文本做字符串断言。

【起点】
- 分支 stage/1-trunk，Draft PR #42（base: main）。它基于 #40 head 515dc04（已含 #39、#40）并包含计划文档。
- 已完成提交 a3594f7：
  1) 根目录 .github/workflows/ci.yml（native-host：Native Host 全套 ASan/UBSan；jvm-unit：:app:testDefaultQaUnitTest）；
  2) libmpv 公共头 client.h/stream_cb.h 放入 app/src/test/cpp/host_include/mpv；
  3) SMBJ 0.13.0 及 asn-one 0.6.0、mbassador 1.3.2、bcprov-jdk18on 1.78.1、slf4j-api 1.7.36 改为 Maven 固定坐标（替代未入库的 app/libs）；
  4) archive_inspect 测试夹具声明 supports_handle_rename()，与生产 SMB 后端一致；本地 Host 结果 56/56。
- 首次 CI 运行尚未观察到。先确认 PR #42 上两个任务在跑；若仓库未启用 GitHub Actions，停下来告诉用户到仓库 Settings → Actions 启用，再继续。CI 红就先修到绿。

【任务】
S1-2 修时间线精确跳转 3 秒倒退（审核 P1）
- 现状：TimelineController.dispatchExactSeek() 只能靠 EXACT_CONFIRM_TIMEOUT_MS 超时结束，每次松手卡 3 秒、不能再拖、播放 3 秒后才恢复，并弹 timeline_seek_unconfirmed。
- 要求：用 mpv 标准信号判定完成，不修改 libmpv 内核。推荐做法：新增 JNI 异步命令入口（mpv_command_async + reply_userdata），在 event 线程把 MPV_EVENT_COMMAND_REPLY 连同 reply id 转给 Kotlin；某次 exact seek 收到自己的 reply 后，其后的第一个 MPV_EVENT_PLAYBACK_RESTART 即为完成（同一 event 线程、同一主线程派发，顺序有保证）。新请求、换片、双指开始、Activity 暂停都使旧请求作废。命令失败立即结束；超时只作兜底（建议 5 秒），只有真正超时或失败才提示。
- 同步修改 TimelineControllerScrubTest 中把“收到 restart 也不结束”写成期望的用例，改为：成功跳转后立即可再次拖动、原播放状态立即恢复、无提示；旧 reply/旧 restart 不能结束新请求；失败与超时路径才提示。
- Issue #28 在 PR 描述中说明“改用 mpv 标准信号，不再修改内核”，阶段合并后关闭。

S1-3 Native 测试全绿：以 CI 的 native-host 结果为准（a3594f7 已修 archive_inspect）。

S1-4 底层组件包（需要在用户这台电脑上执行）
- 从当前能出包的本地环境导出 x86_64 底层组件：Android.mk 中 PREFIX_X64 指向目录下全部被引用的 .so（libmpv、FFmpeg 各库、libplacebo、libass 等及 VA-API 相关运行库）与 include/；libsmb2 的源码版本/提交与补丁清单（仓库内 jni/smb2/lib/libsmb2.a 的来源）；7-Zip 等已在仓库内的不重复打包。
- 生成 manifest.json：每个文件的相对路径、大小、SHA-256，以及来源版本（参考 buildscripts/include/depinfo.sh、stage01-sources.json）。
- 打包为 native-deps-x86_64-<YYYYMMDD>.tar.zst（或 .tar.gz），用 gh release create --prerelease 上传为 Release 附件，tag 用 native-deps-x86_64-<YYYYMMDD>，标题注明“仅供构建使用”。不得包含任何凭证、keystore、用户媒体或 SMB 配置。
- 新增 scripts/fetch-native-deps.sh：下载指定 tag 的附件，按 manifest 校验 SHA-256，解压到 Android.mk 期望的位置；校验失败即退出非零。
- 把当前 5556 已安装版本所用的签名证书（Debug keystore）以 base64 写入仓库 Secret（gh secret set），用于 CI 签名，保证 install -r 能覆盖升级并保留配置。不得把 keystore 提交进仓库。

S1-5 CI 出包
- 在 ci.yml 增加 apk 任务：fetch-native-deps.sh → 用固定版本 NDK 构建 libplayer.so（沿用现有 stage01 构建脚本/Android.mk 的参数）→ :app:assembleDefaultDebug（x86_64）→ 用 Secret 中的证书签名 → 上传 APK 与 SHA-256、证书指纹。
- versionCode 必须大于 5556 当前已安装的 8050（universal）/4050（x86_64）。

S1-6 仓库瘦身
- 先在瘦身前的提交上打 tag：archive/pre-stage1-20261130 并推送。
- 从主线删除（git rm，不改写历史）：docs/provenance/、tmp/、根目录一次性脚本（*.sh、*.bat、*.ps1、*.py 中与产品构建无关者）、poc-libvlc/、docs/redroid-debug/、build_output/、recovery/、test_artifacts/、test_assets/ 中非测试必需文件、.superpowers/、.qoder/。逐项核对没有被构建或测试引用后再删；被引用的保留并在 PR 中说明。
- 更新 .gitignore，防止证据与临时文件再次入库。

S1-7 流程文件精简
- 重写 AGENTS.md（≤100 行）：上面的“新流程”与红线、阶段 PR 规则、构建与测试命令（含 fetch-native-deps.sh）、合并需用户授权。
- 把 docs/AI-ENGINEERING-WORKFLOW.md、docs/AI-BROWSER-RELAY.md、docs/PROJECT-PROGRESS.md、docs/agent-workflow/ 移到 docs/archive/。
- 新建 docs/STATUS.md（一页）：当前阶段、主线 SHA、最新 APK、开放问题、下一步。

【不做】
- 不改任何播放、文件、时间线行为（S1-2 除外）；不重建 libmpv/FFmpeg；不做 Linux 全量底层重建。

【完成标准（Claude 将逐条审核）】
- PR #42 上 native-host、jvm-unit、apk 三个任务全绿；APK 可下载，附 SHA-256 与证书指纹，指纹与 5556 现有安装一致。
- 干净克隆 + fetch-native-deps.sh 即可本地复现 APK 与全部测试。
- S1-2 的新测试在旧代码上失败、新代码上通过。
- 主线无 provenance/tmp/一次性脚本；AGENTS.md ≤100 行；STATUS.md 真实。
- 除 S1-2 外无产品行为变化。

【交付】
- 更新 PR #42 描述：任务对照表（编号 → 提交 → 测试/证据）、CI 运行链接、APK 链接与 SHA-256、未完成项及原因、发现但未处理的问题。
- 把 PR #42 从 Draft 改为 Ready for review，然后停止，告诉用户“阶段 1 已提交审核，PR #42”。不要合并，不要开始阶段 2。
- 若 5556 在线且用户同意，可用 install -r 装 CI 包做 5 分钟冒烟（启动、SMB 播放、拖动松手无 3 秒等待），结果写进 PR；不在线则写“未运行”。
```

---

## 阶段 1 整改提示词（2026-12-01 审核后）

```text
你是 redroid_player 的交付执行者。阶段 1（PR #42）经 Claude 审核为“需整改”。只做下面的整改，不扩大范围。

【必读】
- 审核报告：docs/superpowers/reviews/2026-12-01-stage1-review-claude.md（在分支 claude/audit-plan-20261130 上）。
- 先把该分支合并进 stage/1-trunk（git fetch 后普通 merge，只涉及 docs/superpowers 下的计划、提示词、审核文件），让主线带上最新计划。

【流程与红线】同 AGENTS.md（含“风险分级与修复尺度”：低风险不修、不做防御性编程、不追加审核用例）；不合并到 main；不 force push；5556 只用 install -r；5555 只读。

【B1 签名改回简单做法（阻断）】
- 删除 scripts/ci-signing/ 全部文件，以及 AGENTS.md、STATUS.md、PR 描述中关于“隔离签名仓库/细粒度令牌/每小时轮询”的规则与说明。不要创建任何新仓库或令牌。
- 在 .github/workflows/ci.yml 的 apk 任务中，构建后直接用仓库 Secret REDROID_DEBUG_KEYSTORE_B64（若已删除，由本地持有原 keystore 的环境用 gh secret set 重新写入；密码为 Android Debug 默认值）对 x86_64 APK 签名。该签名步骤只在 push 到 main，或 PR 的 head 仓库等于本仓库时运行。
- 签名后用 apksigner 打印证书 SHA-256，断言等于 09105c54ed0bb5ed979c5ac18bd3be5cf5506c7c18fe2813527fdc87cfe41347，不等即失败。上传已签名 APK、SHA-256、证书指纹（工件名带提交 SHA）。未签名构建保留为同一任务的中间产物即可。
- AGENTS.md 中签名一节改为：CI 用仓库 Secret 签名并校验指纹；keystore 不得入库。

【B2 精确跳转完成判定补强（阻断）】
- TimelineController：收到本请求 reply 后的 PLAYBACK_RESTART，还要核对当前 time-pos 与目标（夹在 0 与时长之间）相差不超过 0.5 秒才算完成；不满足则继续等待，5 秒兜底不变。也可改用“被放弃/超时的 seek 设隔离窗口、窗口内 restart 不结束新请求”，二选一，选更简单可靠的。
- 新增 3 条行为测试，每条都要在当前代码上失败：
  1) 预览 seek 超时后进入精确跳转：新 reply → 旧预览的 restart（位置仍为旧值）→ 不结束 → 新 restart（位置=目标）→ 结束并恢复播放；
  2) 暂停填充 seek 被拖动放弃后同样顺序；
  3) 新拖动取代上一个精确跳转后同样顺序。
- 现有 TimelineControllerScrubTest 全部保持通过。

【建议一并处理】
- versionName 改为 0.9.1-stage1（versionCode 继续大于 8051）。
- finishExactSeek 借 onHostResuming 恢复播放时，若最终未恢复，还原 lastHostPaused。
- 删除 docs/timeline-realtime-rendering-docs-v2.zip。
- PR 描述压缩为：任务对照表、CI 链接、签名 APK 链接与 SHA-256/指纹、5556 冒烟记录、未完成项。历史叙述删掉。

【设备冒烟（需要用户同意，5556 在线时）】
- 用本轮 CI 的签名包 install -r，回读安装包 SHA-256 与 CI 一致；5 分钟：冷启动、打开 SMB 视频播放、连续两次拖动松手（第二次落点正确、无 3 秒等待）、第二次拖动中取消（回到第一次落点）、退出重开。结果写入 PR。

【不做】
- 不修复审核报告第 6 节 N1–N4（已排入阶段 2/3），但在 PR 的“已知未完成”里列出。

【交付】
- CI 三项全绿（apk 任务包含签名与指纹断言），PR 改为 Ready for review，然后停止并告诉用户“阶段 1 整改完成，PR #42”。
```

---

## 阶段 1 收口提示词（2026-12-02）

```text
阶段 1 收口指令（来自节点审核，用户已同意）。不要再追加新的审核用例批次。

0. 先 git fetch 并读最新 AGENTS.md 的“风险分级与修复尺度”，以后都按它决定改不改、改多少。

1. 冻结范围：阶段 1 从现在起只接受三类修改：
   (a) 让 CI 恢复全绿所必需的；
   (b) 高风险问题（崩溃、数据丢失、播放卡死、丢配置）或违背阶段 1 完成标准的问题；
   (c) 节点审核明确提出的整改项。
   其余新发现（播放历史/检查点/列表/删除后续播等边角）写进 docs/STATUS.md 的“阶段 3 待办”或“低风险观察”，不在本 PR 修。
   已经写好的低风险防御代码先不要动，也不要再加；保留还是回退由节点审核决定。

2. 恢复 CI（12-02 起作业未启动，注释为付款失败或支出上限；仓库未过期产物约 874 MB，超过 Free 账户 500 MB 存储额度）：
   - 删除旧的 Actions 产物，只保留最新候选需要的签名 APK（gh api -X DELETE repos/YAQINHUANG/redroid_player/actions/artifacts/<id>）。
   - ci.yml 所有 upload-artifact 加 retention-days: 3；不再上传 transfer parts 之类的拆分大产物。
   - APK 任务只在 PR 为 Ready for review、push 到 main 或手动触发时运行；Draft 期间只跑 Native Host 与 JVM。
   - 清理后若 CI 仍提示付款/支出上限，停下来告诉用户去 GitHub 账单页检查，不要自行开通付费。

3. CI 全绿后：确认签名 APK 与证书指纹 09105c54…1347；5556 在线时做冒烟（install -r，冷启动、SMB 播放、连续两次拖动松手、取消第二次拖动、退出重开），并额外验证 3 项：
   ① 打开 SMB 视频后立刻拖到 5 分钟处并退出，重新打开应从约 5 分钟处续播；
   ② 播放列表中删除正在播放的视频，应自动播放下一个且不被停止，删除的视频不再出现在最近播放；
   ③ 拖动进度条中途被系统操作打断（如按返回键），画面不跳到预览位置。
   结果逐项写入 PR。

4. PR 描述精简为：任务对照表、CI 链接、签名 APK 与 SHA-256/指纹、5556 冒烟记录、阶段 3 待办与低风险观察清单。然后改为 Ready for review，告诉用户“阶段 1 收口完成，PR #42”，停止。
```

---

## 阶段 2 提示词

```text
你是 redroid_player 的交付执行者。本任务是“阶段 2：数据安全与功能缺陷清零”。
前提：阶段 1 已由用户批准并合并到 main。

【必读】
- 交付计划第 1、3 节；审核报告 §5.2（D1–D5、D8）与 §6。
- AGENTS.md（阶段 1 已改为新流程）与 docs/STATUS.md。

【流程与红线】同 AGENTS.md：一个 PR、先失败测试后修复、CI 全绿、不合并、5555 只读、5556 仅 install -r、不删改用户媒体、不改第三方仓。按“风险分级与修复尺度”决定投入：本阶段是数据安全阶段，高风险项必须覆盖失败/取消/中断；低风险边角只记录不修。

【起点】从最新 main 开分支 stage/2-data-safety，Draft PR 指向 main，标题“[阶段 2] 数据安全与功能缺陷清零”。

【任务】
S2-0 TXT 保存在真实 NAS 上失败（阶段 1 审核 N1，P1，最先做）：
  - SmbTextFile::save 写完后通过 transaction.temporary_handle() 回读算摘要，而该句柄生产环境无 FILE_READ_DATA；改为单独以 READ|DELETE 打开临时文件回读（与压缩 capture_recovery_file 一致），或为 TXT 临时文件申请读权限。
  - Kotlin SmbRepository 与 Native SmbTextFile::save 对同一 token 各写一次 phase 1 标记，第二次 rename_no_replace 必然冲突；只保留一层写入（建议 Native 写，Kotlin 只登记 registry）。
  - 新增按访问权限拒绝读取的假后端 Host 测试，在旧代码上失败；5556 隔离目录真机保存（新建、修改、含中文）成功后写入 PR。
S2-14 NAS 修改时间换算（审核 N3，须在 S2-3 前完成）：smb_stream.cpp 四处把 libsmb2 的 Unix 秒当成 1601 起的秒；改为 >0 即可用，ticks = (秒 + 11644473600) * 10^7 + 纳秒/100；Host 测试覆盖 2026 年时间戳。
S2-13 完成的结果不得被恢复流程撤销（审核 N2）：压缩（kind 1）和 TXT（kind 2）在改名成功后若 COMMITTED 标记写入失败，下次启动 recover_prepared 会删除新结果。改为：新对象已在最终位置即向前恢复（保留新结果、清理备份与临时文件），只回滚尚未就位的部分；COMMITTED 写入失败有限重试。Host 测试“改名成功 + COMMITTED 失败 → 恢复后新结果仍在”。
S2-1 多卷压缩回滚（审核 D1）：archive_volume_transaction 的 cleanup_temporary 只删除本次确实创建成功（持有句柄/已确认身份）的临时卷；未创建或无法确认的报告为残留，不按路径删除。把审核报告附录 A 的探针改为回归测试。
S2-2 SMB 根（D2）：编号只增不减（持久化计数器，不复用）；SmbRootManageActivity 删除根时调用 smbRemoveRoot 注销底层连接；依赖该根的收藏、历史、回收站记录显示“根已删除”，不得指向新根，不静默删除这些记录或任何文件。
S2-3 跨根移动（D3）：复制前记录源大小与修改时间，删源前复核，不一致则保留源并给出明确提示；取消清理同样复核已建目标。
S2-4 TXT（D4）：页面重建时按会话保存状态恢复界面（保存中禁用编辑、显示进度）；Robolectric 重建测试。
S2-5 本地收藏（D5）：addCurrentFavorite 存储前用 uriForStorageAndOrigin 统一为 file://；行为测试覆盖“本地播放→收藏→首页再打开”。
S2-6 凭证（D8）：密码解密失败时标记该根“需重新输入密码”并在界面提示，不以空密码注册；关闭 allowBackup 或用备份规则排除凭证与恢复密钥文件。
S2-7 Issue #1 #2 #3 #4：代码中已有修复，补齐行为测试后在 PR 中列出，合并后关闭。
S2-8 Issue #17 #18 #19 #22 #23 #24 #29 #30：逐项先写复现测试；复现则修复，不复现则附测试说明可关闭。
S2-9 Issue #27：用 Host 测试覆盖恢复标记篡改。
S2-10 55 个 @Ignore 设备测试：已被 Host/JVM 覆盖的删除，其余标注延期原因。
S2-11 本阶段改到的文件中的“读源码字符串”测试替换为行为测试。
S2-12 多卷中文密码解压（必做，Issue #26）：
  - 自建样例 Host 回归：ZIP 原生分卷（AES、传统加密两种）与 7z 多卷，密码含中文；完整解压并校验内容。
  - ZIP 传统加密：Windows 中文系统生成的样例密码按 GBK 编码，而当前 7-Zip 引擎在 Android 上按 UTF-8 转换；实现“UTF-8 校验失败后按 GBK 再试一次”，AES、7z、RAR 不受影响。
  - RAR4/RAR5 多卷（.part1.rar、.rar/.r00）中文密码：使用用户提供的样例（向用户索取文件位置与密码）。样例与密码只放在仓库外的本地私有目录，通过环境变量传给 Host 测试；CI 中缺样例时跳过并标明，PR 中附本地运行结果（不写密码）。
  - 密码错误、缺卷、卷损坏、取消：提示清楚，不留下残缺文件。
  - 用脚本生成 KB 级、可公开的格式样例（ZIP 原生分卷、7z 多卷、中文文件名与中文密码、取消场景）并入库，使 CI 中的格式用例不再是 NOT_RUN；RAR 只能用用户样例的部分在本地运行并在 PR 记录。

【不做】不新增文件管理功能，不改变已确认的回收站与冲突处理交互；完整真机回归放在阶段 3。

【完成标准（Claude 将逐条审核）】
- 每项有“修复前失败、修复后通过”的测试；CI 全绿。
- 任何写/删路径在“无法确认是本次创建的对象”时都不删除。
- 用户样例在本地 Host 上完整解压通过。
- PR 中列出可关闭的 Issue 及对应测试。

【交付】更新 PR 描述（任务对照表、CI 链接、APK、样例验证结果、未完成项、发现但未处理的问题），改为 Ready for review，停止并告诉用户“阶段 2 已提交审核，PR #xx”。不合并，不开始阶段 3。
```

---

## 阶段 3 提示词

```text
你是 redroid_player 的交付执行者。本任务是“阶段 3：播放与时间线稳定”。
前提：阶段 2 已由用户批准并合并到 main。

【必读】交付计划第 1、4 节；审核报告 P3、P4、D7、D9、§6 的 A02/A08；AGENTS.md；docs/STATUS.md。

【流程与红线】同 AGENTS.md（含“风险分级与修复尺度”：时间线和播放的罕见时序组合属于低风险，只记录不修）。设备操作只在 5556：开始前向用户确认授权“安装测试包（install -r）、在隔离测试目录写文件、临时断开 NAS 10–20 秒”。不卸载、不清数据、不改既有 SMB 配置、不动用户媒体。人工手势结论只认用户实际操作。

【起点】从最新 main 开分支 stage/3-playback，Draft PR 指向 main，标题“[阶段 3] 播放与时间线稳定”。

【任务】
S3-1 SMB 播放自动恢复（P3）：smb_read_cb 读失败时在同一偏移重连并重试，设置次数与总时长上限，期间不清空已缓冲数据；超过上限才报错；取消/关闭立即退出重试。Host 测试注入读失败验证。
S3-2 播放缓冲：按 Redroid 服务器环境调大 demuxer 缓冲（在 5556 实测后定默认值，建议 256–512 MB），设置中可调；只影响主播放器网络读取，不降低画质、硬解或解码。
S3-3 锁顺序（P4，并处理 Issue #5）：get_or_create_browse_session 取得根配置快照后先释放 g_roots_mutex，再等待单根会话锁，拿到后复核配置代次；Host 并发测试证明一个根上卡住的目录操作不阻塞另一根打开视频。
S3-4 抽帧器单一所有者（D7，处理 Issue #12、#21）：进程内唯一抽帧服务，浏览器缩略图与时间线胶片通过它排队；创建/销毁加锁；浏览器↔播放器反复切换两边缩略图正常。
S3-5 双指（D9，复核 Issue #6、#7）：静默确认超时后复位，保证随后可拖动；确认缩放期间无时间线派生的 seek/截图/解码/SMB 读。
S3-6 #40 生命周期：快速退出重开、换片、删除后续播、通知栏控制；旧实例释放超过 3 秒时显示“正在关闭上一个视频”并允许返回。
S3-6b 恢复重试（阶段 1 审核 N4-1）：恢复流程除冷启动外，在 SMB 根重新可达或进入相关目录时重试；测试“启动时 NAS 不可达、随后恢复连接，残留标记被处理”。
S3-7 Issue #25 播放器控制区真机视觉确认与修正（截图对照规格）。
S3-8 性能：用现有时间线指标在 5556 测拖动与双指帧耗时，超阈值才优化（#16）；#9 #10 #13 #14 #15 #20 默认延期并在 PR 中说明。
S3-9 5556 集中真机会话（约半天，一次完成）：安装 CI 包；4K SMB 连续播放 30 分钟；播放中断开 NAS 10–20 秒验证自动恢复；拖动/双指/换片/退出重开；阶段 2 文件操作在隔离目录回归；用用户的多卷中文密码压缩包在 NAS 上解压到隔离目录。记录设备、APK SHA-256、步骤、结果、关键日志。
S3-10 给用户一份 15 分钟手势体验清单（通过 scrcpy：拖动预览、松手跳转、双指放大缩小、暂停后缩略图），收集“可接受/问题”结论写入 PR。

【不做】不做 80–100 GB 长窗口压测；不重写时间线渲染架构；不为时间线降低主播放器质量。

【完成标准（Claude 将逐条审核）】
- CI 全绿；重试、锁顺序、抽帧服务均有行为测试。
- 真机记录与 PR 中 APK 的 SHA-256 一致；30 分钟播放与断网恢复有日志。
- 用户手势体验为“可接受”。

【交付】更新 PR 描述，改为 Ready for review，停止并告诉用户“阶段 3 已提交审核，PR #xx”。不合并，不开始阶段 4。
```

---

## 阶段 4 提示词

```text
你是 redroid_player 的交付执行者。本任务是“阶段 4：发布候选与验收”。
前提：阶段 3 已由用户批准并合并到 main。

【必读】交付计划第 5 节；AGENTS.md；docs/STATUS.md。

【流程与红线】同 AGENTS.md（含“风险分级与修复尺度”）。阶段 4 只修验收中发现的高、中风险问题。产品决定：仅自用、保留 RAR；保留现有包名 is.xyz.mpv 与现有签名证书，确保覆盖安装保留配置。

【起点】从最新 main 开分支 stage/4-release，Draft PR 指向 main，标题“[阶段 4] 发布候选与验收”。

【任务】
S4-1 版本：versionName 1.0.0，versionCode 继续递增且大于 5556 已安装版本；签名证书不变。
S4-2 RC：由 CI 从本分支构建 1.0.0 RC，上传到 GitHub 预发布 v1.0.0-rc1，附 SHA-256；同时附上一个测试包作为回退包。
S4-3 中文使用说明（一页）：添加 SMB 根、播放、时间线手势、文件操作、回收站、压缩解压（含多卷中文密码）、已知限制、如何回退。随 Release 提供。
S4-4 第三方声明：按仅自用整理，确保与 APK 内许可证文件一致。
S4-5 在 5556 上 install -r 安装 RC，核对 SMB 配置、收藏、历史完整保留。
S4-6 给用户一份 30 分钟最终验收清单（含用自己常用的多卷中文密码压缩包实际解压一次），收集逐项结论写入 PR。
S4-7 用户在 PR 中确认验收通过后：等待 Claude 审核与用户“阶段 4 通过”，再合并、打 v1.0.0 标签、发布正式 Release、关闭已完成 Issue、延期项标注“1.0 之后”、STATUS.md 标记交付。

【完成标准（Claude 将逐条审核）】
- RC 由 CI 从 main 的确定提交构建，SHA-256 与用户安装的一致；覆盖安装保留配置；回退包可用；验收清单每项都有用户结论。

【交付】更新 PR 描述，改为 Ready for review，停止并告诉用户“阶段 4 已提交审核，PR #xx”。
```
