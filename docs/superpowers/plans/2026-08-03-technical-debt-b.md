# 技术债 B：SMB 浏览错误码与前台 UI 门收敛实施计划

<!-- 计划保留长命令和证据哈希，按文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V6 (2026-08-04): 用户在 5556 人工反馈属性 stat、浏览器异步书签、播放页异步收藏和真实长按均正常；PiP/多窗口没有可用入口或不纳入本阶段需求，用户明确不作为阻断，保持 `NOT_RUN`/Deferred，不宣称 PASS。无安全可丢弃文件时删除保持 `NOT_RUN_EXTERNAL`；RELEASE-DEVICE-QA-1 允许进入下一阶段。
- V5 (2026-08-04): 发现并关闭发布工件一致性门禁：强制 WSL2 NDK r29 重建后的 Native SHA 与旧 APK 不一致，随后替换忽略目录产物、重跑 Gradle 并以新 APK `install -r` 到 5556。最终 Native/APK 内嵌 SHA 一致，Gradle 110 XML/779 tests 全绿；新 PID 4K/VAAPI、前后台和历史续播通过，人工 stat/收藏/长按/PiP/多窗口及外部删除边界不变。
- V4 (2026-08-04): 5556 恢复后以 `install -r` 完成安装前后 firstInstallTime、172/172b 保留、真实 SMB list/enter/back/快速切换、4K/VAAPI、前后台同进程恢复和历史续播的 ADB 验收；ADB pinned 任务未产生 `onPiPModeChanged(true)`。属性 stat、异步收藏、人工长按和人工 PiP/多窗口保留为未执行人工证据，删除无安全测试文件保持 `NOT_RUN_EXTERNAL`，阶段维持 `PASS-WARN`。
- V3 (2026-08-03): 同步最终实现与交付边界：V131 已提交为 `d6d2e3f`；SMB stat/rename/mkdir/unlink/rmdir 使用调用栈状态的 raw compound PDU，关闭高层复合包装在超时/链首失败时的所有权风险；真机只做配置保留、list/stat/播放和生命周期增量验证，不重复既有文件操作故障矩阵；本轮已获本地 commit 授权但不 push。
- V2 (2026-08-03): 根据独立审查补充 list/stat 单次 JNI 错误返回、回收站失败后重建浏览会话和动画结束门控，修正原设计中的全局错误串码与残留 NT 状态风险。
- V1 (2026-08-03): 建立技术债 B 的实施范围、设计、测试门禁和交付边界。

## 目标

完成下一切片的两项独立修复，并保留 V1.7-A 播放历史、删除恢复、时间线手势和后台播放语义：

1. 将 SMB 浏览会话从 libsmb2 返回值和稳定 NT 状态映射到统一 `SmbErrorCode`，贯通 Native、JNI、`SmbNative`、`SmbRepository` 和浏览器提示。
2. 将 `MPVActivity` 的前台 UI 判断收敛到可测试的状态门，区分 UI 更新、播放器/历史/MediaSession 状态、手势和后台播放。

## 范围与约束

- 仅修改当前仓 `E:\Qin\ai\redroid_player`；不修改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`。
- V131 已独立提交为 `d6d2e3f`；技术债 B 只包含本切片源码、测试和正式文档，不回滚或覆盖既有提交。
- 不清除、删除或重建 SMB 配置；真机只允许使用 `192.168.192.159:5556`，安装仅 `install -r`。
- 错误判断只使用 libsmb2 的返回值、`smb2_get_nterror` 和稳定 errno；`smb2_get_error` 只用于展示/日志，不用于分类。
- 行为改动按 RED→GREEN→REFACTOR；每个小步先跑针对性测试，再跑完整单测/构建。

## 设计

### A. SMB 浏览错误映射

新增无 Android 依赖的纯 C++ 映射单元，接收 `rc` 与 `smb2_get_nterror()` 的快照，并按以下优先级返回稳定码：

| 输入类别 | 稳定码 |
| --- | --- |
| 登录失败、错误密码等认证 NT 状态 | `AUTH_FAILED` |
| 访问拒绝、网络共享访问拒绝 | `PERMISSION_DENIED` |
| 文件/目录不存在 NT 状态或 `ENOENT` | `NOT_FOUND` |
| 超时 NT 状态或 `ETIMEDOUT` | `TIMEOUT` |
| 拒绝、重置、断开、不可达、主机不可达等网络状态/errno | `NETWORK` |
| 无法归类的 SMB NT 状态 | `PROTOCOL` |
| 内存不足或 Native 内部资源失败 | `UNKNOWN` |

`EEXIST`、`ENOTEMPTY`、取消等既有文件操作码保持不变。连接建立、目录打开、目录读取、属性查询及其他浏览会话操作统一调用该映射。连接或操作报告网络类错误时，在持有 session 锁期间销毁旧 context、清空指针并置 `connected=false`，确保下一次刷新重新连接；所有失败路径释放目录句柄、session 锁和临时 context。

stat 与写操作不再使用 libsmb2 高层复合包装，而是按上游 raw API 组装 CREATE→QUERY/SET→CLOSE 或 CREATE→CLOSE。回调状态位于调用栈，普通链首/链中错误等待最终 CLOSE；超时或 service 失败先销毁 context 再离开栈，从而不依赖链尾才能释放的高层堆状态。list/stat 的稳定错误码通过同一次 JNI 返回 `{"errorCode":N}`，错误文本只用于显示和日志。

Kotlin 侧继续消费 `"CODE:消息"`，增加对 list/stat 的端到端错误码断言，并在浏览器层确认 `AUTH_FAILED`、`PERMISSION_DENIED`、`TIMEOUT`、`NETWORK`、`NOT_FOUND`、`PROTOCOL`、`UNKNOWN` 使用对应提示。

### B. `activityIsForeground` 收敛

新增纯 Kotlin `ActivityUiGate`，状态只有 `FOREGROUND`、`BACKGROUND`、`DESTROYED`，并提供：

- 生命周期状态转换；
- 前台 UI/手势允许性查询；
- 带代次的 UI token：投递时捕获，执行时再次校验，后台或销毁后使迟到 Runnable 失效。

`MPVActivity` 只通过 `ActivityUiGate` 和 `postActivityUi` 投递前台 UI 工作；移除事件 UI 私有方法和手势入口对原始字段的直接读取。播放器属性更新、历史 checkpoint、MediaSession、删除状态机和后台恢复仍在 UI 门之外执行。`onPause` 的时序保持为先完成后台播放/媒体状态处理，再关闭前台 UI 门；`onResume` 先恢复门状态，再由最新播放器状态刷新 UI；`onDestroy` 关闭门并清空队列。

所有会触摸 binding、控件、Toast 或时间线 UI 的异步 Runnable 均使用同一门；仅更新播放器/历史/删除状态而不触摸 UI 的工作不被门阻断。长按倍速回调通过手势门，后台/销毁后不能访问 player 或释放错误的锁。

## 执行步骤与 RED→GREEN 门

### 1. 基线和计划复核

- 复核 `git status --short`、`git diff --stat`、`git diff --check` 和 V131 提交 `d6d2e3f`；技术债 B 在独立工作树增量上实施。
- 执行 CodeGraph 状态检查与 `codegraph.cmd sync`，记录当前调用图。
- 在 `github/mpv-android` 执行：

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
  ```

- 最终记录 107 个 XML、755 个测试、0 failure/error/skipped；若命令超时，在取得最终退出码前不下结论。

### 2. SMB：RED→GREEN→REFACTOR

1. RED：先增加纯映射测试，覆盖 rc/NT 状态全部分类、NT 状态优先于 errno、未知协议和内存失败。
2. GREEN：新增映射单元并接入 `smb_stream.cpp`；统一连接/目录/属性/其他浏览操作的返回码；补齐网络失败后的 session 失效和所有资源释放。
3. RED：增加 Native wiring 测试，固定 `smb2_get_nterror`、网络失败清理、`connected=false`、目录读取失败处理和非固定协议码；增加 Repository list/stat 端到端假 Native 测试。
4. GREEN：补齐 JNI/`SmbNative`/Repository/浏览器提示接线；不解析英文错误文本。
5. 针对性 Gradle 单测、纯 C++ `-Wall -Wextra -Werror` 测试、再跑全量单测。

### 3. 前台 UI：RED→GREEN→REFACTOR

1. RED：先增加 `ActivityUiGateTest`，覆盖前台、暂停/后台、恢复、销毁、迟到 token、手势门。
2. RED：增加 `MPVActivity` wiring 测试，固定无原始 `activityIsForeground` 业务读取、队列执行时复核 token、长按入口受门保护、history/MediaSession 非 UI 路径仍在门外。
3. GREEN：接入 `ActivityUiGate`、生命周期转换、统一 `postActivityUi`；收敛事件 UI、删除 UI、历史恢复 UI、手势 UI 的投递。
4. REFACTOR：仅在行为测试通过后消除重复门代码，复核 `onPause`、`onResume`、`onDestroy`、后台 MediaSession/history、时间线/删除状态机未改变。
5. 针对性 Gradle 单测，再跑全量单测和 APK 构建。

### 4. 独立审查、文档和门禁

- 以当前源代码和新鲜输出独立审查锁顺序、session/context/dir 生命周期、队列竞态、生命周期语义、凭据日志、路径安全、性能和文档一致性。
- 同步 `docs/PROJECT-PROGRESS.md` 和正式对抗审查报告；文档标题后维护修订历史，最多保留 10 条。
- 源码改动后再次 `codegraph.cmd sync`；执行 Markdown lint、`git diff --check` 和凭据/私有地址扫描。
- 使用 WSL2 Ubuntu + NDK r29 强制重建 Native；临时 `libplayer.so` 只放忽略目录用于 APK/5556，不提交二进制、APK、build 或设备导出物。
- 5556 只用既有 `172/172b` 配置验证安装前后根目录保留、真实 list/stat、4K SMB 播放、VAAPI 和前后台同进程恢复；不清数据、不重建配置、不执行写操作，也不重复既有取消/断网/超时/覆盖及 tmp/bak 残留矩阵。用户已人工反馈属性 stat、异步收藏和真实长按正常；PiP/多窗口按用户决策不纳入本阶段门禁，保持 `NOT_RUN`/Deferred，ADB/UI 证据不冒充人工触控。
- 用户已授权本轮本地 stage 与 commit；提交前按 allowlist 审核，禁止 push。

## 交付判定

只有在代码、测试、构建、独立审查和本阶段 Required 真机门禁均有证据时才可判定交付；用户明确移出本阶段的 PiP/多窗口保持 `NOT_RUN`/Deferred，不反向写作 PASS，也不阻塞下一阶段。无安全可丢弃文件时删除保持 `NOT_RUN_EXTERNAL`，并列出未完成边界。
