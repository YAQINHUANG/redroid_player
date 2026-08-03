# RELEASE-DEVICE-QA-1 热修复独立对抗审查记录

**修订历史:**

- V1 (2026-08-03): 对本轮发布阻断项完成独立源码审查、失败回归修复和自动门禁复核，记录 5556 设备不可达边界。

<!-- 本记录区分自动测试、ADB 证据、人工真机证据和外部未执行项。 -->
<!-- markdownlint-disable MD013 -->

## 审查结论

代码 P0/P1 和发布影响 P2 阻断已关闭，自动门禁通过；本轮 5556 在安装前转为 `offline`，Required
设备验收无法完成。因此 `RELEASE-DEVICE-QA-1` 当前为 `BLOCKED`，不允许进入下一阶段。

## 发现与修复

| 级别 | 当前源码发现 | RED→GREEN 修复 |
| --- | --- | --- |
| P1 | `END_FILE` 清除 Native active path 后，等待释放 active path 的删除会话可能只能等超时 | 增加 `onActivePathReleased(deleteSessionId)` 唤醒；`PlayerDeleteWiringTest` 先 RED 后 GREEN。 |
| P1 | 播放列表、通知上一首/下一首和 Activity 销毁后仍可能执行旧媒体 MPV 命令 | 共享 `MpvCommandGate` 媒体代次，切换前失效旧代次；通知命令统一进入 gate；新增 wiring 回归。 |
| P1 | 时间线释放在 Activity 主线程无界等待 headless worker | 主线程只发起 `release()`，后台等待 worker 和命令队列后再销毁 player；新增生命周期 wiring 回归。 |
| P1 | 异步播放器收藏回调可越过媒体切换给新页面显示旧结果 | 回调捕获路径并在 UI 投递时复核当前媒体；新增失败回归。 |
| P2 | 浏览器长按收藏、属性 stat 和快速目录切换的旧动作可能覆盖新目录；多个降级 DAO 实例可丢收藏 | 增加浏览器动作代次、共享 `FavoriteController` 写锁和 `ManualQuickAccessDao` 进程锁；新增并发与目录回归。 |
| P2 | SMB 复制/SHA 的打开、读写、关闭和 stat 失败仍有硬编码错误码；忽略预期缺失后可能残留旧 NT 状态 | 全部失败路径复用 rc/errno/NT 映射；允许继续的缺失分支清除 libsmb2 NT 状态；新增回归先 RED 后 GREEN。 |

## 自动测试证据

- 用户指定的 Gradle 命令最终退出 `0`：110 个 XML、779 tests、0 failure、0 error、0 skipped；`assembleDefaultDebug`
  同步成功。
- `smb_error_mapping_test`、`smb_text_codec_test`、`thumbnail_rgba_copy_test` 均在 WSL Ubuntu 使用
  `-std=c++11 -Wall -Wextra -Werror` 编译运行，3/3 PASS。Windows `g++` 的 `cc1plus` 环境缺失入口点，未将其工具故障混入源码结论。
- WSL2 Ubuntu NDK r29 `x86_64` `ndk-build -B` 成功。最新 Native `libplayer.so` SHA-256 为
  `8488D6B81F2647BB6FF21B3F258946708A383751241197C27D43BA6FC714EDA3`；APK 内嵌文件同值。
- 通用 APK SHA-256 为 `2C18C326F0531FC5D1806C3486EDC08ED6BE19EC19DA2E53F5CFEA13C350617F`。
- `git diff --check`、CodeGraph 同步和敏感路径/禁止路径检查须在提交前再次记录；本记录不把构建目录、APK、Native 二进制或凭证纳入提交。

## 设备与人工证据矩阵

| 项目 | 状态 | 当前证据边界 |
| --- | --- | --- |
| 5555 参考机 | NOT_RUN | `adb devices` 未列出；未安装、未停止、未清数据、未写文件。 |
| 5556 序列号 | BLOCKED | 初始 `get-state` 曾为 `device`，随后包服务返回 `Broken pipe`，重连和本机 ADB 服务重启后端口不可达。 |
| 本轮 `install -r`、firstInstallTime 前后记录 | BLOCKED | 设备离线，最新 APK 未安装；不能沿用历史安装前后事实作为本轮证据。 |
| 本轮 172/172b 配置保留 | BLOCKED | 未执行安装或配置写入；上一轮有效证据仍记录为历史事实，但本轮没有新的前后检查。 |
| 本轮真实 SMB list/stat/enter/back/快速切换、4K、VAAPI、PID logcat | BLOCKED | 设备离线；历史 PASS 不升级为本轮 PASS。 |
| 属性 stat、PiP、多窗口、异步收藏、人工长按 | BLOCKED | 需要恢复 5556 后的真机操作；ADB 合成手势不替代人工触控。 |
| 删除测试 | NOT_RUN_EXTERNAL | 没有用户明确指定的可丢弃测试文件，未删除真实媒体。 |

## 证据边界与后续条件

- 自动测试证明当前源码和构建产物通过；不能证明 5556 当前安装、人工触控或外部删除。
- 取消、断网、超时、覆盖回滚和 tmp/bak 残留历史矩阵本轮未重复；当前差异只新增了错误映射清理，未进行不安全网络故障注入。
- 恢复 5556 后，只能使用通用 APK 和 `adb install -r`，保留 172/172b，先记录版本/firstInstallTime，再补真实 SMB、4K/VAAPI、前后台、PiP/多窗口、stat、收藏、人工长按和 PID logcat。
- 在上述 Required 证据全部 PASS 前，阶段结论保持 `BLOCKED`，不允许进入下一阶段。

## 仓库边界

- 仅修改根仓业务源码、测试和正式文档；`github/libmpv`、`github/libsmb2`、`github/mpvKt` 未修改、未提交。
- 不 push；构建产物、APK、Native 二进制、临时目录和设备导出物不进入本地 commit。
