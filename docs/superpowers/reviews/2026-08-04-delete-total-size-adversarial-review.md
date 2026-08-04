# 删除确认总大小切片独立对抗审查

**修订历史:**

- V1 (2026-08-04): 完成删除确认总大小切片的源码、测试、构建和 5556 覆盖安装复核。
- V2 (2026-08-05): 完成 allowlist 缓存 diff 检查并创建中文本地 commit，保持不 push。

## 结论

代码门禁 `PASS`，当前没有 P0/P1 或发布影响 P2 阻断。本切片已按 allowlist 创建中文本地 commit，保持不 push。

本轮功能范围是 SMB 文件浏览器中的单项文件、单项文件夹和批量删除确认框。播放器当前媒体删除、回收站彻底清除不在本切片范围内，保持原有删除语义。

## 审查发现与处置

| 编号 | 级别 | 发现 | 处置 |
| --- | --- | --- | --- |
| DELETE-SIZE-1 | P1 | 目录总大小若只取目录项自身 `size` 会漏算嵌套文件。 | 新增显式队列递归，只累加文件大小，目录自身大小不参与；嵌套目录回归通过。 |
| DELETE-SIZE-2 | P1 | 单项和批量删除确认若使用异步计算，旧目录或已销毁视图可能被迟到结果覆盖。 | 捕获目录路径和选中快照；复用 `directoryActionGate`，对话框消失取消任务，结果更新前检查显示状态与请求代次。 |
| DELETE-SIZE-3 | P1 | SMB 列表/属性失败、非法名称、负大小或 `Long` 溢出时显示伪造的 `0 B`。 | 统一返回 `null` 并显示“未知”；补充错误、非法名称、负数和溢出回归。 |
| DELETE-SIZE-4 | P1 | Native 回调未预期抛出运行时异常时，生命周期协程可能失败，删除按钮停留在禁用状态。 | 普通异常转换为未知，`CancellationException` 原样向上传播；补充两类异常和取消回归。 |
| DELETE-SIZE-5 | P1 | 重新构建的 WSL Native 与旧的被打包 Native 不一致，旧 APK 不能作为本轮 Native 证据。 | 以本轮 WSL2 NDK r29 产物替换忽略目录中的 `libplayer.so`，重新构建 APK 并复核内嵌 SHA 一致。 |

## 自动验证证据

- RED→GREEN：总大小方法缺失、UI wiring 缺失、非法名称未拒绝、SMB 运行时异常未转换为未知均先取得失败结果，再完成最小修复。
- 强制命令：`:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --project-prop=kotlin.compiler.execution.strategy=in-process --console=plain`，退出码 0。
- 最终结果：113 个 XML，796 tests，0 failure，0 error，0 skipped。
- C++：`smb_error_mapping_test`、`smb_text_codec_test`、`thumbnail_rgba_copy_test` 均以 `-std=c++11 -Wall -Wextra -Werror` 编译并运行通过。
- WSL2：NDK r29 `x86_64` Native 重建退出码 0；`libplayer.so` SHA-256 为 `42868CCD7D4AAC18F20910B7FA5652049E5BAE3F8E8C6FC5C4C92D83F274D51A`。
- APK：通用 Debug APK SHA-256 为 `6897EDE8A514E9E666FB70209967F0CAF64D9D1EE7532C60D0F00320DAEC10ED`；APK 内嵌 `libplayer.so` SHA 与 Native 产物一致。
- `git diff --check` 通过；`docs/**/*.md` Markdownlint 为 176 文件、0 issue；CodeGraph `sync` 完成且查询可见 `SmbTotalSizeCalculator`。

## 5556 ADB 证据

- 目标序列号确认是 `192.168.192.159:5556`，未操作 5555；最终 APK 仅使用 `adb install -r`，安装退出码 0。
- 安装前后 `versionCode=8046`、`versionName=2026-04-25-release`，`firstInstallTime=2026-07-30 08:37:54` 不变。
- 安装前后 UI 抽取到 SMB 根 `172`、`172b`；未卸载、未 `pm clear`、未删除 preferences、未重建 SMB 配置。
- 安装后应用 PID 为 `23588`；按该 PID 过滤 `FATAL EXCEPTION`、ANR、Fatal signal、SIGSEGV、`UnsatisfiedLinkError` 和 `RuntimeException` 为 0，HomeActivity 处于 resumed 状态。

## 证据边界

- 本轮没有用户指定的可丢弃媒体文件，未执行真实删除、回收站清除或删除失败恢复；不得把这些项目写成 PASS。
- 删除确认框的真实 SMB 总大小显示、人工长按、批量手势和人工视觉验收未执行；自动测试只证明源码接线和计算合同，不能替代人工触控证据。
- 本切片已按 allowlist 创建中文本地 commit，未 push；真实删除和人工长按仍未执行。
