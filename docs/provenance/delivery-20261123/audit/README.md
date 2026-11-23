# 2026-11-23 全链路审核证据索引

日期：2026-11-23（Asia/Shanghai）。

固定代码基线：`ccba27f067d138cd4b6b9cd92bc27125f8aa723f`。

本目录支撑[审核报告](../../../superpowers/reviews/2026-11-23-full-chain-audit-chatgpt.md)与[分阶段交付计划](../../../superpowers/plans/2026-11-23-phased-delivery-plan-chatgpt.md)，记录可重放反例、身份核对、真实失败及环境限制。**它不是正式 Web B、实施 Freeze、当前 Android/真机或 Release PASS。**

## 1. 原件与范围

| 文件/目录 | 支持的事实 |
| --- | --- |
| [baseline.json](baseline.json) | 不可变提交、树、分支、21/7分叉与审核开始时的Issue/PR/Release/Actions数量；PR数不用于描述本轮提交后的状态 |
| [source-inventory.json](source-inventory.json) | 584份取得文件逐一匹配Git blob和SHA-256；210份主程序Java/Kotlin、48份JNI顶层文件、217份测试相关文件全部取得并核对 |
| [archive/README.md](archive/README.md) | 原始与便携重跑的事务反例、11个生产/测试/头文件输入身份、完整命令和输出 |
| [delivery/README.md](delivery/README.md) | 构建合同静态冲突、缺输入和候选链接、Python模块真实导入失败、Actions数量原响应 |
| [sanitizer/README.md](sanitizer/README.md) | 另一次sanitizer尝试的实际环境失败，未运行后续用例，无关闭检查重跑 |
| [local-document-review.md](local-document-review.md) | 文档独立复核和整改记录，仅用于本次文档提交 |

source-inventory记录的是审核输入的不可变旧字节；本PR随后更新的`PROJECT-PROGRESS.md`不是被测试产品源码。一个历史provenance中的FileOperationManager旧副本有行尾归一化差异，已明确排除，不参与任何行为实验。没有以下载数量宣称全部7,858个blob或第三方依赖已逐行审核。

本次使用GitHub API快照，并非用户工作站的git checkout；没有确认其最新未提交WIP。新的文档PR以固定开发HEAD为父提交，目标是当前开发分支，不包含源代码、构建配置、依赖、已有测试或设备变更。

## 2. 实际运行与解释

| 执行 | 原始结果 | 正确解释 |
| --- | --- | --- |
| 既有多卷事务Host套件 | compile/run exit0 | 该套件有限Host通过，无sanitizer，无SMB/JNI/设备证明 |
| 外来对象占用计划临时路径 | before=1、after=0，probe exit0 | 反例成功观察到误删，`EXPECTED_DEFECT_OBSERVED` |
| 关闭句柄后替换临时路径对象 | foreign_after=0、owned_after=1，probe exit0 | 外来对象误删且本事务对象另处残留，`EXPECTED_DEFECT_OBSERVED` |
| 来源闭合Python模块 | import exit1 / loader error | 缺仓库夹具，0业务用例执行，不能叫业务RED或PASS |
| archive_smb_io sanitizer尝试 | compile0 / run1 | LSan环境限制；后续10项NOT_RUN，不推断生产泄漏或ASan/UBSan通过 |

便携重跑只是将两份探针的include改为仓库可解析位置，运行器先后校验11份输入，原始结果另行保留。检测器退出0代表“发现预期的缺陷行为”，不能拿到修复后仍要求其绿色；正式整改阶段应将安全预期转成回归测试并绑定新Freeze。

## 3. 数据与设备边界

所有运行仅在本地新建临时目录使用合成文件，不连接SMB，不操作NAS、5555/5556、凭证或用户媒体。未构建APK、未运行Android/JNI、未安装应用、未做人工触控、未签发软件门。

两条事务反例需要具备相应临时目录写入能力的并发写入者；这是对象所有权错误证据，不是无需条件的任意文件删除结论。当前真实SMB调用链来自固定源码的静态核对，真实服务器矩阵留待批准阶段执行。

## 4. 复核入口

先查看archive与delivery各自README。便携Host运行器从仓库根执行，编译与合成文件只写入新临时目录，结果写入运行者明确指定的输出目录；11份输入有任何变化即拒绝运行。它固定用于本次未整改基线，不是允许跳过源身份检查的通用产品测试入口。

GitHub提交与PR本身提供最终远端文档身份。文档内不预造自引用commit SHA；下次审查先重新读取真实HEAD和PR差分，不能从本目录的历史基线推断未来分支未变化。
