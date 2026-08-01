# 文件浏览器刷新与搜索布局修复实施计划

<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1 (2026-08-01): 根据 5556 手动测试反馈，规划传输完成自动刷新、文件夹手动刷新按钮和搜索框收窄。
- V2 (2026-08-01): 完成终态刷新策略、手动刷新按钮和搜索行等权布局；补充生命周期守卫、根目录回归、全量构建与 5556 覆盖安装证据。物理触控复测仍待用户完成。
- V3 (2026-08-01): 用户完成 5556 实体触控复验，复制/移动自动刷新、手动刷新和搜索布局均无问题；本切片真机门禁关闭。

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:test-driven-development` for each
> behavior change. Keep shared browser files serial; steps use checkbox syntax for tracking.

**目标：** 修复复制/移动完成后当前目录不更新的问题，增加文件夹手动刷新入口，并将搜索输入框缩短至搜索行可用宽度约一半。

**架构：** 在 `browser` 包新增纯 Kotlin 终态刷新策略，按任务状态迁移及源/目标父目录判断当前目录是否受影响；`FileBrowserFragment` 只负责监听、调度一次目录加载和 UI 状态。布局保留现有实时搜索与视频筛选，不改变 SMB 传输引擎。

**技术栈：** Kotlin、Android XML、JUnit 4、现有 `FileOperationManager` 与 `SmbRepository`。

## 全局约束

- 只修改根仓当前 Android 应用源码、测试和正式文档。
- 用户可见文案使用简体中文，代码注释使用中文，文件保存为 UTF-8。
- 只允许使用 `192.168.192.159:5556` 真机安装与测试；`5555` 只读且不操作。
- 真机安装仅使用通用 APK 的 `install -r`；不卸载、不清数据、不写 SMB 配置。
- 每次源码更新后执行 `codegraph.cmd sync`。
- 不新增依赖，不修改 Native、SMB 双根配置或播放器时间线实现。

## Task 1：复制/移动终态自动刷新

**文件：**

- 新建：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserTransferRefreshPolicy.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 新建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserTransferRefreshPolicyTest.kt`

**行为契约：**

- 仅当任务从非终态进入 `COMPLETED`、`FAILED` 或 `CANCELED` 时触发。
- COPY 只关注目标目录；MOVE 同时关注源目录和目标目录。
- 根 ID 和路径均需匹配当前浏览目录；路径比较忽略首尾 `/`，空路径表示根目录。
- 相同任务终态重复通知不得重复刷新。

步骤：

- [x] 先为终态迁移、目标目录匹配、MOVE 源目录匹配和重复终态通知写失败测试。
- [x] 运行 `:app:testDefaultDebugUnitTest --tests '*BrowserTransferRefreshPolicyTest'`，确认测试因策略不存在或行为缺失而失败。
- [x] 实现纯策略及 Fragment 监听接线；在主线程串行更新状态并调用一次 `loadCurrentDir()`。
- [x] 重跑定向测试和浏览器相关测试，确认全部通过。

## Task 2：文件夹手动刷新按钮

**文件：**

- 新建：`github/mpv-android/app/src/main/res/drawable/ic_refresh_24dp.xml`
- 修改：`github/mpv-android/app/src/main/res/layout/fragment_file_browser.xml`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 修改：`github/mpv-android/app/src/main/res/values/strings.xml`
- 修改：`github/mpv-android/app/src/main/res/values-zh-rCN/strings.xml`
- 新建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserRefreshWiringTest.kt`

行为契约：

- 浏览 SMB 文件夹时显示按钮，根列表、选择模式和粘贴模式隐藏按钮。
- 点击按钮只重新加载当前目录，保留搜索关键字、类型筛选和排序设置。
- 使用中文无障碍文案“刷新”。

步骤：

- [x] 先写布局、中文文案、点击接线和“保留搜索状态”的失败回归。
- [x] 运行定向测试，确认新增资源/接线尚不存在。
- [x] 新增刷新图标、按钮和可复用的文件夹操作栏显隐接线。
- [x] 重跑定向测试和资源编译，确认通过。

## Task 3：搜索框收窄

**文件：**

- 修改：`github/mpv-android/app/src/main/res/layout/fragment_file_browser.xml`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/FileBrowserRefreshWiringTest.kt`

行为契约：

- 搜索输入框约占搜索行可用剩余空间的一半。
- 保留实时名称过滤、当前文件夹范围文字和“仅视频/全部”切换。
- 不引入搜索框展开/收起状态，不改变查询逻辑。

步骤：

- [x] 先增加布局断言，要求输入框与等权空白占位共同分配可用宽度。
- [x] 运行定向测试，确认当前全宽输入布局导致断言失败。
- [x] 增加等权占位并保持现有控件顺序与文案。
- [x] 重跑定向测试和资源编译，确认通过。

## 最终验证

- [x] 运行全量 `:app:testDefaultDebugUnitTest`。
- [x] 运行 `:app:assembleDefaultDebug`。
- [x] 如源码已变更，执行 `codegraph.cmd sync` 并确认索引最新。
- [x] 执行 `git diff --check` 与三份相关 Markdown 的 markdownlint。
- [x] 使用最终通用 APK 仅在 `192.168.192.159:5556` 以 `install -r` 安装。
- [x] 手动复验：复制/移动完成后当前文件夹自动更新；手动刷新立即生效；搜索框长度约半行且原搜索功能正常。
- [x] 复核 SMB 双根配置保持，未操作 5555。

## 当前收口状态

代码、测试、Native 重建、APK 构建、5556 覆盖安装和实体触控复验已完成；全量为 96 个测试类 / 674 tests / 0 failure / 0 error / 0 skipped。本轮按用户授权执行本地提交，不 push。
