# 文件浏览器条目元信息实现计划

**修订历史:**

- V1 (2026-08-02): 建立文件夹数量、更新时间和文件大小的最小实现计划。
- V2 (2026-08-02): 校正实现接口、接线测试名称和目录计数生命周期说明。

<!-- markdownlint-disable MD013 -->

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) or `superpowers:executing-plans` to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让 SMB 文件夹列表按参考界面显示文件夹直接子项数量、更新时间，以及文件大小和更新时间。

**Architecture:** 保持现有 `SmbEntry` 和 `SmbRepository.listDir` 契约。文件行直接使用当前列表字段；文件夹行由单线程、可取消、带代际隔离的加载器按需查询直接子项数量，`BrowserAdapter` 负责两列元信息和行回收。

**Tech Stack:** Kotlin、Android RecyclerView、协程、现有 SMB Repository、JUnit/Mockito、Gradle。

## Global Constraints

- 只读取 `192.168.192.159:5556`；`5555` 只读，禁止安装和写入。
- 设备安装仅允许通用 APK 的 `install -r`；禁止 uninstall、`pm clear` 和 SMB 配置写入。
- 不触碰主播放器、时间线 Scrub、缩略图抽帧或 SMB 双根配置。
- 目录计数只统计直接子项，不递归、不计算总字节数。
- 用户文案使用简体中文，代码注释使用中文，文件保存 UTF-8。
- 每次源码更新后运行 `D:\Dev\npm-global\codegraph.cmd sync`。
- 未经用户明确授权不执行新的 Git 写操作；本计划只产生工作区改动和验证证据。

---

### Task 1: 固化元信息格式和目录请求契约

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserEntryMetadata.kt`
- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserFolderCountRequest.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserEntryMetadataTest.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserFolderCountRequestTest.kt`

**Interfaces:**

- `BrowserEntryMetadata.formatSize(bytes: Long): String` 保持现有大小格式。
- `BrowserEntryMetadata.formatModified(mtimeSec: Long): String` 返回 `yyyy年M月d日` 或空字符串。
- `BrowserEntryMetadata.formatFolderCount(count: Int?, loading: Boolean): String` 返回 `N 项`、`…` 或 `—`。
- `BrowserFolderCountRequest.from(rootId: Long, directoryPath: String, entry: SmbEntry): BrowserFolderCountRequest?` 仅接受目录并生成安全的子目录路径。

- [x] **Step 1: 写失败测试**

  覆盖 `1536 -> 1.5 KB`、无效时间为空、目录 `0 -> 0 项`、加载中 `…`、失败 `—`，以及目录路径规范化和非法路径拒绝。

- [x] **Step 2: 运行定向测试确认 RED**

  Run: `.\gradlew.bat :app:testDefaultDebugUnitTest --tests "*BrowserEntryMetadataTest" --tests "*BrowserFolderCountRequestTest" --no-daemon`

  Expected: 新类型或方法不存在导致失败，而不是测试编译配置错误。

- [x] **Step 3: 写最小实现**

  只新增格式化函数和请求值对象，不修改 Adapter 或 Fragment。

- [x] **Step 4: 运行定向测试确认 GREEN**

  Run the same command; Expected: all tests pass。

- [x] **Step 5: CodeGraph sync**

  Run: `D:\Dev\npm-global\codegraph.cmd sync`

### Task 2: 实现可取消、串行、代际隔离的目录计数加载器

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserFolderCountLoader.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserFolderCountLoaderTest.kt`

**Interfaces:**

- `BrowserFolderCountLoader(source: suspend (Long, String) -> Int?, workerExecutor: Executor?, callbackExecutor: Executor)`；数据源在专用单线程工作器中以 `runBlocking` 桥接执行，主线程不等待 SMB。
- `request(request, onResult): BrowserFolderCountHandle`。
- `beginList()` 使旧队列和旧回调失效但保留有效缓存。
- `invalidateCache()` 清空缓存并使当前请求回调失效。
- `close()` 清空排队任务、使正在返回的结果失效并拒绝后续回调；已进入 Native 的单个只读查询允许自然返回，但不会回写 UI。

- [x] **Step 1: 写失败测试**

  覆盖缓存命中不重复查询、目录切换不回写旧回调、行回收取消不触发数据源、失败回调空值、多个请求串行执行。

- [x] **Step 2: 运行测试确认 RED**

  Run: `.\gradlew.bat :app:testDefaultDebugUnitTest --tests "*BrowserFolderCountLoaderTest" --no-daemon`

- [x] **Step 3: 写最小实现**

  用单队列和单个 IO 协程逐项执行 `source`；用代际号、请求句柄和最多 128 项缓存隔离旧结果。

- [x] **Step 4: 运行测试确认 GREEN**

  Run the same command; Expected: all loader tests pass。

- [x] **Step 5: CodeGraph sync**

  Run: `D:\Dev\npm-global\codegraph.cmd sync`

### Task 3: 接入 Adapter 与布局

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt`
- Modify: `github/mpv-android/app/src/main/res/layout/item_browser_entry.xml`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserEntryMetadataWiringTest.kt`

**Interfaces:**

- Adapter 新增可选 `BrowserFolderCountLoader` 和复用的当前目录上下文。
- 行回收同时取消缩略图句柄和目录计数句柄。
- 目录元信息绑定 `…`/`N 项`/`—` 与日期；文件元信息绑定大小与日期。

- [x] **Step 1: 写失败接线测试**

  断言布局有 `entryModified`，Adapter 使用 `BrowserEntryMetadata`、`BrowserFolderCountRequest` 和目录计数加载器，且回收会取消计数句柄。

- [x] **Step 2: 运行测试确认 RED**

  Run: `.\gradlew.bat :app:testDefaultDebugUnitTest --tests "*BrowserEntryMetadataWiringTest" --no-daemon`

- [x] **Step 3: 修改布局和 Adapter**

  将第二行改为左右两列；文件直接显示大小/日期；目录先显示 `…` 并在键匹配时回填数量；根列表无目录上下文时不发统计请求。

- [x] **Step 4: 运行测试确认 GREEN**

  Run the same command; Expected: wiring tests pass。

- [x] **Step 5: CodeGraph sync**

  Run: `D:\Dev\npm-global\codegraph.cmd sync`

### Task 4: 接入 Fragment 生命周期和刷新失效

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserFolderCountWiringTest.kt`

**Interfaces:**

- Fragment 以 `repo.listDir(rootId, childPath)` 作为计数数据源，返回成功列表的 `entries.size`。
- 进入浏览模式后传递当前 `rootId` 与目录路径；根列表传空上下文。
- 目录刷新清空计数缓存，搜索/类型过滤只切换列表代际，不改变已加载数量值。
- `onDestroyView` 关闭计数加载器。

- [x] **Step 1: 写失败接线测试**

  断言 Fragment 创建计数加载器、使用 `repo.listDir`、传递当前目录上下文、刷新时失效缓存以及销毁视图时关闭加载器。

- [x] **Step 2: 运行测试确认 RED**

  Run: `.\gradlew.bat :app:testDefaultDebugUnitTest --tests "*FileBrowserFolderCountWiringTest" --no-daemon`

- [x] **Step 3: 接入最小生命周期逻辑**

  首屏先 `adapter.submit`，计数在后台串行更新；目录切换或刷新只允许当前代次回写；统计失败保留占位不阻断列表。

- [x] **Step 4: 运行测试确认 GREEN**

  Run the same command; Expected: wiring tests pass。

- [x] **Step 5: CodeGraph sync**

  Run: `D:\Dev\npm-global\codegraph.cmd sync`

### Task 5: 全量验证、独立审查和 5556 真机证据

**Files:**

- Create: `docs/superpowers/reviews/2026-08-02-browser-entry-metadata-adversarial-review.md`
- Modify: `docs/PROJECT-PROGRESS.md`（标题后的修订历史追加一条）

- [x] **Step 1: 运行全量单测和构建**

  Run: `.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug --no-daemon`。

- [x] **Step 2: 运行文档与代码检查**

  Run `git diff --check`、Markdownlint、CodeGraph sync；只报告当前工作区实际结果。

- [x] **Step 3: 仅在用户授权后安装**

  只对 `192.168.192.159:5556` 使用通用 APK `install -r`，安装前后复核 SMB 双根配置；不操作 `5555`，不卸载、不清数据、不写配置。

- [x] **Step 4: 采集真机证据**

  在真实 SMB 文件夹中确认：目录显示 `N 项` 和日期、文件显示大小和日期、刷新/切换目录不会串行回写旧数量；保存截图、UI 树和日志到 `build_output/`，不纳入提交。

- [x] **Step 5: 进行五轴独立审查并更新事实源**

  检查正确性、可读性、架构、安全和性能，明确是否存在 N+1、主线程 SMB、旧回调串行和布局回退；将 Required 边界写入审查和进度文档。

- [x] **Step 6: 提交前等待用户授权**

  只展示 allowlist、测试结果和 `git diff --check`；未获新的 Git 授权前不执行 `git add`、`git commit` 或 `git push`。
