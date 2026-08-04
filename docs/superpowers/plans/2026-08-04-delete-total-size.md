# 删除确认显示总大小实施计划

<!-- 计划中的长命令按项目文档约定豁免 MD013。 -->
<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1 (2026-08-04): 建立删除文件和文件夹时显示递归总大小的实施范围、测试门禁和错误边界。
- V2 (2026-08-04): 补充非法目录项名称、SMB 运行时异常和取消传播回归；记录本轮自动构建、Native 哈希和 5556 安装证据边界。
- V3 (2026-08-05): 完成本切片 allowlist 暂存检查并创建中文本地 commit，保持不 push。

> **For agentic workers:** 本计划在当前会话内按 TDD 逐步执行；每一步先验证，再进入下一步。

**目标:** 删除单个文件、单个文件夹或批量选中项目时，在确认框显示实际可读取的总文件大小。

**架构:** `SmbRepository` 提供统一的异步总大小计算：文件读取最新 `stat`，文件夹使用 SMB 目录列表递归累加文件大小。`FileBrowserFragment` 在单项和批量删除确认框中先显示计算中状态，计算完成后更新为可读大小；计算失败显示未知，不把失败误报为 `0 B`。

**技术栈:** Kotlin、协程、Android `AlertDialog`、现有 `SmbRepository`/`SmbNative`、JUnit/Mockito。

## 全局约束

- 只修改当前仓 `E:\Qin\ai\redroid_player`；不得修改 `github/libmpv`、`github/libsmb2`、`github/mpvKt`。
- 不覆盖工作区已有改动；删除确认路径只使用当前 SMB 根和当前相对路径。
- 递归遇到 SMB 列表错误、非法子路径或溢出风险时返回未知；不得显示伪造大小。
- 计算运行在后台线程，确认框主线程只负责渲染；取消对话框或销毁视图后不得回写旧 UI。
- 保留既有 `172/172b` SMB 配置；真机只允许使用 `192.168.192.159:5556`，不得清数据或删除真实媒体。
- 用户可见文案使用简体中文，文件 UTF-8；不新增依赖。
- 只在用户明确授权后执行 Git 提交；默认不 push。

## 任务 1：为 SMB 总大小建立失败测试

**文件:**

- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRepositoryTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/FakeNative.kt`

**接口:**

- 预期新增：`SmbRepository.calculateTotalSize(rootId: Long, path: String, isDir: Boolean): Long?`
- `Long?` 中的 `null` 表示无法得到可信的完整大小。

- [x] **步骤 1：先写文件 stat 的失败测试**

  使用现有 `FakeNative.statResult` 构造最新文件属性，断言仓库返回最新字节数。

- [x] **步骤 2：运行测试确认按预期失败**

  在 `github/mpv-android` 执行：

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.smb.SmbRepositoryTest' --rerun-tasks --project-prop=kotlin.compiler.execution.strategy=in-process --console=plain
  ```

  预期：新增测试因 `calculateTotalSize` 尚不存在而失败，既有测试失败数不增加。

- [x] **步骤 3：补充递归目录和错误传播测试**

  给 `FakeNative` 增加按路径返回 JSON 的测试字段与调用记录，覆盖：根目录文件、嵌套目录文件、空目录、列表错误返回 `null`。

## 任务 2：实现 SMB 总大小计算

**文件:**

- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbRepository.kt`
- 测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbRepositoryTest.kt`

**接口:**

- `calculateTotalSize` 对文件调用 `stat`；对目录使用显式待处理路径队列调用 `listDir`，不依赖目录项自身的 `size`。
- 目录项名称拼接后必须通过 `SmbPathPolicy.isSafePath`；非法路径、负大小或列表错误返回 `null`。

- [x] **步骤 1：实现文件分支**

  先让文件 stat 测试变绿，保留 `0` 作为合法的空文件大小。

- [x] **步骤 2：实现显式队列递归**

  逐个列目录；文件累加 `size`，目录加入队列；跳过 `.`/`..` 或不安全子路径；使用安全累加避免 `Long` 溢出。

- [x] **步骤 3：运行仓库定向测试**

  预期：文件、嵌套目录、空目录和错误传播测试全部通过。

## 任务 3：为删除确认 UI 建立失败门禁

**文件:**

- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserDeleteSizeWiringTest.kt`
- 修改：`github/mpv-android/app/src/main/res/values/strings.xml`
- 修改：`github/mpv-android/app/src/main/res/values-zh-rCN/strings.xml`

**验收:**

- 单项删除确认包含计算中、总大小和未知状态文案。
- 批量删除确认包含选中数量和所有选中项目的总大小。
- 测试锁定单项、批量确认都调用总大小计算，避免只实现其中一条入口。

- [x] **步骤 1：先写 UI wiring/资源失败测试**

  测试读取 `FileBrowserFragment.kt` 与两份 strings，断言删除确认入口包含 `calculateTotalSize`，并存在 `browser_delete_total_size`、`browser_delete_size_calculating`、`browser_delete_size_unknown`。

- [x] **步骤 2：运行浏览器定向测试确认失败**

  预期：在 UI 尚未接入前，新增断言失败。

## 任务 4：接入单项和批量删除确认框

**文件:**

- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 修改：`github/mpv-android/app/src/main/res/values/strings.xml`
- 修改：`github/mpv-android/app/src/main/res/values-zh-rCN/strings.xml`
- 测试：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserDeleteSizeWiringTest.kt`

**接口:**

- 单项确认：捕获当前路径，显示“正在计算…”，禁用删除按钮；计算结束后显示格式化总大小并启用按钮。
- 批量确认：捕获当前目录和选中快照，串行累加每项总大小；所有项成功计算才显示具体总和，否则显示未知并允许用户取消或继续已有删除操作。
- 对话框消失、生命周期结束或请求代次过期时，不更新旧对话框。

- [x] **步骤 1：添加中文资源**

  新增总大小、计算中和未知文案，并在 `values` 与 `values-zh-rCN` 保持同名同义。

- [x] **步骤 2：实现单项确认异步更新**

  复用现有 `directoryActionGate`，使用 `viewLifecycleOwner.lifecycleScope` 和 `Dispatchers.IO`，保持回收站/永久删除分支不变。

- [x] **步骤 3：实现批量确认异步更新**

  对选中快照逐项调用仓库计算，保留现有 `doBatchDelete` 的删除结果和失败项行为。

- [x] **步骤 4：运行定向测试确认变绿**

  预期：SmbRepository 与浏览器 wiring 测试全部通过。

## 任务 5：完成回归审查与交付边界

**文件:**

- 检查：本计划涉及的源码、测试和资源 diff。
- 必要时修改：`docs/PROJECT-PROGRESS.md`，追加递增修订历史并区分自动测试、ADB 证据和人工证据。

- [x] **步骤 1：运行完整 Android 单测和构建**

  使用项目规定的 JDK 21、Android SDK 和 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` 命令。

- [x] **步骤 2：执行静态检查**

  运行 `git diff --check`、项目 Markdownlint 和 CodeGraph 状态/同步；检查暂存边界时不包含 APK、Native 二进制、凭证或禁止目录。

- [x] **步骤 3：代码审查**

  按正确性、可读性、架构、安全和性能五个维度复核：递归无 UI 阻塞、错误不伪造大小、路径安全、旧对话框不回写、单项与批量入口均覆盖。

- [x] **步骤 4：设备边界**

  若本轮未获得安全可丢弃文件，不执行真实删除；可在 5556 仅人工打开删除确认框观察总大小，记录为人工证据，不能用 ADB 点击替代长按验收。

- [x] **步骤 5：提交边界**

  用户已授权，已按 allowlist 暂存本切片文件、检查 cached diff 并创建中文本地 commit；不 push。
