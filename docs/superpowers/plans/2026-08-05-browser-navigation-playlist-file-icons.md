# V1.8 文件浏览导航、目录播放列表与类型图标实施计划

<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1 (2026-08-05): 建立文件类型图标、逐层滚动恢复、目录视频播放列表和播放器返回修复计划。
- V2 (2026-08-05): 完成代码实现与 Host 收口；补充 861 项全量测试、APK、CodeGraph 和 5556 安装启动 smoke 结果，保留真实 SMB/人工验收边界。
- V3 (2026-08-05): 修复 5556 真实 SMB 暴露的中间项首播和前后切换索引问题；完成 864 项全量测试、最终 APK 与 ADB 烟测，保留人工视觉和完整矩阵边界。

> **For agentic workers:** 主工作流使用 `codex-engineering-workflows` 的
> `bug-fixing`，并按任务 1 至任务 5 增量交付。每个行为改动严格
> RED→GREEN→REFACTOR；完成后依次使用 `code-review-and-quality` 和
> `verification-before-completion`。共享核心文件不得交给多个 Agent 并行修改，开发 Agent
> 的口头通过不构成验收。

**目标:** 文件浏览器按类型显示图标，逐层恢复列表或网格滚动位置；视频点击后按当前文件夹排序
生成完整播放列表；播放器返回时稳定回到原根、原目录和原位置。

**架构:** 以 `SmbEntryTypeClassifier` 统一类型判断；以进程会话 LRU 保存稳定滚动锚点；
`BrowserPlaybackPlanner` 从未受搜索过滤的当前目录快照生成有序播放计划；`MPVActivity` 使用
起播索引控制器和浏览器返回策略兼容既有 `singleTask`、后台播放、历史与删除流程。

**技术栈:** Kotlin、Android Fragment/Activity、RecyclerView、VectorDrawable、libmpv、
JUnit 4、Robolectric、Gradle、ADB。

**当前状态:** `CODE_COMPLETE_HOST_PASS / DEVICE_SMOKE_SUBSET_PASS / NOT_RUN_MANUAL`。任务 1 至任务 5
已实现；Host、构建、CodeGraph 和工作区检查已通过。5556 既有 `172/transfer_test` 真实 SMB
路径的中间项首播、上一项、下一项、返回目录和逐层滚动子集已用 ADB 烟测通过；人工触摸、人工
视觉、网格和完整八组排序矩阵仍未验收。

## Global Constraints

- 先读取 `docs/agent-workflow/PHASE-WORKFLOW.md`、
  `docs/PROJECT-AGENT-OVERLAY.md`、`docs/PROJECT-PROGRESS.md` 和配套设计
  `docs/superpowers/specs/2026-08-05-browser-navigation-playlist-file-icons-design.md`。
- 开工时重新读取实际 HEAD、`git status --short` 和相关源码；本文中的当前状态只是一份
  2026-08-05 快照。
- 当前工作区的 `FileBrowserFragment.kt`、`MPVLib.kt` 及 V1.8 压缩包切片存在未提交改动。
  不得覆盖、回退、格式化或混入这些改动。若实现仍与同一共享文件冲突，先协调所有权再写代码。
- 根仓是 `E:\Qin\ai\redroid_player`；不得修改或提交独立第三方仓
  `github/libmpv`、`github/libsmb2`、`github/mpvKt`。
- 只做需求所需的外科式修改；不改变 `MPVActivity` 的 `singleTask`，不重构 Native mpv 单例。
- 不探测 SMB 文件内容，不增加目录枚举，不记录 SMB 凭据。
- `192.168.192.159:5555` 只读；禁止安装、停止应用、清数据、改配置或写媒体。
- 真机安装和测试只允许 `192.168.192.159:5556`，使用 `install -r`，禁止 `pm clear`。
- Git 暂存、commit、branch、push 必须另有用户明确授权；本计划中的建议提交只表示切片边界。
- 每批源码落盘后运行 CodeGraph sync；文档和源码保存为 UTF-8。

---

## 任务 0：冻结基线与共享文件边界

**文件:**

- 只读：`docs/PROJECT-PROGRESS.md`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/BaseMPVView.kt`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserActivity.kt`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/SortManager.kt`
- 只读：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbEntry.kt`

- [ ] **步骤 1：记录基线**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player
  git status --short
  git diff -- github/mpv-android/app/src/main/java/is/xyz/mpv/MPVLib.kt
  git diff -- github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt
  codegraph.cmd status
  codegraph.cmd sync
  ```

  预期：明确区分用户/V1.8 压缩包切片与本切片文件；任何不明来源的共享文件改动都先停止写入并
  协调，不使用 `git checkout`、`git reset` 或整文件覆盖。

- [ ] **步骤 2：重跑当前基线**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player\github\mpv-android
  $env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
  $env:ANDROID_HOME='D:\Dev\Android\sdk'
  $env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
  .\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug --console=plain
  ```

  2026-08-05 已知基线为：Debug APK 构建成功；全量 824 项单测只有
  `SevenZipSupplyChainContractTest > 源码清单只能引用仓库内的可追溯源码` 失败，缺少
  `CRC.cpp`、`CrcReg.cpp`、`DynLimBuf.cpp`、`IntToString.cpp` 和
  `LzFindPrepare.cpp`。开工时必须以新输出为准；新增或变化的失败先处理，不能归咎于旧基线。

## 任务 1：统一文件类型分类并显示类型图标

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbEntryTypeClassifier.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/smb/SmbEntry.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserEntryIconPolicy.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt`
- 创建：`github/mpv-android/app/src/main/res/drawable/ic_file_video_24dp.xml`
- 创建：`github/mpv-android/app/src/main/res/drawable/ic_file_image_24dp.xml`
- 创建：`github/mpv-android/app/src/main/res/drawable/ic_file_text_24dp.xml`
- 创建：`github/mpv-android/app/src/main/res/drawable/ic_file_archive_24dp.xml`
- 创建：`github/mpv-android/app/src/main/res/drawable/ic_file_generic_24dp.xml`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/smb/SmbEntryTypeClassifierTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserEntryIconPolicyTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserThumbnailRequestTest.kt`

- [ ] **步骤 1：先写分类器 RED 测试**

  覆盖设计规格中的全部类别，至少逐项断言：

  - `MOVIE.MP4`、`clip.rMvB`、`capture.MXF`、`disc.VRO` 为视频。
  - `note.txt`、`README.MD`、`manual.PDF` 为文档。
  - `photo.webp`、`song.flac`、`movie.ass` 分别为图片、音频、字幕。
  - `data.tar`、`pack.7z.001`、`pack.Z01`、`pack.r00`、`pack.part01.rar` 为压缩包。
  - 目录名即使以 `.mp4` 结尾仍为目录；`unknown.bin` 为未知。
  - `SmbEntry.isVideo()` 与分类器结果完全一致。

  核心接口固定为：

  ```kotlin
  enum class SmbEntryType {
      DIRECTORY, VIDEO, AUDIO, IMAGE, SUBTITLE, DOCUMENT, ARCHIVE, OTHER
  }

  object SmbEntryTypeClassifier {
      fun classify(entry: SmbEntry): SmbEntryType
      fun classify(name: String, isDirectory: Boolean): SmbEntryType
  }
  ```

- [ ] **步骤 2：运行 RED**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player\github\mpv-android
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.smb.SmbEntryTypeClassifierTest' --rerun-tasks --console=plain
  ```

  预期：因新分类器尚不存在而编译失败。保留测试，不缩减视频扩展名矩阵。

- [ ] **步骤 3：实现唯一分类事实源**

  - 按设计规格逐项录入扩展名集合。
  - 使用 `Locale.ROOT` 小写。
  - 先识别 `.7z.NNN`、`.zNN`、`.rNN`、`.partN.rar`，再检查普通扩展名。
  - `SmbEntry.isVideo()` 改为委托分类器，不再保留自己的 `VIDEO_EXTENSIONS`。
  - `SearchFilter` 和 `BrowserThumbnailRequest` 继续调用 `isVideo()`，从而自动共享同一集合。

- [ ] **步骤 4：先写图标策略 RED 测试**

  固定映射：

  ```kotlin
  object BrowserEntryIconPolicy {
      @DrawableRes
      fun placeholder(type: SmbEntryType): Int
  }
  ```

  断言目录、视频、音频、图片、字幕、文档、压缩包、未知分别映射到指定 drawable；同时以源码
  契约断言 `BrowserAdapter` 只对视频发起缩略图请求，绑定开始和失败回退均使用视频文件图标。

- [ ] **步骤 5：运行图标 RED**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserEntryIconPolicyTest' --tests 'is.xyz.mpv.browser.BrowserThumbnailRequestTest' --rerun-tasks --console=plain
  ```

  预期：缺少策略、drawable 或 Adapter 映射而失败。

- [ ] **步骤 6：实现 VectorDrawable 与 Adapter 绑定**

  - 复用 `ic_folder_white_48dp`、`ic_audiotrack_black_24dp` 和
    `ic_subtitles_black_24dp`。
  - 新建视频、图片、文档、压缩包和通用文件 VectorDrawable。
  - `onBindViewHolder()` 先清理旧请求，再根据分类设置 `ui_acc` placeholder。
  - 只有视频创建 `BrowserThumbnailRequest`；成功 Bitmap 才清 tint。
  - 回调 key 不匹配、失败或取消时不得把旧缩略图留给新条目。

- [ ] **步骤 7：GREEN 与旧筛选回归**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.smb.SmbEntryTypeClassifierTest' --tests 'is.xyz.mpv.browser.BrowserEntryIconPolicyTest' --tests 'is.xyz.mpv.browser.BrowserThumbnailRequestTest' --tests 'is.xyz.mpv.browser.SearchFilterTest' --console=plain
  ```

  预期：所有定向测试 PASS。

**建议提交（仅获授权后）:** `统一文件类型识别并补充浏览器分类图标`

## 任务 2：按目录保存并恢复滚动锚点

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserScrollMemory.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserScrollMemoryTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserScrollRestoreWiringTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserBackNavigationTest.kt`

- [ ] **步骤 1：写纯状态 RED 测试**

  测试根列表、根目录、三层子目录使用不同 key；覆盖路径规范化、同 key 覆盖、LRU 第 129 项淘汰、
  稳定身份优先、身份丢失后的 position clamp 和空列表。

  固定数据接口：

  ```kotlin
  data class BrowserLocationKey(val rootId: Long, val normalizedPath: String)

  data class BrowserScrollAnchor(
      val entryName: String?,
      val isDirectory: Boolean?,
      val fallbackPosition: Int,
      val topOffsetPx: Int,
  )

  class BrowserScrollMemory(private val capacity: Int = 128) {
      fun save(key: BrowserLocationKey, anchor: BrowserScrollAnchor)
      fun get(key: BrowserLocationKey): BrowserScrollAnchor?
      fun resolvePosition(anchor: BrowserScrollAnchor, entries: List<SmbEntry>): Int
  }
  ```

- [ ] **步骤 2：运行 RED**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserScrollMemoryTest' --rerun-tasks --console=plain
  ```

  预期：因状态类尚不存在而编译失败。

- [ ] **步骤 3：实现进程会话 LRU**

  - 使用访问顺序 `LinkedHashMap`，容量严格为 128。
  - 默认实例放在不持有 Android 对象的进程级 holder 中。
  - 根列表 key 为 `rootId=0`、空路径。
  - 路径规范化只处理相对路径段，不接受 `..` 生成跨根 key。

- [ ] **步骤 4：增加 Adapter 只读条目访问**

  增加最小接口：

  ```kotlin
  fun entryAt(position: Int): SmbEntry? = items.getOrNull(position)
  fun snapshot(): List<SmbEntry> = items.toList()
  ```

  不借此修改选择模式、stable ID 或提交策略。

- [ ] **步骤 5：写生命周期接线 RED 测试**

  源码接线测试断言以下顺序：

  - 进入根、进入子目录、面包屑跳转、Back、播放器启动和 `onDestroyView()` 前先保存。
  - `adapter.submit()` 后先 `applyViewMode()`，再通过 `recycler.post` 恢复。
  - 恢复绑定当前目录加载代次，迟到响应不能滚动当前列表。

- [ ] **步骤 6：实现捕获与恢复**

  捕获第一个可见位置、条目身份和相对顶部偏移。恢复时：

  ```kotlin
  val target = scrollMemory.resolvePosition(anchor, adapter.snapshot())
  (recycler.layoutManager as? LinearLayoutManager)
      ?.scrollToPositionWithOffset(target, anchor.topOffsetPx)
  ```

  `GridLayoutManager` 走同一父类接口。空列表不调用非法位置；View 已销毁时回调立即退出。

- [ ] **步骤 7：GREEN 与导航回归**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserScrollMemoryTest' --tests 'is.xyz.mpv.browser.BrowserScrollRestoreWiringTest' --tests 'is.xyz.mpv.browser.BrowserBackNavigationTest' --tests 'is.xyz.mpv.browser.FileBrowserRefreshWiringTest' --console=plain
  ```

  预期：定向测试全部 PASS，目录错误态和刷新接线无回归。

**建议提交（仅获授权后）:** `按目录记忆并恢复文件浏览滚动位置`

## 任务 3：按当前目录排序构建视频播放计划

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserPlaybackPlanner.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/BrowserPlaybackIntentFactory.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserPlaybackPlannerTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserPlaybackIntentFactoryTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserPlaybackWiringTest.kt`

- [ ] **步骤 1：写播放计划 RED 测试**

  固定接口：

  ```kotlin
  data class BrowserPlaybackPlan(
      val entries: List<SmbEntry>,
      val startIndex: Int,
  )

  object BrowserPlaybackPlanner {
      fun plan(
          entries: List<SmbEntry>,
          clicked: SmbEntry,
          sortField: SortField,
          sortDir: SortDir,
          naturalSort: Boolean,
          showHidden: Boolean,
      ): BrowserPlaybackPlan?
  }
  ```

实现中由命名参数保持调用可读性；`entries` 是未受搜索/类型筛选影响的当前目录快照。

测试 NAME/MODIFIED/SIZE × ASC/DESC、自然数字排序、大小写视频扩展名、隐藏开关、非视频排除、
搜索过滤不作为输入、点击项处于中间、点击项消失后单文件降级。

- [ ] **步骤 2：运行 RED**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserPlaybackPlannerTest' --rerun-tasks --console=plain
  ```

  预期：因 Planner 尚不存在而编译失败。

- [ ] **步骤 3：实现纯 Planner**

  - 复制 `applyFilter()` 的 `showHidden` 规则。
  - 必须直接调用 `SortManager.sort()`，不得复制比较器。
  - 排序后使用统一 `isVideo()` 保留视频。
  - 保留完整顺序，不旋转列表。
  - 点击项按 `name + isDirectory` 定位；定位失败且点击项仍为视频时返回单项计划。

- [ ] **步骤 4：写 Intent RED 测试**

  单项断言 `ACTION_VIEW`；多项断言 `ACTION_SEND_MULTIPLE`、`video/*`、有序
  `EXTRA_STREAM`、起播 index/URI、前台请求和浏览器返回三个 extra。Factory 实际接口为：

  ```kotlin
  object BrowserPlaybackIntentFactory {
      fun create(
          context: Context,
          rootId: Long,
          parentPath: String,
          plan: BrowserPlaybackPlan,
      ): Intent
  }
  ```

- [ ] **步骤 5：实现 Fragment 启动接线**

  - 点击视频前先保存当前滚动锚点。
  - 从 `currentEntries` 和 `ViewSortSettings` 构建计划。
  - 用 `SmbUriBuilder` 按计划顺序生成全部 URI。
  - 使用 `playbackLauncher.launch()` 启动 Factory 结果。
  - 计划为空或只有点击项时安全降级，不发第二次目录请求。

- [ ] **步骤 6：GREEN**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserPlaybackPlannerTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackIntentFactoryTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackWiringTest' --tests 'is.xyz.mpv.browser.SortManagerTest' --console=plain
  ```

  预期：所有排序和 Intent 契约 PASS。

**建议提交（仅获授权后）:** `按当前目录排序生成完整视频播放列表`

## 任务 4：播放器按点击项起播并正确处理复用实例

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/player/PendingPlaylistStartController.kt`
- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/player/PlaylistNavigationController.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/BaseMPVView.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/PendingPlaylistStartControllerTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/PlaylistNavigationControllerTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/BrowserPlaybackIntentWiringTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/ActivityUiWiringTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/PlaybackHistoryWiringTest.kt`

- [ ] **步骤 1：写索引状态机 RED 测试**

  状态机只接收目标索引、当前 `playlist-count` 和 `playlist-pos`，返回
  `ACCEPT`、`SWITCH(index)` 或 `FALLBACK_ZERO`。覆盖目标 0、中间项、越界、二次
  `START_FILE`、清除后不重复切换。

- [ ] **步骤 2：运行 RED**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.player.PendingPlaylistStartControllerTest' --rerun-tasks --console=plain
  ```

  预期：状态机缺失而编译失败。

- [ ] **步骤 3：把 Intent 解析结果升级为媒体请求**

  在 `MPVActivity` 内使用：

  ```kotlin
  private data class ParsedMediaRequest(
      val path: String,
      val playlistStartIndex: Int?,
  )
  ```

  `ACTION_SEND_MULTIPLE` 解析时保留“原 URI → 安全解析后路径”的对应关系。优先用
  `EXTRA_PLAYLIST_START_URI` 在有效项中重算索引；找不到时只接受范围内
  `EXTRA_PLAYLIST_START_INDEX`，否则为 0。单个有效路径返回空索引。

- [ ] **步骤 4：新建播放器实例在 init 前设置起播项**

  `BaseMPVView.initialize()` 增加默认空参数：

  ```kotlin
  fun initialize(
      configDir: String,
      cacheDir: String,
      playlistStartIndex: Int? = null,
  )
  ```

  在 `MPVLib.init()` 之前调用 `MPVLib.setOptionString("playlist-start", index.toString())`。
  `MPVActivity.onCreate()` 先解析请求，再把索引传入 initialize，保持
  `initTrackPreference()` 先于 `playFile()`。

- [ ] **步骤 5：复用实例走前台切换**

  `onNewIntent()` 遇到 `EXTRA_FOREGROUND_PLAYBACK_REQUEST=true` 时：

  - 设置新 Intent 并使旧媒体代次失效。
  - 通过既有 `flushHistoryForSwitch` 切换。
  - 在 `loadfile` 前设置运行时 `playlist-start`。
  - 装载 pending 索引。
  - 不进入后台 append/replace 分支，不调用 `moveTaskToBack(true)`。

  没有该 extra 的外部 Intent 保持原逻辑。

- [x] **步骤 6：在 START_FILE 最前端核对目标**

  在历史代次、`beginHistorySession()` 和轨道偏好会话之前处理 pending：

  ```kotlin
  when (val action = playlistStartController.onStartFile(
      playlistCount,
      playlistPos,
      playlistPlayingPos,
  )) {
      is PlaylistStartAction.Switch ->
          MPVLib.command(arrayOf("playlist-play-index", action.index.toString()))
      PlaylistStartAction.Accept -> MPVLib.setPropertyString("playlist-start", "auto")
      PlaylistStartAction.None -> Unit
  }
  ```

  `playlist-playing-pos` 可用时优先于过渡期的 `playlist-pos`；执行 Switch 后立即从当前
  `START_FILE` 回调返回，避免错误首项写入历史；目标项的下一次 `START_FILE` 再进入既有流程。

- [x] **步骤 7：写接线测试并 GREEN**

  接线测试必须确认：

  - init 前设置 `playlist-start`。
  - 浏览器前台请求不触发 `moveTaskToBack(true)`。
  - pending 处理早于历史和轨道会话。
  - 上一项/下一项优先依据 `playlist-playing-pos` 计算目标并调用 `playlist-play-index`；属性
    不可用时保留 `playlist-prev`/`playlist-next` 兜底。
  - 媒体上一项/下一项按键不能绕过统一切换逻辑，且仍经 `flushHistoryForSwitch`。

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.player.PendingPlaylistStartControllerTest' --tests 'is.xyz.mpv.player.BrowserPlaybackIntentWiringTest' --tests 'is.xyz.mpv.player.ActivityUiWiringTest' --tests 'is.xyz.mpv.player.PlaybackHistoryWiringTest' --console=plain
  ```

  预期：定向测试全部 PASS，历史和播放器 UI 接线无回归。

**建议提交（仅获授权后）:** `修复目录播放列表起播与播放器复用切换`

## 任务 5：集中恢复浏览器并消除返回主界面

**文件:**

- 创建：`github/mpv-android/app/src/main/java/is/xyz/mpv/player/BrowserReturnPolicy.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserActivity.kt`
- 修改：`github/mpv-android/app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/BrowserReturnPolicyTest.kt`
- 创建：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/BrowserReturnWiringTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/player/PlayerDeleteWiringTest.kt`
- 修改：`github/mpv-android/app/src/test/java/is/xyz/mpv/browser/BrowserBackNavigationTest.kt`

- [ ] **步骤 1：写返回策略 RED 测试**

  覆盖有效根、无返回标记、非法 root ID、空父路径、系统 Back、工具栏 Back、SHUTDOWN、删除成功
  和删除失败。Intent 必须带：

  ```kotlin
  Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
      Intent.FLAG_ACTIVITY_SINGLE_TOP
  ```

  明确禁止 `FLAG_ACTIVITY_CLEAR_TOP`、修改清单 launchMode 或为一次退出启动两次浏览器。

- [ ] **步骤 2：运行 RED**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.player.BrowserReturnPolicyTest' --tests 'is.xyz.mpv.player.BrowserReturnWiringTest' --rerun-tasks --console=plain
  ```

  预期：返回策略和接线尚不存在而失败。

- [ ] **步骤 3：在 finishWithResult 集中恢复**

  保留 `setResult()`，随后只在浏览器来源且 root 有效时启动
  `FileBrowserActivity`，最后 `finish()`。删除成功分支只补 result extra，不再自己启动浏览器；
  非浏览器来源 SMB 删除保持现有显式回浏览器行为。

- [ ] **步骤 4：FileBrowserActivity 接收复用 Intent**

  新增 `onNewIntent()`、`setIntent()` 和统一位置解析。现有 Fragment 已创建时调用：

  ```kotlin
  fragment.navigateTo(rootId, initialPath)
  ```

  Fragment 尚未创建时保存不可变 pending location，并在创建完成后交付一次。`navigateTo()`
  取消旧目录请求、设置根与路径、更新面包屑、清空临时搜索并加载目标目录；加载完成后复用任务 2
  的滚动恢复。

- [ ] **步骤 5：GREEN 与删除回归**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.player.BrowserReturnPolicyTest' --tests 'is.xyz.mpv.player.BrowserReturnWiringTest' --tests 'is.xyz.mpv.player.PlayerDeleteWiringTest' --tests 'is.xyz.mpv.browser.BrowserBackNavigationTest' --console=plain
  ```

  预期：返回接线、删除结果、浏览器 Back 全部 PASS。

**建议提交（仅获授权后）:** `修复播放器返回原文件夹与任务栈恢复`

## 任务 6：整体验证、对抗审查和文档同步

**文件:**

- 修改：`docs/PROJECT-PROGRESS.md`
- 按审查结果创建：
  `docs/superpowers/reviews/2026-08-05-browser-navigation-playlist-file-icons-adversarial-review.md`
- 执行依据：
  `docs/superpowers/plans/2026-08-05-browser-navigation-playlist-file-icons-test-plan.md`

- [x] **步骤 1：运行全部本切片定向测试**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player\github\mpv-android
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.smb.SmbEntryTypeClassifierTest' --tests 'is.xyz.mpv.browser.BrowserEntryIconPolicyTest' --tests 'is.xyz.mpv.browser.BrowserScrollMemoryTest' --tests 'is.xyz.mpv.browser.BrowserScrollRestoreWiringTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackPlannerTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackIntentFactoryTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackWiringTest' --tests 'is.xyz.mpv.player.PendingPlaylistStartControllerTest' --tests 'is.xyz.mpv.player.PlaylistNavigationControllerTest' --tests 'is.xyz.mpv.player.BrowserPlaybackIntentWiringTest' --tests 'is.xyz.mpv.player.BrowserReturnPolicyTest' --tests 'is.xyz.mpv.player.BrowserReturnWiringTest' --rerun-tasks --console=plain
  ```

  预期：所有本切片测试 PASS。

- [x] **步骤 2：运行相关旧回归**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.SortManagerTest' --tests 'is.xyz.mpv.browser.SearchFilterTest' --tests 'is.xyz.mpv.browser.BrowserThumbnailRequestTest' --tests 'is.xyz.mpv.browser.BrowserBackNavigationTest' --tests 'is.xyz.mpv.browser.FileBrowserRefreshWiringTest' --tests 'is.xyz.mpv.player.ActivityUiWiringTest' --tests 'is.xyz.mpv.player.PlaybackHistoryWiringTest' --tests 'is.xyz.mpv.player.PlayerDeleteWiringTest' --rerun-tasks --console=plain
  ```

  预期：全部 PASS。

- [x] **步骤 3：全量单测与 APK**

  ```powershell
  .\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --console=plain
  ```

  完成口径：

  - 最佳结果：全量单测与 APK 均 PASS。
  - 若 V1.8 压缩包切片仍未补齐，允许只保留任务 0 记录的同一
    `SevenZipSupplyChainContractTest` 失败；本切片定向和相关旧回归必须全部 PASS，APK 必须
    PASS。此时状态只能写 `CODE_COMPLETE_TARGETED_PASS_WITH_BASELINE_FAILURE`，不能写全量 PASS。
  - 任何新增失败、失败签名变化或 APK 失败均为 FAIL。

- [x] **步骤 4：对抗审查**

  审查重点：

  - 是否仍存在第二套视频扩展名列表。
  - 搜索过滤是否错误缩小播放列表。
  - DESC 是否错误把目录/文件分组逻辑复制到 Planner。
  - 列表提交后是否被 `applyViewMode()` 再次重置滚动。
  - 迟到目录或缩略图回调是否污染新目录/ViewHolder。
  - 首次错误 `START_FILE` 是否写入历史或触发轨道扫描。
  - 浏览器 Intent 是否误走后台 `moveTaskToBack(true)`。
  - `finishWithResult()`、删除分支是否造成双浏览器或丢失 result。
  - 是否修改 manifest `singleTask`、历史、删除或手势的无关行为。

- [x] **步骤 5：Markdown、CodeGraph 和工作区检查**

  ```powershell
  Set-Location E:\Qin\ai\redroid_player
  codegraph.cmd sync
  codegraph.cmd status
  npx.cmd --yes markdownlint-cli2 'docs/superpowers/specs/2026-08-05-browser-navigation-playlist-file-icons-design.md' 'docs/superpowers/plans/2026-08-05-browser-navigation-playlist-file-icons.md' 'docs/superpowers/plans/2026-08-05-browser-navigation-playlist-file-icons-test-plan.md' 'docs/PROJECT-PROGRESS.md'
  git diff --check
  git status --short
  ```

  预期：CodeGraph up to date、Markdown 0 issue、无 whitespace error；状态中不出现 APK、build、
  设备导出物、凭据或第三方仓改动。

- [ ] **步骤 6：5556 真机验收**

  已完成既有 `172/transfer_test` 的真实 SMB ADB 烟测子集；完整专用夹具、人工触摸、人工图标
  视觉、网格、后台复用、SHUTDOWN、历史/删除和八组排序矩阵仍需真实验收后才能写 `DEVICE_PASS`。

- [x] **步骤 7：同步事实源**

  `docs/PROJECT-PROGRESS.md` 只记录实际证据：

  - 自动化总数、失败签名和 APK SHA-256。
  - 5556 设备序列号、安装结果、执行时间和逐项结论。
  - 未执行项按边界标 `NOT_RUN_DEVICE` 或 `NOT_RUN_MANUAL`，失败项标 `FAIL`，不得用计划状态替代结果。

## 实施收口记录（2026-08-05）

- 文件类型：`SmbEntryTypeClassifier` 统一视频、音频、图片、字幕、文档、压缩包和未知文件分类；
  新增 TXT/文档、压缩包、图片、视频和通用文件 VectorDrawable，视频缩略图仍保留失败回退。
- 导航滚动：以 `rootId + normalizedPath` 为 key 保存进程会话 LRU 锚点，列表和网格均在数据提交、
  视图模式设置之后恢复；条目消失时按旧位置限制范围。
- 播放列表：从未过滤的当前目录快照按 `SortManager` 当前规则生成全部视频，使用有序
  `ACTION_SEND_MULTIPLE` 和点击项 URI/index；Factory 实际接收 `BrowserPlaybackPlan`，在内部生成
  SMB URI，保持计划与 Intent 顺序一致。
- 播放器：新建实例在 `MPVLib.init()` 前设置 `playlist-start`；复用实例区分浏览器前台请求，
  首个 `START_FILE` 先核对目标，再进入历史和轨道偏好。
- 返回：`finishWithResult()` 统一通过 `REORDER_TO_FRONT | SINGLE_TOP` 恢复原浏览器；
  `FileBrowserActivity.onNewIntent()` 将根和目录交给现有 Fragment，避免返回主界面。
- Host 证据：136 个 XML 结果文件，864 tests / 0 failure / 0 error / 0 skipped；
  `:app:assembleDefaultDebug` 通过，APK SHA-256 为
  `BF007CE19B722B4DCC6F1D9AC7554521D0C5D7CA357E7BB52234BCA788D40A3A`。
- 5556 设备证据：在既有 `172/transfer_test` 的 3 个视频中，点击第二项实际打开第二项，
  `MEDIA_NEXT` 打开第三项，`MEDIA_PREVIOUS` 回到第二项；真实 4K SMB 命中 VAAPI；确认退出后
  顶层为 `FileBrowserActivity` 且仍在 `transfer_test`。根目录滚动后进入
  `v15_acceptance_1/M97_current_apk`，连续返回恢复根目录和中间目录的 ADB 可见位置。
  证据文件位于 `build_output\final-smoke-*.xml`、`build_output\final-smoke-*.log`。
- 设备边界：只在 `192.168.192.159:5556` 执行 `install -r` 和 ADB 烟测；
  `192.168.192.159:5555` 未操作。没有 txt/压缩包真实样本和人工视觉记录，不能标记
  `DEVICE_PASS` 或 `CLOSED`。
- CodeGraph：`codegraph.cmd sync` 和 `codegraph.cmd status` 均成功，索引为 up to date。
- Git：未执行暂存、提交、分支或推送。

**建议提交（仅获授权且所有拟提交文件通过 allowlist 复核后）:**
`完成文件浏览导航播放列表与类型图标并补齐验收证据`

## 完成定义

- 分类器、图标、滚动、播放计划、起播控制和返回策略均有先失败后通过的测试。
- 本切片全部定向测试及相关旧回归 PASS。
- APK 构建 PASS；全量单测状态准确报告，不掩盖既有供应链失败。
- 独立对抗审查没有未解决 P0/P1。
- 5556 的真实 SMB ADB 烟测子集通过；人工触摸、人工视觉、网格、后台复用、全部排序和完整
  任务栈矩阵仍为未验收项。
- 5555 未发生任何写操作。
- `docs/PROJECT-PROGRESS.md`、CodeGraph 和正式文档与当前事实一致。
- 未获 Git 授权时，完成定义不包含暂存、提交或推送。
