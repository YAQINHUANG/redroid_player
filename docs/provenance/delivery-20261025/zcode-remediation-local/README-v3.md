# 本地整改证据归档说明 V3

**修订历史:**

- V1–V2 (2026-10-25): 归档V331与V332时点的本地有限结果、历史分类及原始文本证据；原文见[README](README.md)和[README-v2](README-v2.md)。
- V3 (2026-10-25): 追加QaSeam首轮QA构建离线依赖失败、profile1身份、SourceSort与consumer复核、全局缓存来源、只读设备准备及当前未关闭门。

## 归档范围与身份

V3只记录本轮V333失败检查点。README、manifest、README-v2和manifest-v2均保留原字节；本版的逐文件来源、字节数和SHA-256见[manifest-v3](manifest-v3.json)及[evidence copy index](evidence/v333/copy-index-v1.json)。

本轮根仓分支为codex/tl-perf-01-stage1-20260903，HEAD为f61c4c85ff136da74c97b311d46d36390cf4d0b9，工作树含未提交源文件。失败QaSeam profile1源身份为2167个源文件、168983135字节，package SHA-256为64549d1abbe4567bbc0f696e3b4b40409cd6d58ed1203c294096e25c57af3c76；source-package-lock SHA-256为6c9ddb723b644570f922c73a4d7a2c109233e9dd61460073cf076c0f62640d49。两种摘要各自标识profile1的包和锁，不是候选身份。source.zip与大锁文件保留在tmp原路径，本次未复制；任何后续profile都须新封包、新锁并重新绑定。

## QaSeam构建首错

源准备阶段实际outer/child退出码均为0，结果是PREPARED_ONLY_NOT_TEST_PASS。其后build-qa-01在Gradle的:app:mergeDefaultQaJavaResource失败：:app:defaultQaRuntimeClasspath离线缺少com.google.guava:listenablefuture:1.0/listenablefuture-1.0.jar，原始Gradle错误位于build-raw.log第474–475行。

raw child、executor actual、child和launcher outer退出码均为1；guardError为空，子进程已退出、heavy已释放，build结果为FAILED_NOT_PUBLISHED。fresh x86_64 Native组件单独完成，exit 0、SHA-256为8DDA8A49C55DE3E5E05309E88B9D1A8F0A0DA2E0EE53E90B54DF7C2A1C997AC6；source Native added/changed均为0。没有QA app/test APK或构建成功发布manifest，APK身份/签名未执行，设备操作为NOT_RUN。Native成功不构成QA APK通过；本次属于离线依赖输入缺失，不是产品行为RED。

## SourceSort与隔离consumer

已保留原始排序RED，不把它改写为通过。修正后SourceSort组件14项检查、0失败；完整未修改verify_inputs consumer的4项隔离控制通过；原行为回归10项与launcher回归8项均exit 0。作者外排序增量审核为PASS_BOUNDED_SOURCE_SORT_FIX_AND_ISOLATED_FULL_CONSUMER，0 Critical/0 Required/0 Optional。

这些结果仅关闭当前排序合同与隔离consumer范围。profile1确有prepare exit 0，但仍只是PREPARED_ONLY_NOT_TEST_PASS；后续QA app构建在依赖解析阶段失败。早先Root的48项排序反例已保存在[evidence/v332](evidence/v332/native-identity/governance/root-source-sort-probe-v1.json)，本版不重复复制。

## 离线依赖诊断

只读诊断在Linux和Windows两个global Gradle缓存中找到相同JAR，大小3149字节、SHA-256为e4ad7607e5c0477c6f890ef26a49cb8d1bb4dffb650bab4502afee64644e3069，版本目录/descriptor为9.3.1。失败使用的正式缓存与Home JVM cache只有POM，仍缺JAR。状态为FOUND_LOCAL_EXACT_VERSION_INPUT_CANDIDATES_NOT_APPLIED；没有把global JAR复制进正式缓存、没有下载依赖、没有重跑。xhigh正在准备最小新执行profile，尚未修复或验证。

## 设备、RAR与Core状态

只读设备准备记录5551和5556在线，安装的仍是versionCode 4046、versionName 2026-04-25-release旧包；5555未列出，未安装新包。此项仅是设备元数据准备。

用户表示暂时没有可用中文密码多卷RAR样本，也没有许可确认；状态为NOT_READY_REQUIRED_REAL_FIXTURE_UNAVAILABLE，不是延期验收或PASS。Core causal-red-plan-v2仍为待独立审核和Root C4 GO；本次因QA构建首错暂停，未执行因果业务RED/GREEN。V332中的Core基底准备trace原件继续留在上一版归档。

## 未关闭门与归档边界

GATED_CANDIDATE_SHA=NOT_CREATED，RC/Final未完成，UNATTENDED_MULTI_ENDPOINT_DELIVERY=BLOCKED。V333是失败时点和有限范围证据，不代表软件全部完成、设备通过或最终交付。

本增量复制58份原始文本证据，共345416字节；原始来源与归档副本逐项比对字节数和SHA-256。未复制APK、SO、ZIP样本、source.zip、完整source-package-lock、大型cache metadata、缓存、测试脚本、源码、截图、密钥或凭据。V1/V2档案和失败profile1的源文件保持原样。现有.gitattributes规则已覆盖此处新增正式Markdown；本轮未修改属性文件或原始证据属性。
