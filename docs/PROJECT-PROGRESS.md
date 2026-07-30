# 项目进度事实源

**修订历史:**

- V101 (2026-07-30): 最终审查修正 `copy_connect` 超时日志仍打印固定 10 秒、未反映
  剩余清理预算的问题，并新增 RED→GREEN 回归。全量 87 个测试 XML / 589 tests /
  0 failure / 0 error / 0 skipped、WSL2 NDK r29 重建和通用 Debug APK 通过；APK
  SHA-256 为
  `14DF97DA8DD11AE36F4CCEEB898C1EE0464EB0CD7E2A675E8B926E4B5F0EC193`，Native
  SHA-256 为
  `AAC5722BD489FF1473B7C1806B0D261CD6EF17EF2B641C7002135986D4132D6B`，5556
  已安装包哈希一致。仅 `install -r`，最终 APK 启动后两条既有 SMB 根仍在，未清数据、
  未改 SMB 配置，5555 未触碰；可进入 R0-TIMELINE-PERF-4X，M10/M11 仍为 PASS-WARN。
- V100 (2026-07-30): 对 V99 的对抗审查将清理重连的总等待从最多 20 次各 10 秒
  收敛为全程 10 秒截止，避免断网时最坏约 200 秒的后台占用。全量 87 个测试 XML /
  589 tests / 0 failure / 0 error / 0 skipped、WSL2 NDK r29 重建和通用 Debug APK
  通过；APK SHA-256 为
  `EFC429463CBBB3902ECC0025D4FD84C5CC73CC9E71B9486C816B0A12BA22AE55`，Native
  SHA-256 为
  `2CD88A44D10F6C4B6345E5B5F2BFCA6E189414C39DB4F1BC29FF92F09A3797B0`，5556
  已安装包哈希一致。保留的两条 SMB 根配置未变；42.0 GB 覆盖传输在定向断网后
  显示 `CANCELED`，路由恢复、旧 2.0 MB 目标 SHA-256 不变及无 tmp/bak 均已复查。
  可进入 R0-TIMELINE-PERF-4X；M10/M11 仍为 PASS-WARN。
- V99 (2026-07-30): 当前 APK 在保留的 5556 SMB 双根配置上完成 M5/M6/M7 与超时
  回归。修复取消后 NAS 句柄释放延迟造成的 `.nasplayer.tmp` 误残留、网络恢复前
  清理重连只尝试一次、前台服务将当前冲突误判为 `RESIDUAL_CONFLICT`，以及从传输
  列表返回目录不刷新。全量 87 个测试 XML / 588 tests / 0 failure / 0 error / 0
  skipped、WSL2 NDK r29 和通用 Debug APK 重建通过；APK SHA-256 为
  `11A3D68FD2169D971C0B866B428AE1068E2E4E238E6F185C757695FB37E26648`，
  Native SHA-256 为
  `D25FFFE90BC61EFDFFBC56D2B60D8DF037AB41AE95DED98DC5CC6AEABDA6E14A`，与
  5556 已安装包一致。42.0 GB 主动取消、42.0 GB 覆盖中断回滚和 241.6 MB 预检
  超时均在 `v15_acceptance_1/M97_current_apk/` 隔离目录通过；旧 2.0 MB 目标
  SHA-256 不变，所有复查目录无 `.nasplayer.tmp` / `.nasplayer.bak.*`。仅使用
  `install -r`，未清数据或改 SMB 配置，5555 未触碰；可进入 R0-TIMELINE-PERF-4X，
  M10/M11 仍为 PASS-WARN。
- V98 (2026-07-30): 当前 APK 对真实 SMB 配置进行回归时发现并修复三项错误：
  Android ICU 不兼容的复制结果正则、复制建连/浏览预检无界等待、`smb_stat` 将
  超时硬编码为 `NOT_FOUND`。全量 87 个测试 XML / 584 tests / 0 failure / 0 error /
  0 skipped、WSL2 NDK r29 与通用 Debug APK 重建通过；APK SHA-256 为
  `AFC2ED15DE6948D62FF5EDD263130E98CD6FA58942905941A799AE0D09BFE84C`，
  Native SHA-256 为
  `7E78753BD6021353CEA68C42967B97D38AD8AF2ABA5A603D9EDC181DF508C78D`。
  5556 仅使用 `install -r` 覆盖安装，SMB 根配置保留；NAS 定向断网后约 11 秒
  显示 `TIMEOUT`，隔离 `timeout2` 目录为空且无 `.nasplayer.tmp` / `.bak`。
  传输中取消与覆盖失败回滚仍缺当前 APK 的安全大文件样本，不得进入下一切片或提交。
- V97 (2026-07-30): 第三轮对抗复审修复仍在未提交工作区：取消令牌贯通
  Manager/Repository/JNI/Native，取消不再丢失于 JNI 启动前窗口；目录取消保留
  已记录残留，传输列表即时展示终态错误与精确 tmp/bak 路径。全量 87 个测试 XML /
  578 tests / 0 failure / 0 error / 0 skipped、WSL2 NDK r29 和通用 Debug APK
  重建通过，APK SHA-256 为
  `7B827CF200FF7186DA6934D6D297A4A0095A71C4B7A6A5AE0C607C5A5CDA5617`，
  Native 与 APK 内嵌 Native SHA-256 均为
  `EC46396A788BE80937EE1326ADB844702E805EDA5BB7F2BAE26006E38F0315CF`。
  5556 重装、冷启动和主页视觉烟测通过，已安装包哈希一致；
  但应用数据已清除且无 SMB 凭证，当前 APK 的取消/断网/超时/覆盖及 tmp/bak
  残留真机矩阵仍为 Required，不得进入下一切片或提交为交付版本；5555 未触碰。
- V96 (2026-07-30): 完成 V1.5 关闭后的对抗复审与最小修复。关闭播放中
  headless 填槽旁路、SMB 根配置主线程 Native 调用、SHA-256 同大小并发变更、
  传输列表终态轮询、高倍速音轨切换策略刷新，以及 Native 取消/落位看门狗
  竞态、失效会话清理和重复根配置会话失效；恢复路径安全边界测试。WSL2
  NDK r29 重建通过；全量 86 个测试 XML / 562 tests / 0 failure / 0 error /
  0 skipped；通用 Debug APK SHA-256 为
  `551A4CFD9958C97E85A0555A1582F3F0BBFE31EB523AB9C15D6B1557FA43E393`，
  Native SHA-256 为
  `155A4F7B6AE690860239F46613C948A6B85359B1D39327E0DF07E4A552C0F453`。
  5556 重装、冷启动、主页与 SMB 配置 UI 烟测通过；重复根注入由 `changed=1`
  变为 `changed=0`，无 ANR。因应用数据清除后缺 SMB 凭证，本轮取消/断网
  临时文件残留矩阵仍为 Required；5555 未触碰，未执行 Git 提交或 push。
- V95 (2026-07-29): 完成 V1.5-ACCEPTANCE-2 最终总回归与独立终审。
  最终 APK 全量构建为 84 个测试 XML / 549 tests / 0 failure / 0 error /
  0 skipped，APK 与 5556 安装包 SHA-256 一致；5556 最终 APK 真实 4K
  快速进入/退出 20/20 轮通过，收尾为 HomeActivity，当前 logcat 无
  FATAL/SIGABRT/Fatal signal。M3-M9/M12 全部 PASS，V1.5-ACCEPTANCE-2
  标记 Closed；M10/M11 保持 PASS-WARN，R0-TIMELINE-PERF-4X 仍为独立
  Required。未执行 Git 提交或 push。
- V87-V94 (2026-07-29): 历史 V1.5-ACCEPTANCE-2 关闭 M4 65 层边界、M5/M7
  中断清理、M9 7.2 GB 4K 传输与 M12 UI 证据；M9 性能诊断保留 PASS-WARN，详细
  历史证据见“证据与审计”。

## 产品目标

在 Redroid x86_64 上提供播放器、SMB 文件管理和剪辑式固定中线时间线；重点是 4K SMB 播放稳定、时间线拖动实时预览和双指缩放流畅。

## 当前基线

| 项目 | 当前事实 |
| --- | --- |
| 根仓提交（当前开发基线） | HEAD=`f8a8154`；当前复审修复仍在未提交工作区，未 push。 |
| Android 源码位置 | `github/mpv-android/`，由根仓管理 |
| 旧时间线基线 | `github/mpv-android/.git.bak.nested` 中的 `76433a1`，其父链含 `b6b80cb` |
| 构建 | V101 未提交工作区；全量构建、NDK 重建和 5556 最终 APK 安装复验通过。详见 V101。 |
| 参考机 | `192.168.192.159:5555`，只读，不得改动 |
| 新机 | 5556；SMB 双根配置已保留，当前 APK 的覆盖中断回滚和 tmp/bak 复验已通过。 |
| UI 参考 | `docs/design/ui-prototype-v3.html` |

## 已确认完成但仍需保持回归

- mpv-android 作为播放器底座，SMB 访问和 4K 媒体播放路径已存在于当前源码。
- 时间线核心类、测试、`MPVActivity` 接线和 `player.xml` 均未在仓库迁移中丢失。
- 时间线 Scrub 当前使用 `absolute+exact`，并由 `MPV_EVENT_PLAYBACK_RESTART` 处理预览 in-flight 完成。
- 普通播放页面存在稀疏时间刻度，详情时间线为底部面板。

## 当前阻断项

| 编号 | 级别 | 事实 | 退出条件 |
| --- | --- | --- | --- |
| R0-1 | 代码修复完成，5556 已复测，待用户验收 | 4K 播放中不再启动 headless 缩略图预填；播放头和播放速度保持主路径更新，暂停后仍可补图。无音轨 2×以上临时切换 `display-vdrop`，≥2×启用解码丢帧，≥3×使用 `nonkey`。 | 用户复验 4K SMB 的 3×/4×实际推进、播放/暂停切换、时间线刷新和画面流畅度；保持播放中零 headless 抽帧。 |
| R0-TIMELINE-PERF-4X | Required | V84 在 5556 复测无音轨 4K：3×、4×分别按约 3×、4×推进；暂停 6 槽缩略图约 2.94 秒内返回，播放中无 headless 抽帧。 | 用户确认高倍速画面流畅、暂停/恢复时间线刷新和 Scrub 真实拖动；再补完整 NAS/UI 矩阵后关闭。 |
| R0-2 | **手感维度 Closed（用户验收）** | V23 曾验收 deltaSpan；计划改速度线性模型后重开；**2026-07-20 用户确认 5556 双指缩放可用**（含灵敏/死区补丁后）。 | 保持速度模型 + 自管 span 回归；生产热路径不得再依赖 deltaSpan。Task C logcat 证据仍可选补采。 |
| R0-3 | Closed | 生产代码已删除 `MainGrabThumbnailProvider`；`app/src/main` 无命中；classpath 回归测试通过。 | 保持回归：不得再引入 keyframes+grabThumbnail 时间线预览路径。 |
| R0-4 | Closed | 设计/计划已与代码对齐：Scrub 为 `absolute+exact`；拖动预览为 `DisabledPreviewProvider` + 主 Surface；仅暂停后的无头缩略图缓存使用 `absolute+keyframes`，不改变 Scrub 精确定位。 | 后续改 seek/Provider 时须同步修订历史；不得把 keyframe 缓存路径用于主 Surface Scrub。 |
| R0-5 | Closed（评估） | 浏览 A + 播放器壳 B + 设置/诊断 C 已齐；无新增 UI 屏债（V33 评估）。 | 保持 Token/主题回归；新屏另开切片。 |
| R0-THUMB-FILL | Partial | HEADLESS native 已编入且真实 4K SMB 抽帧可用；播放中预填已关闭以保护 4K 主播放，暂停后使用 384px 快速缩放和关键帧定位补图；退出竞态已修复。 | 补受控开关性能对照、播放负载与真实双指零 I/O。 |
| R0-6 | Low | `local.properties` 的 `sdk.dir` 无效，构建依赖环境变量。 | 在不提交机器私有路径的前提下补可复现构建说明。 |
| R0-7 | **Closed（用户确认轮换）** | 含密 `test_smb2*.c` 已删且从未入库；安全审查完成；用户确认密码已更换（含再次确认新 SMB 密码已更改）。libsmb2 `.gitignore` 已 commit=`de22679`（**未 push**）。 | 保持禁令：不得再提交含密测试文件；勿 push libsmb2 除非明确要求。 |

## 当前阶段与下一切片

当前根仓 HEAD=`f8a8154`；本轮代码、测试、Native 产物和文档仍在工作区，
尚未提交或 push。R0-7 与 V2 保持用户接受的 Closed；V1.5-ACCEPTANCE-2
已完成并 Closed。

**用户决策（2026-07-23）**：A 类验收不再追加，V2 可标 Closed（用户接受）。

**当前切片 `V1.5-ACCEPTANCE-2`：历史 M3/M4/M5/M6/M7/M8/M9/M12 已 Closed。
V99 已在当前 SMB 配置上复验主动取消、覆盖中断回滚和超时分类；V100 以最终
功能 APK 复验 42.0 GB 覆盖中断，V101 的日志精度修正已重建、测试、安装。旧目标
SHA-256 保持不变，隔离目录无
`.nasplayer.tmp` / `.nasplayer.bak.*`。当前复验通过，可进入下一切片；M10/M11
仍为 PASS-WARN。**

V1.6 已于 `333b353` Closed。V1.5-ACCEPTANCE-2 的历史 NAS/4K 矩阵保持
有效；本轮只重验修复相关的软件门禁、Native 构建、通用 APK 与 5556
启动/配置 UI，不以烟测替代旧矩阵，也未重做真实双指和 4K SMB 性能对照。
M10/M11 的 UI/历史证据限制与 R0-TIMELINE-PERF-4X 继续单独保留。

下一动作：

1. 进入 `R0-TIMELINE-PERF-4X`，完成受控性能对照、真实双指零 I/O、4K SMB
   高倍速与 Scrub 真机验收。
2. 保留 M10/M11 PASS-WARN 边界；当前工作区等待 Git 授权，默认不 push。

### 下一切片候选

| 候选 | 范围 | 用户感知 | 主工作流 |
| --- | --- | --- | --- |
| V1.7 播放历史增强 | 播放进度云端同步+多设备续播（PRD §V1.7） | 中（依赖 NAS 服务端配合） | feature-addition |
| HEADLESS 性能闭环 | 受控开关对照、播放负载、真实双指零 I/O | 中 | performance-optimization |
| 技术债 B | V54 SMB browse session 错误码；`activityIsForeground` 收敛 | 低（代码质量） | refactoring |

**当前推荐切片**：`R0-TIMELINE-PERF-4X` / HEADLESS 性能闭环。

## 证据与审计

- **V101 最终审查安装复验**：5556 仅使用 `install -r` 覆盖安装，APK/已安装包
  SHA-256 一致为
  `14df97da8dd11ae36f4cceeb898c1ee0464eb0cd7e2a675e8b926e4b5f0ec193`；应用启动后
  SMB 浏览页显示两条既有根。未执行卸载、清数据或配置写入，5555 未触碰。该修订仅
  使超时诊断使用实际剩余预算，不改变 V100 已验收的传输行为。
- **V100 最终 APK 覆盖中断复验**：5556 仅使用 `install -r` 覆盖安装，管理页仍保留两条
  `172.22.0.1:445/1` 根配置；未执行卸载、清数据或配置写入，5555 未触碰。最终
  APK/已安装包 SHA-256 一致为
  `efc429463cbbb3902ecc0025d4fd84c5cc73cc9e71b9486c816b0a12ba22ae55`。在
  `v15_acceptance_1/M97_current_apk/M97_overwrite/` 中，42.0 GB 覆盖传输约
  1.4 GB 后定向断网 12 秒，传输列表终态为“失败 / CANCELED”、无
  `RESIDUAL_CONFLICT`；路由规则已删除。返回目录自动刷新，仅保留原 2.0 MB
  目标，其 SHA-256 为
  `08e5a5dc54fd22623ccf6027cf09f7ff89fd6125325bb4407592034a97aec3d7`，未见
  `.nasplayer.tmp` 或 `.nasplayer.bak.*`。
- **V99 当前 APK SMB 闭环**：5556 仅使用 `install -r` 覆盖安装，管理页始终保留两条
  `172.22.0.1:445/1` 根配置；未执行卸载、清数据或配置写入，5555 未触碰。最终
  APK/已安装包 SHA-256 一致为
  `11a3d68fd2169d971c0b866b428ae1068e2e4e238e6f185c757695fb37e26648`。在
  `v15_acceptance_1/M97_current_apk/` 隔离目录中，42.0 GB 文件在运行态由 UI
  主动取消后显示“已取消”、目录为空且无 tmp/bak；同源对 2.0 MB 同名目标选择“覆盖”，
  在定向 NAS 路由中断并恢复后显示“失败 / CANCELED”，旧目标 SHA-256
  `08e5a5dc54fd22623ccf6027cf09f7ff89fd6125325bb4407592034a97aec3d7` 不变，
  无 tmp/bak；241.6 MB 预检超时显示“失败 / TIMEOUT / 0%”，`timeout3` 目录为空。
  临时路由规则均已删除。全量 Gradle 为 87 XML / 588 tests / 0 failure / 0 error /
  0 skipped，WSL2 NDK r29 成功；未提交或 push。
- **V98 当前 SMB 配置回归**：5556 使用覆盖安装 `install -r`，管理页保留两条
  `172.22.0.1:445/1` 根配置；未执行卸载、清数据或配置写入，5555 未触碰。当前
  APK 在 `v15_acceptance_1/M97_current_apk/timeout2/` 执行定向 NAS 路由中断，
  Native `smb_stat` 约 11 秒后失败，传输列表终态为“失败 / 详情：TIMEOUT / 0%”；
  断网规则已移除，目标目录回查为空，无 `.nasplayer.tmp` 或 `.bak`。该证据只覆盖
  超时分类和预检阶段空目标，不替代传输中取消或覆盖提交回滚；未提交或 push。
- **V97 第三轮复审修复（未提交）**：新增 per-copy token，取消调用在 Repository
  根查询/注入前到达 Native；Native 只在 `TRANSFER` 原子赢得取消时关闭 socket，
  `COMMIT` 保持原子落位。目录任务无参取消保留既有残留；屏㉕将 completed bak
  警告和 failed/canceled tmp 残留展示为可复制详情，刷新签名含状态、错误和路径。
  TDD 目标测试 130/130 通过；全量 Gradle 为 87 XML / 578 tests / 0 failure /
  0 error / 0 skipped，WSL2 NDK r29 `libplayer.so` 与 APK 内嵌哈希均为
  `ec46396a788be80937ee1326adb844702e805eda5bb7f2bae26006e38f0315cf`。
  5556 当前 APK 哈希与构建 APK 一致、Cold HomeActivity 737 ms、主页视觉无重叠、
  当前 logcat 无 FATAL；无凭证未执行真实 SMB 矩阵，故仍为 Required，未提交或 push。
- **V96 关闭后复审**：对当前工作区代码、测试、文档和 5556 UI 进行对抗审核，
  修复播放填槽、主线程 Native、SHA 并发变更、终态轮询、高倍速策略、复制
  取消/看门狗、失效会话临时清理和重复根配置会话失效，并恢复路径安全边界。
  两轮 RED→GREEN、WSL2 NDK r29 与全量 Gradle 均通过；最终为 86 XML /
  562 tests / 0 failure / 0 error / 0 skipped；APK SHA-256=
  `551A4CFD9958C97E85A0555A1582F3F0BBFE31EB523AB9C15D6B1557FA43E393`，
  Native SHA-256=`155A4F7B6AE690860239F46613C948A6B85359B1D39327E0DF07E4A552C0F453`。
  5556 因旧包签名不同而卸载测试包，应用数据已清除；当前 APK 冷启动、
  SMB 配置保存和只读浏览响应正常，同配置重复注入日志为 `changed=0`。
  无凭证连接失败，未执行取消/断网/超时后的真实 NAS 残留矩阵，因此 V96
  真机门禁与 R0-TIMELINE-PERF-4X 均保持 Required；5555 未连接或操作。
- **V90 V1.5-ACCEPTANCE-2 M9 基线边界**：在无播放器活动的 Browser 页面，241.6 MB `timeline_4k_smb_100s.mp4` 从 root 1 复制到 root 2 隔离目录 `M9BaselineFastInvalid`；Native `id=2` 从 `33491346` 到 `33491774`，仅 `0.428 s`，12 秒后截图/XML 无活动任务，故按计划判为无效基线。root 1 的 7.2 GB、01:41:01 4K 候选已在 5556 实际播放并记录连续时间推进；临时后台播放设为“总是（及视频）”后已恢复为“从不”，没有启动该候选的传输。M9 仍缺 3×非播放/3×真实播放同媒体对照、FPS/掉帧和 EOF 窗口，保持 Required；M3 SHA、M5 覆盖中断原子性同样 Required，V1.5 仍为 Required。未执行 Git 提交或 push。
- **V89 V1.5-ACCEPTANCE-2 M7 断网恢复**：5556 使用 42.0 GB root 1 源文件复制到 root 2 的隔离目录 `MDisconnectE`，在 545.0 MB / 114.3 MB/s 活动态后仅断开该设备 `eth0` 15 秒并恢复；脚本日志、截图和 XML 位于 `build_output/v15_acceptance_2_qa/M7/`。Native 记录无进度 10 秒看门狗、`copy failed err=7` 和 `copy end`；终态 12 秒无新 `copy start`，目标显示“无项目”，源仍显示 42.0 GB。全量 82 个测试文件 / 543 tests / 0 failure / 0 error / 0 skipped；APK SHA-256=`5D7750BC35D82E826D40B5055B2E33F5AF8BD7A0E6B779D56212AE91E3E9DA71` 与已安装 5556 一致，Native SHA-256=`CAA7788EBD9202E8D1F04C67A1AA2EB374BC5EAF9F61889EC36DEC58E2988426`。M7 由 Required 更新为 PASS；M3 SHA、M5 覆盖中断原子性和 M9 性能窗口仍 Required。未执行 Git 提交或 push。
- **V86 V1.5-ACCEPTANCE-2 取消/串行/配置补证**：最终 APK 通过 root 2 子路径输入、规范化和 Native 接线，5556 冷启动日志确认 `rootId=2 path='' full='v15_acceptance_1/rootB'`，root 1 仍为空子路径。M6 证据目录新增真实 UI 队列、文件运行取消和目录运行取消：`m6_two_submission_candidate.png`、`m6_cancel_i_running.png`、`m6_directory_cancel_dir_running.png` 及取消后目标 XML；Native `id=8` 和 `id=10` 以 `err=12` 结束，源保留，隔离目标回查为空。M8 使用 `id=6/7/10` 的 start/end 单调 uptime 证据通过。M9 新增 3 个活动路径 4K 传输长样本，仍因缺少非播放基线和 FPS/掉帧窗口保持 Required。M12 新增活动态截图但缺同态 XML 和颜色/裁切/重叠视觉复核；M3 SHA、M4 65 层、M5/M7 仍为 Required。全量 81 个测试文件 / 538 tests / 0 failure / 0 error / 0 skipped；APK SHA-256=`760C319DC93077247ED78A4BB071A225DEE9D5F11398495B8101527A91EA3374`，Native SHA-256=`A087D7AD9EB3E62F9992840CADF53D3CE1C10A4E392858BEE10C8F1E5E72FBEA`。未执行 Git 提交或 push。
- **V85 V1.5-ACCEPTANCE-2 首轮真机证据**：证据目录 `build_output/v15_acceptance_2_qa/`。M3 通过 241.6 MB 跨根 COPY/MOVE 的真实 UI 与 Native `copy OK`，源保留/移动后源消失均已观察，但应用链没有 SHA-256 通道；M4 通过目录递归、空目录和冲突跳过，65 层边界未执行；M6 独立复制任务 `id=4/5/6` 均完成，因同 share 传输约 0.28–1.26 秒未捕获活动态取消；M8 以 `start/end` 时间证明串行；M12 屏⑥/㉚取得最终 APK 的截图/XML，屏㉕只取得终态。M5/M7 因无安全隔离断链手段未执行；M9 因没有每次不少于 10 秒的同源同目标速度窗口未执行。root 2 配置子路径为空，本轮只写入 `/v15_acceptance_1/rootB/` 隔离范围；V1.5 保持 Required。
- **V84 4K 高倍速与暂停时间线复测**：无音轨 2×以上使用 `display-vdrop`，≥2×按速度使用解码丢帧（≥3×使用 `nonkey`），播放路径保持 PLAY-ZERO；无头缩略图缓存使用 384px 快速缩放和 `absolute+keyframes`，主播放器 Scrub 继续使用 `absolute+exact`。5556 当前 4K HEVC 媒体实测 3×、4×推进约为目标倍速，暂停 6 槽约 2.94 秒内全部返回；临时测量探针已移除。全量 80 个测试文件 / 536 tests / 0 failure / 0 error / 0 skipped；Debug APK SHA-256=`0861537F0D8879F260A69B25EEA6F6E5F810E255EFD0519C8E1F009C2F607879`，Native SHA-256=`A087D7AD9EB3E62F9992840CADF53D3CE1C10A4E392858BEE10C8F1E5E72FBEA`，APK 内嵌 Native 哈希一致。视觉流畅度、Scrub 真实拖动及完整 NAS/UI 破坏性矩阵仍需验收。
- **V83 4K 高倍速丢帧补强**：`TimelineController` 播放路径保持 PLAY-ZERO；无音轨 2×以上使用 `display-vdrop`，≥2×启用 `decoder+vo` 丢帧，降速恢复 `vo`；新增 2 个策略单测。全量 80 suites / 529 tests；Debug APK SHA-256=`31A2555EC1607ED0F37057EC65F589E0D6549DA4116CA02F3687C44B8C752CA9`，Native SHA-256=`A06AB5CDCE8D1EBE747DD6B4F6661CFB9FF496D04E39545A01BE250329A7ED51`。最新 APK 已安装至 5556，但高倍速采集期间设备离线，未将 V83 真机行为记为 PASS；此前 V82 4K 4×长窗约 00:10→00:33，真实 4×仍需复验。
- **V82 4K 播放与安全回归修复**：`TimelineController` 播放路径保持 PLAY-ZERO；无音轨 2×以上高倍速在主播放器临时使用 `display-vdrop`，恢复 1×或有音轨时回到用户配置；新增策略单测。SMB Native 日志不再输出用户名、密码或认证元数据。全量 80 suites / 527 tests；Debug APK SHA-256=`D4CB685B3B8DD1D2E7E31C36071DEE914332164A63DD8DCE1882C02632E3283E`，Native SHA-256=`A06AB5CDCE8D1EBE747DD6B4F6661CFB9FF496D04E39545A01BE250329A7ED51`，APK 内嵌 Native 哈希一致。5556 4K SMB 真机：3×约 10 秒由 00:09 推进至 00:34；4×约 2 秒由 01:22 推进至 01:38 并随后正常结束；播放中无 headless 抽帧，暂停后仍可 cache-fill，恢复 1×属性写入成功。root 2 当前可访问测试媒体但配置子路径为空，未据此关闭 V1.5。
- **V81 4K 播放时间线回归修复**：`TimelineController` 播放路径保持 PLAY-ZERO；新增 `TimelinePlayingLookaheadFillTest` 的 1×/4× headless cache-fill 禁止回归。全量 79 suites / 522 tests；Debug APK 构建并安装 5556。4K SMB 真机日志确认 `vaapi-copy`；播放中无 `TimelinePerf cacheFill enqueue`、`HeadlessThumb`、`thumbSeekAndGrab` 和 `p010le -> bgra` 抽帧日志；暂停后 cache-fill 逐步写入缩略图。当前 root 2 可访问测试媒体，但配置子路径为空，未据此关闭 V1.5。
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
