# V1.8 SMB 分卷归档解压对抗审查

**修订历史:**

- V1 (2026-08-05): 完成 V1.8 当前实现的代码、供应链、Native 合约和验证证据复核，记录完整解压后端未接入的阻断。
- V2 (2026-08-05): 接通固定 7-Zip 解包闭包、SMB 流、密码/分卷回调、批量输出事务、取消/进度和稳定错误码；重新完成 Host/NDK/Gradle 审查，保留 5556/NAS 未执行边界。
- V3 (2026-08-05): 完成开发收口复核；变更文档 Markdownlint 0 issues、`git diff --check` 退出码 0、CodeGraph sync 成功，静态质量门禁升级为 PASS。
- V4 (2026-08-05): 在 `192.168.192.159:5556` 完成安装与 SMB 浏览闭环尝试；保留既有配置，确认 NAS 目录无真实归档夹具。伪归档失败路径和本轮临时残留已清理；合法解压矩阵因缺少 ZIP/7z/RAR 夹具仍未执行，结论保持 `NOT_RUN_EXTERNAL`。

## 审查范围

本审查覆盖：

- `docs/superpowers/specs/2026-08-05-smb-multipart-archive-extraction-design.md`
- `docs/superpowers/plans/2026-08-05-smb-multipart-archive-extraction.md`
- Kotlin 归档模型、分卷解析、路径策略、manifest 校验、密码生命周期和执行规划。
- `SmbRepository`、`SmbNative`、`MPVLib`、`FileOperationManager` 和文件浏览器解压入口。
- Native SMB 随机读、分块写、取消、临时文件/备份文件事务及 7-Zip 供应链材料。

## 结论

当前结论为 `CODE_COMPLETE_HOST_PASS / NOT_RUN_EXTERNAL`（阻塞原因：缺少真实 SMB 归档夹具）。Native 后端已接通并完成 Host/NDK/Gradle 代码门禁；V145 已在
`192.168.192.159:5556` 以 `adb install -r` 安装并保留 `172/172b` 及既有 SMB 配置，但目录中没有 ZIP、7z、RAR 单卷/分卷夹具，不能宣称 V1.8 Closed 或进入发布验收完成态。

## 已通过的代码门禁

| 门禁 | 当前证据 | 结论 |
| --- | --- | --- |
| Kotlin 定向回归 | 供应链契约测试通过 | PASS |
| Kotlin 全量单测 | 124 个 XML、824 tests、0 failure、0 error、0 skipped | PASS |
| Native 合约 | `archive_smb_io_test`、`archive_transaction_test`、`archive_inspect_test`，Host `-std=c++11 -Wall -Wextra -Werror -pthread` | PASS |
| Android Native 闭包 | WSL2 Ubuntu、NDK r29、`x86_64` 隔离目录 `mpv-android-jni-v18`；`sevenzip_extract` 静态库和 `libplayer.so` 链接成功 | PASS |
| Debug APK | `:app:assembleDefaultDebug` 退出码 0；APK 内嵌 Native SHA 与刚构建产物一致，含 `assets/licenses/7zip-license.txt` | PASS |
| 供应链 | 固定 7-Zip 26.02 提交、上游说明、许可证全文和源码清单；未发现二进制/构建缓存 | PASS |
| 静态质量 | Native 源码语法、CodeGraph sync；变更文档 Markdownlint 0 issues，最终 `git diff --check` 退出码 0 | PASS |

## 阻断项

### P1：真实 SMB/5556 解压验证未执行

本轮已向 `192.168.192.159:5556` 使用 `adb install -r` 安装并进入既有 `172/172b` 根；安装前后 `firstInstallTime` 未变，未操作只读参考机
`5555`，没有清理或重建既有 SMB 配置。NAS 目录没有真实 ZIP、7z、RAR 单卷/分卷夹具；本轮仅完成伪归档预检失败路径、临时目录/文件及
`.nasplayer.tmp` 清理，并观察到预检占用期间删除返回 `STATUS_SHARING_VIOLATION`，应用重启后可清理。该现象作为诊断记录，不单独判定为代码缺陷。
缺少真实归档仍导致密码、分卷、取消、断网、超时、覆盖、CRC 和 `.tmp/.bak` 残留矩阵无法执行，状态保持 `NOT_RUN_EXTERNAL`，不能用
Kotlin/NDK smoke、Host fake 或 ADB 伪操作替代真实 NAS/设备验证。

## 非阻断审查结果

- 分卷解析覆盖 ZIP `.zNN`、7z `.7z.NNN`、RAR `.partN.rar` 和旧 RAR `.rNN`，并拒绝跨根、跨目录、混合基名和缺卷。
- manifest 进入 Native/Kotlin 边界后再次执行严格字段、路径、索引、条目数、大小和膨胀比校验；规划器额外拒绝重复路径及归档内部文件祖先冲突。
- 密码只以临时 `CharArray` 在预检/队列 payload 中流转；UI 不再通过 `String` 复制输入，Native 返回后和任务终态均清零。密码不进入 `FileOperationTask`、Bundle、日志或 `toString()`。
- 每个输出文件使用隐藏 `.tmp` 写入和 `.bak` 覆盖事务；写失败、取消、rename 失败和清理失败均阻止错误提交并返回精确残留路径。
- UI 入口只对当前目录归档文件显示，目标固定为 SMB 当前文件夹；确认、取消、页面销毁和队列取消均有密码清理路径。
- Native 重新校验固定目标目录、归档条目路径、链接/重解析属性、条目/总量/实际写入上限；缺卷和 CRC 通过稳定码 `102/107` 传递，事务令牌隔离同名 `.tmp/.bak`。

## 审查决定

当前实现允许进入外部验收阶段，但不允许标记为 Closed 或发布。下一任务只应使用现有 SMB 配置在 5556 的隔离目录执行真实矩阵；禁止操作 5555、清除配置、卸载应用或把 Host/NDK 结果写成真机 PASS。
