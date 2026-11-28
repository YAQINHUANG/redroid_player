# PR #33 阶段 1 私有复建交接

6 Pro 首轮对 `39cd0c36e0a804742b695a5e473915d48212c853` 的裁决为 **BLOCKED**。第二轮对 `02896a08fe03b2703e22c096d83dcee9aeef3312` 实取五份私有归档，独立复验通过本批 x86_64 APK、配对 AndroidTest、实际原生输出、收据及签名。阶段整体继续阻断。复建字节以该提交的[新批次清单](private-rebuild-20261128.json)为信任锚，JVM 身份补证和阶段门见[后续记录](jvm-source-binding-20261128.md)。

## 两批证据

| 批次 | 构建源码 | 核验入口 |
| --- | --- | --- |
| 原云任务 `6b0aba5d-aca4-83ea-9c09-d353dfd7e00e` | `9d27bbe1ecccb422ea319cd61e672fef088d238a`，tree `1b6e6990fa58b8f6dc4cbec6682d9d4948e63842` | [固定原清单](resumed-build.json)、[正反例记录](resumed-apk-controls.json)、[运行记录](resumed-20261128.md)。修正核验器已包含在 `39cd0c36` |
| 本次独立工作区复建 | `39cd0c36e0a804742b695a5e473915d48212c853`，tree `f987151249184c00d297fbaf577dbfdf7ef53faa` | 本目录新清单、复验脚本和用户私有归档 |

原任务正文记载原文件留在该任务工作区。按已授权渠道检查用户私有 Library、PR 讨论和原提交 PR Actions 后，未取得原 APK、原始收据、原失败或复跑日志/XML。历史全套 Android 单测首跑退出 1，180 套件、1,279 项，其中 `FileBrowserArchiveConflictTest` 有 1 项等待超时，0 错误、0 跳过。同源码复跑退出 0，1,279 项全过。超时原因未确定。原记录和摘要完整保留。本批生成新的测试证书和产物摘要，原文件及其摘要不可用于验证本批。

原批摘要清单记录的 JVM 日志 SHA-256 为首跑 `8e811ecd0708f86341535a05e0d95e9edc30a70b47b2089445a9057df47003f6`，复跑 `562a10c1dc072b04681b907e7b61c4b79234c71a9642ccfa4ce15a138714c1a8`。以上摘要仅供将来找回原文件复算。

本次授权范围是复建和证据交接。阶段任务书要求核对当前正式方案复审、Local 可实施性与有效 Freeze。在 GitHub 可见的阶段任务、规划交接、PR 讨论和提交记录中，未核实专用于这条 Linux Native → Android 路线的正式批准引用。Issue #8 的映射属于旧 TL-PERF 工作，Issue #31 的冻结引用属于旧的 Android 依赖闭包 S1–S4。原任务记录的 Freeze 关联仍待核对。本批的 C5、C9、C11 和下一阶段准入均待核对。([计划入口](../../../superpowers/plans/delivery-20261128/stage-01-reproducible-build-chatgpt.md)、[旧 Issue #8](https://github.com/YAQINHUANG/redroid_player/issues/8#issuecomment-5433375899)、[旧 Issue #31](https://github.com/YAQINHUANG/redroid_player/issues/31))

## 实际构建入口

在全新 Linux x86_64 工作区，从清洁的构建 SHA 运行：

```sh
build_sha=39cd0c36e0a804742b695a5e473915d48212c853
python3 -B github/mpv-android/buildscripts/include/stage01-sources.py \
  --fetch --downloads "$downloads"
python3 -B github/mpv-android/buildscripts/stage01-build.py \
  --commit "$build_sha" --downloads "$downloads" --work "$work" \
  --sdk "$sdk" --java-home "$jdk" --gradle-distribution "$gradle_zip" --jobs 4
```

使用 Gradle 9.3.1、AGP 9.1.1、Kotlin 2.2.21、SDK 35 r2、Build Tools 36.0.0、NDK 29.0.14206865、Meson 1.11.2、Ninja 1.12.1、NASM 2.16.03、gperf 3.2.1 和 Python 3.12.14。JDK 使用固定 Debian OpenJDK 21.0.13+9-1~deb13u2，发行商 `release` 文件摘要和原批记录不同。Google SDK 官方索引 SHA-1、归档 SHA-256、Debian 固定版本和 Python wheels SHA-256 见 `evidence/official-tool-archives.json`。Gradle 通过已配置的 Google Maven / Maven Central 解析，实际缓存文件内容摘要见 `evidence/gradle-resolved-cache-inventory.json`。这次未恢复历史 Windows、Android03/04 离线闭包或历史夹具。

Android JVM 单测在同一干净提交的完整导出上分开运行，入口 `:app:testDefaultDebugUnitTest` 委派到 `:app:testDefaultQaUnitTest`。单测输出使用独立目录和源自构建脚本的 Gradle 初始化脚本，使用固定 Gradle、JDK 和 SDK，无设备接入。每次运行使用独立日志与 XML 目录。构建与单测分别记录退出码，单测如发生失败不覆盖其原始输出。

本批原生构建、三个角色打包及六份原始收据核验均退出 0。单测首跑与原生构建并行，退出 1。`FileBrowserArchiveConflictTest` 的导航关闭旧确认框与启动服务失败两项均记录界面等待超时。全部 APK 打包后，同源码同任务复跑退出 0。两次均执行 180 套件、1,279 项，0 错误、0 跳过。`unit-first` 和 `unit-retry` 分别保留完整 Gradle 日志和 180 份原始 XML。超时原因仍待判定。

## 私有取件和复验

按[新批次清单](private-rebuild-20261128.json)里的文件名从用户的私有 ChatGPT Library 取回所有归档到同一个目录。跨任务使用同一账号的已授权 Library，或由持有人用原生附件交接给指定独立审核会话。私有文件 ID 只通过任务交接传递。校验清单来自本 PR 的 Git 提交，下载归档本身不提供信任锚。

Library 已确认五份归档保存成功，均为私有根目录的版本 0，共 346,316,746 字节。按固定文件 ID 重新发起取件时，五项的版本、名称和字节数均与保存回执一致，服务端已返回对应下载入口。执行者当时试下载遇到云代理 HTTP 403。第二轮 6 Pro 随后通过私有附件实际取回五份归档并完成独立复验，关闭本批产物取件与字节复验阻断。

在审核者的 Linux x86_64 环境准备 Python 3.12+、Git、JDK 21、Android Build Tools 36.0.0 及 NDK 29.0.14206865 后，从可信 Git checkout 运行：

```sh
handoff=docs/provenance/delivery-20261128/stage-01
python3 -B "$handoff/replay-private-rebuild.py" \
  --repo . --manifest "$handoff/private-rebuild-20261128.json" \
  --archives "$private_download_dir" --build-tools "$sdk/build-tools/36.0.0" \
  --readelf "$sdk/ndk/29.0.14206865/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" \
  --negative-controls
```

该入口验证归档及每个文件的字节数和 SHA-256，逐一验证六份原始收据和应用 APK，校验 QaSeam 的同一 AndroidTest APK 及其单独 Gradle 元数据。核验器和构建合同直接从构建 commit 读取，产物取自各角色 `jni-libs/x86_64` 的实际原生输出，和 APK 文件分开保存。复验使用测试证书指纹。各 app 的包名为 `is.xyz.mpv`，版本 `2026-11-06`，x86_64 split 和 universal 的版本码分别为 4050、8050。QaSeam 的 `is.xyz.mpv.test` 与 QA app 同签，两项 instrumentation 均指向 `is.xyz.mpv`。AndroidTest 的 Gradle 元数据记录 `versionCode: 0`，该 APK 的 AndroidManifest 未声明版本码。Candidate 和 QaSeam 为测试签名，ReleaseCheck 为未签名静态检查包。

归档按角色和证据分件。归档清单限定 APK、分别构建的 Native 文件、收据、Gradle 元数据和相应原始日志/XML。临时签名私钥和代理信任库留在隔离构建工作区，软件包的签名可用公开测试证书指纹复验。

执行者用本批五份归档实际运行上述入口，六项收据复放通过。九个反例均以退出 1 拒绝，分别涉及旧提交、错误 tree、错误收据摘要、同角色错包、角色、签名者、角色错用 Native、版本和 ABI。

设备安装、实体 ARM、16 KiB 实机、Redroid 播放、VA-API 运行时、NAS/SMB、发布与后续阶段均未执行。停在 6 Pro 独立复审。
