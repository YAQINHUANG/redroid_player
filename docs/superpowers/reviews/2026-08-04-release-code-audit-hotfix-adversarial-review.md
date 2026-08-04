# 发布代码终审阻断修复对抗审查

**修订历史:**

- V1 (2026-08-04): 完成发布代码增量、阻断修复和修改后代码门禁审查。

## 结论

代码门禁 `PASS`，当前无 P0/P1 或发布影响 P2 阻断，允许进入下一阶段。

本轮按用户范围不执行真机、ADB 或 SMB 配置操作，因此不产生新的设备 PASS；项目发布状态继续沿用
`PASS-WARN` 历史边界。

## 审查范围

- 基线：`d2500c7..43633db` 的 30 个提交增量文件及当前相关源码。
- 核心路径：MPV 命令串行化、时间线 Seek/抓帧、通知栏命令、SMB 复制建连与取消、JNI 文本边界。
- 排除：第三方独立仓、真实设备、SMB 配置和现有全库 Markdown 规范化工作区改动。

## 已关闭阻断项

| 编号 | 级别 | 问题 | 修复与回归 |
| --- | --- | --- | --- |
| CODE-AUDIT-1 | P1 | 旧媒体排队 Seek、抓帧或通知栏命令可在媒体切换后执行。 | `MpvCommandGate` 增加执行时代次校验；旧代命令回归先 RED 后 GREEN。 |
| CODE-AUDIT-2 | P1 | `START_FILE` 已递增全局代次、同 URI 尚未在主线程刷新时，时间线可能误捕获新代次。 | 控制器保存媒体绑定代次，`setPlaybackUri` 即使 URI 相同也刷新；Seek 与三处 Idle grab 同时校验绑定代次。新增接线回归明确 RED 后 GREEN。 |
| CODE-AUDIT-3 | P1 | SMB 复制源或目标建连失败时返回值被硬编码为 NETWORK，丢失认证、超时等稳定错误码。 | `copy_connect` 写出映射错误码，调用方仅保留取消优先，其余返回原码。 |
| CODE-AUDIT-4 | P1 | 播放取消线程读取 fd 后，关闭线程可能销毁并导致相同整数 fd 被复用。 | cancel 与 close 均以 `exchange(-1)` 单次取得 fd 所有权，消除 load/close 窗口。 |
| CODE-AUDIT-5 | P1 | JNI UTF-16 输入允许内嵌 U+0000，后续 `.c_str()` 会静默截断路径、命令或凭据。 | 转码边界拒绝内嵌 NUL，保留空字符串及合法 Unicode 行为。 |

## 五轴复审

- 正确性：媒体切换前、切换窗口和切换后的命令均有明确代次归属；SMB 复制返回稳定原因码。
- 可读性：复用现有 Gate、原子状态和错误映射，不引入新框架或跨模块抽象。
- 架构：MPV 命令仍由单线程 Gate 串行；时间线局部代次与全局媒体代次职责分离。
- 安全：拒绝 JNI 内嵌 NUL；socket 取消不再持有可能复用的裸 fd；未写入凭据。
- 性能：每次排队命令只增加常数次原子读取或比较，不新增主线程等待、网络请求或 Bitmap 路径。

## 新鲜验证

- 定向 Kotlin：媒体 Gate、通知栏、时间线和 SMB Native 接线回归通过。
- 强制全量 Gradle：111 个 XML、782 tests、0 failure、0 error、0 skipped；48 个任务全部执行，退出码 0。
- Debug APK：构建成功，SHA-256 为
  `C09F313456FE1429556825ADE83772043F59BA96EA475BCDA4384A5995585233`。
- C++：`smb_text_codec_test`、`smb_error_mapping_test`、`thumbnail_rgba_copy_test` 均以
  `-std=c++11 -Wall -Wextra -Werror` 编译运行通过。
- Native：隔离 WSL2 Ubuntu NDK r29 `x86_64` 构建通过；临时 `libplayer.so` SHA-256 为
  `FCAF53536860A811D192720A2E58BF5867F55F8B5248649EACB8035D5C7395E9`，未复制回仓库。
- 边界：三个第三方独立仓保持干净；未运行真机、ADB 或 SMB 配置操作；未 push。

## 残余边界

- `local.properties` 的机器私有 `sdk.dir` 仍无效；本轮以显式 JDK/Android SDK 环境变量构建，不提交本机路径。
- 设备、触控、真实 SMB 和发布人工证据沿用 V137 历史状态，本轮不重复也不升级。
