# 本地整改与版本身份复核归档（V332增量）

**修订历史:**

- V1 (2026-10-25): 归档V331时点的取消、URI、Core、Native helper、SOURCE_READ与S8身份复核证据。
- V2 (2026-10-25): 增补Home完整QA与有限接纳、SOURCE_READ GREEN、S8 selftest边界、设备版本预封及当前未关闭门。

## 归档范围

本版只增量记录V332时点证据；V331的[README](README.md)和[manifest](manifest.json)原样保留。当前状态以[PROJECT-PROGRESS.md第25节](../../../PROJECT-PROGRESS.md)为准，逐文件来源、SHA-256与字节数见[manifest-v2.json](manifest-v2.json)及[copy-index-v2.json](evidence/v332/copy-index-v2.json)。

## 当前有限结果

- **Home显式启动。** `classes-green-05` 定向10项全过；无过滤 `full-qa-02` 为180类、1273个独立方法，0 failure、0 error、0 skipped。旧1263项无缺失，新增10项；LocalDelete 19项、Wiring 23项均通过。作者外复核V2为0 Critical、0 Required、0 Optional，Root接纳 `PASS_LIMITED_HOME_BEHAVIOR_AND_FULL_HOST_QA`。这只证明本地Host/Robolectric范围，不证明真实后台服务、系统任务栈、provider权限、Native新包、签名或设备行为。早期夹具和容器失败原件仍按原状态保留。
- **SOURCE_READ。** 原始 `source-read-red-02` 在ZIP-INSPECT初始source `pread` 后将NETWORK 7映射成103，真实RED保留。修后定向与完整Host 17段通过；FORMAT 32、AUTH 12、CJK、OpenCancel 4及SOURCE_READ 8通过，原测试期待未换。作者外最终复核0/0/0，Root有限接纳 `PASS_LIMITED_INITIAL_SOURCE_READ_NATIVE_HOST`。范围只覆盖已验证的初始source READ错误映射；后续解码READ、Android Native/APK、设备、NAS与最终交付未因此验收。Issue #29仍OPEN。
- **S8身份与自检。** `controls-04` 的47项受控策略通过，前两轮夹具错误和 `controls-03` 34项记录保留。三个真实prepare输出被真实环境消费者接纳，但包/key摘要读取处于受控边界；`selftest-full-02` 执行36项，检查41个构建合同项和4项原symbol控制。作者外复核V2为0/0/0，结论仅限profile/selftest/helper证据，不代表三模式构建。测试后4个Debug副本已精确清理，共10408字节，源未变。
- **Native helper后续阻断。** 新的只读排序探针比较真实48项JNI文件清单，在PowerShell文化排序与Python ordinal排序之间发现4处顺序差异；记录状态仍是“正式行为RED待运行”，实际封包/prepare尚未执行。旧helper复核结论仅适用于旧摘要；窄修正与新复核待完成，不删除或放宽消费者安全守卫。真实三模式构建和新APK尚未发生。
- **Core基底轨迹准备。** Root授权的单次基底准备已观察到compile、trace与outer exit均为0，进程组已回收，耗时约2.16秒；公开提示在demux保持期间未命中。结果仅为 `PREPARATION_ONLY_TRACE_OBSERVED`，因果业务RED/GREEN仍为 `NOT_RUN`。
- **设备版本预封。** 新地址 `192.168.3.65` 的5551和5556只读包版本均为4046、`2026-04-25-release`；5555未列出。计划8047高于已读最大版本，但因5555无读回仍为 `UNKNOWN_INCOMPLETE_ENDPOINT_READBACK`。PackageSignatures只提供元数据，实际证书未核验；未安装或拉取包。旧 `192.168.192.159:5555` 仍永远只读。
- **Issue时序。** 登记记录显示#29和#30均OPEN；登记发生在整改已部分推进后，因此不倒填为先行冻结。记录同时注明登记时Home生产尚未修改。
- **CodeGraph只读同步。** Root提供的只读状态为13626 files、176191 nodes、436940 edges、505.62 MB/WAL；Home测试入口与最新full-QA XML命中。原数据库和watcher保留，未重建或删除索引。此项是索引状态核对，不是测试结果。

## 未关闭门

- 中文密码RAR及同一归档多卷样本仍 `NOT_READY`；本轮有限公开来源检索没有找到同时满足密码、卷关系和明文预期的上游夹具，详见[研究记录](evidence/v332/rar-fixture-source-research-v1.json)。
- R0固定静态兼容接纳仍标记 `LEGACY_STATIC_COMPAT_ACCEPTED_SOURCE_NOT_PROVEN`；prefix历史来源未证明。Core、Timeline业务机制、AndroidTest中19个故障占位、真实设备与人工验收仍开放。
- Candidate、新包、RC、Final尚未建立：`GATED_CANDIDATE_SHA=NOT_CREATED`，`UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED`。80–100GB/HWC继续按原决定延期。

## 证据与文件属性

V332增量目录含303个逐字节复制的原始文本证据文件，其中182份JUnit XML（完整QA 180份、定向Home 2份）；每份副本的长度和SHA-256与来源文件逐一核对。未复制APK、SO、source.zip、源码、截图、缓存、密钥或凭据；失败原件继续保留在原路径。

Root新增的`.gitattributes`例外只为本目录正式Markdown设定LF和正常空白检查，适用于本文件；它不改写 `tmp/data` 原证据或归档副本。原始证据继续按项目规则保留字节，V1归档未被覆盖。
