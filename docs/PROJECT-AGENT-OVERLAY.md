# 项目覆盖层：Redroid NAS 视频播放器

<!-- 覆盖层保留命令、路径与阶段表长行，按文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1-V2 (2026-07-18—2026-07-28): 新增项目级规则与进度事实源入口，明确 5555 为只读参考机、5556 为新机；同步 V1.5/V1.6/HEADLESS 当前状态、最新审查入口和
  阶段退出门禁，删除已过期的 P0 冲突口径。
- V3 (2026-07-28): 同步 PROJECT-AUDIT-2 最终 499 项测试、5556 连续
  20 轮退出稳定性与下一切片 `V1.5-ACCEPTANCE-1`；明确 HEADLESS 仅剩
  性能对照和真实双指零 I/O 门禁。
- V4 (2026-07-28): 同步根仓 HEAD=`721e483`、V1.5-ACCEPTANCE-2 代码门禁
  与 79 suites / 513 tests；明确 root 2、M3-M9 和 M12 真机验收仍为 Required，
  并将 H4 Native 反斜杠语义从技术债清单移除。
- V5 (2026-07-28): 同步根仓 HEAD=`1d2042f`、79 suites / 520 tests、最新
  Native/APK 哈希和 5556 当前 APK 安装；明确 root 2、M3-M9 和 M12 仍为
  Required，新增 Native 根配置更新时失效旧浏览会话的代码门禁事实。
- V6 (2026-07-28): 同步 ACCEPTANCE-2 业务提交 `a9cad34`；代码、测试和
  终审文档已提交，79 suites / 520 tests 通过，Native/APK 哈希和 5556
  HomeActivity 装机证据保持有效；root 2、M3-M9 和 M12 仍为 Required，未 push。
- V7 (2026-07-28): 明确业务提交之后仅有事实源同步提交，避免把文档自身提交
  的哈希写成下一次提交的当前 HEAD；验收状态与 V6 保持不变。
- V8 (2026-07-29): 同步 V1.5-ACCEPTANCE-2 最终终审；M3-M9/M12 真机门禁、
  最终 APK 构建和 5556 总回归通过，V1.5-ACCEPTANCE-2 已 Closed；M10/M11
  PASS-WARN 与 R0-TIMELINE-PERF-4X 仍保持独立限制。
- V9 (2026-07-30): 同步关闭后对抗复审修复、562 项全量单测、WSL Native
  重建和 5556 冷启动/UI 烟测；取消/断网残留矩阵因 SMB 凭证缺失保持
  Required。该门禁关闭后，下一切片固定为 R0-TIMELINE-PERF-4X。
- V10 (2026-08-03): 同步 V131 提交 `d6d2e3f` 与技术债 B 的 755 项全量回归、
  WSL Native、5556 既有 SMB 配置保留、list/stat/4K 播放和生命周期证据；明确
  V1.5 取消/断网/超时/覆盖及 tmp/bak 矩阵已有历史验收，不因 SMB 已配置而重复清理
  或重测。技术债 B 代码门禁关闭，下一阶段进入外环 5 发布候选总测。
- V11 (2026-08-04): 同步 RELEASE-DEVICE-QA-1 `PASS-WARN`、代码终审 782 项回归和
  `e539d06`；下一阶段推荐 `RELEASE-PACKAGE-COMPLIANCE-1`，先关闭 NOTICE、第三方
  许可证、发布版本、签名边界与可重复构建记录，再扩展播放列表编辑。

> 通用流程在 `docs/agent-workflow/`。本文件只写本项目差异。

## 1. 身份

| 字段 | 填写 |
| --- | --- |
| 项目名 | Redroid NAS 视频播放器 |
| 覆盖层路径 | `docs/PROJECT-AGENT-OVERLAY.md` |
| 产品一句话 | 在 Redroid x86_64 上通过 SMB 播放 NAS 4K 高码率视频，加剪辑式固定中线时间线 |

## 2. 真源文档（Agent 必读）

| 角色 | 路径 |
| --- | --- |
| 索引与结论 | `docs/design/00-索引与结论.md` |
| 需求 PRD | `docs/design/06-产品需求规格PRD.md` |
| 推荐技术路线 | `docs/design/05-推荐技术路线.md` |
| 系统架构 | `docs/design/09-系统架构设计.md` |
| Android 模块设计 | `docs/design/10-Android工程模块设计.md` |
| Native 层与 SMB | `docs/design/11-Native层与SMB设计.md` |
| 硬解检测与回退 | `docs/design/13-Redroid硬解检测与回退设计.md` |
| 技术验证 APK 方案 | `docs/design/14-技术验证APK方案.md` |
| 分阶段开发计划 | `docs/design/16-分阶段开发计划.md` |
| 遗留盲点 | `docs/design/21-遗留盲点与未决项.md` |
| 进度状态（含 **Agent 踩坑备忘**） | `docs/design/23-项目进度与阶段状态.md` |
| WSL2 构建部署手册 | `docs/design/24-WSL构建与部署手册.md` |
| 候选播放器 POC | `docs/design/26-候选播放器横向POC报告.md` |
| 对抗性审核记录 | `docs/design/27-对抗性审核记录.md` |
| VA-API 硬解 POC | `docs/design/28-VA-API硬解POC方案与构建记录.md` |
| 当前进度事实源 | `docs/PROJECT-PROGRESS.md` |
| 当前对抗性审计 | `docs/superpowers/reviews/2026-08-04-release-code-audit-hotfix-adversarial-review.md` |

## 3. 基线命令

| 用途 | 命令 |
| --- | --- |
| 参考机（只读） | `192.168.192.159:5555`；禁止安装、停止、清数据和修改配置 |
| 新机安装与测试 | `D:\Dev\Android\sdk\platform-tools\adb.exe -s 192.168.192.159:5556 install -r <通用APK路径>` |
| mpv 构建 (WSL2) | **必须** `wsl -d Ubuntu`；见 `docs/design/24-WSL构建与部署手册.md` + 文档 23「Agent 踩坑备忘」 |
| vainfo 检查 | `adb shell vainfo` |
| intel_gpu_top | `adb shell intel_gpu_top`（需 root） |

## 4. 红线与硬门禁

- **界面强制简体中文**（PRD V12）：用户可见文案默认中文；不跟随系统 `en-US`；新增 UI 禁止只写英文硬编码
- **底座已冻结为 mpv-android 单底座**（2026-07-14 决策）；LibVLC 路线已放弃（官方 AAR 仅软解、UI 不符合剪辑式时间线需求），poc-libvlc 冻结为只读历史
- libmpv 底座已冻结；新增依赖须保持 JNI 边界、回归测试和真机证据
- 硬解证据要求：证据1（解码器名）+ 证据2（稳定帧）必须齐全；证据3（intel_gpu_top）在 fnOS SSH 不可得时，允许以"CPU 对比 + GPU 频率 + 稳定帧"作为部分闭环判据，但必须在底座冻结决策中显式标注此例外
- 5 秒样片 liveness 不等于流畅度/硬解判定，长片测试必须用 ≥5 分钟真实文件
- 真实 SMB 长片测试是底座冻结的前置条件
- 禁止擅自 push；git 操作仅在用户明确要求时执行
- 双指缩放期间禁止 seek、截图、解码、SMB 请求和双时间线/HUD 重绑；真实双指验收只能在 `192.168.192.159:5556` 完成。
- 5556 已有 SMB 配置必须原位保留；禁止 uninstall、`pm clear` 或为测试重建根配置。取消、断网、超时、覆盖及 tmp/bak 残留矩阵只在相关实现再次变化或出现新失败时重跑。
- 当前阶段与阻断项只以 `docs/PROJECT-PROGRESS.md` 为准。

## 5. 阶段顺序与切片

| 阶段/切片 ID | 范围 | 退出/硬门禁 | 建议主工作流 |
| --- | --- | --- | --- |
| ~~P0-B-1 LibVLC AAR 嵌入~~ | ~~LibVLC AAR 嵌入~~ | ✅ 已完成（软解通过，硬解证伪，路线放弃） | — |
| ~~P0-B-2 LibVLC 内建 SMB~~ | ~~LibVLC SMB~~ | ❌ 已删除（LibVLC 路线放弃） | — |
| ~~P0-B-3 LibVLC 时间线评估~~ | ~~LibVLC 时间线~~ | ❌ 已删除（LibVLC 路线放弃） | — |
| P0-A-1 mpv VA-API 构建 | WSL2 补 VA-API 特性构建 x86_64 APK | ✅ 已完成（vaapi-copy 确认） | — |
| P0-A-2 mpv VA-API 硬解证据 | 本地 4K + 解码与稳定证据 | ✅ 已完成；GPU 频率替代证据已接受 | — |
| P0-A-3 mpv libsmb2 库集成 | libsmb2 交叉编译 + stream_cb 注册 + 本地流验证 | ✅ 已完成（libsmb2.a x86_64 + nassmb://local/ 播放+硬解正常） | — |
| P0-A-3a SMB 登录配置界面 | SMB 配置 Activity + SharedPreferences 存储 + JNI 凭证传递 + libsmb2 真实连接 | ✅ 已完成（4K HDR杜比视界片源通过nassmb://smb/成功播放） | feature-addition |
| P0-A-4 mpv 时间线预评估 | seek、缩略图、双实例 | ✅ 底座评估完成；性能闭环转 HEADLESS 切片 | — |
| P0-C-1 真实 SMB 长片 | mpv 单底座：真实 NAS 4K ≥5min + seek + 断线 | ✅ 已完成（4K HDR杜比视界片源nassmb://smb/播放验证通过，音视频同步正常） | code-review-bugfix |
| P0-C-2 底座冻结决策 | mpv 单底座冻结决策 + 更新全文档 | ✅ 已完成（mpv单底座冻结，P0全部通过） | documentation-and-adrs |
| V1 基础播放器 | PlayerCore 实现 + SMB 浏览 + 播放闭环 | 可安装 APK + 测试报告 | feature-addition |
| V1-UI-1 文件浏览器 | 本地+SMB统一浏览器（V3.5屏①-⑫）：快速访问/多选/长按菜单/搜索/回收站/视图排序/路径导航 | 文件浏览+单击播放+多选操作+搜索可用 | feature-addition |
| V1-UI-2 播放界面 | 播放器UI（V3.5屏⑬-㉑）：时间置顶+5列控制+调速预设+进度条拖动+手势三分区+菜单面板 | 播放/暂停/seek/调速/手势/音轨字幕/比例旋转可用 | feature-addition |
| V1-UI-3 设置与诊断 | 设置页+诊断HUD+媒体信息+解码模式+SMB根管理+打开方式（V3.5屏㉒-㉛） | 设置可保存+诊断显示+SMB根可编辑+Intent可打开 | feature-addition |
| V2 固定中线时间线 | 时间模型 + 缩略图 + 预览实例 | 时间线可交互 + 降级回退 | feature-addition |
| V1.5-ACCEPTANCE-2 文件操作验收 | 跨根复制/移动、递归、冲突、取消、断线、串行、播放限流与 UI | ✅ M3-M9/M12 真机矩阵与最终总回归通过；M10/M11 保留 PASS-WARN | verification-before-completion |
| V1.6 轨道偏好 | 字幕、音轨、外挂匹配 | ✅ `333b353` Closed | — |
| HEADLESS 性能闭环 | 独立抽帧与手势零 I/O | ✅ 核心 Closed；80–100 GB 长窗口按用户要求 Deferred | performance-optimization |
| V1.7-A 本地播放历史 | 本地历史、断电续播与播放器删除 | ✅ 主要门禁通过；删除失败/停止超时保留已接受 PASS-WARN | code-review-bugfix |
| V1.7-B 云端增强 | 云端同步与多设备续播 | Deferred（最低优先级） | feature-addition |
| TECH-DEBT-B | SMB 稳定错误码、raw 复合请求所有权与 Activity UI/命令生命周期门 | ✅ 代码门禁 Closed；故障注入与物理长按为 PASS-WARN | refactoring |
| RELEASE-DEVICE-QA-1 | 最终包、核心旅程、配置保留与差异化总回归 | ✅ `PASS-WARN`；代码门禁通过，PiP/多窗口与外部删除保持既定 `NOT_RUN` 边界 | full-product 验证段 |
| RELEASE-PACKAGE-COMPLIANCE-1 | 第三方许可证/NOTICE、源码提供、版本/ABI/签名边界和可重复构建记录 | 推荐下一阶段；完成前不得把 Debug APK 宣称为正式分发包 | feature-addition |
| V2-PLAYLIST-EDIT-1 | 现有播放列表增加删除和拖动重排 | 发布合规后候选；不得破坏媒体代次、历史提交或后台播放 | feature-addition |

## 6. 外环 5 总测清单

| Agent | 职责 |
| --- | --- |
| T1 功能 | SMB 多根浏览 → 播放 → 时间线 → 预览 全旅程 |
| T2 内容/门禁 | 4K 硬解三项证据 + 许可证审计 + 构建可复现 |
| T3 性能 | 复用已通过的长播/Seek/双指证据，只补当前变更影响的性能差异；80–100 GB 窗口继续 Deferred |
| T4 平台专项 | Redroid 容器稳定性 + /dev/dri 透传 + 音频输出 |

## 7. 并行禁区

- `docs/design/` 下设计文档：禁止多 agent 并行修改同一文件
- `PlayerCore` 接口定义：冻结前禁止多 agent 同时修改
- `docs/design/23-项目进度与阶段状态.md`：进度更新必须串行
- `docs/design/27-对抗性审核记录.md`：审核记录必须串行追加

## 8. Git / 发布

- 默认：切片 commit 后不 push，除非用户明确要求
- 未提交代码不得写入进度当完成：是
- commit message 用中文
- 文件一律保存为 UTF-8（无 BOM）
