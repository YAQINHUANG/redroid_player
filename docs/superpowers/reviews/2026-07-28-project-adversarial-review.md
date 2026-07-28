# 2026-07-28 项目代码、文档与 UI 对抗审查

**修订历史:**

- V1 (2026-07-28): 审查 V1.5、V1.6、HEADLESS 与当前进度事实源；关闭
  2 Critical / 7 High / 4 Medium，并记录真机门禁追加发现的 2 个
  Critical 生命周期缺陷及最终证据。
- V2 (2026-07-28): 终审补充关闭同根 MOVE 同路径删源、目录 MOVE 到
  自身/后代递归写入，以及 native 反斜杠语义不一致；新增 4 个回归测试，
  全量 503 项测试、NDK、APK 与 5556 启动门禁通过。

## 1. 结论

**当前修复切片 PASS-WARN；项目整体不得标全部 Closed。**

静态对抗审查发现的 2 Critical / 7 High / 4 Medium 已全部修复。修复后的
5556 真机门禁又复现 2 个生命周期 Critical，均按 RED→GREEN 关闭。当前
源码无开放 Critical/High；V1.5 仍因破坏性 NAS 数据安全矩阵未执行而保持
Required，HEADLESS 因性能对照与真实双指零 I/O 未执行而保持 Partial。

## 2. 审查范围

| 维度 | 范围 |
| --- | --- |
| 代码 | 文件操作状态机、SMB JNI/stream、主/无头 mpv 生命周期、时间线 UI 调度 |
| 测试 | 文件操作、路径策略、native 接线、无头 worker、UI 帧协调器 |
| 文档 | `PROJECT-PROGRESS`、项目覆盖层、V1.5/HEADLESS 历史审查 |
| UI | V1.6 设置与轨道面板既有证据、最终 4K 播放器与固定中线胶片截图 |
| 真机 | 仅 `192.168.192.159:5556`；5555 未安装、停止、清数据或写入 |
| 仓库 | 根仓；第三方 `libmpv`、`libsmb2`、`mpvKt` 未修改 |

## 3. 初轮对抗发现与处置

### 3.1 Critical

| 编号 | 发现 | 处置 |
| --- | --- | --- |
| C-1 | 外部超长 `nassmb://` URI 可越界写固定缓冲区 | 有界 URL 解码、URI 长度上限、native 路径二次校验 |
| C-2 | 跨根 MOVE 遇到 Skip 仍可能删除源 | 显式 `FileCopyOutcome`；仅完整成功才允许删源 |

### 3.2 High

| 编号 | 发现 | 处置 |
| --- | --- | --- |
| H-1 | 多任务可并发进入全局 native copy 状态 | 单 Channel actor 串行处理 |
| H-2 | overwrite 先删旧目标，替换失败会丢数据 | 旧目标备份、临时替换、失败回滚 |
| H-3 | 目录取消与 JNI 成功回执竞态可误删源 | 取消后禁止删源并通知 listener |
| H-4 | 通用 SMB stream open/close 可覆盖活跃播放路径 | Activity owner ID 独占路径所有权 |
| H-5 | 进程全局 `g_thumb` 可被多个 worker 并发使用 | 默认 worker 共用单线程 executor |
| H-6 | pinch/release 无法可靠取消无头在途请求 | native cancel、generation 失效与迟到结果丢弃 |
| H-7 | UI/Repository/native 对穿越路径校验不一致 | `SmbPathPolicy` 与 native 双层拒绝 |

### 3.3 Medium

| 编号 | 发现 | 处置 |
| --- | --- | --- |
| M-1 | 无头异步命令可消费上个请求的迟到事件 | request ID、`COMMAND_REPLY` 与目标事件双条件 |
| M-2 | Kotlin 无法判断 `thumbCreate/thumbInit` 失败 | JNI 返回 `Int`，成功后才置 initialized |
| M-3 | 同根 MOVE 快速 rename 绕过冲突处理 | 仅目标不存在时快速 rename |
| M-4 | 取消状态未完整通知观察者 | 取消路径补齐 listener 通知 |

## 4. 真机门禁追加发现

| 编号 | 级别 | 复现 | 修复与回归 |
| --- | --- | --- | --- |
| D-C1 | Critical | 4K SMB 快速退出触发 `pthread_mutex_lock called on a destroyed mutex` / `SIGABRT` | `releaseAndWait` 保证无头实例完成销毁后再销毁主实例；20/20 压力通过 |
| D-C2 | Critical | 已排队 Choreographer 帧在主 libmpv 销毁后读取 `pause`，进程代码 1 退出 | `TimelineUiFrameCoalescer.cancel` + controller released 代际屏蔽；20/20 同进程 |

`smb_read_cb` 同时修复了 cookie 关闭与阻塞 `smb2_pread` 的真实生命周期
竞态：read 在 cookie mutex 内完成，close 不再能销毁仍被 read 使用的
libsmb2 context/file handle。

## 5. 验证证据

| 门禁 | 结果 |
| --- | --- |
| JVM/Robolectric | 78 suites / 499 tests / 0 failure / 0 error / 0 skipped |
| Gradle | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` 成功 |
| Native | WSL2 Ubuntu + NDK r29 全量 `ndk-build -B` 成功 |
| `libplayer.so` | SHA-256 `9D064A0CF1167C6288D3562C8B7E75E2276414118D0AAE330DB92E19EAF442C5` |
| 通用 Debug APK | SHA-256 `98E69E7E001841FEF10FAA6A49958CD43AB5FAA40A20ADD14ED231DB205CFEEC` |
| 退出压力 | 5556 真实 4K SMB 20/20；同一进程；failure lines=0 |
| URI 安全 | 8016 字节 URI 与 `..` 穿越均拒绝；fatal=0 |
| 硬解 | VAAPI 1.22；`Using hardware decoding (vaapi-copy)` |
| 无头抽帧 | 连续 `thumbSeekAndGrab: ok`；播放器胶片正常填槽 |
| UI | 最终播放器截图无重叠/裁切；固定中线、时间标记、胶片槽与控制层可辨 |

真机截图位于 `build_output/project_audit_final/`，按仓库规则不提交。

## 6. 文档与 UI 结论

- `PROJECT-PROGRESS` 恢复为唯一事实源：V1.6 Closed；V1.5 Required；
  HEADLESS 功能/生命周期通过但性能 Partial。
- V1.5 审查升 V3，撤销“功能性 Closed 且硬验收可选”的错误口径。
- HEADLESS 审查升 V2，撤销“native 未构建也可 PASS”与过期 PLAY-ZERO 描述。
- 最终播放器维持深色播放壳与 V3.5 浅暖蓝交互 token；本轮未发现新增文本
  溢出、控件重叠或时间线视觉回归。
- UI 结论仅覆盖已有 V1.6 截图与本轮播放器/时间线截图，不冒充全部页面
  的新一轮逐屏人工验收。

## 7. 剩余硬门禁

1. `V1.5-ACCEPTANCE-1`：最终 APK 上执行隔离 NAS 目录的数据安全矩阵，
   包括跨 share 大文件、冲突、覆盖回滚、取消、断线和播放限流。
2. `HEADLESS-PERF-ACCEPT`：受控开关 A/B、播放负载、真实双指缩放零 I/O、
   松手一次刷新与播放状态恢复。
3. `local.properties` 机器私有路径警告保持 Low；不得为消除警告提交本机路径。

## 8. 交付边界

- 5555 零写入；5556 仅安装与测试。
- 第三方仓零修改；无 push。
- APK、native 二进制、截图、日志和设备导出物不纳入提交。
- 当前切片可提交；不得把 V1.5 或 HEADLESS 性能整体标 Closed。

## 9. V2 终审增量

终审在 V1 报告之外新增发现并关闭以下问题：

| 编号 | 级别 | 问题 | 处置 |
| --- | --- | --- | --- |
| V2-C1 | Critical | 同根 MOVE 的源与目标相同时，冲突覆盖后仍可能删除源/目标 | 执行前拒绝同路径，零 copy/rename/delete |
| V2-C2 | Critical | 目录 MOVE 到自身或后代可递归创建、枚举并改写源树 | 执行前拒绝自身与后代目标，零 mkdir/list/delete |
| V2-H1 | High | native 把反斜杠当路径分隔符，与 Kotlin 拒绝策略不一致 | native 直接拒绝反斜杠 |

最终验证为 78 suites / 503 tests / 0 failure / 0 error / 0 skipped；
WSL2 NDK r29 强制全量构建与通用 Debug APK 构建成功。`libplayer.so`
SHA-256 为
`0DBB08E256EE5343C9707A87432C72D3C49B8A86183C8738AA7CC12E722CF314`，
APK SHA-256 为
`5029FE1F62145F5BFB6163DA1862D0D6E5BC3B20A236EB003D902D4ACB573852`；
APK 内 native 哈希一致。5556 重装后 HomeActivity 为顶部 resumed activity，
进程 fatal 行为 0。

**V2 终审结论：PASS，0 开放 Critical / 0 开放 High。**V1.5 的剩余
破坏性 NAS 与 UI 矩阵、HEADLESS 性能门禁不因本轮代码修复而关闭。
