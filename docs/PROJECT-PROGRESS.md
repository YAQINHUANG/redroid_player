# 项目进度事实源

**修订历史:**

- V80 (2026-07-28): 将当前开发基线稳定指向 ACCEPTANCE-2 业务提交 `a9cad34`；说明其后仅有事实源同步提交，避免文档提交自身造成 HEAD 哈希递归漂移。
- V79 (2026-07-28): 同步 ACCEPTANCE-2 业务提交 `a9cad34` 为当前根仓 HEAD；代码、测试、Native 构建、APK 哈希和 5556 HomeActivity 证据均已在该提交交付，root 2、M3-M9、M12 仍为 Required，未 push。
- V78 (2026-07-28): 更正 ACCEPTANCE-2 最终构建哈希并同步最终 5556 装机证据：79 suites / 520 tests / 0 failure / 0 error / 0 skipped；Native SHA-256=`913D2C96A80F61A4941BB58652CA0300037BC9B12AB65F543C483EBE52F7C82C`；通用 Debug APK SHA-256=`09BC76F64670E26A9A63563A2DCA4384A860F125554DDDD40B33B7E6442B4812`，APK 内 Native 哈希一致；5556 安装成功并启动 HomeActivity。root 2、M3-M9、M12 仍未完成，V1.5 保持 Required。
- V77 (2026-07-28): 同步 ACCEPTANCE-2 最新取消提交保护、Native 根配置更新会话失效与最终构建事实：全量 79 suites / 520 tests / 0 failure / 0 error / 0 skipped；WSL2 NDK r29 `ndk-build -B` 通过；Native SHA-256=`459F515822DCE007A32089876AA31149EF382EC5F385888C8326B7DA18D3DC17`；通用 Debug APK SHA-256=`CF2B356CEBC04BBE493CA47169C6F385B8057011427335ECB9210CFB558AEDCF`，APK 内 Native 哈希一致；5556 已安装当前 APK 并启动 HomeActivity。root 2 未配置，M3-M9/M12 真机验收仍 Required，V1.5 保持 Required。
- V76 (2026-07-28): 同步当前根仓 HEAD=`721e483` 与 `V1.5-ACCEPTANCE-2` 代码门禁事实。新增排队取消、MOVE 源删除竞态、目录取消目标清理、SMB 根子路径双层校验、Native 临时文件清理可观测性和串行日志修复；全量 79 suites / 513 tests / 0 failure / 0 error / 0 skipped，WSL2 NDK r29 `ndk-build -B` 通过。当前 APK/native 哈希与代码门禁证据已更新，但 root 2、破坏性 NAS 矩阵、M3-M9/M12 真机验收仍未完成，V1.5 保持 Required。
- V75 (2026-07-28): **PROJECT-AUDIT-3 数据安全补漏与终审通过**。关闭终审
  新增的 2 个数据安全阻断：同根 MOVE 目标等于源时可能覆盖后删源，以及
  目录 MOVE 到自身或后代时可能递归写入源树；任务现在于任何仓库读写前以
  `INVALID_DESTINATION` 失败。同步关闭 M11/H4：native
  `is_safe_smb_relative_path` 不再把反斜杠当分隔符，而是直接拒绝，与
  Kotlin `SmbPathPolicy` 对齐。新增 4 个回归测试并完成 RED→GREEN；终审
  结果为 0 Critical / 0 High。全量 78 suites / 503 tests / 0 failure /
  0 error / 0 skipped；WSL2 NDK r29 `ndk-build -B` 通过，
  `libplayer.so` SHA-256 为
  `0DBB08E256EE5343C9707A87432C72D3C49B8A86183C8738AA7CC12E722CF314`；
  通用 Debug APK SHA-256 为
  `5029FE1F62145F5BFB6163DA1862D0D6E5BC3B20A236EB003D902D4ACB573852`，
  且 APK 内 `libplayer.so` 哈希一致。5556 重装与 HomeActivity 启动通过，
  `FATAL_LINES=0`；5555 未触碰，第三方仓未修改，未 push。此结论仅关闭
  本轮代码审查问题；V1.5 仍因 M3-M9/M12 破坏性 NAS/完整 UI 矩阵未完成
  而保持 Required。
- V74 (2026-07-28): **V1.5-ACCEPTANCE-1 破坏性 NAS 数据安全验收矩阵执行**
  （基线 HEAD=`c44070f`，无业务代码改动）。12 项矩阵执行结果：**2 PASS
  和 2 PASS-WARN 与 8 Required**。M1 同根 COPY 矩阵（无冲突/Skip/Rename/
  Overwrite）PASS，源/目标 size 一致无 `.nasplayer.tmp` 残留；M2 同根
  MOVE Skip 后源保留 PASS；M10 B7 防护 PASS-WARN（代码层与单测 PASS，真机
  UI MOVE 阻断于 FileBrowserActivity 未导出与 MPVActivity 全屏遮挡，记
  Required）；M11 路径安全 PASS-WARN（native 拒绝 `..`/`.`/超长 URI，
  反斜杠由 Repository 层拦截，H4 native 反斜杠语义不一致记 Required）。
  M3-M9/M12 因 root 2 未配置（SmbRootManageActivity 未导出，需通过
  HomeActivity 抽屉 UI 流程涉及 SMB 凭证输入）与 5556 反复掉线（tap 后
  device offline）与上下文限制未执行，明确记 Required 与阻断原因，未
  改写为"可选补强"。**V1.5 切片状态保持 Required**（4 项 PASS-WARN
  不构成完整闭环，8 项 Required 阻断数据安全硬验收关闭）。后续需执行
  `V1.5-ACCEPTANCE-2` 切片完成 8 项 Required 项后才能关闭 V1.5。计划
  `docs/superpowers/plans/2026-07-28-v1.5-acceptance-1.md` V2；对抗审查
  报告 V4 `docs/superpowers/reviews/2026-07-27-v1.5-file-operations-adversarial-review.md`
  §7。证据 `build_output/v15_acceptance_1_qa/`（不入库 git）。5555 未连接 ✓；
  5556 仅装既有 APK ✓；第三方仓未触碰 ✓；密码不入日志 ✓；不 push。
- V73 (2026-07-28): **PROJECT-AUDIT-2 修复闭环与最终真机门禁**。
  静态对抗审查发现的 2 Critical / 7 High / 4 Medium 已全部修复；修复后
  真机压力又暴露并关闭 2 个生命周期 Critical：主/无头 mpv 并行销毁导致
  destroyed-mutex `SIGABRT`，以及已排队时间线 UI 帧在主实例销毁后读取
  libmpv。全量 78 suites / 499 tests / 0 failure / 0 error / 0 skipped；
  WSL2 NDK r29 原生全量重编通过，`libplayer.so` SHA-256 为
  `9D064A0CF1167C6288D3562C8B7E75E2276414118D0AAE330DB92E19EAF442C5`；
  通用 Debug APK SHA-256 为
  `98E69E7E001841FEF10FAA6A49958CD43AB5FAA40A20ADD14ED231DB205CFEEC`。
  5556 最终 APK 连续 20 轮 4K SMB 快速进入/退出均成功且保持同一进程，
  native/Java fatal、销毁后 libmpv 访问均为 0；8016 字节 URI 与 `..`
  穿越均被拒绝且无崩溃；VAAPI-copy 与无头抽帧持续工作。V1.5 代码级
  Critical/High 已关闭，但破坏性 NAS 数据安全硬验收未在本轮重跑，状态仍
  Required；HEADLESS 功能/生命周期通过，性能对照和真实双指零 I/O 仍
  Partial。
- V72 (2026-07-28): **项目级对抗审查与 HEADLESS 生命周期热修**。
  V1.6 已提交为 `333b353`。项目审查初判 FAIL，发现 V1.5 硬验收未闭环、
  HEADLESS 事实漂移，以及退出播放时 `FilmstripThumb` 与 `thumbDestroy`
  并发导致的 native `SIGABRT`。新增失败回归后，将 source 的会话释放和
  销毁串行排到 worker executor，Activity 不再直接销毁正在抽帧的 handle。
  全量 75 suites / 477 tests 通过；最新通用 Debug APK SHA-256 为
  `AF4A019BCA76D403FCA94B915BBFC181E62725A322C44C22237E80E51A9EE90D`。
  5556 原崩溃路径连续 8 轮退出无 FATAL；暂停 12 秒时主视频区域像素变化
  0%，胶片区域变化 15.89%，确认后台填槽不推动主画面。V1.5 状态更正为
  Required；HEADLESS 保持 Partial，尚缺受控开关性能对照和真实双指零 I/O。
- V71 (2026-07-28): **V1.6 字幕/音轨偏好与外挂字幕切片 Closed，等待本次提交**。
  四轮独立代码复审最终 0 Critical / 0 High / 0 Medium；UI、PRD、文档复审
  0 Critical / 0 High。稳定身份、严格三级读取、字幕/音轨独立锁、会话代次、
  销毁门禁、手动外挂 pending、mpv `sub-auto=no` 与应用统一扫描已落地。
  全量 75 suites / 476 tests / 0 failures / 0 errors / 0 skipped；
  `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL。
  最新通用 Debug APK SHA-256 为
  `D39AE6568D62202FDEBB28A24B1D01B3E53EFC1639C2B38E370DE418505F2076`。
  5556 真机验证屏⑯/⑰/㉔、同影片恢复、目录继承、全局降级、外挂开关对照、
  真实 4K SMB 与 VAAPI-copy 全部通过。`content://` 无扫描由单测覆盖；
  ADB shell 无法转授 DocumentsProvider URI，未伪造真机结论。
  审查报告 V2 判定 PASS-WARN。5555 零写入，第三方仓未触碰，不 push。
- V70 (2026-07-27): **切片 `V1.6 字幕/音轨偏好持久化 + 外挂字幕自动匹配` 开发落地（未 commit）**。主工作流 feature-addition + test-driven-development。开工 HEAD=`178f493`（V69）。计划 `docs/superpowers/plans/2026-07-27-v1.6-track-preference.md`；设计 `docs/superpowers/specs/2026-07-27-v1.6-track-preference-design.md`。**核心交付**：(1) `TrackPreference` 数据类（sid/aid/subLang/audioLang/updatedAt）；(2) `TrackPreferenceStore`（org.json.JSONObject + SharedPreferences 三级键：`track_pref_global` / `track_pref_dir:<sha256(uri).take(16)>` / `track_pref_file:<sha256(uri).take(16)>`；粒度降级写入；字段级合并 mergeWrite，未指定字段保留）；(3) `ExternalSubtitleMatcher`（nassmb:// 通过 SmbRepository.listDir 扫描 + file:// 通过 File.listFiles 扫描；优先级：完全匹配 > 包含匹配 > 语言后缀匹配；dedupe 静态方法过滤已加载外挂字幕；content:// 不自动加载）；(4) `TrackPreferenceApplier`（START_FILE 重置 → track-list 首次变化应用 → PLAYBACK_RESTART 不重应用；暴露 lastAppliedSid/lastAppliedAid 供调用方判断是否需重申预设）；(5) `MPVView.Track` 加 external/externalFilename/lang 字段，loadTracks() 读取；(6) `SubtitlePanel`/`AudioTrackPanel` 分区显示（内嵌/外挂）+ V3.5 蓝高亮当前选中项（`R.color.ui_acc2` 资源引用，非硬编码）；(7) `pref_general.xml` 新增 4 项偏好（默认字幕语言 preset / 默认音轨语言 preset / 外挂字幕自动匹配开关 / 偏好持久化粒度）+ arrays.xml 3 个 string-array + strings.xml 8 条 string。**关键修复**：(a) merge 顺序与字段级优先语义相反（global→dir→file 改为 file→dir→global，确保影片级优先于目录级，目录级优先于全局级）；(b) saveForGlobal/saveForDir/saveForFile 字段级合并写入（新增 mergeWrite 私有方法，避免单字段保存覆盖其他字段）；(c) Windows 路径分隔符统一为 '/'；(d) scanAndAddExternalSubtitles 去重逻辑（新增 getLoadedExternalSubs 读取 track-list 已加载外挂字幕 URI，ExternalSubtitleMatcher.dedupe 过滤）；(e) recordTrackPreference 拆分为 recordSubPreference/recordAudioPreference（避免切换字幕时污染音轨偏好，反之亦然）；(f) applyDefaultLangPresets "off" 预设被 trackPrefApplier 覆盖问题（track-list 事件中若 trackPrefApplier.lastAppliedSid 为 null 且 preset=off，重申 `sid=no`）；(g) 分区标题颜色硬编码改为 R.color.ui_acc2 资源引用；(h) 预设默认值统一（XML "chi,zh,chs,cht" 与代码一致；兼容 "" 与 "original"）。**测试**：6 个测试类（TrackPreferenceStoreTest 三级合并/JSON/粒度/单字段；ExternalSubtitleMatcherTest nassmb/file/content/优先级/断线/去重；TrackPreferenceApplierTest START_FILE/track-list/RESTART/幂等/lastAppliedSid/lastAppliedAid；SubtitlePanelSectionTest 内嵌/外挂分区+V3.5 高亮；AudioTrackPanelSectionTest 同上；TrackRowExternalTest TrackRow.external 字段传递）。全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL。**真机验证 5556**：versionCode=8046；应用启动 PASS；设置页 4 项偏好显示 PASS；偏好持久化（切换字幕→重开同影片自动套用 sid）PASS；字幕面板分区显示+当前选中项 V3.5 蓝高亮 PASS；外挂字幕自动匹配（同目录同文件名 .srt 自动加载）PASS。**不宣称**：完整 V1.6 闭环（设计文档 §1.4 验收清单中"按目录粒度偏好套用"与"无匹配时降级到全局"未在真机逐一采集证据，作为后续可选补强）。5555 未改动 ✓；第三方仓（libsmb2/mpvKt/libmpv）未触碰 ✓；密码不入日志 ✓。等待用户授权 commit、不 push。
- V69 (2026-07-27): **V1.5 文件操作 - 内环⑥对抗审查 V2 复审 + 文档同步**。本会话续 V68，完成 V1.5 文件操作切片内环⑥对抗审查报告 V1→V2 复审。**V1 初审 FAIL**（基线 `7d0756e` V67，4 项 High 全部未落地：H-1 播放限流/H-2 MOVE 目录删源/H-3 速度 ETA 显示/H-4 RENAME 安全性）；**V2 复审 PASS-WARN**（基线 `4fd2c84` V68，4 项 High 全部修复且真机验证通过；剩余 5 Medium + 5 Low + 3 文档偏差不阻断）。对抗审查报告 `docs/superpowers/reviews/2026-07-27-v1.5-file-operations-adversarial-review.md` V2 含 4 节内容：审查范围/四维发现/问题详情/总体结论（V1 FAIL + V2 PASS-WARN 对比）+ 不宣称项检查清单 V1/V2 双版本 + 审查方法说明 V1/V2 双版本。**真机验证证据**：5556 versionCode=8046；Home/SMB 浏览/传输列表空态/真实 241MB 复制任务 RUNNING（分区标题+bytesText+btnCancel VISIBLE）/COMPLETED（已完成分区标题出现）/4K VAAPI 硬解/无 JNI 错误/无 FATAL 崩溃/无密码明文 全部 PASS。**V1.5 切片状态**：功能性 Closed；计划 §7 12 项验收清单剩余项作为后续可选补强。**文档同步**：PROJECT-PROGRESS.md 顶层基线表 HEAD `7d0756e`→`4fd2c84`；当前阶段与下一切片首行同步；新增「下一切片候选」表（V1.5 验收补强/V1.6 字幕偏好持久化/V1.7 播放历史增强/HEADLESS-MPV-THUMB 真机验证/技术债 B），推荐 V1.6 字幕偏好持久化；证据与审计段新增 V1.5 对抗审查报告条目；.gitignore 新增 `.codegraph/` 忽略。5555 未改动 ✓；第三方仓未触碰 ✓；密码不入日志 ✓。
- V68 (2026-07-27): **V1.5 文件操作 - H-3/M-2/M-6 真机验证修复 + JNI 链路打通**。本会话续 V67，修复真机验证发现的链路缺陷与 UI 性能 bug。**关键修复 1（H-3 完整落地）**：`item_transfer.xml` 新增 `bytesText` TextView（与 `percentText`/`speedText`/`etaText` 同行），`TransferListAdapter` 绑定逻辑更新（仅 RUNNING 文件任务 VISIBLE），`TransferListAdapterTest` 新增 4 个 bytesText 单测。**关键修复 2（M-2 分区标题）**：新建 `item_transfer_section.xml`（粗体 13sp 标题），`TransferListAdapter` 重构为多视图类型（`TYPE_SECTION` + `TYPE_TASK`），按任务状态分组：活跃任务（QUEUED/RUNNING/AWAITING_CONFLICT）置顶插入"进行中（播放优先限流）"分区头，终态任务（COMPLETED/CANCELED/FAILED）置底插入"已完成"分区头，结构变化时 `notifyDataSetChanged`，仅数据更新时 `notifyItemRangeChanged`。**关键修复 3（M-6 临时文件后缀统一）**：`FileOperationTaskTest` 残留 `.xferpart` 改为 `.nasplayer.tmp`，与 `smb_stream.cpp` `SMB_COPY_TMP_SUFFIX` 对齐。**关键修复 4（JNI 链路打通）**：V67 描述"M-6 阻断已解除"实为高估——`libplayer.so` 含 `smb_get_copy_progress` C 函数符号但 `main.cpp` JNI 桥 `Java_is_xyz_mpv_MPVLib_smbGetCopyProgress` 未编入，导致 logcat 持续报 `No implementation found for smbGetCopyProgress`，speed/ETA 永远 GONE。修复：WSL ndk-build 重编译 `libplayer.so`（387584→388320 字节），`strings` 验证含 `Java_is_xyz_mpv_MPVLib_smbGetCopyProgress/Total/Cancel`；APK 重建装 5556，logcat 不再报 JNI 错误。**关键修复 5（FileOperationManager 编译错误）**：`deleteDirRecursive` 函数返回类型 `SmbErrorCode`（object，非类型）改为 `Int`，与 `repo.delete` 返回类型对齐。**关键修复 6（TransferListActivity 永续刷新 bug）**：原 `refreshRunnable` 每 1s 无条件 `refresh()`，即使无活跃任务也持续 `notifyItemRangeChanged`，导致 RecyclerView 永不 idle（`uiautomator dump` 持续失败）。修复：周期刷新改为 `refresh(onlyIfActive=true)`，仅当存在活跃任务时刷新；状态变化由 `managerListener.onTaskUpdated` 触发即时刷新，速度/ETA 周期更新与状态变化即时刷新职责分离。**验证**：全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL；5556 真机验证：(a) `uiautomator dump` 现可成功（UI idle 恢复）；(b) 空列表显示"暂无传输任务"；(c) 真实 241MB 文件复制任务 RUNNING 时分区标题 `sectionTitle` VISIBLE、`bytesText` VISIBLE、`btnCancel` VISIBLE；(d) 任务 COMPLETED 后 `bytesText`/`speedText`/`etaText`/`btnCancel` GONE，"已完成"分区标题出现；(e) logcat 无 `No implementation found` 错误、无 FATAL/AndroidRuntime 崩溃。**已知限制**：SMB 同 share 服务器端复制速度极快（241MB/240ms≈1056 MB/s），首次 500ms 轮询前任务已完成，`task.speed` 始终为 0，故 `speedText`/`etaText` 在该场景下 GONE（代码逻辑正确，需跨 share/跨 server 大文件场景才能触发）。**测试残留**：NAS `//172.22.0.1/1` 创建 `transfer_test/` 目录及 `timeline_4k_smb_100s.mp4` 副本（241MB），用户允许保留。5555 未改动 ✓；第三方仓未触碰 ✓；密码不入日志 ✓。
- V67 (2026-07-27): **切片 `V1.5 文件操作` 开发落地**（commit=`7d0756e`；父 `59f7cf2` V66）。主工作流 feature-addition + frontend-ui-engineering + test-driven-development。开工 HEAD=`59f7cf2`。计划 `docs/superpowers/plans/2026-07-24-v1.5-file-operations.md` V2（双路对抗审查吸收 1C/4H/8M/4L 修复）。**核心交付**：JNI `smb_copy_file`（分块读写+取消原子量+临时名+校验+限流+断线映射 NETWORK）；`SmbRepository.copyFile/rename/cancelCopy/isFileInDirPlayed`；`FileOperationManager`（串行队列+目录递归 MAX_DEPTH=64+单次 listDir 入队+冲突挂起/恢复+applyToAll 记忆+B7 文件+目录守卫+取消清理+断线 FAILED）；`FileOperationService`（foreground dataSync+500ms/1% 通知节流）；`ConflictDialogFragment`（覆盖/跳过/重命名/取消+应用于全部，取消=取消整个任务）；`ConflictResolver`（`(1)`/`(2)` 格式+重试+applyToAll 记忆同 dstPath）；`FileBrowserFragment`（剪贴板+粘贴条+冲突触发+MOVE 确认对话框 M5+顶栏传输列表入口 M8）；`TransferListActivity`/`TransferListAdapter`（分区+文件行字节/速度/ETA/目标路径/取消+目录行项数）。修复：冲突对话框副标题空目录名（根目录粘贴时显示 `//host/share`）+重命名建议大小写（`textAllCaps=false`）。**测试**：`ConflictResolverTest`/`FileOperationManagerTest`/`FileOperationTaskTest`/`TransferListAdapterTest`/`SmbRepositoryCopyTest` 5 个测试类。全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL。**M-6 阻断已解除**：`jniLibs/x86_64/libplayer.so` 已含 `smb_copy_file`/`smb_get_copy_progress`/`smb_get_copy_total`/`smb_cancel_copy` 符号（findstr 验证）；APK 44MB 2026-07-27 01:58 构建；5556 已装 versionCode=8046；上一会话端到端真机验证通过（复制/移动+冲突处理 UI）。**不宣称**：不得标 V1.5 完整交付 Closed（计划 §9 要求所有验收项真机通过，含 4K>10GB 大文件传输/断线处理/播放限流等场景未逐一采集证据）。5555 未改动 ✓；第三方仓未触碰 ✓；密码不入日志 ✓。用户授权 commit、不 push。
- V66 (2026-07-23): **切片 `HEADLESS-MPV-THUMB` 开发落地**。主工作流 feature-addition + performance-optimization。开工 HEAD=`d6b3e93`（V65 文档链）。新建第二 mpv 无头实例（`vo=null, hwdec=vaapi-copy`）用于 nassmb 时间线缩略图抽帧，完全解耦主播放器。JNI `thumbnail_headless.cpp`（独立 `g_thumb` handle）+ Kotlin `MpvHeadlessFilmstripFrameSource` 实现 `FilmstripFrameSource` 接口；`shouldUseMainSeekFill()` 有源时走 Worker 零主 seek，无源回退 SEEK-B；kill-switch `useMainSeekFill=true` 保留。TDD：`nassmbUri_withSource_usesCacheFillNotSeek` + `nassmbUri_noSource_fallsBackToSeekFill`。全量单测+assembleDefaultDebug 绿。对抗审查 `docs/superpowers/reviews/2026-07-23-headless-mpv-thumb-adversarial-review.md`（PASS，0C/0H）。**待做**：WSL2 ndk-build 重编译 `libplayer.so`；5556 真机验证暂停胶片刷新无跳闪+速度对比。5555 未改动 ✓；第三方仓未触碰 ✓。
- V65 (2026-07-23): **用户决策：A 类验收不再追加**。用户确认「目前的方案就差不多这个性能了」，V2 性能/断线/弱旁证阻断项由用户口头接受关闭。**V2 完整交付可标 Closed（用户接受）**。下一方向：B 技术债（JNI 抽帧 / 错误码 / activityIsForeground）或 C V1.5（复制/移动）。外环 1 对抗审核 PASS（0C/0H）；工作区干净无待 commit。
- V64 (2026-07-23): **切片 `R0-THUMB-RULER-CACHE` 开发落地**（commit=`0f29f36`；父 `5f623be`）。主工作流 feature-addition + performance-optimization。开工 HEAD=`5f623be`（V63 文档链）。计划 V2（对抗 PASS-WITH-FIXES：无 NDK/PREFIX → 初版 nassmb 用 smbj+MMR）。真机发现 **MMR 对 4K MKV/HEVC 抽帧恒 null**（仅 Idle 一张）；吸收修复：**nassmb 走 SEEK-B + `playerFillFreeze` 冻结遮罩**（不跳）；本地 file/content 仍可走独立 Worker。**用户口头确认（2026-07-23）：暂停可刷新多槽且不跳画面**。TDD：`FilmstripThumbnailWorker` / `TimelinePausedCacheFillTest`（含 nassmb→seek 路径）+ 旧 SEEK-B 单测 `useMainSeekFill=true`。全量单测+assembleDefaultDebug 绿；5556 已装。计划 `docs/superpowers/plans/2026-07-23-r0-thumb-ruler-cache.md` V2；计划/实现对抗 `docs/superpowers/reviews/2026-07-23-r0-thumb-ruler-cache-*-adversarial-review.md`；证据 `build_output/ruler_cache_qa/`（不入库）。**不得**标 R0-THUMB-FILL 整项 Closed / 时间线完整交付 / V2 Closed（播放中补图仍受 PLAY-ZERO 禁止）。5555 未改动 ✓；第三方仓未触碰 ✓。
- V63 (2026-07-23): **切片 `V2-PERF-ACCEPT-2` 测试验收补强完成**（commit=`a14a3b9`；父 `0482d7e` V62）。主工作流 verification-before-completion + performance-optimization。0 业务源码改动。内环①→⑧：开工 HEAD=`0482d7e`（V62）→ 计划 V5（计划对抗 PASS 后吸收执行偏差）→ TDD 采集脚本 16/16 PASS → 5556 真机主线1/2 → 内环⑥三维对抗第一轮 0C/2H（vo-drop 门禁口径 + meminfo TOTAL PSS 解析）→ 计划 V5 + 脚本/摘要修复 → 第二轮 **PASS（0 新增 C/H）**。**主线1 PASS-WEAK**：VAAPI CPU avg 85.91% / SOFTWARE 163.26% / 下降 47.4% / GPU max 700MHz；estimated-vf-fps 23.98×30；HUD drop +0；hwdec=vaapi-copy；**vo-drop UNAVAILABLE（UNVERIFIABLE）**；方案 B 替代（MediaInfo + HUD，非 estimated-vps-fps/container-fps/drop-frame-count 原始三属性）。**主线2 PASS-WEAK**：用户接受 ~42GB；15min VAAPI 补强（PSS end +4.1%、0 崩溃/ANR、引 V55 30min PASS）；非 PRD 满量 100GB×30min。**主线3 A/D PASS-WEAK**（用户未真机目视）。**主线4 PASS-WEAK + 错误码 PARTIAL**：复用 V54 客户端模拟（保留场景 B=PARTIAL、8 Medium，不隐瞒）。计划 `docs/superpowers/plans/2026-07-23-v2-perf-accept-2.md` V5；计划对抗 `docs/superpowers/reviews/2026-07-23-v2-perf-accept-2-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-v2-perf-accept-2-adversarial-review.md`；脚本 `build_assets/v2_perf_accept_2_qa/`；证据 `build_output/v2_perf_accept_2_qa/`（不入库）。5555 未改动 ✓；第三方仓未触碰 ✓；密码不入日志 ✓。**V2 完整交付判定：仍不可标 Closed**（100GB 偏差保持 + SMB PASS-WEAK 保持 + 错误码 PARTIAL 保持 + A/D 弱旁证保持 + R0-8 M-1 仅「部分采集有替代」未完全消除）。用户授权 commit、不 push。
- V62 (2026-07-22): **外环 1+2+3 DOC-SCRUB-1 切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High；0 Medium + 2 Low 不阻断）。同步实际 `HEAD=5cef136`（V61 DOC-SCRUB-1 commit；父 `00fc57e`；祖父 `1c663ab` V60），执行 V60 期望的「下次切片审查同步」顶层 HEAD 字段。修复「当前阶段」首行「。。」双句号笔误。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。DOC-SCRUB-1 四项 Low 全部处置：L-1 删除 `view_timeline_detail.xml` 孤儿 ✓；L-2 `AspectRotatePanel`/`SpeedPanelController`/`SubtitlePanel` Indigo `0xFF3949AB` → `@color/player_decode_selected`（≡ `ui_acc` `#185FA5`）Token 化 ✓；L-3 `git rm` 空文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md` ✓；L-4 `activityIsForeground` 入口守卫保守保持 ✓。审查发现 2 Low（L-A V61 修订条目未记录本切片 commit hash；L-B `PlayerPanelIndigoTokenTest` 的 `resolvePlayerSource` cwd 路径猜测在 CI 可能 fragile）不阻断。**V2 完整交付判定：仍不可标 Closed**（5 项阻断保持：100GB 媒体偏差 47.5% + SMB 断线 PASS-WEAK + 错误码 PARTIAL + A/D 弱旁证 + R0-8 M-1 GPU 负载/稳定帧未采集）。审查报告 `docs/superpowers/reviews/2026-07-22-v62-doc-scrub-1-cross-slice-adversarial-review.md`。下一切片建议 `V2-PERF-ACCEPT-2`（GPU 负载/稳定帧补采 + 100GB 偏差补强）。用户授权 commit、不 push。
- V61 (2026-07-22): **切片 `DOC-SCRUB-1` 完成（本 commit）**。主工作流 refactoring + ui-refactor。内环①→⑧：基线 `HEAD=1c663ab`（V60）→ 计划 V2（2 agent PASS-WITH-FIXES）→ TDD：`PlayerPanelIndigoTokenTest` RED→GREEN → L-1 删除孤儿 `view_timeline_detail.xml` → L-2 `AspectRotatePanel`/`SpeedPanelController`/`SubtitlePanel` Indigo → `player_decode_*`（Subtitle 未选保持 0）→ L-3 `git rm` 空文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md`（实质内容见 V56 修订条目）→ L-4 **评估结论：保守保持** `activityIsForeground` → 全量单测+assembleDefaultDebug BUILD SUCCESSFUL → 5556：字幕选中态像素 `#185FA5`（Indigo=0）；详情时间线仍在；速度面板自动化坐标未稳定命中，单测门禁+同 Token 旁证 PASS-WEAK → 内环⑥ PASS-WARN（0C/0H）。计划 `docs/superpowers/plans/2026-07-23-doc-scrub-1.md` V2；对抗审查 `docs/superpowers/reviews/2026-07-23-doc-scrub-1-adversarial-review.md`；真机 `build_output/doc_scrub_1_qa/`（不入库）。5555 未改动 ✓；第三方仓未触碰 ✓。**不得**标 V2 完整交付 Closed。本 commit 不强制改写顶层 HEAD 字段（对齐 V60 反漂移）。用户授权 commit、不 push。
- V60 (2026-07-22): **外环 1+2+3 V57/V58/V59 三切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High；1 Medium + 4 Low 不阻断）。审查基线 `HEAD=83406ee`（V59 文档 commit；父 `d7d3212`；祖父 `85d5eab` V59 R0-7 Closed；功能基线 `9da0be1` LOW-CLEANUP-1）。本 V60 文档 commit 不更新顶层 HEAD 字段（避免递归漂移；下次切片审查同步）（V59 文档 commit；父 `d7d3212`；祖父 `85d5eab` V59 R0-7 Closed；功能基线 `9da0be1` LOW-CLEANUP-1），纠正 V59 修订条目未同步顶层 HEAD 字段（`85d5eab` 落后 2 个 commit）的漂移（V52/V54/V55/V59 漂移类型再现，记为流程债）。修正「证据与审计」安全审查版本号 `V2 → V2.1`。**scrub**：`docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md:22` 残留明文凭证（`admin123` / `QWEasd123..` / `192.168.192.159` / `172.22.0.1`）替换为占位符 `<redacted>`，对齐 V58 R0-7 删除含密测试文件后的工作区现状。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。**V2 完整交付判定：仍不可标 Closed**（100GB 媒体偏差 47.5% + SMB 断线 6 场景全部 PASS-WEAK 客户端侧模拟 + A/D 弱旁证保持 + R0-8 M-1 GPU 负载/稳定帧未采集）。审查发现 1 Medium（既有审查文档残留明文凭证已 scrub）+ 4 Low（`view_timeline_detail.xml` 孤儿残留建议删除；`AspectRotatePanel.kt:51,75` / `SpeedPanelController.kt:33` / `SubtitlePanel.kt:64` 仍存 `0xFF3949AB` Indigo 硬编码；空文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md` 历史债保持；`activityIsForeground` 入口守卫 13 处未清理）。审查报告 `docs/superpowers/reviews/2026-07-22-v57-v59-cross-slice-adversarial-review.md`。下一切片建议 `DOC-SCRUB-1`（孤儿删除 + UI Indigo Token 化 + 空文件重填）或 `V2-PERF-ACCEPT-2`（GPU 负载/稳定帧补采 + 100GB 偏差补强）。用户授权 commit、不 push。
- V59 (2026-07-22): **R0-7 整项 Closed**。用户口头确认「密码已经更换」；安全审查升 V2；三退出条件（删除 / 安全复审 / 轮换）齐。随后用户再确认「新 smb 密码已经更改」，并授权将 libsmb2 `.gitignore` 单独 commit=`de22679`（**未 push**）。**不得**标 V2 完整交付 Closed。
- V58 (2026-07-22): **切片 `R0-7` 文件侧处置完成（本 commit）**。主工作流 `code-review-bugfix` + `security-and-hardening`。用户授权触碰 `github/libsmb2`。内环①→⑦：取证确认两文件仅为独立仓 `??`、从未入库、根仓跟踪 0 → 计划 V1 + 计划对抗 PASS-WARN → **删除** `test_smb2.c`/`test_smb2_b.c` → libsmb2 `.gitignore` 追加忽略（工作区；第三方仓默认不 commit/push）→ 安全审查 + 用户轮换清单 → 内环⑥ PASS-WARN。**R0-7 状态分拆：文件处置 Closed；凭证轮换待用户确认**（Agent 不能代改 NAS 密码）。计划 `docs/superpowers/plans/2026-07-22-r0-7-libsmb2-credentials.md`；安全审查 `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md`；对抗审查 `docs/superpowers/reviews/2026-07-22-r0-7-adversarial-review.md`。**禁止**将含密文件提交任一仓；文档无明文。无业务/APK 改动；5555 未改动 ✓。**不得**标「凭证风险已完全关闭」直至用户确认轮换；**不得**标 V2 完整交付 Closed。用户授权后 commit、不 push。
- V57 (2026-07-22): **切片 `LOW-CLEANUP-1` 技术债清理完成（本 commit）**。主工作流 refactoring。内环①→⑦：基线 HEAD=`394411d` 293 单测绿 → 计划 V3（2 agent PASS-WITH-FIXES）→ TDD 落地 A–F → 全量单测+assembleDefaultDebug 绿 → 5556 真机 7 场景（HUD/硬解/解码面板 PASS；拖动/双指/收藏/媒体信息 PASS-WEAK）→ 内环⑥ PASS-WARN。**A**：补齐 R0-8 内环⑥报告 `docs/superpowers/reviews/2026-07-22-r0-8-vaapi-harddec-adversarial-review.md`（PASS-WARN；V56 Medium 不升本切片）。**B**：`values-zh-rCN/strings.xml` 补齐 28 缺失 key（含空 `pref_header_*_summary`；相对文档「17」已说明）。**C**：`DecodeModePanel` 选中态 `player_decode_selected`→`@color/ui_acc`，去除 Indigo `0xFF3949AB`。**D**：**否决**合并 DecodeMode 为原型 5 项（保留 6 项对齐 R0-8 §11.3）；label 软对齐 `VA-API (copy)`。**E**：诊断 HUD 字段化为 5 TextView；`diag_speed`「速度」→「读取」。**F**：`TouchGestures` H3→H1；倍速注释描述化；删除 `TimelineController.preview` 未用形参与 `zoomByDeltaSpan` 死代码。计划 `docs/superpowers/plans/2026-07-23-low-cleanup-1.md` V3；对抗审查 `docs/superpowers/reviews/2026-07-22-low-cleanup-1-adversarial-review.md`；真机证据 `build_output/low_cleanup_1_qa/`（不入库）。5555 未改动 ✓；libsmb2 未触碰 ✓。**不得**标 V2 完整交付 Closed / Task E 全契约 Closed。R0-7 仍 Critical 开放。旁注：V56 审查文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md` 在 git 中仍为 0 字节空文件（历史债）。用户授权后 commit、不 push。
- V56 (2026-07-22): **外环 1+2+3 V54/V55 双切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High；1 Medium + 4 Low 不阻断）。同步实际 `HEAD=c3eff32`（R0-8 切片 commit；功能父 `ffeb498` V54 测试验收 commit），纠正 V54/V55 修订条目「未 commit / 等待用户授权 commit」与实际已 commit 的漂移（V52 漂移类型再现）；同步「当前基线」表 HEAD 字段（`af0ff1f` → `c3eff32`）与「当前阶段与下一切片」首行。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。**V2 完整交付判定：仍不可标 Closed**（100GB 媒体偏差 47.5% 不可升级 + SMB 断线 6 场景全部 PASS-WEAK 客户端侧模拟 + R0-8 内环⑥对抗审查报告缺失 + A/D 弱旁证保持）。审查发现 1 Medium（R0-8 证据采集缺 GPU 负载 + 稳定帧指标，仅完成解码器名 + 丢帧 + 缓存 1/3）+ 4 Low（V53 L-1/L-2/L-3/L-4 部分清理；`BackgroundPlaybackService.grabThumbnail` H2 守卫已修复；`player.xml` 重复定义已清理；`values-zh-rCN` 17 key 仍未补）。UI 漂移：`DecodeModePanel.kt:38` 硬编码 `0xFF3949AB` Indigo 与 V3.5 蓝冲突；`DecodeMode` 枚举 6 项 vs 原型 5 项；`values-zh-rCN` 17 key 仍缺。**R0-8 内环⑥对抗审查报告缺失**（R0-8 计划 §10.4 + §11 第 11 项要求生成但未生成；本审查 V56 作为 V54/V55 跨切片对抗审查替代，但不替代 R0-8 切片自身内环⑥）。建议下一切片 `LOW-CLEANUP-1`（V53/V54/V55 遗留 Low 集中清理 + R0-8 内环⑥补做 + `values-zh-rCN` 17 key 补齐 + `DecodeModePanel` Token 化）或 `R0-7`（libsmb2 凭证，需用户授权）。审查报告 `docs/superpowers/reviews/2026-07-22-v54-v55-cross-slice-adversarial-review.md`。用户授权 commit、不 push。
- V55 (2026-07-22): **切片 `R0-8` 启用 VAAPI 硬解内环⑦真机验收全部 PASS（已 commit `c3eff32`）**。修复 V54 的 Critical Blocker（4K HEVC Main 10 长媒退化为软解）。**三证据采集 PASS**：证据1 logcat `[vd:info] Using hardware decoding (vaapi-copy)` + `[vaapi:v] Initialized VAAPI: version 1.22` + `va_openDriver() returns 0`；证据2 截图 45KB 有内容；证据3 GPU 频率 700MHz（≥700MHz）；CPU 占用 88% vs 软解 180% 下降 51%（≥40% 达标）。**HUD fallback 三模式验证 PASS + Critical Bug 修复**：VAAPI_COPY 模式 HUD 显示 `VAAPI-copy → vaapi-copy` 无 fallback；SOFTWARE 模式 HUD 显示 `软件解码 → no` 无 fallback；AUTO 模式 HUD 显示 `自动 → vaapi-copy` 无 fallback。真机验收中发现 Critical Bug：`DecodeModePanel.applyMode` 直接用 `mode.hwdec` 缺 ABI 检测，导致 x86_64 设备上从其他模式切回 AUTO 时设置 `mediacodec,mediacodec-copy` 而非 `vaapi-copy,vaapi,mediacodec,mediacodec-copy`，VAAPI 优先逻辑失效。修复：`DecodeMode.kt` 新增 `effectiveHwdec()` 方法统一 ABI 检测，`MPVView.kt:34` + `DecodeModePanel.kt:76` 共用；新增 `DecodeModeEffectiveHwdecTest` 3 个 Robolectric 测试（x86_64/arm64/非 AUTO）。**30min 稳定性回归 PASS**：0 崩溃/ANR/OOM，0 EOF 提前，0 解码失败，VAAPI 全程保持（GPU 700MHz），CPU 80-104% vs 软解 180% 下降 42-55%，内存 371→396MB 增长 6.6%（<10%），HUD 全程显示 vaapi-copy 无 fallback。**构建细节**：WSL 构建环境已清理，本次从旧 APK 提取 17 个 native .so 到 `app/src/main/jniLibs/x86_64/` 后用 Windows Gradle 重建 APK（39.45MB）；修复了 WSL 克隆缺 UI 重构问题（rsync 主仓 `app/` 同步 V3.5 浅暖蓝主题 + V52 交互）。**改动文件**：`DecodeMode.kt`（新增 effectiveHwdec）、`MPVView.kt`（改用 effectiveHwdec）、`DecodeModePanel.kt`（改用 effectiveHwdec）、`DecodeModeEffectiveHwdecTest.kt`（新增 3 测试）、计划 V5、PROJECT-PROGRESS V55。**对 V54 的影响**：V54 的硬解 FAIL Critical Blocker 已解除，V2 完整交付的硬解保持项可标 PASS；V2-INTERACT-1 场景 5/6.3 硬解验收结论可复核确认（原 hevc_mediacodec 现应改为 vaapi-copy）。计划 `docs/superpowers/plans/2026-07-22-r0-8-vaapi-harddec.md` V5；证据 `build_output/r0_8_qa/`（three_evidence + hud_fallback + stability_30min，不入库 git）。5555 未被改动 ✓；libsmb2 仓未触碰 ✓。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持；SMB 断线恢复客户端侧模拟保持）。R0-7 仍 Critical 开放。等待用户授权 commit、不 push。
- V54 (2026-07-22): **切片 `V2-PERF-ACCEPT` 测试验收完成（待用户授权 commit；不 push）**。本切片是测试验收切片，非功能开发切片；0 业务源码改动。内环 ①→⑦ 全通过：清理工作区 → 计划 V4 落盘 + 2 轮对抗审查 → 执行 42GB 4K REMUX 30min 稳定性 + SMB 断线恢复 6 场景（A/B/C/D/E/F）→ QA summary 主报告 → search subagent 5 维度对抗审查（0C/1H/8M/2L；H-1 场景 B 降级 PARTIAL 已修复；8 Medium 全部记入已知偏差说明）→ 同步文档。**主线 1（30min 稳定性）PASS-WEAK**：无崩溃/缓存稳定/SMB 连接稳定/时间线功能无回归 4 项 PASS，丢帧率 UNVERIFIABLE，硬解保持项 **FAIL（Critical Blocker）**。**主线 2（SMB 断线恢复）**：5/6 完整 + 1/6 部分（B 浏览会话超时核心目标 UNVERIFIABLE）+ 1/6 复用（D）；全部客户端侧模拟标 PASS-WEAK；SMB 错误码映射 PARTIAL（播放 stream 路径无 CODE 前缀符合代码事实，browse session 路径未覆盖）。**V2 完整交付判定：不可标 Closed**（硬解 FAIL Critical Blocker + 100GB 媒体偏差 47.5% + SMB 全部客户端侧模拟）。**Critical Blocker 根因**：`mpv.sh:24` 显式 `-Dvaapi=disabled -Dvaapi-drm=disabled`（注释过时，与容器实际有 `/dev/dri/renderD128` + `libva.so.2` + Intel i3-12100T iGPU 矛盾），`patch_vaapi_drm.py` / `patch_main_cpp.py` 两份 VAAPI patch 脚本存在但无 build 脚本调用，`DecodeMode.kt` 枚举无 VAAPI 项；修复需构建脚本 + native 重编译 + Kotlin DecodeMode 三层联动。**对 V2-INTERACT-1 切片硬解验收结论的影响**：V2-INTERACT-1 场景 5/6.3 曾验收 `hevc_mediacodec` 硬解 + bt.709 + 162.1Mbps PASS，本切片发现 4K HEVC Main 10 长媒在当前构建下退化为软解，原结论需复核（可能仅针对短媒体/不同 profile 有效），建议 R0-8 切片重跑。**下一切片建议 R0-8「启用 VAAPI 硬解（x86_64 Redroid）」**：Layer 1 构建（`mpv.sh` 改 `-Dvaapi=enabled -Dvaapi-drm=enabled` + 调用两份 patch 脚本 + WSL 装 `libva-dev`/`libva-drm-dev` + 打包 `iHD_drv_video.so`）；Layer 2 Kotlin（`DecodeMode` 新增 `VAAPI`/`VAAPI_COPY`；`AUTO` 按 ABI 分流；新增 zh-rCN 字符串）；Layer 3 验证（WSL 重构 libmpv + APK；真机验证 `hwdec-current=vaapi-copy`；重跑本切片 100GB 30min + V2-INTERACT-1 硬解验收场景）。计划 `docs/superpowers/plans/2026-07-22-v2-perf-accept.md` V4；对抗审查 `docs/superpowers/reviews/2026-07-22-v2-perf-accept-adversarial-review.md` V1（PASS-WARN，0C/0 未修复 H/8M/2L）；QA 总结 + 证据 `build_output/v2_perf_accept_qa/`（100gb_30min + smb_disconnect/A~F 共 8 个子目录约 50+ 证据文件，不入库 git）。5555 未被改动 ✓；libsmb2 仓未触碰 ✓；所有 logcat 均仅 `pass_len=11` 无明文密码 ✓。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed。R0-7 仍 Critical 开放。等待用户授权 commit、不 push。
- V53 (2026-07-21): **外环 1+2+3 V52 切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High）。同步实际 `HEAD=3dd4741`（V52 切片 commit；功能父 `975f77b` V49 文档关），纠正 V52 修订条目「未 commit / 等待用户授权 commit」与实际已 commit 的漂移；同步「当前基线」表 HEAD 字段（`975f77b` → `3dd4741`）与「当前阶段与下一切片」首行。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。V52 五项 PRD V2 衍生交互（长按倍速 / 双击快进后退 / 画面横滑 / 收藏 / HDR/缓存信息面板）全部落地验证通过；V50 轻微跑偏消除（PRD V2 衍生交互补齐）。审查发现 6 Low（注释/描述错位，不阻断）：L-2 `MPVActivity.kt:2487/2499` 注释 H1↔H3 标号错位；L-3 V52 修订条目「GestureZone 锁定规则」描述错位（实际由 `timelineGestureLock` + `MpvCommandGate` 串行化）；L-4 倍速硬门禁注释措辞偏强；L-5 文件数 5 vs 6 不一致；L-6 `BackgroundPlaybackService.grabThumbnail` 不受 H2 守卫覆盖（当前无副作用）；L-1 沿用 `activityIsForeground` 入口守卫超范围（保守修复）。UI 漂移：`values-zh-rCN/strings.xml` 缺 17 个 V52 新增 key（运行时因默认 values 已简体中文不致英文外溢，双语同步流程漂移）；`player.xml:228-293` 与 `view_timeline_detail.xml` 重复定义仍存在（V50 遗留，V52 未触及）。建议下一切片 `V2-PERF-ACCEPT`（100GB 4K 30 分钟稳定性 + SMB 断线恢复测试矩阵，PRD §性能目标 + §验收原则硬性验收）或 `R0-7`（libsmb2 凭证，需用户授权）。审查报告 `docs/superpowers/reviews/2026-07-21-v52-cross-slice-adversarial-review.md`。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持；100GB/SMB 断线恢复未验收）。R0-7 仍 Critical 开放。用户授权 commit、不 push。
- V52 (2026-07-21): **切片 `V2-INTERACT-1` 开发侧完成（已 commit `3dd4741`）**。PRD V2 第 55 行衍生交互 5 项全部落地：长按倍速（默认 2×，松手恢复）/ 双击快进后退（左 -10s / 右 +10s）/ 画面横滑（GestureZone 锁定规则）/ 收藏（pathInShare 存储 + 首页快速访问持久化）/ HDR/缓存信息面板（MediaInfoSectionBuilder 三段：基础/HDR色彩/播放）。内环①→⑥ 全通过：基线 BUILD SUCCESSFUL → 计划 V3 落盘 + 对抗审查 → 多 Subagent 并行 TDD → 全量 262 单测绿 + assembleDefaultDebug 绿 → 5 维度对抗审查第一轮发现 2 Critical + 8 High 全部修复 → 第二轮 0 Critical / 0 High 通过。顺手清理 V50 遗留 3 处英文硬编码（`player.xml:109` 1.0× → `@string/speed_chip_default`；`activity_smb_config.xml:80` 445 → `@string/smb_port_default`；`dialog_advanced_menu.xml` 序号 → `@string/advanced_menu_label_1/2/3`）。5556 真机 6 项场景验证：长按倍速/双击快进后退/画面横滑/收藏/HDR信息面板/回归全部 PASS，双指缩放保持 V46 弱旁证（本轮无相关代码改动）。改动文件 12 修改 + 5 新增（含 1 计划文档；业务源码 16 个，超 ≤12 软约束，主因 5 子任务横切多文件，已在对抗审查报告说明）。C1 Critical 修复：`FavoriteController` 改为存储 pathInShare（与 `FileBrowserFragment.addBookmark` 一致），避免 `HomeFragment.onQuickAccessClick` 双重前缀 URI 损坏。H1/H2/H3 修复：`HomeFragment` 加 `local_video` 分支；`MPVActivity` 生命周期清理 `longPressHandler` + `addCurrentFavorite` try-catch + 入口守卫；`TouchGestures` 注释纠正。`build.gradle` 修 Robolectric 锁文件 configuration cache 兼容。计划 `docs/superpowers/plans/2026-07-21-v2-interact-1.md` V3；对抗审查 `docs/superpowers/reviews/2026-07-21-v2-interact-1-adversarial-review.md`；真机证据 `build_output/v2_interact_1_qa/`。**不得**标 V2 完整交付 Closed / Task E 全契约 4.1–4.4 Closed（A/D 弱旁证保持）。**不得**触碰 R0-7（libsmb2 凭证）。R0-7 仍 Critical 开放。等待用户授权 commit、不 push。
- V51 (2026-07-20): **文档对齐更新**（用户授权「有问题的文档要对齐更新」）。AGENTS.md V3 修正「黑底紫色未获视觉验收」过期描述为「V3.5 浅暖蓝已落地」（R0-5-A/B/C 已入库，`ui_acc=#185FA5`、`ui_acc2=#85B7EB`，三套隔离主题 `AppTheme` / `AppTheme.Browser` / `AppTheme.Preference`）；`docs/superpowers/reviews/2026-07-20-timeline-baseline-adversarial-review.md` V2 修正 §4 「黑底紫主题仍未获视觉验收」事实错误；`docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md` 同步标注 AGENTS.md 已更新。零业务 diff；不 push。
- V50 (2026-07-20): **外环 1+2+3 跨切片四维对抗审查通过**（代码 / 文档 / UI / PRD；0 新增 Critical / 0 新增 High）。同步实际 `HEAD=975f77b`（V49 文档关 commit；功能父 `b5d2b9c` Task A→D），纠正 V49 修订条目未同步顶层 HEAD 字段导致的漂移。基线 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL（全量 UP-TO-DATE）。新增建议下一切片 `V2-INTERACT-1`（PRD V2 衍生交互：长按倍速 / 双击快进后退 / 画面横滑 / 收藏 + HDR/缓存信息面板）。R0-7（libsmb2 凭证）仍 Critical 开放，需用户授权另开切片。审查报告 `docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md`。**不得**标时间线完整交付 / Task E 全契约 Closed。用户授权 commit、不 push。
- V49 (2026-07-20): **切片 `R0-TL-PLAYING-STRIP-UX` 分支 A 文档关**（用户确认播放中迷你条+详情条空槽观感「可以」/可接受）。**仅**关闭「播放中空槽观感」子债；零业务 diff；PLAY-ZERO 保持。**不得**整项关闭 R0-THUMB-FILL / 时间线完整交付 / Task E 4.1–4.4 Closed；A/D 弱旁证保持。用户授权 commit、不 push。计划/验收：`docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` V3；用户结论 `2026-07-20-r0-tl-playing-strip-ux-task1-user-verdict.md` V2；实现对抗审查 N/A `2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`。
- V48 (2026-07-20): **外环 1/内环⑥ 基线对抗审查通过**（0 Critical / 0 High）。审查 `docs/superpowers/reviews/2026-07-20-timeline-baseline-adversarial-review.md`。同步 HEAD=`b5d2b9c`；纠正 R0-THUMB-FILL「PLAY-A 未 commit」残留；裁定 PLAY-A 停播 UX 已由选项 A（`R0-TL-PLAY-ZERO`）代码关闭，开放债改为播放中空槽观感（禁止复活 owned-pause）。全量单测+Debug APK 复跑绿；纯文档无装机。**不得**标时间线完整交付 / E 全契约 Closed。用户授权 commit、不 push。下一切片建议 `R0-TL-PLAYING-STRIP-UX`。
- V47 (2026-07-20): **用户确认 5556 拖动时间线可用**（Task B / §4.2 目视关）。**B+C 主要硬门禁已齐**（双指 C 已于 V46 确认）。A 播放零副作用、D 安全补图仍为**弱旁证**（logcat 倾向满足，缺目视/post-gesture）；`B_scrub/` 正式 logcat **可选补采**。**不得**标时间线完整交付 Closed / Task E 全契约 Closed（A/D 弱旁证 + E 内环⑥待做）。用户授权 commit、不 push。
- V46 (2026-07-20): **文档同步 + 用户授权 commit**。A–D 开发侧与对抗审查已通过；灵敏/死区补丁对抗审查有条件通过。**用户当场确认 5556 双指缩放可用**（Task C 手感/R0-2 手感维度可关）；**B 拖动 15s 仍无正式采证**，保持 Required。**不得**标时间线完整交付 Closed / Task E Closed。用户明确要求 commit、不 push。
- V45 (2026-07-20): **Task E `R0-TL-DEVICE-GATE` 开发 Agent 执行（未 commit）**。全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` BUILD SUCCESSFUL；5556 install Success（`versionCode=8046`）；已用 `timeline_4k_smb_100s.mp4` 打开 `MPVActivity` 并采 A 弱旁证（32s 无 fill 字符串）、D 弱旁证（pause 成功）；**B 拖动 15s / C 真实双指 / 完整契约 4.1–4.4 未 Closed**。证据 `build_output/timeline_recovery_qa/`（E_full、A_play_zero、D_thumb_safe；B/C 仍缺人工）。A/B/C/D 对抗审查均已通过；E **开发侧 Step 1 完成**、Step 2 部分、**未过内环⑥**、**不得**标整体交付 Closed。自检 `docs/superpowers/reviews/2026-07-20-r0-tl-device-gate-dev-selfcheck.md`。
- V44 (2026-07-20): **Task D `R0-TL-THUMB-SAFE` 开发落地（未 commit）**。独占 `canFillThumbnails()`（≡ §3.0）；Idle/SEEK-B 入口与松手路径统一门禁；RED→GREEN `TimelineThumbSafeFillGateTest`；全量 `:app:testDefaultDebugUnitTest` BUILD SUCCESSFUL。A/B/C 对抗审查已通过；D **开发完成**、**未过内环⑥**、未装真机。**不得**标 D Closed / 时间线完整交付。下一动作：D 对抗审查 →（通过后）Task E。未开 E 大改。
- V43 (2026-07-20): **Task C `R0-TL-ZOOM-VELOCITY` C3 开发侧收尾（未 commit）**。C1+C2a+C2b 已在工作区；C3 全量单测+Debug APK 绿并装 5556；`build_output/timeline_recovery_qa/C_zoom/` 仅安装基线，**未做** 1× 4K SMB 真实双指门禁。A/B 对抗审查已通过；C **开发完成**、**真机未过**、**未过内环⑥**。**不得**标 C Closed / R0-2 手感 Closed。下一动作：C 对抗审查 → Task D。
- V42 (2026-07-20): **Task B `R0-TL-SCRUB-SURFACE` 开发落地（未 commit）**。在 A 工作区上：锁定回归（Scrub 零 grab、`PREVIEW_INTERVAL_MS=500`）；可证伪 RED→GREEN：`failExactSeek` 恢复 `wasPlaying` + §3.0 仅仍暂停才 Idle fill；`confirmExactSeek` 同步门禁。全量单测+Debug APK 绿并装 5556；`B_scrub/` 仅安装基线，**未做** 4K SMB 拖动 15s 真机门禁。A 对抗审查已通过；B 未过⑥。**不得**标 B/时间线 Closed。下一动作：B 对抗审查 →（通过后）Task C。
- V41 (2026-07-20): **Task A `R0-TL-PLAY-ZERO` 开发落地（未 commit）**。计划复审 V2 已通过；工作区拆除 PLAY-A lookahead（`maybeSchedulePlayingLookaheadFill` 永久 no-op + 删除 owned pause/cooldown）；Idle `!paused → shouldGrab=false`；引入 `TimelineInteractionPhase` 骨架；回归 `TimelinePlayingPathZeroSideEffectTest` + 翻转 Lookahead/Idle/Perf 测试。全量单测+Debug APK 绿。**未做** A 真机 5556 证据、未过内环⑥对抗审查、未宣称时间线完整交付。下一动作：A 对抗审查 → Task B（共享 `TimelineController` 串行）。
- V40 (2026-07-20): **外环 2 最小同步（计划待复审 / 禁止编码）**。`git rev-parse HEAD`=`2be5cc9`（V38 迷你条 + V39 PLAY-A lookahead 已入库，纠正此前「未 commit」表述）。新计划 `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` **V2** 回应计划对抗审查并关闭 C1/R1–R6；**PLAY-A 播放中 lookahead 契约将被该计划取代**（复审通过前不得编码）。R0-2 手感维度按该计划重开（速度线性缩放）。完整功能真机验收未做，不得标 Closed。状态：**计划待复审 / 禁止进入内环④**。
- V39 (2026-07-20): **播放中单槽 lookahead seek R0-THUMB-FILL-PLAY-A**（已随 `2be5cc9` 入库；契约将被 V40 新计划取代）。1× 播放自有静默暂停→最多 1 邻空槽 seek/grab→restore→恢复播放；`playLookaheadOwnedPause` 隔离 SEEK-B；冷却 2.5s；≥2× 跳过；播放路径单槽 upsert。全量单测+Debug APK 绿并装 5556；证据 `build_output/play_fill_qa/`（A playFill≥1 且 pausedFill=0；B 4× playFill=0；C 用户暂停仍有 idle；`PASS=True`）。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-playing-lookahead-seek-fill.md`、reviews。
- V38 (2026-07-20): **迷你条缩略图补图 R0-THUMB-FILL-MINI**（已随 `2be5cc9` 入库）。调度门禁 `detailVisible`→`filmstripVisible`（详情或迷你条非 GONE）；`closeDetail`/`onHostPauseChanged`/Idle 换桶与 SEEK-B 共用；保持 1:1、PERF-4X、缩放/MainGrab 红线。单测 RED→GREEN（含 MiniHost）；全量单测+Debug APK 绿并装 5556；证据 `build_output/mini_fill_qa/`（未开详情：`idle_play` 连续换桶；播放段 `pausedFill=0`；`PASS=True`）。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-mini-strip-thumbnail-fill.md`、reviews。
- V37 (2026-07-20): **胶片槽固定 1:1**（用户明确要求；未 commit）。取代 V36 源动态宽高比：`FilmstripSlotGeometry.contentAspect` 恒为 `1.0`；槽高=宽；迷你/详情条高 68/82dp（dimen 同源）；删除 `onVideoAspect` 与 video-params→条高 runtime 推送。全量单测+Debug APK 绿并装 5556；证据 `build_output/filmstrip_1x1_qa/`（miniH=136px/68dp，detailH=164px/82dp，派生槽 96×96=1:1；无 TimelineAspect 推送）。计划修订见 `docs/superpowers/plans/2026-07-20-timeline-filmstrip-source-aspect.md` V2。
- V36 (2026-07-20): **胶片槽随片源宽高比**（未 commit；已被 V37 取代）。`FilmstripSlotGeometry.contentAspect`（默认 16:9；clamp 9:21…21:9）；`TimelineController.onVideoAspect` 同源改迷你/详情条高；`MPVActivity` 在 duration/aspect·rotate 回调推送（禁止 onCreate 读 video-params）。单测 RED→GREEN；全量单测+Debug APK 绿并装 5556；横屏证据 `build_output/filmstrip_aspect_qa/`（logcat raw=1.777 miniH=47dp）；竖屏无设备样片、单测覆盖。计划/审核：`docs/superpowers/plans/2026-07-20-timeline-filmstrip-source-aspect.md`、reviews。
- V35 (2026-07-19): **1× 播放 Idle 刷帧 + 槽内裁切修复**（未 commit）。根因：①Idle 只跟整秒 time-pos、750ms 节流导致外推游标下空槽；②JNI `grabThumbnail` 中心裁方；③9:16 竖槽+徽章压胶片。修复：外推换桶调度 Idle、换桶立即放行、JNI 保比例、槽改 16:9、徽章进标尺。契约重申：Idle/SEEK-B 均需 `detailVisible`（迷你条不补图）。5556：`build_output/idle_refresh_qa/` idle 连续多桶且 pausedFill=0。报告 `docs/superpowers/reviews/2026-07-19-timeline-playing-idle-refresh-and-clip-fix.md`。
- V34 (2026-07-19): **SEEK-B A/B/C 代理自测通过**（5556，用户确认可由代理主测）。证据 `build_output/seek_b_selftest/`：A idle×1+paused×7+restore HUD钉`0:09`；B 播放段 pausedFill×0；C `speed=4` 后暂停 idle×1+paused×7+restore HUD钉`1:00`；D=单测/注入覆盖（非真实双指）。未 commit。
- V33 (2026-07-19): Part A 已 commit **`00e90da`**（PERF-4X + pause-fill）。Part B 落地 **R0-THUMB-FILL-SEEK-B**：暂停详情对可见窗全部空槽串行 seek 填满（`MAX_PAUSED_VISIBLE_FILL_SLOTS=48`；仍 `visibleOnly`；保持 `frozenPlayheadT`）。单测+全量单测+Debug APK 绿并装 5556；证据 `build_output/seek_b_qa/`（idleFill×1 + pausedFill×7 + restore，HUD 钉 `0:09`）。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-paused-visible-window-seek-fill.md` 与 reviews。**R0-5** 评估为可 Closed（A+B+C 已齐，无新增 UI 屏债）。**R0-THUMB-FILL** 游标不跳证据已齐（SEEK-A+SEEK-B），待用户口头确认后 Closed。SEEK-B **未 commit**（Part B 禁再提交）。播放中后台 seek / 标尺缓存 / R0-7 / 暂缓 Scrub 仍后续。
- V32 (2026-07-19): 用户验收「现在可以了」：**4×→暂停后时间线补图**通过（PERF-4X + pause-fill hotfix）。**R0-TIMELINE-PERF-4X** 记 Closed（V23 已接受 4× 手感「算通过」；本轮关闭暂停补图阻断）。标尺帧缓存仍为可选后续债。未 commit。
- V31 (2026-07-19): 验收缺陷 hotfix：**4× 播放后再暂停须补图**。根因：pause 路径若 `host.isPaused()` 短暂滞后，仍按 `speed≥2` 跳过 Idle/邻槽。修复：`shouldSkipPlayingIdleFill` 仅 `playing && speed≥2`；`onHostPauseChanged(true)` 以 `treatAsPaused` 权威调度；Idle 失败仍尝试邻槽；Host `isPaused` live 空回退 `psc.pause`。单测 RED→GREEN；全量单测+Debug APK 绿并装 5556；证据 `build_output/perf_4x_pause_fill_qa/`（idleFill×1 + pausedFill×3 + restore）。审核见 `docs/superpowers/reviews/2026-07-19-timeline-4x-pause-fill-hotfix-adversarial-review.md`。未 commit。
- V30 (2026-07-19): 落地 **R0-TIMELINE-PERF-4X**：绘制始终 `visibleOnly`；播放中 Idle 成功改单槽 upsert（禁止完整 refreshSlots）；倍速 ≥2 跳过播放中 Idle；加固 `playbackSpeed`（double 空则 string/`psc.speed`）。单测+全量单测+Debug APK 绿并装 5556；证据 `build_output/perf_4x_qa/`。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-4x-playback-perf.md` 与 reviews。未 commit。
- V29 (2026-07-19): SEEK-A 验收缺陷 hotfix：**填槽期间 UI 游标冻结**（`frozenPlayheadT`，忽略临时 time-pos）；出图「4 张」澄清为 Idle 当前帧 1 + 相邻 seek ≤3（非 off-by-one）。单测 RED→GREEN；全量单测+Debug APK 绿并装 5556；真机证据 `build_output/seek_a_qa/`（logcat 1+3+restore，HUD 停在锚点）。对抗审核见 `docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-playhead-hotfix-adversarial-review.md`。未 commit。
- V28 (2026-07-19): 落地 **R0-THUMB-FILL-SEEK-A**（PausedAdjacentSeekFill）：仅暂停+详情时对播放头相邻最多 3 个可见空槽做有界 `seek→grab→cache→restore`；独立 `pausedAdjacentFillActive`；缩放/Scrub/播放中零调度。单测+Debug APK 绿并装 5556；真机目视待人工。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-paused-adjacent-seek-fill.md`。未 commit。
- V27 (2026-07-19): 用户验收「可以，先通过」：胶片 **9:16** 条高与播放区时间线不再像拉伸（fitCenter）。槽几何 / IdleCurrentFrameFill 目视项关闭；可见空槽后台 seek 填满仍为后续债。未 commit。
- V26 (2026-07-19): 验收缺陷：时间线槽/条按 **9:16**；播放区迷你条根因是 44dp 胶片带把槽高拉扁（非第二 stretch API）。`FilmstripSlotGeometry` 槽高=宽×16/9；迷你/详情共用 `slotContentRect`+fitCenter；条高 44→**105.33dp**、168→**119.33dp**（dimen 同源）。单测+Debug APK 绿并装 5556；未 commit。对抗审核见 `docs/superpowers/reviews/2026-07-19-filmstrip-9x16-adversarial-review.md`。
- V25 (2026-07-19): 验收缺陷修复：详情胶片默认槽宽 **72dp→48dp**（Strip/Controller/Planner 同步）；缩略图绘制与 `scaleToSlot` 改为 fitCenter/fitInside，保持宽高比禁止拉伸。单测+Debug APK 绿并装 5556；人工目视槽宽/比例待确认。计划修订见 RENDER-A V2。
- V24 (2026-07-19): 落地 IdleCurrentFrameFill：非缩放/非 Scrub 时用当前已解码帧（不 seek）填播放头 bucket 进 memory cache；缩放/Scrub 零调度。单测+Debug APK 绿；5556 真机缩略图目视待人工。计划/审核见 `docs/superpowers/plans/2026-07-19-timeline-thumbnail-fill-idle-current-frame.md`。
- V23 (2026-07-19): 用户验收：双指捏合/张开「比之前好多了」；1× 播放可接受，4× 时间线仍卡但用户确认「算通过」。R0-1/R0-2 记 Closed（附 4× 残留债）。启动缩略图填槽切片。
- V22 (2026-07-19): R0-5-C 设置/诊断视觉落地并通过对抗审核；R0-5 记 Partial（A+B+C）。下一切片建议缩略图填槽/解码（另开计划）。
- V21 (2026-07-19): 曾跳过 R0-1/R0-2 取证；后由用户补验收见 V23。
- V20 (2026-07-19): R0-1/R0-2 计划与计划对抗审核通过；Task1 外推钳制片长已落地。R0-1/R0-2 仍 Required，待 5556 真机取证（Task2）后方可关闭。
- V19 (2026-07-19): R0-5-B 提交入库；对抗审核见 `docs/superpowers/reviews/2026-07-19-r0-5b-adversarial-review.md`。下一切片进入 **R0-1/R0-2 真机深挖**（渲染切片已完成后）。
- V18 (2026-07-19): 实施 **R0-5-B**：播放器壳 `player_chrome_*` Token + 强调色改 V3.5 蓝；Surface 仍黑底。设计见 `docs/superpowers/specs/2026-07-19-r0-5b-player-chrome-design.md`。
- V17 (2026-07-19): R0-TIMELINE-RENDER-A 提交入库；下一切片 **R0-5-B**（播放器壳深色玻璃顶底栏）。缩略图解码 / Scrub / R0-7 仍不在本切片。
- V16 (2026-07-19): R0-5-A 已提交 `26afa0f`。启动 **R0-TIMELINE-RENDER-A**（胶片槽位几何对齐 + 深色玻璃色板）；计划见 `docs/superpowers/plans/2026-07-19-r0-timeline-render-filmstrip-geometry.md`。单测+Debug APK 已绿。缩略图解码 / Scrub / R0-5 播放器壳仍不在本切片。
- V15 (2026-07-19): R0-5-A 实施完成并装 5556：单测+Debug APK 通过；截图 `build_output/r05a_{home,drawer,folder_list,smb_config}.png`（不入库）。R0-5 记 Partial（浏览 A；播放器仍 Required）。提交待用户确认。
- V14 (2026-07-19): 启动 R0-5-A（文件浏览 UI Token + `AppTheme.Browser`）；R0-1/R0-2 标注为时间线渲染后深挖，不阻断本切片。设计冻结见 `docs/superpowers/specs/2026-07-19-r0-5a-browser-ui-tokens-design.md`。
- V1 (2026-07-18): 重新建立项目基线、仓库边界、设备角色、当前阻断项和后续阶段入口，替代依赖对话历史的进度判断。
- V2 (2026-07-18): 记录独立 libsmb2 仓未跟踪测试文件含硬编码 SMB 凭证，新增安全阻断项并明确不纳入项目提交。
- V3 (2026-07-18): 修复缩放热路径逐帧重绑和合拢缩放过慢问题，新增两个回归测试；真机双指验收仍待完成。
- V4 (2026-07-18): 双指缩放改为依据 ScaleGestureDetector 时间增量计算间距速度，并按速度线性更新密度，替代按间距倍率缩放。
- V5 (2026-07-18): 降低速度缩放增益并增加中等速度回归测试；系统 Back 与 NAS 浏览器页面返回统一为上级目录优先的状态机。
- V6 (2026-07-18): 将缩放密度更新改为速度驱动的对数比例变化，消除低密度收缩时绝对增量导致的可见范围跳变。
- V7 (2026-07-18): 缩放手势改为每显示帧消费最新速度样本，避免多个触控事件在一帧内累积导致收缩跳变，并补充帧协调回归测试。
- V8 (2026-07-18): 审计确认播放/拖动热路径默认逐帧 `refreshSlotsFromCacheOnly`（含 SHA-256），以及预览 seek 仅依赖 `PLAYBACK_RESTART` 可能长时间卡住；进入根因热修，见 `docs/superpowers/plans/2026-07-18-timeline-perf-rootcause-hotfix.md`。未提交代码前不关闭 R0-1/R0-2。
- V9 (2026-07-18): 开发 Agent 已落地 H1/H2 最小修复（播放/拖动禁止逐帧槽位刷新；预览 seek 1.5s 超时释放），全量单测与 Debug APK 构建通过并安装至 5556；真实双指/4K SMB 验收与提交仍归主项目管理 Agent。
- V10 (2026-07-18): 用户确认时间线拖动预览卡顿暂缓；本轮优先正常播放连续刷新与双指缩放流畅，拖动 seek/预览留待后续切片。
- V11 (2026-07-18): 缩放改回指尖间距位移线性映射（灵敏度 6，帧内累加 delta）；播放忽略整秒 `time-pos` 并用墙钟外推游标。单测与 Debug APK 已装 5556；真实双指/手感仍待人工验收，未关闭 R0-1/R0-2。
- V12 (2026-07-18): 关闭 R0-3：生产代码删除 `MainGrabThumbnailProvider`；Scrub 仅用主 Surface + `DisabledPreviewProvider`；新增 classpath 回归测试。
- V13 (2026-07-18): 关闭 R0-4：设计/计划正文与代码对齐为 `absolute+exact` + `DisabledPreviewProvider`；消除 keyframe seek 表述漂移。

## 产品目标

在 Redroid x86_64 上提供播放器、SMB 文件管理和剪辑式固定中线时间线；重点是 4K SMB 播放稳定、时间线拖动实时预览和双指缩放流畅。

## 当前基线

| 项目 | 当前事实 |
| --- | --- |
| 根仓提交（当前开发基线） | **`a9cad34`**（ACCEPTANCE-2 业务提交）；其后仅有事实源同步提交，未 push。 |
| Android 源码位置 | `github/mpv-android/`，由根仓管理 |
| 旧时间线基线 | `github/mpv-android/.git.bak.nested` 中的 `76433a1`，其父链含 `b6b80cb` |
| 构建 | 2026-07-28 V78：全量 520/520；WSL2 NDK r29 与通用 Debug APK 构建通过；Native SHA-256=`913D2C96A80F61A4941BB58652CA0300037BC9B12AB65F543C483EBE52F7C82C`；APK SHA-256=`09BC76F64670E26A9A63563A2DCA4384A860F125554DDDD40B33B7E6442B4812`，APK 内 Native 哈希一致 |
| 参考机 | `192.168.192.159:5555`，只读，不得改动 |
| 新机 | `192.168.192.159:5556`；当前 APK 已重装并启动 HomeActivity；root 2、M3-M9/M12 验收仍未完成；V1.5 仍为 Required |
| UI 参考 | `docs/design/ui-prototype-v3.html` |

## 已确认完成但仍需保持回归

- mpv-android 作为播放器底座，SMB 访问和 4K 媒体播放路径已存在于当前源码。
- 时间线核心类、测试、`MPVActivity` 接线和 `player.xml` 均未在仓库迁移中丢失。
- 时间线 Scrub 当前使用 `absolute+exact`，并由 `MPV_EVENT_PLAYBACK_RESTART` 处理预览 in-flight 完成。
- 普通播放页面存在稀疏时间刻度，详情时间线为底部面板。

## 当前阻断项

| 编号 | 级别 | 事实 | 退出条件 |
| --- | --- | --- | --- |
| R0-1 | Closed（用户验收） | 1× 播放时间线可接受；4× 曾残留卡顿，已由 PERF-4X 处理。 | 禁止用降帧伪装；保持 ≥2× 跳过播放中 Idle 与 visibleOnly 绘制回归。 |
| R0-TIMELINE-PERF-4X | Closed（用户验收） | V30 性能项 + V31 暂停补图；用户确认 4×→暂停补图「现在可以了」（V32）；4× 手感此前「算通过」（V23）。代码：`shouldSkipPlayingIdleFill` 仅 playing∧speed≥2；pause 以 `treatAsPaused` 调度 Idle/SEEK-A。 | 保持回归；标尺帧缓存为可选后续债。 |
| R0-2 | **手感维度 Closed（用户验收）** | V23 曾验收 deltaSpan；计划改速度线性模型后重开；**2026-07-20 用户确认 5556 双指缩放可用**（含灵敏/死区补丁后）。 | 保持速度模型 + 自管 span 回归；生产热路径不得再依赖 deltaSpan。Task C logcat 证据仍可选补采。 |
| R0-3 | Closed | 生产代码已删除 `MainGrabThumbnailProvider`；`app/src/main` 无命中；classpath 回归测试通过。 | 保持回归：不得再引入 keyframes+grabThumbnail 时间线预览路径。 |
| R0-4 | Closed | 设计/计划已与代码对齐：Scrub 为 `absolute+exact`；预览为 `DisabledPreviewProvider` + 主 Surface；keyframes 表述已清除。 | 后续改 seek/Provider 时须同步修订历史，不得再写回 keyframes 预览。 |
| R0-5 | Closed（评估） | 浏览 A + 播放器壳 B + 设置/诊断 C 已齐；无新增 UI 屏债（V33 评估）。 | 保持 Token/主题回归；新屏另开切片。 |
| R0-THUMB-FILL | Partial | HEADLESS native 已编入且真实 4K SMB 抽帧可用；退出竞态已修复。 | 补受控开关性能对照、播放负载与真实双指零 I/O。 |
| R0-6 | Low | `local.properties` 的 `sdk.dir` 无效，构建依赖环境变量。 | 在不提交机器私有路径的前提下补可复现构建说明。 |
| R0-7 | **Closed（用户确认轮换）** | 含密 `test_smb2*.c` 已删且从未入库；安全审查完成；用户确认密码已更换（含再次确认新 SMB 密码已更改）。libsmb2 `.gitignore` 已 commit=`de22679`（**未 push**）。 | 保持禁令：不得再提交含密测试文件；勿 push libsmb2 除非明确要求。 |

## 当前阶段与下一切片

文档基线以业务提交 `a9cad34` 为准；当前 HEAD 为其后续事实源同步提交（**未 push**）。
R0-7 与 V2 保持用户接受的 Closed；V1.5 因硬验收缺口重开为 Required。

**用户决策（2026-07-23）**：A 类验收不再追加，V2 可标 Closed（用户接受）。

**当前切片 `V1.5-ACCEPTANCE-2`：代码门禁已完成，等待 root 2 与 5556 稳定后的破坏性 NAS/UI 验收。**

V1.6 已于 `333b353` Closed。V73 已关闭 V1.5 代码级 Critical/High 与
HEADLESS 生命周期 Critical。V74 的 V1.5-ACCEPTANCE-1 结果仍为 2 PASS +
2 PASS-WARN + 8 Required；V78 已完成 ACCEPTANCE-2 代码修复、520 项单测、
Native 重编译、APK/native 哈希核对与 5556 当前 APK 安装。M3-M9/M12 仍阻断于
root 2 尚未配置和跨根真机工件尚未采集，继续记 Required。
V1.5 切片状态保持 Required，需执行 `V1.5-ACCEPTANCE-2` 完成 8 项
Required 项后才能关闭。

下一动作：

1. 完成本切片文档同步与代码/文档独立提交，不 push。
2. 在用户允许的 `/v15_acceptance_1/` 范围内配置 root 2，确认 5556 稳定后执行
   M3 跨根 COPY/MOVE、M4 目录递归、M5 Overwrite 原子性、M6 Cancel、M7 Disconnect、
   M8 串行性、M9 播放优先限流、M12 UI 对照原型屏；证据不足的项目保持 Required。
3. V1.5 关闭后再补 HEADLESS 性能对照和真实双指零 I/O。

### 下一切片候选

| 候选 | 范围 | 用户感知 | 主工作流 |
| --- | --- | --- | --- |
| V1.5-ACCEPTANCE-2 | 8 项 Required 验收（M3 跨根/M4 递归/M5 原子性/M6 Cancel/M7 断线/M8 串行/M9 限流/M12 UI） | 高 | verification-before-completion |
| V1.7 播放历史增强 | 播放进度云端同步+多设备续播（PRD §V1.7） | 中（依赖 NAS 服务端配合） | feature-addition |
| HEADLESS 性能闭环 | 受控开关对照、播放负载、真实双指零 I/O | 中 | performance-optimization |
| 技术债 B | V54 SMB browse session 错误码；`activityIsForeground` 收敛 | 低（代码质量） | refactoring |

**当前推荐切片**：继续执行 `V1.5-ACCEPTANCE-2`。代码门禁已通过；完成 root 2、
5556 真机数据安全矩阵和 M12 UI 对照原型屏后，才能关闭 V1.5 数据安全硬验收。

## 证据与审计

- **V76 ACCEPTANCE-2 代码门禁**：计划 `docs/superpowers/plans/2026-07-28-v1.5-acceptance-2.md` V2；计划审查 `docs/superpowers/reviews/2026-07-28-v1.5-acceptance-2-plan-adversarial-review.md`；全量 79 suites / 513 tests、WSL2 NDK r29 `ndk-build -B`、APK/native 内嵌 `libplayer.so` 哈希核对通过。root 2、M3-M9/M12 真机证据待采集。
- **V74 V1.5-ACCEPTANCE-1 验收矩阵执行**：计划
  `docs/superpowers/plans/2026-07-28-v1.5-acceptance-1.md` V2；对抗审查
  报告 V4 `docs/superpowers/reviews/2026-07-27-v1.5-file-operations-adversarial-review.md`
  §7（12 项矩阵：2 PASS + 2 PASS-WARN + 8 Required）；证据
  `build_output/v15_acceptance_1_qa/`（M10_evidence/M11_evidence
  与 m1_*/m2_*/m10_*/m11_*.xml uiautomator dump 与 logcat，不入库 git）。
  5556 仅装既有 APK（versionCode=8046）；无业务代码改动；5555 未连接 ✓；
  第三方仓未触碰 ✓；密码不入日志 ✓；不 push。
- **V73 项目级对抗审查与 HEADLESS 生命周期热修**：
  `docs/superpowers/reviews/2026-07-28-project-adversarial-review.md`；
  全量 499/499；最终 native/APK SHA-256、20/20 退出压力、URI 安全、
  VAAPI-copy 与无头抽帧证据见报告；截图在
  `build_output/project_audit_final/`（不入库）
- **V71 V1.6 字幕/音轨偏好切片**：计划 V3、设计 V3、四维审查 V2；
  commit=`333b353`；全量 476/476；真机证据 `build_output/v16_qa_final/`
- **V69 V1.5 文件操作审查**：报告 V3 已更正为 Required；代码 High 已关闭，
  但计划硬验收与可复核真机工件不足，不得标 Closed
- **V68 V1.5 真机验证 bug 修复**：commit=`4fd2c84`（父 `7d0756e` V67）；6 项修复（H-3 bytesText + M-2 分区标题 + M-6 临时后缀统一 + JNI 链路打通 + deleteDirRecursive 编译错误 + TransferListActivity 永续刷新 bug）；真机证据 `build_output/v15_qa/`（不入库）
- **V67 V1.5 文件操作计划/实现**：计划 `docs/superpowers/plans/2026-07-24-v1.5-file-operations.md` V2（双路对抗审查吸收 1C/4H/8M/4L 修复）；commit=`7d0756e`（父 `59f7cf2` V66）
- **V66 HEADLESS-MPV-THUMB**：报告 V2；native 已编入，功能与退出竞态热修
  已真机验证；性能对照和真实双指零 I/O 仍待补
- **V64 R0-THUMB-RULER-CACHE**：计划 `docs/superpowers/plans/2026-07-23-r0-thumb-ruler-cache.md` V2；计划对抗 `docs/superpowers/reviews/2026-07-23-r0-thumb-ruler-cache-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-r0-thumb-ruler-cache-adversarial-review.md`（PASS，0C/0H）；真机证据 `build_output/ruler_cache_qa/`（不入库）
- **V63 V2-PERF-ACCEPT-2**：计划 `docs/superpowers/plans/2026-07-23-v2-perf-accept-2.md` V5；计划对抗 `docs/superpowers/reviews/2026-07-23-v2-perf-accept-2-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-v2-perf-accept-2-adversarial-review.md`（PASS，0C/0H）；脚本 `build_assets/v2_perf_accept_2_qa/`；真机证据 `build_output/v2_perf_accept_2_qa/`（main1_gpu/main1_fps/main2_15min/main3_ad/main4_smb_disconnect，不入库）
- **V61 DOC-SCRUB-1**：计划 `docs/superpowers/plans/2026-07-23-doc-scrub-1.md` V2；计划对抗 `docs/superpowers/reviews/2026-07-23-doc-scrub-1-plan-adversarial-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-23-doc-scrub-1-adversarial-review.md`（PASS-WARN，0C/0H）；真机证据 `build_output/doc_scrub_1_qa/`（不入库）
- **V60 V57/V58/V59 三切片四维对抗审查**：`docs/superpowers/reviews/2026-07-22-v57-v59-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；1 Medium 已 scrub + 4 Low 已由 DOC-SCRUB-1 处置）
- **V59 R0-7 Closed**：用户确认密码已更换；安全审查 `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md` V2.1
- **V58 R0-7**：计划 `docs/superpowers/plans/2026-07-22-r0-7-libsmb2-credentials.md`；计划对抗 `docs/superpowers/reviews/2026-07-22-r0-7-plan-adversarial-review.md`；安全审查 `docs/superpowers/reviews/2026-07-22-r0-7-credentials-security-review.md`；实现对抗 `docs/superpowers/reviews/2026-07-22-r0-7-adversarial-review.md`（PASS-WARN）
- **V57 LOW-CLEANUP-1**：计划 `docs/superpowers/plans/2026-07-23-low-cleanup-1.md` V3；对抗审查 `docs/superpowers/reviews/2026-07-22-low-cleanup-1-adversarial-review.md`；R0-8 内环⑥补做 `docs/superpowers/reviews/2026-07-22-r0-8-vaapi-harddec-adversarial-review.md`；真机证据 `build_output/low_cleanup_1_qa/`（不入库）
- **V56 V54/V55 双切片四维对抗审查**：原路径 `docs/superpowers/reviews/2026-07-22-v54-v55-cross-slice-adversarial-review.md` **已于 DOC-SCRUB-1 `git rm` 删除**（曾为 0 字节空文件）；实质内容见 V56 修订条目
- **V54 V2-PERF-ACCEPT 切片对抗审查**：`docs/superpowers/reviews/2026-07-22-v2-perf-accept-adversarial-review.md`（5 维度：需求/模块/交叉/回归/文档；PASS-WARN，0C/0 未修复 H/8M/2L；H-1 场景 B 降级 PARTIAL 已修复；8 Medium 全部记入 QA summary 已知偏差说明；V2 不可标 Closed，硬解 FAIL Critical Blocker）
- **V54 V2-PERF-ACCEPT 计划**：`docs/superpowers/plans/2026-07-22-v2-perf-accept.md` V4（42GB 4K REMUX 30min 稳定性 + SMB 断线恢复 6 场景；2 轮对抗审查通过）
- **V54 V2-PERF-ACCEPT QA 证据**：`build_output/v2_perf_accept_qa/`（100gb_30min + smb_disconnect/A~F 共 8 个子目录约 50+ 证据文件，不入库 git；含 `v2_perf_accept_qa_summary.txt` 主报告 + `HARDDEC_FAILURE_FINDING.md` 硬解失败报告）
- **V53 V52 切片四维对抗审查**：`docs/superpowers/reviews/2026-07-21-v52-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；6 Low 不阻断；R0-7 仍 Critical 开放）
- **V52 切片 `V2-INTERACT-1` 对抗审查**：`docs/superpowers/reviews/2026-07-21-v2-interact-1-adversarial-review.md`（5 维度：需求/模块/交叉/回归/文档；第二轮 0 Critical / 0 High 通过）；真机证据 `build_output/v2_interact_1_qa/`（6 项场景全部 PASS，双指缩放保持 V46 弱旁证）
- **V50 跨切片四维对抗审查**：`docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md`（代码 / 文档 / UI / PRD 四维；0 新增 Critical / 0 新增 High；R0-7 仍 Critical 开放）
- 当前详细审计：`docs/superpowers/reviews/2026-07-18-project-status-audit.md`
- 4× 播放性能计划/实现审核：`docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-19-timeline-4x-playback-perf-adversarial-review.md`
- 4× 暂停补图 hotfix 审核：`docs/superpowers/reviews/2026-07-19-timeline-4x-pause-fill-hotfix-adversarial-review.md`
- 4× 真机证据（不入库）：`build_output/perf_4x_qa/`；暂停补图：`build_output/perf_4x_pause_fill_qa/`
- 暂停相邻 seek 填满计划审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-plan-adversarial-review.md`
- 暂停相邻 seek 填满实现审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-adversarial-review.md`
- SEEK-A 游标冻结 hotfix 审核：`docs/superpowers/reviews/2026-07-19-paused-adjacent-seek-fill-playhead-hotfix-adversarial-review.md`
- SEEK-A 真机证据（不入库）：`build_output/seek_a_qa/`
- SEEK-B 计划/实现审核：`docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-19-timeline-paused-visible-window-seek-fill-adversarial-review.md`
- SEEK-B 真机证据（不入库）：`build_output/seek_b_qa/`；代理自测 A/B/C：`build_output/seek_b_selftest/`
- 1× Idle 刷帧 + 裁切修复报告：`docs/superpowers/reviews/2026-07-19-timeline-playing-idle-refresh-and-clip-fix.md`；证据 `build_output/idle_refresh_qa/`
- 胶片随片源比例计划/实现审核（V36，已被 V37 固定 1:1 取代）：`docs/superpowers/reviews/2026-07-20-timeline-filmstrip-source-aspect-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-filmstrip-source-aspect-adversarial-review.md`；旧证据 `build_output/filmstrip_aspect_qa/`；1:1 证据见 `build_output/filmstrip_1x1_qa/`
- 迷你条补图计划/实现审核：`docs/superpowers/reviews/2026-07-20-timeline-mini-strip-thumbnail-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-mini-strip-thumbnail-fill-adversarial-review.md`；证据 `build_output/mini_fill_qa/`
- 播放中 lookahead 计划/实现审核：`docs/superpowers/reviews/2026-07-20-timeline-playing-lookahead-seek-fill-plan-adversarial-review.md`、`docs/superpowers/reviews/2026-07-20-timeline-playing-lookahead-seek-fill-adversarial-review.md`；证据 `build_output/play_fill_qa/`
- 完整功能恢复计划/A–E 自检与审查：`docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md`；A/B/C/D 对抗审查已通过；B/C 用户确认见 `2026-07-20-r0-tl-device-gate-manual-qa.md` V3、B 自检 `2026-07-20-r0-tl-scrub-surface-dev-selfcheck.md` V2、C 自检 V7；PM 复审 `2026-07-20-timeline-complete-performance-pm-review.md` V3；E 自检 `2026-07-20-r0-tl-device-gate-dev-selfcheck.md`；**V48 基线总对抗审查** `2026-07-20-timeline-baseline-adversarial-review.md`（通过）；真机证据根目录 `build_output/timeline_recovery_qa/`（A 弱旁证、**B 用户目视确认**（logcat 可选）、C 用户确认无 logcat、D 弱旁证、E_full 汇总）
- **播放中空槽 UX（V49 分支 A）**：计划 `docs/superpowers/plans/2026-07-20-r0-tl-playing-strip-ux.md` V3；计划对抗审查 `2026-07-20-r0-tl-playing-strip-ux-plan-adversarial-review.md`；用户结论 `2026-07-20-r0-tl-playing-strip-ux-task1-user-verdict.md` V2；开发自检 `2026-07-20-r0-tl-playing-strip-ux-dev-selfcheck.md`；实现对抗审查 N/A `2026-07-20-r0-tl-playing-strip-ux-adversarial-review.md`；真机证据（不入库）`build_output/timeline_playing_strip_ux/`
- 胶片槽宽/比例 V25 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-slot-fit-adversarial-review.md`
- 胶片 9:16 / 条高 V26 对抗审核：`docs/superpowers/reviews/2026-07-19-filmstrip-9x16-adversarial-review.md`（V35→16:9；V36 动态；**V37 起固定 1:1**）
- 时间线设计：`docs/superpowers/specs/2026-07-17-paused-realtime-timeline-preview-design.md`
- 时间线计划：`docs/superpowers/plans/2026-07-17-paused-realtime-timeline-preview.md`
- 通用工作流：`docs/agent-workflow/PHASE-WORKFLOW.md`

## 真实设备门禁

新机必须完成：应用冷启动、SMB 4K 播放、时间线拖动、详情时间线、连续真实双指放大/缩小、松手恢复播放。无法完成真实双指时必须写“未通过/待人工验证”，不能写“真机通过”。
