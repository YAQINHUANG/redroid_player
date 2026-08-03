# RELEASE-DEVICE-QA-1 发布前独立终审计划

**修订历史:**

- V2 (2026-08-03): 补充本轮 RED→GREEN 修复、最新自动构建与设备不可达边界；将最终门禁结论明确为代码通过但设备验收阻塞。
- V1 (2026-08-03): 建立本阶段发布前独立终审、设备验收和证据边界。

<!-- 验收矩阵保留完整命令和证据分类，长行按项目文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

## 目标

对当前根仓候选版本执行外环 1→5 与切片内环 ①→⑧，独立复核生命周期、SMB、异步代次、UI、
安全和发布证据。只接受当前源码、本轮自动输出、本轮 5556 设备输出和明确标记的人工证据。

## 约束

- `192.168.192.159:5555` 只读；`192.168.192.159:5556` 是唯一允许安装和验收的设备。
- 仅使用通用 APK 和 `adb install -r`；禁止 uninstall、`pm clear`、删除 preferences、重建 SMB 根或删除真实媒体。
- 现有 `172/172b` 根必须保留；不输出密码、加密密码、token 或其他凭证。
- `github/libmpv`、`github/libsmb2`、`github/mpvKt` 不修改、不提交、不推送。
- 历史取消、断网、超时、覆盖回滚及 tmp/bak 残留证据只在当前差异影响路径或出现回归时复测。

## 执行门禁

| 环节 | 必做内容 | 证据类别 |
| --- | --- | --- |
| 外环 1→2 | 读取规则、阶段事实源、计划、审查记录；检查工作区和 CodeGraph | 代码/文档 |
| 外环 3 | 对 Activity、时间线、删除/收藏、SMB、JSON、Unicode、资源释放做独立审查 | 当前源码 |
| 外环 4 | 缺陷先写 RED 回归，再最小化 GREEN 修复，最后 REFACTOR | 自动测试 |
| 外环 5 | Kotlin 定向回归、C++ `-Wall -Wextra -Werror`、Gradle、NDK、SHA、设备验收 | 自动/ADB/人工 |
| 内环 ⑥→⑧ | 对抗复审、文档同步、敏感路径检查、中文本地 commit；未完成人工门禁不得宣称发布完成 | 审查/文档/Git |

## 验收矩阵

| 项目 | 预期状态 | 结论规则 |
| --- | --- | --- |
| 生命周期、迟到 UI/MPV 命令、媒体切换旧 seek | PASS | 需源码审查和失败回归转绿 |
| 删除、历史、收藏异步代次与 UI 恢复 | PASS 或 NOT_RUN | 代码门禁可自动验证；真实长按仍须人工 |
| SMB rc/errno/NT 映射、PDU、Unicode、动态 JSON、根保护 | PASS | C++/Kotlin 回归必须全绿 |
| 快速切换目录、进入、返回上级 | PASS | 5556 使用真实 SMB，ADB 证据不得冒充人工触控 |
| 5556 安装、首次安装时间、172/172b 保留 | PASS | 仅 `install -r`，前后事实必须一致 |
| 真实 4K SMB、VAAPI、前后台恢复、历史续播 | PASS | 日志按 PID 核对，禁止历史 PASS 代替当前证据 |
| 属性 stat、PiP、多窗口、异步收藏、长按 | NOT_RUN_MANUAL | 没有人工触控时不得写 PASS |
| 删除真实媒体 | NOT_RUN_EXTERNAL | 无用户指定可丢弃文件时不得执行 |
| 发布结论 | PASS-WARN 或 BLOCKED | 任一 P0/P1 或 Required 证据缺口禁止进入下一阶段 |

## 必须保留的输出

- 自动测试结果及失败回归的 RED→GREEN 记录。
- WSL2 Ubuntu NDK r29 `x86_64` 重建结果、Native 与 APK 内 `libplayer.so` SHA-256。
- `git diff --check`、markdownlint、CodeGraph 同步和暂存区敏感信息/禁止路径检查。
- 5556 安装前后版本、`firstInstallTime`、安全根字段和应用 PID 对应 logcat；密码和原始配置 JSON 不进入文档。
- 独立对抗审查记录必须区分自动测试、ADB 设备证据、人工真机证据和外部未执行项。

## 阶段退出

只有 P0/P1、发布影响 P2 和自动门禁全部关闭，且 Required 人工/外部证据已取得并记录为 PASS，
才允许进入下一阶段。若代码门禁通过但人工证据缺失，结论为 `PASS-WARN`，阶段保持未关闭。

## V2 本轮执行记录

- 当前源码新增删除 active path 释放唤醒、跨 Activity/通知的 MPV 媒体代次、异步收藏和浏览器动作代次、SharedPreferences 跨 DAO 串行化、非阻塞时间线销毁，以及 SMB 复制/SHA 失败的 rc/errno/NT 动态映射；每项均先由失败回归确认，再转 GREEN。
- 最终自动证据为 110 个 XML / 779 tests / 0 failure / 0 error / 0 skipped；三项纯 C++ 测试在 WSL Ubuntu 以 `-std=c++11 -Wall -Wextra -Werror` 通过；WSL2 NDK r29 `x86_64` 重建和 APK 内外 `libplayer.so` SHA 一致。
- 5556 在本轮读取阶段先返回 `device`，随后包服务 `Broken pipe` 并转为 `offline`；重连、重启本机 ADB 服务和端口只读探测均未恢复。故本轮最新通用 APK 未执行 `install -r`，安装前后 `firstInstallTime`、172/172b、真实 SMB、VAAPI、人工触控和外部删除均不能写成 PASS。
- 结论只允许写为代码门禁关闭、设备发布门禁 `BLOCKED`；恢复 5556 后必须重新执行安装前后记录和 Required 真机矩阵，再重新审查和判定。
