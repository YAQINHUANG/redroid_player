# redroid_player 全量全链路对抗性审核（2026-11-30）

**审核人：Claude（独立审核，非原开发 Agent）**
**审核代码：PR #40 head `515dc04a7853a4a48cab268049fb7aacf475e965`（GitHub 上最新的产品代码）**
**配套计划：[四阶段交付计划](../plans/2026-11-30-delivery-plan-claude.md)**

## 1. 给产品负责人的结论

1. **功能基本都做出来了，差的是“收口”。** 首页、SMB 多根浏览、4K 播放、时间线、双指缩放、删除/回收站、复制移动、压缩解压、TXT 编辑、收藏历史都有实现，并且在 Redroid 5556 上有过短时真机运行记录。剩余工作主要是：修掉一批确定的缺陷、让播放在网络抖动下更稳、把版本做成能重复出包和能升级安装的正式版本。
2. **最新代码里有一个必须先修的体验倒退。** 11 月 29 日的修改让时间线“拖动松手后跳转”每次都要卡住约 3 秒，期间不能再拖动、原本在播放的视频要 3 秒后才继续，并且每次都会弹出“无法确认本次定位已完成”。这是最常用的操作，必须在合并前修复。
3. **最新代码自带的底层自动测试是红的。** 同一批修改后，压缩解压相关的 56 项检查中有 2 项失败，说明改动提交前没有跑完整测试。
4. **进展慢的主因不是代码难，而是流程太重。** 从 8 月 25 日以来主线 `main` 没有任何前进；目前有 9 个互相叠放、都没合并的 PR；仓库里“证据和过程记录”文件（4,858 个，约 248 MB）比整个 Android 工程（约 2,000 个文件、约 20 MB）还多；每个小修改都要走网页模型双审、提交树哈希绑定等仪式，而网页审核本身又多次因浏览器故障停摆。
5. **最快的路线：4 个大阶段，约 16–25 个有效工作日（约 4–5 周）。** 前提是同时精简流程：每阶段一个 PR，自动化测试把关，阶段末由我审核，最终由你做一次体验验收。详见[交付计划](../plans/2026-11-30-delivery-plan-claude.md)。

## 2. 审核范围与方法

| 项目 | 事实 |
| --- | --- |
| 仓库 | `YAQINHUANG/redroid_player`（私有） |
| 默认分支 / `main` | `def94cbe`，2026-08-25 之后无前进 |
| 最新产品代码 | PR #40 分支 `codex/player-m02-playback-20261129`，head `515dc04`，领先 `main` 44 个提交 |
| 叠放中的 PR | #32–#38（总计划与 6 份阶段任务书，纯文档）、#39（归档密码/临时文件）、#40（播放生命周期），全部 open、未合并 |
| 11-30 当天分支 | 3 个 `wip-player-20261130-*` 草稿分支和 1 个 `artifacts-paused-20261130` 产物归档分支，内容为暂停前的检查点，不含新的产品修复 |
| 开放 Issue | 31 个（#1–#31），全部 open |
| CI / Release | 根仓无 GitHub Actions 工作流，无 Release |

**实际执行的验证（在云端隔离环境，使用 `515dc04` 的源码拷贝）：**

| 验证 | 结果 | 说明 |
| --- | --- | --- |
| Native Host 测试全套（`run_archive_host_tests.sh`，ASan/UBSan） | 15 套通过，`archive_inspect` 失败（56 项中 2 项失败） | 首次运行时 2 套无法编译：仓库缺少 `mpv/client.h`，需从 `docs/provenance/...` 里借用头文件才能跑起来 |
| 多卷压缩事务“误删外来文件”反例（本次新写探针） | `before=1 after=0`，**缺陷复现** | 见 §5 D1 |
| Android JVM 单测 / APK 构建 | 未运行 | 云端环境无 Android SDK，且无法下载依赖；GitHub 上也缺少构建 APK 所需的 libmpv/FFmpeg 预编译库 |
| 真机 / SMB / NAS | 未操作 | 本轮只读审核，未连接 5555/5556，未触碰 NAS 和用户媒体 |

**静态审核覆盖：** 第一方 Kotlin 约 3.2 万行、JNI 约 1.3 万行、JVM 测试约 1.9 万行、C++ 测试约 3,900 行；重点逐段阅读了播放器（`MPVActivity`）、时间线（`TimelineController`、`MpvCommandGate`）、SMB Native（`smb_stream.cpp`、`main.cpp`、`thumbnail_headless.cpp`）、文件操作、回收站、压缩事务、TXT 编辑、根配置与收藏。第三方 7-Zip/libmpv 不做逐行审计。

## 3. 进度评估（按用户功能）

| 功能 | 完成度 | 当前问题 / 未完成点 |
| --- | --- | --- |
| 首页（快速访问、本地、NAS、最近播放） | 已实现 | 本地视频在播放器里点“收藏”会失败（D5） |
| SMB 多根配置与管理 | 已实现 | 删除根后底层仍保留旧连接；新根会复用旧编号，导致旧历史/收藏/回收站指向新共享（D2）；密码解不开时静默用空密码，用户只看到“认证失败”（D8） |
| 目录浏览、排序、搜索、缩略图、元信息 | 已实现 | 浏览器与播放器共用同一个后台抽帧器，交接时缩略图可能空白（D7）；大目录浏览可能拖慢其它根的视频打开（P4） |
| 4K SMB 播放 | 已实现，有真机短播记录 | **网络瞬断即停止播放，没有自动重连；缓冲只有约 5–8 秒（按 4K Remux 码率）**（P3）；长时间（30 分钟、80–100 GB）未验证 |
| 字幕、音轨、倍速、解码模式、诊断 | 已实现 | 当前包未做完整回归 |
| 播放列表、历史续播、删除后续播 | 已实现 | #40 大改了播放生命周期，尚未审核、未上真机 |
| 时间线（拖动预览、精确跳转） | 已实现 | **#40 引入“松手卡 3 秒 + 每次弹警告”倒退（P1）** |
| 双指缩放 | 已实现，用户 7 月验收过手感 | #40 改为不阻塞界面，需真机复测；等待超时后可能暂时无法拖动（D9） |
| 删除、批量删除、回收站 | 已实现 | Issue #1–#4 的修复已在代码中，需核实后关闭 |
| 复制/移动/传输列表 | 已实现 | 跨根移动删源前不核对源文件是否被改过（D3） |
| 解压（ZIP/7z/RAR、分卷、密码） | 已实现 | #17/#18/#24/#29 待核实；中文密码 RAR 多卷需用户样例（#26） |
| 压缩（7z、分卷、密码） | 已实现 | 失败回滚可能删掉不属于本次任务的文件（D1，已复现） |
| TXT 查看/编辑 | 已实现 | 保存中旋转屏幕/页面重建后，新输入可能丢失（D4） |
| 构建、出包、升级 | **未闭环** | GitHub 无法独立出包（R1）；没有自动测试流水线（R3）；正式签名、版本号未定（R4） |
| 发布与验收 | 未开始 | 需要阶段 4 |

**总体判断：** 功能完成度约 85–90%；质量收口与交付工作约占剩余工作的全部。31 个开放 Issue 中，约 8 个已有代码修复只差核实关闭，约 12 个是真实待修项，约 9 个是时间线渲染重构类长期项（建议延期），2 个依赖你提供的外部材料。

## 4. 为什么推进慢（证据）

| 现象 | 证据 | 影响 |
| --- | --- | --- |
| 主线停滞 | `main` 最后一次前进是 2026-08-25；此后 3 个多月的工作都在未合并的分支和 PR 里 | 每个新 Agent 都要先花时间判断“哪里才是真代码” |
| PR 叠放不合并 | #32→#33→…→#38 与 #33→#39→#40 两条链，共 9 个 open PR；#33–#38 只有任务书文档 | 审核对象不断变化，无法形成“已通过的版本” |
| 过程文件压过产品 | `docs/provenance` 4,858 个文件、约 248 MB；`tmp/` 627 个文件、约 41 MB 被提交进仓库（仓库被跟踪文件合计约 314 MB，Android 工程仅约 20 MB）；`PROJECT-PROGRESS.md` 248 KB、修订到 V354 | 读上下文成本极高，真正的状态被淹没 |
| 流程仪式过重 | 现行执行规则含 Web A/B/C 网页模型审核、P/X 范围信封与 Freeze；`main` 上的版本还要求 staged tree 哈希等式、候选测试同一性证明等；8–11 月多次因“网页交接条件阻断”“浏览器 kernel assets 错误”停住 | 一个小修复也要走完整仪式；外部工具一坏就全停 |
| 只有你的电脑能出包 | libmpv、FFmpeg 等预编译库和 libsmb2 源码不在 GitHub；11-28 起云端 Codex 花了 3 天证明“如何构建”，11-30 以“A03 Linux no-go”暂停 | 任何云端 Agent 都无法独立验证修改 |
| 基本门禁反而缺失 | 没有 CI；#40 head 的 Native 测试是红的仍被推送 | 仪式多，但“改完必须全部测试通过”这一条没有自动化 |
| 为极少见情况过度设计 | Issue #28 计划修改 libmpv 内核、增加 12 字段协议，只为区分“被覆盖的跳转 B 与随后同目标的跳转 C” | 引出了重建 libmpv 的全套构建工作；而 #40 在等待它时直接把跳转完成判断删掉，造成 P1 体验倒退 |
| 设备经常离线 | 5556 多次因 ZeroTier 等网络问题 offline，设备验收反复 `BLOCKED` | 真机验收被分散在很多次短会话里 |

## 5. 问题清单

分级：**P1** 阻断交付或明显影响核心体验；**P2** 会在特定条件下出错或丢数据，应在交付前修；**P3** 质量/维护问题，可排期。证据等级：**已复现**（本次实际运行观察到）、**源码确认**（调用链完整，未在设备上复现）、**需验证**（存在并发窗口，需要行为测试确认）。

### 5.1 P1

**P1 · 时间线松手跳转每次卡 3 秒并弹警告（#40 引入的倒退）** — 源码确认，测试已把该行为写成期望。

- 位置：`TimelineController.kt` `dispatchExactSeek()`（约 780–819 行）。#40 的提交 `5b37633` 删除了按播放位置确认跳转完成的逻辑，新代码注释明确写着“只有失败或超时才能结束等待”；`EXACT_CONFIRM_TIMEOUT_MS = 3000`。
- 结果：每次松手后 `exactInFlight` 保持 3 秒 → `beginScrub()` 直接返回（不能再拖）；原本在播放的视频 3 秒后才恢复；超时后弹出 `timeline_seek_unconfirmed`（“无法确认本次定位已完成”）。`TimelineControllerScrubTest.oldPositionAndUncorrelatedRestart_doNotSettleNewExactSeek` 把“收到 playback-restart 也不结束”写成了期望。
- 修复方向：不再等待自研内核协议（#28）。用 mpv 自带信号：以异步命令发出 seek，收到该命令的完成回复后，再等到其后的第一个 `MPV_EVENT_PLAYBACK_RESTART` 即视为本次跳转完成；新的跳转会让旧请求作废。这样无需修改 libmpv，#28 可以以“改用标准信号”关闭。

**P2 · 最新代码的 Native 测试未全绿** — 已复现。

- `archive_inspect` 的 `create_late_takeover` 与 `renamed_create_late_takeover` 失败（54/56）。#39 的提交 `8371df6` 让“临时文件创建结果不确定”时改为报告残留、不再删除，但测试期望没同步（期望 `residual_paths.empty()` 且 `unlink_calls == 1`，实际为残留 1、删除 0）。
- 需判断：如果新行为是有意的（更保守、不误删），更新测试期望，并让界面给出“有残留临时文件”的提示；否则恢复清理。无论哪种，合并前必须全绿。

**R1 · GitHub 上的代码无法独立出包和跑全套测试** — 已复现。

- `github/libmpv`、`github/libsmb2` 被 `.gitignore` 排除；`Android.mk` 依赖仓库外 `PREFIX` 目录里的 libmpv/FFmpeg 等 `.so`；Host 测试需要 `github/libmpv/include/mpv/client.h`。仓库内只有一份 Android 用 `libsmb2.a` 二进制，没有对应源码。
- 修复方向：由你的本地环境一次性导出“播放器底层组件包”（x86_64 的 libmpv/FFmpeg 等 `.so`、头文件、libsmb2 源码版本号与校验和），作为 GitHub Release 附件或 LFS 文件固定下来；构建脚本按校验和取用。之后任何人（包括 CI 与我）都能从 GitHub 出同样的包。

**P3 · SMB 播放遇到网络瞬断会直接停止** — 源码确认，需断网验证。

- `smb_stream.cpp` `smb_read_cb()`：`smb2_pread` 失败即返回 -1，没有重连或重试；会话超时 10 秒。播放器缓冲 `demuxer-max-bytes` 固定 64 MB（`MPVView.kt`，原本是给手机省内存的默认值），对 60–100 Mbps 的 4K Remux 只够约 5–8 秒。
- 产品目标是“4K SMB 播放稳定”，Redroid 跑在服务器上内存充足。修复方向：读失败时在同一位置自动重连重试（有次数和时间上限，期间不丢已缓冲数据）；按 Redroid 环境调大播放缓冲（例如 256–512 MB，并可在设置中调整）。该项仅调整主播放器的网络读取和缓冲，符合“不为时间线降低主播放器质量”的红线。

**R3 · 没有自动化测试流水线，PR 无法自证** — 证据确定。根仓没有 `.github/workflows/`；GitHub Actions 运行数为 0。建议在阶段 1 建立：每个 PR 自动跑 JVM 单测、Native Host 测试并组装 APK，产物挂在 PR 上。

### 5.2 P2

**D1 · 多卷压缩失败回滚会删掉不属于本次任务的文件** — 已复现（本次探针）。

- `archive_volume_transaction.cpp` `cleanup_temporary()` 对所有计划中的临时路径逐个按路径删除，不区分是否由本次任务创建。探针：在第 2 卷的临时路径上预先放一个外来文件，压缩创建失败后 `abort()`，外来文件被删除（`before=1 after=0`）。
- 单文件事务的同类问题已在 #39 修复（改为按句柄绑定），多卷事务漏改。临时文件名带随机令牌，实际撞上的概率很低，但违反“不误删”红线，修复成本小：只删除本次确实创建成功（记录了句柄/身份）的临时卷。
- 探针源码见附录 A，可直接改成回归测试。

**D2 · 删除 SMB 根后，旧连接仍在、旧编号会被新根复用** — 源码确认。

- `SmbRootManageActivity.confirmDelete()` 只删配置，不调用 `smbRemoveRoot`，底层在进程结束前仍保留旧根的地址和凭证。
- `ManualSmbRootDao.insert()` 用“当前最大编号 + 1”，删除最高编号的根后再新增会复用同一编号；历史、收藏、回收站记录只按编号+路径识别，会指向新的共享。
- 修复方向：编号只增不减（持久化计数器）；删除根时同步注销底层连接，并把依赖该根的收藏/历史/回收站记录标记为“根已删除”而不是静默指向新根。

**D3 · 跨根移动在删除源文件前不核对源文件是否已变化** — 源码确认。

- `FileOperationManager.kt` 约 593、1011 行：复制完成后直接按路径删除源；取消清理（约 1031 行）同样按路径删除已建目标。若复制期间源文件被其它设备替换/修改，会删掉新内容。
- 修复方向（够用即可）：复制前记录源的大小和修改时间，删源前再查一次，不一致则保留源并提示“源文件在移动期间被修改，已保留”。

**D4 · TXT 保存过程中页面重建，新输入可能丢失** — 源码确认（与 11-23 审核 A05 一致，#39 未覆盖）。

- `TextEditorActivity.bindSession()` 重建时编辑框总是可编辑，保存状态没有恢复成“禁用编辑”；保存成功后 `finish()` 会丢掉重建后输入的内容。
- 修复方向：重建时按会话的保存状态恢复界面（保存中禁用编辑并显示进度）。

**D5 · 本地视频在播放器里收藏失败** — 源码确认（11-23 审核 A04，仍未修）。

- 播放器把 `file://` 转成裸路径 `/storage/...`，`FavoriteController.parsePath()` 只接受带 scheme 的地址，于是提示“根不存在”。播放器里已有 `uriForStorageAndOrigin()` 可直接复用。

**P4 · 一个慢的目录操作会拖住所有根的视频打开** — 源码确认，需并发测试。

- `get_or_create_browse_session()` 在持有全局根配置锁 `g_roots_mutex` 的同时，去等待该根会话锁；而会话锁可能被正在进行的目录枚举/统计持有最长 10 秒以上。播放打开（`smb_open_cb` 查根配置）和新增根都要拿 `g_roots_mutex`，因此会被一起卡住。
- 修复方向：拿到根配置快照后先释放全局锁，再等待单个根的会话锁，并在拿到后复核配置代次。

**D7 · 浏览器和播放器共用同一个后台抽帧器，交接时缩略图会空白** — 源码确认，需验证。

- `thumbnail_headless.cpp` 只有一个全局实例 `g_thumb`；浏览器（`FileBrowserFragment`）与播放器时间线各自 new 一个 `MpvHeadlessFilmstripFrameSource`，靠“谁先创建谁拥有”。浏览器 `onPause` 最多等 2 秒释放，超时则播放器时间线首轮抽帧失败；`thumbCreate` 对 `g_thumb` 的检查与赋值也没有加锁。
- 修复方向：做成进程内唯一的抽帧服务，由它排队服务两方请求并负责生命周期。

**D8 · SMB 密码解密失败时静默改用空密码** — 源码确认。

- `BaseMPVView.loadSmbConfig()` 解密异常时用 `""` 注册根，用户只会看到“认证失败”。`AndroidManifest` 为 `allowBackup="true"`，备份恢复到其它环境时 Keystore 密文必然解不开，正好触发该路径。
- 修复方向：解不开时标记该根“需要重新输入密码”并在界面提示；关闭备份或排除凭证文件。

**D9 · 双指缩放等待超时后，时间线可能暂时无法拖动** — 需验证。

- `beginDensityGesture()` 先把 `densityMediaQuiesced` 置为 false，1 秒超时只放弃恢复播放，不复位该标志；若后台抽帧迟迟不结束，`beginScrub()` 会一直拒绝，直到迟到的确认到达或换片。真机慢 SMB 下可能表现为“缩放后拖不动”。

**既有 Issue 中仍待核实的数据类问题：** #17（压缩预检/密码所有权）、#18（解压覆盖授权）、#19（TXT 重建 ABSENT）、#22（启动恢复）、#23（根目录空名称）、#24（7z 原始分卷只读首卷）、#29（归档打开取消错误码）。本次未逐项复现，列入阶段 2“核实→修复或关闭”。

### 5.3 P3（质量与维护）

| 编号 | 问题 | 证据 | 建议 |
| --- | --- | --- | --- |
| M1 | 超大类拖慢每次修改和审核 | `MPVActivity.kt` 4,868 行；`FileBrowserFragment.kt` 1,882 行；`TimelineController.kt` 1,649 行 | 只在修改到的地方顺手抽出独立部件，不做全面重写 |
| M2 | 28 个 JVM 测试文件是在“读源码文本找字符串” | 例如 `ActivityUiWiringTest` 断言源码包含某行代码 | 行为没变也会因改名失败，行为坏了却能通过；逐步换成行为测试，新增测试禁止此写法 |
| M3 | 55 个设备测试被 `@Ignore` | 归档/TXT 故障注入与恢复校验 | 阶段 2 用 Host 测试覆盖其中关键场景，其余明确删除或延期 |
| M4 | 仓库混入无关内容 | 根目录约 60 个一次性脚本（含 X/抖音/Magisk 调试）；`poc-libvlc`；`docs/redroid-debug` | 移到归档分支，主线只保留产品与构建所需 |
| M5 | 发布身份未定 | `applicationId` 沿用上游 `is.xyz.mpv`；`release` 未签名；`versionName` 为日期 | 为保住 5556 上已有配置，**保留现有包名和现有签名证书**，只规范版本号；详见计划阶段 4 |
| M6 | 许可证边界 | libmpv 默认以 GPL 构建；7-Zip 的 RAR 解压代码带 unRAR 限制，与 GPL 对外分发不兼容；`libsmb2.a` 无随附源码 | 仅自用不受影响；若要对外分发，需要去掉 RAR 解压或另行处理（见计划“需要你确认的事”） |

## 6. 11-23 审核发现的现状核对

| 编号 | 11-23 结论 | 在 `515dc04` 的状态 |
| --- | --- | --- |
| A01 事务失败清理删除外来对象 | P1，Host 确证 | 单文件事务已在 #39 修复（待审核）；**多卷事务仍在，本次复现**（D1） |
| A02 暂停恢复/双指静默边界 | P1 | #40 把双指起手改为不阻塞界面、增加恢复前静默确认；需真机复测；见 D9 |
| A03 精确跳转完成判断 | P1（#28） | **#40 删除了旧判断但没有替代，变成每次超时 3 秒（P1 倒退）** |
| A04 本地收藏被拒 | P2 | 未修（D5） |
| A05 TXT 页面重建丢输入 | P2 | 未修（D4） |
| A06 根编号复用 | P1 候选 | 未修，并新增“删除不注销底层”（D2） |
| A07 移动删源仅按路径 | P1 候选 | 未修（D3） |
| A08 快速退出重开 | P1 候选 | #40 增加 `PlayerActivityOwner` 排队交接，方向正确；若旧实例释放卡住，新页面会一直等待且无提示，需真机复测 |
| B01 构建版本合同不匹配 | P1 | 阶段 1 构建合同已改为从 `stage01-contract.json` 派生；随 R1 一并收口 |
| B02 自检与来源闭合不可重放 | P1 | 仍不可从 GitHub 重放（R1） |
| E01 候选证据断链 | P1 | 建议改为 CI 产物 + Release 附件，不再维护手工证据链 |
| E02 无 CI | P2 | 仍无（R3） |

## 7. 优化空间

1. **流程减负是最大的提速点。** 每阶段一个 PR、CI 必须全绿、阶段末独立审核一次、最终用户验收一次；停止网页模型中继、提交树哈希绑定和逐次证据归档。保留真正保护数据和设备的红线（5555 只读、不删用户媒体、不清 SMB 配置、不改第三方仓）。
2. **砍掉为极少见情况服务的重型方案。** #28 内核补丁、时间线渲染重构系列（#9、#10、#13、#14）在当前体验已获你认可的前提下延期；只有实测发现卡顿时再做。
3. **播放稳定优先于新能力。** 自动重连 + 按服务器环境放大缓冲，收益直接体现在“4K 播放不中断”。
4. **测试写法改为验证行为。** 新增测试不再读源码字符串；CI 每次跑全套。
5. **仓库瘦身。** 过程证据和临时数据移到归档分支，主线体积和阅读成本大幅下降。

## 8. 剩余工作量

| 阶段 | 内容 | 有效工作日 |
| --- | --- | --- |
| 1 主线收敛与自动出包 | 修 P1 倒退和红测试、建立 CI 与可重复出包、仓库瘦身、流程精简 | 3–5 |
| 2 数据安全与功能缺陷清零 | D1–D5、D8 及待核实 Issue，全部 Host/JVM 回归 | 5–7 |
| 3 播放与时间线稳定 | P3、P4、D7、D9、#40 生命周期、双指/跳转真机复测、长时间播放 | 6–9 |
| 4 发布候选与验收 | 版本号与签名、升级保留配置、使用说明、你的最终体验验收 | 2–4 |
| **合计** | | **16–25（约 4–5 周）** |

不含等待：设备 5556 离线、你提供底层组件包或样例文件的时间。

## 附录 A · D1 多卷事务探针

在 `archive_volume_transaction_test.cpp` 的 `RealTempVolumeOps` 夹具上追加以下用例即可复现（本次在 ASan/UBSan 下运行，输出 `PROBE volume_abort_foreign before=1 after=0 result=DEFECT_REPRODUCED`）。修复后应改为断言外来文件仍存在、且该路径被报告为残留或未触碰。

```cpp
static void probe_abort_after_failed_exclusive_create_keeps_foreign_object() {
    RealTempVolumeOps ops;
    std::vector<std::string> destinations;
    destinations.push_back("out/a.7z.001");
    destinations.push_back("out/a.7z.002");
    archive::ArchiveVolumeTransaction transaction(
        ops, destinations, "probe", archive::ARCHIVE_COMMIT_CREATE);
    assert(transaction.begin().code == archive::ARCHIVE_REMOTE_OK);
    const std::string foreign = transaction.temporary_paths()[1];
    ops.touch(foreign, "foreign-user-data");
    archive::ArchiveRemoteHandle h1 = archive::kArchiveRemoteInvalidHandle;
    assert(ops.open(transaction.temporary_paths()[0],
        archive::ARCHIVE_REMOTE_OPEN_WRITE | archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE, &h1).ok());
    ops.close(&h1);
    archive::ArchiveRemoteHandle h2 = archive::kArchiveRemoteInvalidHandle;
    assert(!ops.open(foreign,
        archive::ARCHIVE_REMOTE_OPEN_WRITE | archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE, &h2).ok());
    transaction.abort(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    assert(ops.exists(foreign));  // 当前代码失败：外来文件被删除
}
```

## 附录 B · 本次运行记录摘要

```text
HOST_PASS archive_smb_io / archive_transaction / archive_volume_transaction
HOST_PASS smb_directory_handle_guard / smb_root_path_guard / smb_trash_delete
HOST_PASS thumbnail_cancel_state / smb_stream_generation_session
HOST_PASS thumbnail_headless_native_cancel / archive_recovery_marker / archive_qa_seam
HOST_PASS smb_error_mapping / smb_text_codec / smb_text_file / archive_compress
IDENTITY_CASE name=create_late_takeover ... residuals=1 result=FAIL
IDENTITY_CASE name=renamed_create_late_takeover ... residuals=1 result=FAIL
IDENTITY_MATRIX cases=56 failures=2
PROBE volume_abort_foreign before=1 after=0 result=DEFECT_REPRODUCED
```

运行环境：Ubuntu 24.04，g++ 13.3，`-std=c++11 -Wall -Wextra -Werror -fsanitize=address,undefined`。`mpv/client.h` 取自仓库内 `docs/provenance/delivery-20261021/.../native-host-support/include/`。归档格式矩阵夹具（`NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT`）未提供，相关补充用例为 `NOT_RUN`。
