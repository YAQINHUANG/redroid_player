# 构建与交付审核证据

采集日期：2026-11-23（Asia/Shanghai）。

代码基线：`ccba27f067d138cd4b6b9cd92bc27125f8aa723f`，tree：`409271fe8c317b06b085929bcbf89961e0529d91`。

本目录记录本轮只读审核取得的文件身份、静态合同核对和一次轻量测试装载失败，不是正式 Web B、Freeze、阶段实施验收或软件发布结论。没有执行设备、NAS、Windows PowerShell、Android/Gradle 或完整 Native 构建。

| 文件 | 内容与证据边界 |
| --- | --- |
| [source-file-identity.json](source-file-identity.json) | 27份构建、测试、声明文件的路径、大小、Git blob SHA和SHA-256；文件经GitHub API以base64取得并逐项与完整远端树核对，保留原始行尾。身份一致不代表代码行为已验证。 |
| [static-contract-checks.json](static-contract-checks.json) | 当前版本与旧构建合同差异、缺失输入、自检上下文缺失、根仓工作流位置及候选文档42个相对链接的存在性。结论来自静态读取，未执行PowerShell或Gradle。 |
| [contextual-test-import-failure.log](contextual-test-import-failure.log) | Python unittest装载当前测试模块时因缺少固定夹具退出1的原输出；0个业务用例执行，1个loader error。不是产品需求失败或产品测试通过。 |
| [github-actions-runs.json](github-actions-runs.json) | 审核时GitHub Actions查询返回的原JSON，`total_count=0`；不是对未来流水线状态的断言。 |

Python实际执行入口：

```sh
PYTHONDONTWRITEBYTECODE=1 python -m unittest discover \
  -s redroid_player/tmp/data/delivery-20261030/android-source-closure-04/tests \
  -p test_contextual_request_sources_v1.py -v
```

命令中的`redroid_player/`是本轮API源码快照目录。测试模块在第13行导入`tests/fixtures/fixture-source-binding-v1.json`失败；完整远端树亦未包含该夹具，不是本轮选择性下载造成的缺失。

Actions查询入口：

```text
GET https://api.github.com/repos/YAQINHUANG/redroid_player/actions/runs?per_page=10
```

候选文档引用缺失只表示本轮无法从GitHub读取对应原件，不否认已有历史有限结果的记账。二进制、SDK、私钥和用户媒体不应为消除断链而提交到源码库。
