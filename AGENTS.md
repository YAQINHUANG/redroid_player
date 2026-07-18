# Redroid NAS 播放器项目规则

## 必读上下文

每个新任务开始前按顺序读取：

1. `docs/agent-workflow/PHASE-WORKFLOW.md`
2. `docs/PROJECT-AGENT-OVERLAY.md`
3. `docs/PROJECT-PROGRESS.md`
4. 与任务直接相关的设计、计划、审计和源码文件。

项目采用外环 1→5 与每个切片内环 ①→⑧。未完成内环 ⑥ 对抗审查、⑦文档同步和真机门禁，不得宣称切片完成或提交为可交付版本。

## 仓库与提交边界

- 根仓 `E:\Qin\ai\redroid_player` 是当前 Android 应用源码和项目文档的提交入口；`github/mpv-android` 不再作为独立 Git 仓提交，旧 Git 元数据仅作只读历史对照：`github/mpv-android/.git.bak.nested`。
- `github/libmpv`、`github/libsmb2`、`github/mpvKt` 是独立第三方仓，未经用户明确授权不得修改、提交或推送。
- 提交仅包含当前切片的源码、测试、配置和正式文档。禁止提交 APK、`build/`、`build_output/`、截图/录屏、下载包、SDK、native 二进制、设备导出物、旧 Git 元数据或凭证。
- commit message 使用简体中文；默认不 push。

## 设备角色

- `192.168.192.159:5555`：参考机，只读。禁止安装 APK、停止应用、清除数据、改配置或写入媒体。
- `192.168.192.159:5556`：新机，允许安装与测试。
- `192.168.192.195:*` 当前不作为测试依据，除非重新连接并经用户确认角色。

## 基线命令

在 `github/mpv-android` 目录执行：

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

真机安装仅允许使用通用 APK，并且目标只能是 `192.168.192.159:5556`。

## 时间线硬门禁

- 拖动预览使用主播放器真实 Surface；不得走 `screenshot-raw`、`grabThumbnail`、全屏 Bitmap 遮罩或第二播放器。
- 双指缩放期间播放器暂停；不得发 seek、截图、解码或 SMB 请求。
- 缩放每帧只能重绘当前详情时间线；不得重绑隐藏普通条带、详情条带或 HUD。
- 松手后只做一次必要的完整刷新并恢复原播放状态。
- 所有手势性能修复必须先有失败回归测试，并在 `192.168.192.159:5556` 使用真实双指和 4K SMB 媒体验证。ADB 单指不能替代双指验收。

## UI 与文档

- UI 参考为 `docs/design/ui-prototype-v3.html`。当前黑底紫色主题未获视觉验收；UI 切片开始前必须先在计划中明确保留的原型屏、布局 token 和真实截图验收项。
- 用户可见文案默认简体中文；代码注释中文，C 代码用户可见字符串英文；文件保存 UTF-8。
- 正式文档在标题后维护递增修订历史。`docs/PROJECT-PROGRESS.md` 是当前进度唯一事实源，`docs/design/` 的旧阶段描述仅作历史参考。
- 发现文档与代码冲突时，先记录为审计问题；未提交代码不得写成“已完成”。

## 开发与审核

- 每个行为改动遵循 RED→GREEN→REFACTOR；共享核心文件不得被多个 agent 并行修改。
- 开工前使用 `codex-engineering-workflows` 选择一个主工作流；性能问题补充 `performance-optimization`，UI 问题补充 `ui-refactor`，提交前使用 `code-review-and-quality` 与 `verification-before-completion`。
- 主项目管理 agent 独立审核 diff、复跑构建、检查文档与 UI 证据。开发 agent 的口头“通过”不构成验收。
