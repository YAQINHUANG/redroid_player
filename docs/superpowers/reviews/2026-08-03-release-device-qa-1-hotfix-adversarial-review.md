# RELEASE-DEVICE-QA-1 热修复独立对抗审查记录

**修订历史:**

- V4 (2026-08-04): 用户在 5556 人工反馈属性 stat、浏览器异步书签、播放页异步收藏和真实长按均正常；PiP/多窗口没有可用入口或不纳入本阶段需求，用户明确不作为发布阻断，记录为 `NOT_RUN`/Deferred，不宣称 PASS。删除无安全可丢弃文件保持 `NOT_RUN_EXTERNAL`；阶段保持 `PASS-WARN`，允许进入下一阶段。
- V3 (2026-08-04): 发现强制 WSL2 NDK 重建产物与旧 APK 内嵌 Native SHA 不一致后，替换忽略目录中的 `libplayer.so` 并重跑强制 Gradle；最终 WSL Native 与 APK 内嵌 SHA 均为 `FDFBB567A88871D0C22967D6EE8A5AFCA1183777C221A7ADE12A7BCE26690013`，APK SHA 为 `09D41367062501C3033342E4BACD2DD014F98C6793DA4D4510F6640FD91EDB3D`。该 APK 重新以 `install -r` 安装到 5556，`firstInstallTime` 不变；新 PID `7661` 的 4K SMB、VAAPI、前后台、历史续播和 PID fatal/ANR 复验通过，人工边界不变。
- V2 (2026-08-04): 5556 恢复后补录安装、配置保留、真实 SMB 核心路径、4K/VAAPI、前后台同进程恢复、历史续播和 PID 日志证据；ADB pinned 任务未产生 `onPiPModeChanged(true)`。属性 stat、异步收藏、真实长按、人工 PiP/多窗口及外部删除仍按证据边界保留未执行，阶段从设备离线 `BLOCKED` 更新为 `PASS-WARN`，不允许进入下一阶段。
- V1 (2026-08-03): 对本轮发布阻断项完成独立源码审查、失败回归修复和自动门禁复核，记录 5556 设备不可达边界。

<!-- 本记录区分自动测试、ADB 证据、人工真机证据和外部未执行项。 -->
<!-- markdownlint-disable MD013 -->

## 审查结论

代码 P0/P1 和发布影响 P2 阻断已关闭，自动门禁通过；5556 已恢复并完成核心 ADB 设备验收，
用户人工反馈属性 stat、异步收藏和真实长按均正常。PiP/多窗口没有可用入口或不纳入本阶段需求，
按用户决策记录为 `NOT_RUN`/Deferred，不宣称 PASS；外部删除因无安全文件保持未执行。因此
`RELEASE-DEVICE-QA-1` 当前为 `PASS-WARN`，允许进入下一阶段。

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
- WSL2 Ubuntu NDK r29 `x86_64` `ndk-build -B` 成功。最终 Native `libplayer.so` 与 APK 内嵌文件 SHA-256 均为
  `FDFBB567A88871D0C22967D6EE8A5AFCA1183777C221A7ADE12A7BCE26690013`；通用 APK SHA-256 为
  `09D41367062501C3033342E4BACD2DD014F98C6793DA4D4510F6640FD91EDB3D`。
- `git diff --check`、CodeGraph 同步和敏感路径/禁止路径检查须在提交前再次记录；本记录不把构建目录、APK、Native 二进制或凭证纳入提交。

## 设备与人工证据矩阵

| 项目 | 状态 | 当前证据边界 |
| --- | --- | --- |
| 5555 参考机 | NOT_RUN | `adb devices` 未列出；未安装、未停止、未清数据、未写文件。 |
| 5556 序列号 | PASS | `adb devices` 与 `get-state` 均确认目标为 `192.168.192.159:5556 device`；未触碰 5555。 |
| 本轮 `install -r`、firstInstallTime 前后记录 | PASS | 最终通用 APK SHA-256 为 `09D41367062501C3033342E4BACD2DD014F98C6793DA4D4510F6640FD91EDB3D`，`install -r` 退出码 0；安装前后 `firstInstallTime=2026-07-30 08:37:54`，版本为 `8046/2026-04-25-release`。 |
| 本轮 172/172b 配置保留 | PASS | 安装前后应用 UI 均显示 `172` 与 `172b`；未清数据、未重建 SMB 配置，未输出凭证。 |
| 本轮真实 SMB list/enter/back/快速切换、4K、VAAPI、PID logcat | PASS | `172` 根 list、进入 `M4_src`、返回和快速切换均正确；真实 SMB 文件打开日志为 `253294414` bytes，命中 `Initialized VAAPI` 与 `Using hardware decoding (vaapi-copy)`；当前应用 PID 过滤 fatal/ANR 均为 0。 |
| 前后台恢复与历史续播 | PASS | 最终 APK 的 HOME→同一 `MPVActivity` 恢复保持 PID `7661`；退出后再次打开同一媒体命中历史检查点 `35.700000` 的 seek。该项为 ADB 设备证据，不冒充人工触控。 |
| 属性 stat、异步收藏、人工长按 | PASS | 用户在 5556 人工反馈属性 stat、浏览器异步书签、播放页异步收藏和真实长按均正常；该项不以 ADB 合成手势替代人工触控。 |
| PiP、多窗口 | NOT_RUN | 当前 APK 没有可用 PiP/多窗口入口或该功能不纳入本阶段需求；用户明确不作为发布阻断，保持 Deferred，不宣称 PASS。 |
| 删除测试 | NOT_RUN_EXTERNAL | 没有用户明确指定的可丢弃测试文件，未删除真实媒体。 |

## 证据边界与后续条件

- 自动测试证明当前源码和构建产物通过；本轮 ADB 证据证明 5556 当前安装、配置保留、SMB 核心路径、4K/VAAPI、前后台和历史续播；用户人工反馈证明 stat、异步收藏和真实长按正常；不能证明 PiP/多窗口或外部删除。
- 取消、断网、超时、覆盖回滚和 tmp/bak 残留历史矩阵本轮未重复；当前差异只新增了错误映射清理，未进行不安全网络故障注入。
- PiP/多窗口保持 `NOT_RUN`/Deferred，不在本阶段补做；无用户指定可丢弃文件时不执行删除，删除保持 `NOT_RUN_EXTERNAL`。
- 用户已明确上述未执行项不阻塞本阶段；阶段保持 `PASS-WARN` 并允许进入下一阶段。若未来重新纳入 PiP/多窗口，需另开切片补入口、构建和真机证据，不得以 ADB 合成手势或系统 pinned 状态冒充人工证据。

## 仓库边界

- 仅修改根仓业务源码、测试和正式文档；`github/libmpv`、`github/libsmb2`、`github/mpvKt` 未修改、未提交。
- 不 push；构建产物、APK、Native 二进制、临时目录和设备导出物不进入本地 commit。
