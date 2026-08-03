# 技术债 B 独立对抗审查

<!-- 审查保留哈希与长证据行，按文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V2 (2026-08-03): 按最终源码重做独立审查，完整记录初始 5 High / 4 Medium、raw compound PDU 所有权与异步收藏生命周期修复、755 项全量回归、WSL Native、最终 APK 与 5556 配置保留/list/stat/4K 播放/生命周期证据，并纠正旧报告的测试数量、哈希、设备和 Git 状态。
- V1 (2026-08-03): 对技术债 B 的 SMB browse session 错误码和 Activity 前台 UI 门实现进行初步审查，记录修复项、验证证据和剩余门禁。

## 结论

初始审查的 5 项 High 与 4 项 Medium 均已修复，最终源码未发现未解决的 Critical、High 或 Required 代码阻断。定向与全量测试、纯 C++、WSL2 NDK r29、通用 APK 和 5556 当前增量真机链路全部通过，可进入下一阶段。

阶段结论为 `PASS-WARN`：本轮未写入 NAS，故 raw rename/mkdir/unlink/rmdir 只由源码对照、接线测试和 Native 构建覆盖；未执行真实网络故障注入或长按物理触控。既有取消、断网、超时、覆盖及 tmp/bak 残留矩阵已有历史验收，本轮未重复，也未以旧日志冒充当前变更证据。

## 审查范围

- SMB browse session 的 rc、errno、NT 状态、raw compound PDU、Native/JNI/Repository 和浏览器提示链路。
- `MPVActivity` 的 UI/命令 token、删除状态机、历史切换、PiP/多窗口、长按手势和销毁顺序。
- session/context/PDU/目录句柄生命周期、锁顺序、根路径安全、动态 JSON、Unicode、凭据日志和第三方仓边界。
- 当前正式计划、进度事实源、5556 最终通用包与既有 SMB 配置保留。

未修改或提交 `github/libmpv`、`github/libsmb2`、`github/mpvKt`。

## 对抗发现与处置

| 编号 | 级别 | 初始发现 | 最终处置 |
| --- | --- | --- | --- |
| H-1 | High | `onResume` 在删除会话仍进行时恢复时间线 URI，可能重新触发播放器/缩略图工作。 | 恢复分支先处理删除状态；`deleteBusy` 时隐藏删除入口且不恢复时间线 URI，删除成功在后台时延迟到前台导航。 |
| H-2 | High | 已排队 `MpvCommandGate` 命令可能在 `player.destroy()` 后执行。 | 新增销毁代次 `CommandToken`，队列执行时复核；`onDestroy` 先使 token 失效、释放时间线，再以串行屏障排空命令后销毁播放器。 |
| H-3 | High | 删除对话框、Toast、迟到导航和动画回调未统一复核前台状态。 | `ActivityUiGate` + `postActivityUi` 统一执行时校验；Toast、删除成功导航、删除恢复 UI、动画结束与事件 UI 均受门控。 |
| H-4 | High | SMB 错误分类依赖易变英文 `smb2_get_error()` 文本。 | 新增纯 C++ rc/errno/NT 状态映射；错误文本只用于显示/日志，list/stat 在同一次 JNI 调用内返回稳定 `errorCode`。 |
| H-5 | High | 空串或 `/` 可进入 SMB 删除、重命名、mkdir、回收站和复制目标。 | Kotlin `isSafeMutationPath` 与 Native `validate_mutation_path` 双层拒绝共享根；所有写入口和对应测试均覆盖。 |
| M-1 | Medium | libsmb2 高层复合 stat/rename/unlink/rmdir/mkdir 在超时或链首失败时依赖链尾释放堆状态，存在泄漏风险。 | 替换为应用侧 raw CREATE→QUERY/SET→CLOSE 或 CREATE→CLOSE；回调状态位于调用栈，普通错误等待最终 CLOSE，超时/service 失败销毁 context 后离栈。 |
| M-2 | Medium | history flush 完成后只校验切换 token，可能把旧媒体 continuation 应用到新媒体。 | continuation 执行前同时复核 token、generation、URI、checkpoint 当前性和删除状态；销毁时递增切换 token。 |
| M-3 | Medium | PiP/多窗口早退路径未清理长按调度、倍速和 VIDEO 手势锁。 | 两条暂停路径统一执行 `finishLongPressSpeed`、关闭 UI/手势门并移除回调；额外回归覆盖 500 ms 激活前退后台仍释放 VIDEO 锁。 |
| M-4 | Medium | 目录 JSON 固定 512 字节且 JNI `NewStringUTF` 对长转义名称和补充平面 Unicode 不安全。 | 改为动态 `std::string` JSON、标准 UTF-8→UTF-16 转换和 `NewString`；纯 C++ 测试覆盖大于 512 字节、emoji、非法 UTF-8。 |

最终复核另确认：本地 `-ENOMEM/-EINVAL` 构造失败不会沿用旧 NT 状态；raw 回调为错误设置可展示文本；长按尚未激活时退后台也会释放 VIDEO 锁。

## 代码核验

- 错误映射的优先级为 NT 状态高于 errno；认证、权限、不存在、已存在、非空、超时、网络、取消、协议和内部错误均有断言。
- list/stat 不再依赖二次读取全局 last-error；Repository 对旧 Native/fake 保留兼容回退，并把未知错误码归一为 `UNKNOWN`。
- raw compound 构造与 libsmb2 上游 CREATE/QUERY/SET/CLOSE 模式一致；失败清理不修改第三方仓。
- 保持 roots → sessions → session 锁顺序；网络/超时销毁损坏 context，其他业务错误保留可复用会话。
- 写入口在 Repository 与 Native 双层拒绝空串、纯斜杠、`.`、`..`、反斜杠、NUL 和超长路径。
- Activity UI token 在 pause/resume 代次变化后失效；命令 token 允许后台播放但在 destroy 后永久失效。
- 删除恢复、历史 continuation、时间线 URI、Toast、Dialog、Animator 和导航均在执行点复核当前状态。
- 应用源码无 `smb2_stat_async`、`smb2_rename_async`、`smb2_unlink_async`、`smb2_rmdir_async`、`smb2_mkdir_async`、英文错误字符串分类或 `activityIsForeground` 业务读取。

## 新鲜验证证据

- 定向 Gradle：7 个测试结果文件 / 113 tests / 0 failure / 0 error / 0 skipped；32 个任务全部执行，构建成功。
- 终审新增异步收藏生命周期回归：RED 为 14 tests / 1 failure，最小修复后 GREEN 为 14/14；32 个任务全部执行。
- 最终全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks`：107 个测试结果文件 / 755 tests / 0 failure / 0 error / 0 skipped；48 个任务全部执行，3 分 14 秒构建成功。
- 纯 C++：`smb_error_mapping_test` 与 `smb_text_codec_test` 均以 `-std=c++11 -Wall -Wextra -Werror` 编译并运行，2/2 通过。
- WSL2 Ubuntu + NDK r29 强制重建 x86_64 成功；Native `libplayer.so` SHA-256 为 `1cd5944263695a6fd6b085bbf3a603657f5ac8d7fe9662d0cfab9481f3ec6220`。
- 通用 APK 大小 44137681 bytes，SHA-256 为 `ea601084d23e606c275f001ea7da6bbd00fe225d609e7fb52f33f870245c85fd`；APK 内嵌 `lib/x86_64/libplayer.so` 与 Native 重建产物哈希一致。
- `git diff --check` 通过；`github/libmpv`、`github/libsmb2`、`github/mpvKt` 工作区均为 clean。

## 5556 增量真机证据

- 最终通用 APK 只对 `192.168.192.159:5556` 执行 `install -r`；包版本为 `versionCode=8046`、`versionName=2026-04-25-release`，`firstInstallTime=2026-07-30 08:37:54` 保持不变，证明未卸载重装。
- 本地 APK 与设备 `base.apk` SHA-256 同为 `ea601084d23e606c275f001ea7da6bbd00fe225d609e7fb52f33f870245c85fd`。
- 覆盖安装前后应用 UI 均显示既有 SMB 根 `172`、`172b`，数量均为 2；设备拒绝 `run-as` 私有配置读取，未提权、改权限、清数据或重建配置。
- `172` 根实际列出 8 项；属性入口通过新 raw stat 读取 `timeline_4k_smb_100s.mp4` 的 241.6 MB、修改时间和路径。
- 同一 4K SMB 文件实际打开 253294414 bytes；日志出现 `browse session connected`、`list_dir OK`、`Initialized VAAPI: version 1.22` 和 `Using hardware decoding (vaapi-copy)`。
- 播放页 Home→恢复前后应用进程保持为同一 PID，恢复后仍为 `MPVActivity`；按应用 PID 过滤为 0 个崩溃/ANR/命令排空警告命中。
- 所有验收目标操作均限定在 5556；只读参考机 5555 未安装、停止、清数据或写入。

## 未完成边界

- 未执行真实 NAS 路由中断/恢复；`TIMEOUT`/`NETWORK` 当前由纯映射、Repository、接线测试和会话失效源码证明，不写作真实故障注入 PASS。
- 为保留用户现有 SMB 数据，本轮没有新建、重命名或删除 NAS 条目；raw 写操作真机专项保持 `PASS-WARN`。
- 未执行长按倍速物理触控；ADB 驱动的生命周期证据不等价于物理触控。
- 未重复 V1.5 已完成的取消、断网、超时、覆盖及 tmp/bak 残留矩阵；该历史门禁不因本轮未重跑而改写为“从未测试”。

## Git 与交付边界

V131 已提交为 `d6d2e3f`。技术债 B 源码、测试、计划、审查和事实源随本轮本地提交入库；不提交 APK、Native 二进制、build、设备导出物或凭据，不 push。
