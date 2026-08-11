# Redroid NAS 播放器：Local Codex 执行入口

本文件是本仓库的短执行入口。完整现行流程见
[AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md)。

## 启动基线

每个任务先在根仓确认真实状态；不得以旧报告、旧 SHA 或旧 APK 替代。

```powershell
git status --short
git branch --show-current
git rev-parse HEAD
git remote -v
git fetch origin
```

## 文档导航

| 文档 | 唯一职责 |
| --- | --- |
| `AGENTS.md` | Local Codex 短执行入口 |
| `docs/AI-ENGINEERING-WORKFLOW.md` | 唯一现行完整 AI 工程流程 |
| `docs/PROJECT-PROGRESS.md` | 唯一动态项目状态事实源 |
| `docs/PROJECT-AGENT-OVERLAY.md` | 长期项目红线 |
| `docs/agent-workflow/` | 历史资料，不是当前执行入口 |

任务还应读取直接相关的需求、架构、计划、审核和源码。详细操作教程不在本文件重复：

- [WSL2 构建与部署手册](docs/design/24-WSL构建与部署手册.md)
- [Native 层与 SMB 设计](docs/design/11-Native层与SMB设计.md)
- [VA-API 硬解 POC](docs/design/28-VA-API硬解POC方案与构建记录.md)

## Local Codex 职责

Local Codex 负责在用户授权范围内完成基线确认、范围和风险判定、计划、独立审核、实现、验证、
证据整理、整改和完成报告。不得把开发 Agent 的口头结论、历史测试、历史 APK 或未提交代码当作
当前验收事实；不得越过用户明确的 Git、设备、数据或第三方仓授权边界。

## 工作模式

### 审核后提交模式（默认）

```text
分析 → 计划 → 独立计划审核 → 开发 → 测试 → 独立代码审核
→ 整改 → 本地验收 → 完成报告 → 停止等待用户审核
```

默认不 `commit`、不 `push`。只有用户明确批准后，才可按顺序执行 `commit → push GitHub`。

### 连续工作模式

仅在用户明确授权时启用。仅在已批准阶段和范围内连续执行：

```text
切片分析 → 计划 → 独立计划审核 → 开发 → 测试 → 独立代码审核
→ 整改 → 本地验收 → commit → push → 下一已批准切片
```

不得自动跨阶段。出现当前阶段完成、需进入新阶段、三级风险变化、修改冻结架构或需求、
`【架构冲突】`、`【计划冲突】`、`【外部条件阻断】`、范围外 P0/P1、必需测试失败、
真机门禁失败，或需要破坏性 Git、数据、设备操作时必须停止。禁止 force push 和自动 merge。

### 只读模式

只读模式用于项目、架构、计划、代码和证据审核，以及问题验证。不得修改业务代码、提交、推送，
也不得改变真实设备状态。

## 风险等级

| 级别 | 适用范围 |
| --- | --- |
| 一级 | 文档、小 Bug、测试、小型局部重构 |
| 二级 | 功能切片、P1、跨模块或重要行为变化 |
| 三级 | 新阶段或新需求、重大架构、SMB 协议或状态所有权、Native/JNI 核心生命周期、并发或锁模型、数据格式或持久化模型、Breaking API、播放器核心队列或状态机重大变化、安全边界重大变化 |

三级风险必须先完成 `A/B/C 方案 → 独立对抗审核 → 修订 → Local 可实施性审核 → 冻结`。
风险等级不直接授予 `commit` 或 `push` 权限；Git 权限始终由工作模式与用户明确授权决定。

## 独立审核

- 开发前：计划作者之外的独立审核视角检查范围、风险、验收、回滚、数据和设备边界。
- 开发后：独立代码审核检查需求符合性、可读性、架构、安全、性能与验证证据；先整改
  Critical 和 Required，再进入本地验收。
- 网页审核、GitHub Issue 冻结和最终验收流程以
  [AI 工程流程](docs/AI-ENGINEERING-WORKFLOW.md) 为准。

## 项目关键红线摘要

- 根仓是提交入口；未经明确授权不得修改、提交或推送 `github/libmpv`、`github/libsmb2`、
  `github/mpvKt` 等第三方仓。
- `192.168.192.159:5555` 永远是只读参考机；安装、停止应用、清数据、改配置、写媒体等操作
  只能在明确授权的 `192.168.192.159:5556` 上执行。
- 用户媒体不得静默删除；SMB 凭证、路径和跨根复制、移动、删除必须保护数据边界；不得为测试
  随意清除既有 5556 SMB 配置。
- JNI 生命周期、全局锁、浏览会话 generation、取消和稳定错误码必须保持；共享 Native 核心文件
  禁止多写 Agent 并行修改。
- 双指缩放期间禁止 seek、截图、解码、SMB I/O 与隐藏 UI 重绑；headless thumbnail 不得干扰
  主播放器。真实双指验收只认可真实设备人工证据。
- ADB 自动化不等于人工触控，Redroid 不等于实体 Android，短样片不等于长片性能，单次 SMB
  成功不等于故障矩阵完成，历史 APK 不等于当前 SHA，Debug APK 不等于 Release，Host Test
  不等于真机 PASS。

完整长期红线见 [项目覆盖层](docs/PROJECT-AGENT-OVERLAY.md)。

## 核心测试入口

按改动范围执行；以下是 Android 核心单测和 Debug 构建入口：

```powershell
Set-Location github/mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

Native、Candidate、QA、Host runner、Markdownlint、CodeGraph 与真机测试均按改动范围执行。未执行时
写 `未运行`；外部条件缺失时写 `【外部条件阻断】`；不得复用旧 SHA 的 PASS。

## Git 停止规则与完成报告

不经用户明确授权，不执行 `git add`、`git commit`、`git push`、force push、自动 merge、破坏性
Git 操作或设备/数据操作。提交前必须完成独立审核、相关验证、`git diff --check` 与暂存范围核对。

完成报告必须列出真实分支、基线 SHA、当前 HEAD、修改文件、治理或实现结果、验证结果、未运行项、
外部阻断、剩余风险、`git status --short`，以及 commit/push 是否执行。
