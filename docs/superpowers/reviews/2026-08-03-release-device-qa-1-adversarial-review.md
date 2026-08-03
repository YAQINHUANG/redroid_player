# RELEASE-DEVICE-QA-1 独立对抗审查记录

**修订历史:**

- V2 (2026-08-03): 当前轮新增删除唤醒、媒体命令代次、异步动作代次、SharedPreferences 并发、
  非阻塞销毁和 SMB 旧 NT 状态清理；最新自动证据与 5556 离线边界转移至
  `2026-08-03-release-device-qa-1-hotfix-adversarial-review.md`。
- V1 (2026-08-03): 完成当前版本代码、自动构建和 5556 受限设备证据的独立审查。

<!-- 审查矩阵保留完整发现、命令和设备证据，长行按项目文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

## V2 当前修订状态

本文件 V1 的设备证据保留为历史记录，不代表本轮最新 APK 已安装。当前轮代码门禁已关闭；最新
自动测试为 110 个 XML / 779 tests / 0 failure / 0 error / 0 skipped，Native 与 APK 内嵌
`libplayer.so` SHA-256 均为 `8488D6B81F2647BB6FF21B3F258946708A383751241197C27D43BA6FC714EDA3`，
通用 APK SHA-256 为 `2C18C326F0531FC5D1806C3486EDC08ED6BE19EC19DA2E53F5CFEA13C350617F`。
5556 在本轮安装前转为 `offline`，故发布门禁为 `BLOCKED`；详细当前审查见热修复记录。

## V1 历史审查内容

## 审查结论

结论为 `PASS-WARN`。本轮确认的代码 P0/P1 和发布影响 P2 已修复，自动门禁、Native 重建、最终
通用 APK 和 5556 的 SMB 浏览/播放证据通过；但属性 stat、PiP/多窗口、异步收藏和删除没有获得
本轮允许的人工/外部证据，因此 `RELEASE-DEVICE-QA-1` 尚未关闭，不允许进入下一阶段。

## 发现与修复

| 级别 | 发现 | 修复与回归 |
| --- | --- | --- |
| High | Activity 销毁或媒体切换后排队的 MPV 命令可能迟到执行；销毁屏障超时仍有 UAF 风险 | 增加 Activity 命令 token 和媒体代次；销毁超时时延后 player destroy；补 RED→GREEN wiring 回归 |
| High | PiP/多窗口恢复分支未完整恢复 UI、删除状态和待处理删除 | 恢复分支统一解锁、刷新 UI、应用 pending delete 并恢复可见状态；补回归 |
| High | 时间线旧媒体的精确 seek、预览和暂停填槽可能覆盖新媒体 | `TimelineController` 增加 media access generation，并在异步命令执行前后复核；补回归 |
| High | `END_FILE` 先清空 Native active path，删除协调器可能失去正在播放文件保护 | 调整为先完成删除终态处理，再清理 active path；补回归 |
| High | SMB 超时、共享冲突和锁状态可能被降级成错误的 errno/通用错误 | 保留 raw `SMB2_STATUS_IO_TIMEOUT`，补 NT/errno 到稳定错误码映射；补 C++ 回归 |
| High | 播放 SMB 读取消义不完整，取消不能及时打断 socket 阻塞 | 设置 SMB 操作超时，记录 fd，取消时 `shutdown`，关闭路径清除 fd；补 Native safety 回归 |
| Medium | JNI `GetStringUTFChars` 对补充平面字符使用 modified UTF-8 | 改用 UTF-16 严格转换为标准 UTF-8，补补充平面 Unicode 回归 |
| Medium | 动态 JSON 空白格式和合法对象缺少 `errorCode` 时可能误判 | 先解析对象，兼容正则仅匹配 JSON 键上下文；无错误键返回 null；补动态 JSON 回归 |

## 本轮自动证据

- Gradle 强制命令明确成功：108 个 XML、767 tests、0 failure、0 error、0 skipped，`assembleDefaultDebug`
  同步成功。
- C++ `smb_text_codec_test`、`smb_error_mapping_test`、`thumbnail_rgba_copy_test` 均以
  `-std=c++11 -Wall -Wextra -Werror` 编译运行，3/3 PASS。
- WSL2 Ubuntu NDK r29 `x86_64` `ndk-build -B` 成功；Native SHA-256 为
  `6AFF2EAEFA98DEEAA2825238A877BF199C1E22CFD6A142DF42E5054976DC985B`，APK 内同一
  `libplayer.so` SHA-256 一致。
- 当前通用 APK SHA-256 为
  `7C169B821E723369AE88AAE4B38FA65C39345A4343DA6C0D99547A28EF6061B6`。

## 5556 设备证据

| 项目 | 状态 | 新证据 |
| --- | --- | --- |
| 目标设备 | PASS | 仅使用 `192.168.192.159:5556`；5555 连接拒绝，未切换到其他设备 |
| 覆盖安装与首次安装时间 | PASS | 仅 `adb install -r`；`firstInstallTime=2026-07-30 08:37:54` 前后不变 |
| SMB 根保留 | PASS | 只读安全字段仍为 `172`、`172b`，host/share/subpath 未改变；未输出凭证 |
| SMB list/enter/back/快速切换 | PASS | 真实 `172` 列表显示 `timeline_4k_smb_100s.mp4`，进入和快速返回后根目录状态正确 |
| 4K SMB 与 VAAPI | PASS | 当前包日志含 `opened SMB file size=253294414`、`Initialized VAAPI: version 1.22`、`Using hardware decoding (vaapi-copy)` |
| 前后台恢复 | PASS | Home→恢复回 `MPVActivity`，同 PID，目标 fatal/ANR 过滤为 0 |
| 历史续播 | PASS | 本轮 ADB 重启续播日志已记录 checkpoint；最终仅追加 SMB JSON 解析修复，未重复不受影响的历史故障矩阵 |
| 属性 stat | NOT_RUN | 需要长按/上下文属性入口；未用 ADB 长按冒充人工触控 |
| PiP/多窗口 | NOT_RUN | ADB 启动参数未形成真实多窗口，未宣称通过 |
| 异步收藏/长按 | NOT_RUN | 需要人工长按，未执行 |
| 删除 | NOT_RUN | 没有用户明确指定的可丢弃测试文件，未删除真实媒体 |

## 证据边界与发布判定

- 自动测试、ADB 设备日志和 UI dump 仅作为各自证据类别；不能升级为人工触控或外部删除验收。
- 取消、断网、超时、覆盖回滚、tmp/bak 残留等历史证据本轮未重复，原因是当前差异未影响这些路径。
- 没有发现新的 P0/P1 代码阻断；剩余阻断是本阶段 Required 人工/外部证据缺口，不得通过清除 SMB 配置来补证。
- 本阶段保持 `PASS-WARN`，完成 stat、PiP/多窗口、异步收藏和安全可丢弃文件删除的人工/外部复验后，
  才能重新判断是否进入下一阶段。

## 仓库边界

- 只涉及根仓 `E:\Qin\ai\redroid_player`；未修改、未提交第三方独立仓。
- 本轮不 push；提交前只允许暂存当前阶段源码、测试和正式文档。
