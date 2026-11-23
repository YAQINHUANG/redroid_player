# 归档事务 Host 审核证据

本目录保存 2026-11-23 只读审核 A01 的两条生产事务反例，以及既有 Host 套件的控制结果。

- 仓库：YAQINHUANG/redroid_player。
- 固定代码基线：`ccba27f067d138cd4b6b9cd92bc27125f8aa723f`。
- 当时分支：`codex/tl-perf-01-stage1-20260903`。
- 适用范围：生产事务 C++ + 仓库既有实际本地文件 fixture。
- **没有执行 Android、JNI 调用、SMB、NAS、设备、sanitizer 或 Release 验收。**
- 本地独立证据复核不是正式 Web A、Web B、Freeze 或实施放行。

## 结果如何解释

| 对象 | 记录结果 | 含义 |
| --- | --- | --- |
| 既有 archive_volume_transaction_test.cpp | HOST_ONLY_PASS | 仅这个现有 Host 套件运行通过 |
| 外来对象占用预定临时路径 | EXPECTED_DEFECT_OBSERVED | 排他创建失败后，真实事务 abort 删除该外来对象 |
| 临时句柄关闭后同路径被替换 | EXPECTED_DEFECT_OBSERVED | 真实事务 abort 删除替换文件，原任务文件仍在别处 |

两条反例检测程序的退出码 0，表示“预期的缺陷已观察到”，不是产品正确，也不是两项产品 PASS。外来替换是本地 fixture 中的受控注入；真实 SMB/JNI 调用链另经源码串联，没有宣称在用户 NAS 实测发生数据损失。

正常共享情境中的触发前提是另一个具有目录写入权限的参与者能占用/替换相关临时名称。随机任务名降低偶然碰撞概率；本报告没有证明无需前提即可删除任意用户文件。

## 文件

- [source-inputs.json](source-inputs.json)：11 个生产源码/头文件/既有测试 fixture 的固定字节大小、SHA-256、Git blob；也记录两份探针原始/便携版的 SHA-256 和唯一 include 路径变换。
- [archive_foreign_temp_probe.cpp](archive_foreign_temp_probe.cpp)：未创建成功的临时路径外来对象反例。
- [archive_replaced_temp_probe.cpp](archive_replaced_temp_probe.cpp)：close 完成后注入同路径替换的反例。
- [run-host-probes.py](run-host-probes.py)：不依赖 scratch 绝对路径的便携运行器。
- [original-host-results.json](original-host-results.json)、[original-host-results.log](original-host-results.log)：第一次证据收集运行的原始结果，逐字节保留；其中的 scratch 绝对路径和旧运行器 hash 是当时执行事实，不是便携入口。
- [portable-rerun/portable-host-results.json](portable-rerun/portable-host-results.json)、[portable-rerun/portable-host-results.log](portable-rerun/portable-host-results.log)：便携版实际重跑的完整命令、环境、退出码、标准输出及运行前后输入身份。
- [local-evidence-review.md](local-evidence-review.md)：A01/A05、归档覆盖数字与范围的本地独立证据复核；不冒充正式 Web B。
- [SHA256SUMS](SHA256SUMS)：本目录交付文件的 SHA-256（清单不含自身）。

原始反例与便携反例仅替换一行 include：
`../redroid_player/github/mpv-android/app/src/test/cpp/archive_volume_transaction_test.cpp`
变为 `archive_volume_transaction_test.cpp`。运行器以仓库测试目录为 include 搜索路径，仍编译同一份仓库 fixture，未复制或修改生产/原有测试源码。

## 重现

需要 Linux/POSIX、Python 3.9+ 和支持 C++17 的 g++。不下载安装依赖。便携指仓库位置可以变化，不声称适用所有编译器/操作系统。

从仓库根运行：

```sh
python3 docs/provenance/delivery-20261123/audit/archive/run-host-probes.py
```

默认将新结果写入一个新的临时目录并打印路径；编译产物和合成文件在另一个私有临时目录中运行，结束后删除。也可显式指定一个新的结果目录：

```sh
python3 docs/provenance/delivery-20261123/audit/archive/run-host-probes.py --output-dir /tmp/redroid-archive-new-evidence
```

运行器拒绝覆盖既有结果，构建前及运行后核验全部 11 个仓库输入的 SHA-256 和 Git blob。任何输入与固定基线不符，都停止，不继续构建；没有换基线或关闭校验的开关。文档提交会改变仓库 HEAD，脚本仍严格按这 11 个基线源码的字节验证，不能因此把新的文档 HEAD 当作已验证产品 SHA。

本目录已保存的便携重跑命令是：

```sh
python docs/provenance/delivery-20261123/audit/archive/run-host-probes.py --output-dir docs/provenance/delivery-20261123/audit/archive/portable-rerun
```

该目录已有证据，后续重跑应使用默认新临时目录或不同输出目录。详细三条编译/运行命令见重跑 log；其中单文件探针链接使用 function/data sections 和 gc-sections，仅去掉 include 带入但没有调用的旧套件函数，不改变生产事务逻辑。

## 整改与权限边界

这是固定坏基线的审计重现工具。修复后的源码会被固定输入校验拒绝，属于预期；整改阶段需要依正式审核/Freeze 建立对应回归，不能编辑此历史证据的预期结果或输入 hash 来宣称修复通过。

本目录新增内容只用于证据重现与复核。没有修改生产/既有测试源码，没有创建新正式 Issue、推送、合并、访问设备或改动任何用户文件。

