# 阶段 1 对抗性审核（2026-12-01）

**审核人：Claude**
**审核对象：PR #42 `stage/1-trunk` head `c2acc5c8a6a90fa000c08377f24f83c155a2994b`（相对上次审核起点 `3735b3d` 新增 22 个提交）**
**结论：需整改（CHANGES_REQUIRED）。** 2 项阻断阶段 1 通过；另新发现 3 项此前审核漏掉的产品缺陷（含 1 项 P1），已并入阶段 2。

## 1. 给产品负责人的结论

1. **大部分做得好。** 主线已收敛到一条分支；GitHub 上能自动跑全部测试并自动出包；仓库从约 314 MB 瘦身到约 24 MB；流程文件已精简；时间线“松手卡 3 秒”已修好，并在 5556 上用早一版的包验证过。
2. **还不能通过，有两件事要改：**
   - **当前版本没有能装的安装包。** Codex 把“给安装包签名”改成了要另建一个私有仓库、配置令牌、每小时轮询的复杂方案，至今没部署，所以最新代码只有未签名的包，5556 装不上，最新几次修改也没在设备上试过。对只给你自己用的软件来说，这套方案没有必要，要改回简单做法。
   - **时间线跳转在网络慢时仍可能提前“认为跳转完成”。** 极少数情况下会先按旧位置恢复播放、随后再跳到新位置，看起来像画面闪跳一下。需要再加一道确认。
3. **新发现 3 个必须修的问题（放到阶段 2 最前面）：**
   - **TXT 编辑后保存，在真实 NAS 上会失败**（有两处独立原因）。这是 TXT 功能的硬故障。
   - **压缩或 TXT 保存“已完成”后，如果恰好在收尾一步网络出错，下次打开软件时会把刚完成的结果撤销**（新压缩包被删、TXT 回到旧内容）。概率低，但后果是成果丢失。
   - **NAS 上文件的修改时间被全部当成“未知”**，导致“文件在别处被改过”这类保护判断少了一个关键依据。阶段 2 的“移动文件前核对原文件”要依赖它，必须先修。

## 2. 审核范围与实际验证

| 项目 | 结果 |
| --- | --- |
| GitHub 检查（`c2acc5c`） | `Native host tests`、`JVM unit tests`、`Build unsigned APK (x86_64)` 三项均为 success（运行 46572317216） |
| 本地复跑 Native Host 全套（干净导出 `c2acc5c` 源码，不借用仓库外文件） | 17/17 通过；`archive_inspect` 身份矩阵 56/56；真实格式样例类用例 11 项 `NOT_RUN`（样例从未入库） |
| 底层组件包 | 从 Release 下载 `native-deps-x86_64-20261201.tar.gz`，SHA-256 `b34a3b68…d9a2` 与 `scripts/native-deps.lock` 一致；清单 965 个文件、14 个库，来源版本齐全 |
| 脚本自测 | `scripts/test-native-deps.py` 1/1、`scripts/ci-signing/test-prepare-apk.py` 8/8 通过 |
| JVM 单测 | 本地无 Android SDK，未运行；以 CI 结果为准 |
| 旧代码上新测试失败的记录 | PR 中给出 CI 运行链接；本环境无法读取 Actions 日志，未独立复核 |
| 真机 | 未操作 5555/5556、NAS 与用户媒体 |

逐提交审阅了全部产品代码改动（`MPVActivity.kt`、`MPVLib.kt`、`TimelineController.kt`、`TimelineSeekCoordinator.kt`、`event.cpp`、`jni_utils.*`、`main.cpp`）、构建与 CI（`ci.yml`、`stage01-*.py`、`scripts/*`、`build.gradle`）、瘦身清单、`AGENTS.md`、`STATUS.md`，并顺带复核 PR 描述中“V1.9 审核对照”列出的遗留问题。

## 3. 阶段 1 验收清单核对

| 验收项 | 结果 |
| --- | --- |
| CI 三项全绿 | 通过 |
| APK 可下载，附 SHA-256 与证书指纹，指纹与 5556 一致 | **未通过**：当前 head 只有未签名包；签名包只存在于 `11c3aeb` |
| 干净克隆 + `fetch-native-deps.sh` 可复现 APK 与测试 | 通过（CI 即为干净检出） |
| S1-2 新测试在旧代码上失败、新代码上通过 | 基本通过；但缺“旧 restart 晚于新 reply”场景（见 B2） |
| 主线无 provenance/tmp/一次性脚本；`AGENTS.md` ≤100 行；`STATUS.md` 真实 | 通过（84 行；STATUS 如实写明 TXT 与恢复问题） |
| 除 S1-2 外无产品行为变化 | 通过 |
| 5556 冒烟对应当前候选 | **未通过**：冒烟对应 `11c3aeb`，其后 6 个提交改动了时间线行为 |

## 4. 阻断项（阶段 1 必须整改）

### B1 签名方案过度设计，当前候选无可安装包（P1，流程/交付）

- 证据：`scripts/ci-signing/README.md`、`sign-redroid.yml` 要求另建私有签名仓库、细粒度 PAT、仓库变量、每小时 cron 轮询指定 PR、工件归属与摘要核对；`AGENTS.md` 把“产品仓库不得保存 5556 私钥”写成规则。该方案未部署，`c2acc5c` 的 APK 为未签名包，无法 `install -r`。
- 判断：5556 使用的是本机 Android Debug 证书，软件仅自用，仓库私有且只有所有者及其 Agent 推送。为此引入第二个仓库、令牌和轮询，会给用户增加操作负担并长期拖慢每次出包，收益可忽略。这与已批准的“流程精简”相违背。
- 要求：
  1. 删除 `scripts/ci-signing/` 与 `AGENTS.md` 中对应规则。
  2. 在 `ci.yml` 的 `apk` 任务中直接用仓库 Secret（现有 `REDROID_DEBUG_KEYSTORE_B64`，若已删除则重新写入）签名；该步骤仅在 `github.event.pull_request.head.repo.full_name == github.repository` 或 `push` 到 `main` 时运行；上传已签名 APK、SHA-256 与证书指纹，并在日志中断言指纹等于 `09105c54…1347`。
  3. 用当前 head 的签名包在 5556 上 `install -r` 做 5 分钟冒烟（启动、SMB 播放、两次连续拖动松手、取消第二次拖动），记录写入 PR。

### B2 精确跳转仍可能被更早的 seek 的 restart 提前结束（P2，播放）

- 位置：`TimelineController.onMpvPlaybackRestart()` / `onMpvCommandReply()`。当前规则是“收到本请求 reply 后的第一个 `PLAYBACK_RESTART` 即完成”。
- 反例：mpv 在一次循环里先处理客户端命令（发出 E 的 reply），随后才执行排队的 seek；若此时更早的 seek（预览 seek 因 `PREVIEW_SEEK_TIMEOUT_MS` 超时后放行、被 `cancelPausedAdjacentFill(false)` 放弃的暂停填充 seek、被新拖动取代的上一个精确 seek）仍在解码首帧，它的 restart 会在 E 的 reply 之后到达，被当成 E 完成。结果：在原本播放的情况下先按旧位置恢复播放，随后才跳到 E；之后 E 自己的 restart 会落到预览/填充分支。慢速 SMB 4K 下可复现概率最高。
- 测试缺口：`newScrubSupersedesPendingExactAndRetainsOriginalPlaybackState` 只覆盖“旧 reply、旧 restart 在新 reply 之前”，没有“新 reply → 旧 restart → 新 restart”。
- 要求（任选其一，推荐 1）：
  1. restart 到达时再核对 `time-pos`：与 E 目标（夹在 `[0, duration]` 内）相差不超过 0.5 秒才算完成，否则继续等待；仍保留 5 秒兜底。
  2. 对被放弃/超时的 seek 设隔离窗口（沿用 `armPreviewRestartQuarantine`），窗口内到达的 restart 不得结束 E；预览超时进入 ENDING 时先等隔离结束再派发 E。
- 新增行为测试：上述三种来源各一条“新 reply → 旧 restart（位置仍是旧值）→ 不结束 → 新 restart（位置等于目标）→ 结束且恢复播放”。

## 5. 建议项（不阻断，可在阶段 1 顺手改）

| 编号 | 问题 | 建议 |
| --- | --- | --- |
| S1 | `versionName` 仍为 `2026-11-06`，与 versionCode 8051 不对应 | 改为可读的阶段版本号，如 `0.9.1-stage1` |
| S2 | `finishExactSeek` 借用 `onHostResuming()` 恢复播放，会先把 `lastHostPaused` 置为 false；若最终未恢复（换片/后台），暂停态缩略图填充不会启动，直到下一次暂停事件 | 恢复回调未执行时还原 `lastHostPaused` |
| S3 | 恢复播放改为无超时等待命令队列排空，队列卡住时用户只看到“暂停不动”且无提示 | 阶段 3 一并处理（与 S3-6 的“正在关闭上一个视频”提示同类） |
| S4 | PR 描述过长、技术细节过多，含“V1.9 审核对照”等多轮叙述 | 按计划 1.3：任务对照表 + CI + APK + 设备记录 + 未完成项，其余放提交说明 |
| S5 | `docs/timeline-realtime-rendering-docs-v2.zip` 二进制留在 docs | 删除或移入归档标签 |

## 6. 新发现的产品缺陷（此前两轮审核遗漏，阶段 2 最高优先）

### N1 TXT 保存在真实 NAS 上失败（P1，源码确认）

两处独立原因，任一即足以使保存失败：

1. **临时文件句柄不可读却被回读。** `SmbTextFile::save()`（`smb_text_file.cpp` 约 402–410 行）在写完后通过 `archive_sha256_handle(ops_, transaction.temporary_handle(), …)` 回读计算摘要；该句柄由 `ArchiveSingleFileTransaction::begin()` 以 `WRITE | CREATE_EXCLUSIVE | DELETE` 打开（`archive_transaction.cpp` 152 行），生产版 `archive_open_with_share()` 对写打开只申请 `WRITE_DATA | WRITE_EA | WRITE_ATTRIBUTES | READ_ATTRIBUTES`（`smb_stream.cpp` 约 3527 行），没有 `FILE_READ_DATA`。Samba/Windows 会以 `ACCESS_DENIED` 拒绝 `pread`。Host 测试的假后端不按访问权限拒绝读取，`NASPLAYER_TEST_SEAMS` 也只对非独占打开补读权限，所以现有测试全部通过而真机失败。压缩与解压不受影响（压缩用单独的读句柄回读，解压只 stat）。
2. **同一事务的 WRITING 标记写了两次。** Kotlin `SmbRepository` 先以 `record.token` 发布 phase 1 标记（约 1081–1135 行），随后把同一 token 交给 Native `smbSaveText`，`SmbTextFile::save()` 又调用 `recovery_phase_writer(1, …)`；phase 1 的路径相同（`phase_path_for(..., 1)` 为基础路径），`rename_no_replace` 必然返回已存在，保存中止。

修复方向：临时文件回读改用单独以 `READ | DELETE` 打开的句柄（与压缩一致），或打开临时文件时为 TXT 事务申请读权限；WRITING 标记只由一层负责（建议保留 Native 写入，Kotlin 只登记本地 registry）。必须补充按访问权限执行的假后端 Host 测试，并在 5556 隔离目录做真机保存验证。

### N2 “已完成”的压缩、TXT 保存可能在下次启动时被撤销（P1 后果 / 低概率，源码确认）

- 范围：只有压缩（标记 kind 1）和 TXT 保存（kind 2）会写 PREPARED/COMMITTED 标记；解压不写，不受影响。
- 位置：`main.cpp` 约 2234–2254 行（压缩 COMMITTED 标记失败）、`smb_text_file.cpp` 约 460 行起（TXT 同类）、`FileOperationManager.kt` 约 509–521 行（任务以“完成但有残留”结束）、`archive_recovery_marker.cpp` `recover_prepared_mapping()` 约 767–845 行。
- 链路：文件已改名到最终位置 → 写 COMMITTED 标记失败（如瞬时网络错误）→ 界面显示“完成（有残留）”，PREPARED 标记留存 → 下次启动 `recover_prepared` 发现新文件在最终位置，按“未提交”回滚：无原文件时直接删除新文件；有原文件时删除新文件并恢复备份。
- 修复方向：提交点以“新对象已就位”为准，恢复时**向前恢复**（已就位的新结果保留，删除对应备份与临时文件），只有尚未就位的才回滚；COMMITTED 标记写入失败时有限重试。补充 Host 测试：“改名成功 + COMMITTED 写入失败 → 恢复后新结果仍在”。

### N3 NAS 文件修改时间全部被判为“不可用”（P2，源码确认）

- 位置：`smb_stream.cpp` 约 1675–1701、1763–1770、3872–3880、3917–3925 行。libsmb2 的 `smb2_stat_64.smb2_mtime/ctime` 已由 `smb2_win_to_timeval` 换算为 Unix 秒，代码却按“自 1601 年起的秒”处理：要求 `smb2_mtime >= 11644473600` 才算可用，2026 年的 Unix 时间约为 1.78e9，永远不满足；换算公式也少加 1601→1970 的偏移。
- 影响：所有依赖修改时间的变更检测（TXT 冲突、恢复身份核对、阶段 2 计划的“移动前核对原文件”）都只剩大小/索引号/摘要；界面排序使用原始秒数，不受影响。
- 修复方向：可用条件改为 `smb2_mtime > 0 && nsec < 1e9`，ticks = `(smb2_mtime + 11644473600) * 10^7 + nsec / 100`；补 Host 测试覆盖 2026 年时间戳。

### N4 其他

| 编号 | 问题 | 等级 | 阶段 |
| --- | --- | --- | --- |
| N4-1 | 恢复只在应用冷启动时运行一次（`MpvApp.onCreate` → `SmbRecoveryService.start()`）；启动时 NAS 不可达则残留标记要等下次冷启动 | P3 | 3 |
| N4-2 | 真实格式样例（ZIP 原生分卷、RAR3/RAR5 多卷、中文文件名、取消场景）从未入库，CI 中 11 项为 `NOT_RUN` | P2（影响多卷中文密码解压的承诺） | 2：用脚本生成小样例并入库，CI 必跑 |
| N4-3 | PR 描述提到“覆盖在首次改名前中断时，原位旧文件可能被记为残留”，按当前 `recover_prepared_mapping` 读码未能复现 | 待核实 | 2 |

## 7. 结论

- 阶段 1：**需整改**。完成 B1、B2 后再提交审核；建议项可一并处理。
- 新发现的 N1–N3 不属于阶段 1 范围，已写入交付计划阶段 2（S2-0、S2-13、S2-14），排在最前面。
