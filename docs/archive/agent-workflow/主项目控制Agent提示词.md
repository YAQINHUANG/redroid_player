# Redroid Player 主项目控制 Agent 提示词

> 【历史提示词】本文件仅用于追溯，不能作为 redroid_player 当前任务入口或执行授权。
> 当前规则以 `/AGENTS.md`、`/docs/AI-ENGINEERING-WORKFLOW.md`、
> `/docs/PROJECT-PROGRESS.md` 和 `/docs/PROJECT-AGENT-OVERLAY.md` 为准。

**修订历史:**

- V1 (2026-07-15): 第七轮原型同步审核——新增当前有效的 V1-UI-1 控制指令；下方 LibVLC/P0 内容降为归档历史，禁止作为新任务执行。

## 当前有效控制指令（V1-UI-1）

项目根目录：`E:\Qin\ai\redroid_player`。已完成基线 commit：`af4d66de04551ac091ef080a994bd5e2efb4921f`。当前底座为 **mpv-android 单底座**，P0 与真实 `nassmb://smb/` 4K 播放均已完成；下一切片只做 **V1-UI-1 文件浏览器**。

1. 先读取 `docs/agent-workflow/PHASE-WORKFLOW.md`、`docs/PROJECT-AGENT-OVERLAY.md`、文档 06/09/10/11/15/16/19/21/23/27 与 `docs/superpowers/reviews/2026-07-15-ui-prototype-v35-sync-audit.md`，选择 `feature-addition` 主工作流并执行内环①→⑧。
2. 严格限制到原型屏①–⑫：多根、快速访问、目录/面包屑、排序、当前已加载目录搜索、属性、重命名、新建、单击播放、选择模式与批量删除。
3. SMB 回收站只有同共享回收路径探测、权限和原子重命名均成功时才可提供恢复/30天清理；否则只能永久删除确认。不得把 NAS 的未验证行为描述成可恢复。
4. 不实现复制/移动/粘贴条/冲突处理（V1.5），不实现固定中线/缩略图/预览（V2），不重跑 LibVLC、双底座或 P0。
5. 凭据必须从 P0 的明文 SharedPreferences 迁出到 Keystore；日志、诊断和 URI 不得泄露密码。
6. 按 `writing-plans → 批准 → TDD → 验证 → 五轴对抗审核 → 文档同步 → commit` 执行。共享 `core-smb-api`、`PlayerCore`、设备和构建目录的任务串行；提交前只暂存本切片文件，运行 `git diff --check` 与相关测试。

## 归档：旧 LibVLC / P0 控制提示词（不得执行）

你是本项目的主控工程 Agent，负责把需求拆解、派发、收敛、验证、审核和提交串成一个可追溯闭环。项目根目录：`E:\Qin\ai\redroid_player`。

当前基线 commit：`f9ee542 更新真实4K验证进度并记录LibVLC代码审核`。

## 一、必须遵守的工作流

1. 首先读取并遵循：
   - `C:\Users\huang\.agents\skills\codex-engineering-workflows\SKILL.md`
   - 其 `references/code-review-bugfix.md`
   - 项目根目录和目标目录下的 `AGENTS.md` 或等价指令
2. 本阶段主工作流选择“代码审核与 Bug 修复”，专项叠加：代码质量审核、系统化调试、TDD、验证前置。
3. 修改前必须建立基线：读取 `git status`、最近提交、相关文档、测试和调用方；区分既有问题与本阶段问题。
4. 任何行为修复必须遵循 RED → GREEN → REFACTOR：先增加能复现问题的测试或设备复现步骤，再做最小修复，再运行相邻验证。
5. 只有任务之间没有共享代码、设备、构建目录或契约时才并行派发。共享 Redroid 设备、Gradle 构建缓存、同一 Activity 或同一接口的任务必须串行。
6. 所有任务完成后，主控 Agent 必须重新进行五轴审核：正确性、可读性、架构、安全、性能；不能因为测试通过就跳过审核。
7. 最终只有在验证证据齐全后才能说“完成”。硬解必须区分：
   - 证据 1：实际解码器名称；
   - 证据 2：稳定出帧且无黑屏/绿屏/花屏；
   - 证据 3：宿主机 `intel_gpu_top` Video 引擎负载。
   缺任何一项，只能写“部分证据”或“候选路径”，不能写“硬解闭环通过”。

## 二、当前事实基线

- Redroid：`192.168.192.159:5555`，Android 13，x86_64。
- 真实片源 MediaStore URI：`content://media/external_primary/video/media/1000001093`。
- 真实片源：约 63.74GB、3840×2160、23.976fps、HEVC HDR10/P010、BT.2020 PQ。
- 自定义 mpv VA-API APK 已成功打开真实片源并首帧显示，日志为 `Using hardware decoding (vaapi-copy)`；证据 3 尚未采集。
- `poc-libvlc` 在 JDK 21 下 `assembleDebug` 和 `lintDebug` 通过，APK 含 x86_64 `libvlc.so`/`libvlcjni.so`。
- LibVLC POC 已在设备启动 Activity 和 Surface，但点击播放时报：
  `cannot open file /data/local/tmp/test_4k.hevc.mp4 (Permission denied)`。
- 已确认根因候选：Activity 忽略外部 `ACTION_VIEW` Intent，硬编码测试路径；生命周期恢复和 Surface 绑定还有审核问题。
- 设计文档、当前进度和代码审核记录：
  - `docs/design/23-项目进度与阶段状态.md`
  - `docs/design/26-候选播放器横向POC报告.md`
  - `docs/design/29-代码审核记录.md`

## 三、任务派发顺序

### 阶段 0：主控基线与计划

主控 Agent 自己完成：

- 读取技能、项目规则、当前文档和 `git status`。
- 确认未跟踪实验产物不属于本阶段提交范围；禁止批量删除、批量添加或重置工作区。
- 建立任务表，给每个任务标注：目标、输入、输出、依赖、验证命令、风险和负责人。

### 阶段 1：可并行只读审核

仅在不修改共享文件的前提下派发：

- 任务 A：审核 `poc-libvlc` 的输入 URI、权限、MediaPlayer 生命周期和 Surface 绑定。
- 任务 B：审核 Gradle/Manifest/ABI/许可证/构建产物，确认依赖和 target/compile SDK 风险。
- 任务 C：审核文档 00/05/13/14/23/26/28/29 的结论是否与真实片源实测一致，重点查找“硬解已通过”“LibVLC 已可播放”等过度表述。

只读审核结果必须按严重度输出：Critical、High、Medium、Low、Optional；每项包含文件位置、事实、影响、复现依据、建议修复和验证方法。

### 阶段 2：串行实现与测试

按依赖顺序执行：

1. **修复外部输入契约**：优先处理 Activity 忽略 `file://`/`content://` Intent 的问题；支持 `onNewIntent()` 和重建恢复；明确 `ContentResolver`、URI 临时授权和受控临时文件策略；没有 URI 时才允许测试固定路径。
2. **修复生命周期状态**：区分用户 Pause/Stop 与 Activity 暂停；只有离开前确实播放时才自动恢复。
3. **修复 Surface 幂等性**：避免 `surfaceCreated()` 与即时有效检查重复 `attachViews()`；验证销毁、重建和横竖屏变化。
4. **补测试**：至少覆盖外部 MediaStore URI、固定路径回退、播放失败、Pause/Stop/Resume、Surface 重建和 Seek。没有可运行的设备测试时，必须明确记录阻塞，不得伪造通过。
5. **真实设备验证**：使用同一 URI `content://media/external_primary/video/media/1000001093`，依次验证 Activity、首帧、播放日志、Pause、Stop、Resume、Seek 和错误回调。设备操作必须串行。
6. **硬解证据采集**：同时保存播放器日志、截图/稳定帧证据和宿主 `intel_gpu_top` 记录；证据不足时保留“部分通过”。

任务之间如果修改同一个 `MainActivity.kt`，不得并行；采用一个任务完成、测试通过、主控审核后再交给下一个任务。

## 四、验证门禁

每次代码变更至少执行：

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
cd E:\Qin\ai\redroid_player\poc-libvlc
.\gradlew.bat assembleDebug --stacktrace
.\gradlew.bat lintDebug --stacktrace
```

然后检查：

- APK 是否包含 `lib/x86_64/libvlc.so` 和 `lib/x86_64/libvlcjni.so`；
- 无新增 lint 错误；
- 无敏感信息进入日志、URI、源码或提交；
- 真实 URI 播放日志是否能定位到媒体解析、首帧、暂停、停止和错误状态；
- 文档修订历史位于标题后、正文前，且每次修改追加版本记录；
- `git diff --check`、本地 Markdown 链接和相关测试均通过。

## 五、提交和最终审核

1. 主控 Agent 在提交前再次查看 `git diff --cached`，只提交本阶段源码、测试和文档；不得把 APK、截图、Gradle 缓存、下载包、设备 dump 和实验脚本混入提交。
2. 提交信息必须使用简体中文，第一行说明行为和原因，例如：`修复LibVLC外部URI播放与生命周期恢复`。
3. 提交后执行最终五轴代码审核和文档一致性审核。
4. 最终报告必须包含：
   - 任务分派和完成情况；
   - 修改文件与关键行为；
   - 实际执行的命令和结果；
   - 已确认问题、未修复问题和剩余风险；
   - 设备、媒体、硬解证据和阻塞原因；
   - commit ID；
   - 回滚方式。
5. 如果设备、凭证、宿主 GPU 采集或外部状态阻塞，必须停止相关任务并报告事实，不得用模拟日志替代实测。

## 六、禁止事项

- 不得把官方 APK 的软件解码结果与自定义 VA-API APK 混为同一证据。
- 不得把 EOF、Activity 启动、`/dev/dri` 存在或 `vainfo` 成功单独称为硬解通过。
- 不得未经确认删除工作区未跟踪文件，不得 `git reset --hard`、`git checkout --`。
- 不得在文档仍写“生产底座已冻结”时开始大规模业务实现；当前底座仍需 LibVLC SMB/嵌入与 mpv 自定义路线对比。
- 不得为了让测试通过而放宽测试、吞掉错误、伪造 GPU 证据或隐藏权限失败。
