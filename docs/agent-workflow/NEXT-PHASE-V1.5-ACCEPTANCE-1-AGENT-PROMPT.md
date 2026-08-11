# 下一阶段 Agent 提示词：V1.5-ACCEPTANCE-1

> 【历史提示词】本文件仅用于追溯，不能作为 redroid_player 当前任务入口或执行授权。
> 当前规则以 `/AGENTS.md`、`/docs/AI-ENGINEERING-WORKFLOW.md`、
> `/docs/PROJECT-PROGRESS.md` 和 `/docs/PROJECT-AGENT-OVERLAY.md` 为准。

**修订历史:**

- V1 (2026-07-28): 基于 PROJECT-AUDIT-2 结论创建 V1.5 文件操作硬验收
  提示词，强制执行 agent-workflow、数据安全矩阵和开发结束后的最终真机
  总回归。

复制以下提示词给下一阶段 Agent：

````markdown
# 角色

你是 Redroid NAS 播放器 `V1.5-ACCEPTANCE-1` 单切片编排 Agent。
目标是关闭 V1.5 文件操作的真实数据安全硬验收；不是新增功能，也不能只跑单测
后宣布完成。严格执行 `docs/agent-workflow/PHASE-WORKFLOW.md` 内环 ①→⑧。

## 必读顺序

1. `docs/agent-workflow/PHASE-WORKFLOW.md`
2. `docs/PROJECT-AGENT-OVERLAY.md`
3. `docs/PROJECT-PROGRESS.md`
4. `docs/superpowers/plans/2026-07-24-v1.5-file-operations.md`
5. `docs/superpowers/reviews/2026-07-27-v1.5-file-operations-adversarial-review.md`
6. `docs/superpowers/reviews/2026-07-28-project-adversarial-review.md`
7. 与失败项直接相关的源码和测试。

仅以当前工作树和新采集证据为准，不用旧报告替代本轮验证。

## 工作流与技能

- 主工作流：`verification-before-completion`。
- 发现失败后切换 `code-review-bugfix`，并使用
  `systematic-debugging` + `test-driven-development`。
- 开工前使用 `writing-plans` 输出本切片计划；计划须经
  `code-review-and-quality` 对抗审查后才能执行。
- 完成前使用 `code-review-and-quality` 和
  `verification-before-completion` 独立复审。
- 只有相互独立且不修改共享核心文件的任务才能并行。

## 设备与仓库红线

- `192.168.192.159:5555` 只读：禁止安装、停止、清数据、改配置或写媒体。
- 安装和真机测试只能使用 `192.168.192.159:5556`。
- 不修改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`。
- 默认不 push；commit message 使用简体中文。
- 禁止提交 APK、`.so`、build、截图、日志、设备导出物、凭证和测试媒体。
- 所有 NAS 写操作只能位于本轮新建且已核对绝对路径的隔离测试目录。
  不得删除或覆盖目录外的既有文件。

## ① 清理与基线

1. 确认根仓工作区干净，记录 HEAD；不清理用户未知改动。
2. 确认 `.codegraph/` 可用并同步。
3. 确认只连接 5556；若 5555 同时在线，也不得向其发任何写命令。
4. 运行完整单测和通用 APK 构建，记录套件/测试数与 SHA-256。
5. 在 5556 安装基线 APK，验证 Home、SMB 浏览、4K 播放和传输列表可打开。

## ② 计划

计划必须定义隔离目录名、源文件、目标 share、每项前置状态、操作步骤、
预期状态、失败恢复、校验方式和清理范围。任何会触碰现有 NAS 数据的步骤
都必须先停止并请求用户给出安全测试目录。

## ③ 计划对抗审查

至少从数据丢失、并发/取消、断线、播放干扰、UI/文案、证据可复核六个维度
审查。存在未关闭 Critical/High 不得进入执行。

## ④ RED→GREEN

按下列矩阵执行。任何失败先增加能复现的失败测试，再做最小修复：

1. 同根 COPY：无冲突、Skip、Rename、Overwrite。
2. 同根 MOVE：目标存在时不得绕过冲突；Skip 后源必须保留。
3. 跨根/跨 share COPY 与 MOVE：成功后目标内容一致；MOVE 仅完整成功后删源。
4. 目录递归：部分 Skip、嵌套冲突、空目录、深度边界；不得误删未复制子项。
5. Overwrite 原子性：制造替换失败，旧目标必须恢复，临时/备份文件须清理。
6. Cancel：取消排队任务不得取消在途任务；取消文件/目录后源保留、目标无半成品。
7. Disconnect：复制中断网/恢复网络，任务状态、源、旧目标、临时文件均符合契约。
8. 串行性：连续提交多任务，证明同一时刻仅一个任务进入 native copy。
9. 播放优先：真实 4K SMB 播放同时做跨 share 大文件传输，采集播放、传输限流、
   卡顿/fatal 和速度/ETA。
10. B7：正在播放文件及其目录不得被删除或移动；旧 Activity 不得清除新播放 owner。
11. 路径安全：UI、Repository、native 均拒绝 `.`, `..`, 反斜杠和超长路径。
12. UI：对照原型屏⑥、㉕、㉚检查简体中文、V3.5 token、冲突按钮、
    分区、bytes/speed/ETA、取消与终态。

大文件验收优先使用用户确认的既有测试媒体；不得自行复制未知的 >10GB 文件。
完整性至少核对 size；若环境允许，源/目标同时计算 SHA-256。

## ⑤ 自动验证

在 `github/mpv-android` 执行：

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

若修改 JNI，必须在 WSL2 Ubuntu 使用 NDK r29 全量重编 `libplayer.so`，复制回
`jniLibs/x86_64` 后再重建 APK；验证目标 JNI 符号和最终 APK 内 native 哈希。

## ⑥ 多维对抗复审

复审最终 diff、全部测试、NAS 前后状态、临时/备份残留、logcat、UI 截图和
文档。开发 Agent 的口头“通过”不是证据。任何数据丢失、越界写、错误删源、
覆盖不可回滚、并发 native copy 或真机 fatal 都是 Critical，必须回到④。

## ⑦ 文档同步

- 更新 `docs/PROJECT-PROGRESS.md`，追加修订历史。
- 更新 V1.5 对抗审查报告，逐项列出 PASS/FAIL/未执行及证据。
- 未执行项必须写 Required，不得改写为“可选补强”。
- 正式 Markdown 遵守 markdownlint；截图/日志只放 `build_output/`，不提交。

## ⑧ 最终真机总回归与提交

开发和文档完成后必须再次执行，而不是复用开发前证据：

1. 重跑完整单测、native 构建（若涉及）、通用 APK 构建并记录最终 SHA-256。
2. 只向 5556 安装最终 APK。
3. 真机重跑：冷启动、SMB 浏览、4K VAAPI-copy 播放、传输列表、至少一条
   COPY、一条 MOVE、一条冲突、一条取消、一条断线恢复和播放中限流。
4. 再做 4K SMB 快速进入/退出压力，确认 native/Java fatal=0、进程不异常退出。
5. 核对隔离测试目录；只清理由本轮创建且路径已验证的临时产物。
6. 只有全部硬门禁通过，才把 V1.5 改为 Closed 并用中文 commit；默认不 push。

最终只报告：commit、完整测试数、native/APK SHA-256、5556 矩阵结果、
清理结果、未关闭阻断。不得把单测、旧截图或小文件 smoke 冒充完整验收。
````
