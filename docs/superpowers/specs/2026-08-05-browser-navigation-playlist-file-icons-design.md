# 文件浏览导航、目录播放列表与文件类型图标设计

**修订历史:**

- V1 (2026-08-05): 确认逐层滚动位置、目录视频播放列表、播放器返回恢复和文件类型图标方案。
- V2 (2026-08-05): 记录方案已落地并通过 Host 收口；真实 SMB 与人工 5556 验收仍未完成。
- V3 (2026-08-05): 依据 5556 真实 SMB 烟测补充 `playlist-playing-pos` 起播/切换契约，并记录返回与滚动子集通过、人工验收未完成。

## 状态

- 需求与方案已确认。
- 本文冻结行为契约；当前源码已实现，Host 自动化和 APK 已通过，5556 既有 SMB 的播放、返回和
  滚动子集已用 ADB 烟测通过，但不代表人工触摸、人工视觉或完整矩阵验收通过。
- 开发切片编号：`V1.8-BROWSER-NAV-PLAYLIST-1`。
- 本切片保留播放器 `singleTask`、后台播放、MediaSession、播放历史、断电续播、当前媒体删除和手势行为。

## 用户目标

1. 从任意目录进入子目录后，返回时恢复该层离开前的滚动位置；多层目录分别记忆。
2. 播放视频时建立当前目录的完整视频播放列表；上一项和下一项严格遵循当前目录排序。
3. 从播放界面返回时回到原 SMB 根、原目录和原滚动位置，不再偶发落到主界面。
4. 文件浏览器按类型显示文件图标，至少覆盖文本、压缩包、图片、音频、字幕、视频和未知文件。

## 现状与根因

### 浏览器滚动位置

`FileBrowserFragment` 每次加载目录后重新提交列表，视图模式切换还可能替换
`LayoutManager`。当前没有按目录保存锚点，因此返回父目录时只能显示默认位置。

### 上一项与下一项

浏览器当前通过 `ACTION_VIEW` 只向 `MPVActivity` 传入被点击的单个视频 URI。
播放器按钮已经调用 `playlist-prev` 和 `playlist-next`，但单文件播放时内部播放列表只有一项，
所以按钮表现为失效。修复点是构建目录播放列表；在动态内存播放列表的 `START_FILE` 过渡期，
还必须用 `playlist-playing-pos` 识别实际项，并由 `PlaylistNavigationController` 计算目标后调用
`playlist-play-index`，避免旧的 `playlist-pos` 造成中间项首播或前后切换错位。

### 偶发返回主界面

`MPVActivity` 在清单中为 `singleTask`。当已有播放器实例位于浏览器下方时，再次从浏览器启动
播放器，Android 可以复用该实例并清除其上方的浏览器 Activity；播放器结束后，原浏览器已不在
返回栈中，于是直接露出主界面。`FLAG_ACTIVITY_REORDER_TO_FRONT` 不能单独消除
`singleTask` 的清栈语义。

此外，当前 `MPVActivity.onNewIntent()` 在“后台播放已恢复”状态下会把新媒体追加或替换后调用
`moveTaskToBack(true)`。浏览器内明确点击视频属于前台播放请求，不能走外部应用后台追加分支。

Android 官方文档说明，`singleTask` 复用实例时会移除其上方 Activity，并通过
`onNewIntent()` 交付新 Intent：
[Tasks and the back stack](https://developer.android.com/guide/components/activities/tasks-and-back-stack)。

## 范围

### 本切片包含

- 统一、大小写不敏感的文件类型分类。
- 列表和网格模式的分类图标及视频缩略图失败回退。
- 按 SMB 根和目录路径保存进程会话内滚动锚点。
- 按当前目录显示隐藏设置和排序设置生成视频播放列表。
- 新建播放器和复用播放器两条路径的起播索引处理。
- 浏览器来源播放器的前台播放语义。
- 播放器所有集中退出路径返回或重建原浏览器位置。
- Host/JVM 回归、构建门禁和 `192.168.192.159:5556` 真机验收。

### 非目标

- 不通过读取 SMB 文件头、MIME 或媒体探测来识别未知扩展名。
- 不承诺无扩展名或不在白名单中的视频进入目录播放列表。
- 不改变播放器 `singleTask`，不修改 Native mpv 单例架构。
- 不新增视频随机、循环或跨目录播放。
- 不让临时搜索词或类型筛选改变目录播放列表。
- 不把滚动位置持久化到数据库或跨进程恢复。
- 不因显示压缩包图标而扩大实际解压格式能力。
- 不重构无关浏览器、播放器、时间线、历史或删除代码。

## 统一文件类型分类

### 分类接口

新增唯一事实源 `SmbEntryTypeClassifier`。`SmbEntry.isVideo()`、搜索类型筛选、视频缩略图请求、
文件图标和目录播放列表全部通过该分类器判断，禁止各自维护视频扩展名集合。

分类顺序固定为：

1. 目录。
2. 分卷压缩包名称模式。
3. 视频、音频、图片、字幕、文档、普通压缩包扩展名。
4. 未知文件。

文件名先取最后一个路径段，再以 `Locale.ROOT` 转小写；分类不区分扩展名大小写。

### 类型与扩展名

| 类型 | 首版识别范围 | 图标 |
|---|---|---|
| 目录 | `isDirectory=true` | 既有文件夹图标 |
| 视频 | `3g2`、`3gp`、`amv`、`asf`、`avi`、`divx`、`dv`、`f4v`、`flv`、`m2t`、`m2ts`、`m4v`、`mkv`、`mov`、`mp4`、`mpe`、`mpeg`、`mpg`、`mts`、`mxf`、`nut`、`ogm`、`ogv`、`qt`、`rm`、`rmvb`、`ts`、`vob`、`vro`、`webm`、`wmv`、`y4m` | 视频文件图标；缩略图成功后显示缩略图 |
| 音频 | `aac`、`ac3`、`aif`、`aiff`、`alac`、`ape`、`dts`、`flac`、`m4a`、`mka`、`mp2`、`mp3`、`oga`、`ogg`、`opus`、`wav`、`wma` | 既有音频图标 |
| 图片 | `avif`、`bmp`、`gif`、`heic`、`heif`、`jpeg`、`jpg`、`png`、`svg`、`tif`、`tiff`、`webp` | 图片文件图标 |
| 字幕 | `ass`、`idx`、`lrc`、`smi`、`srt`、`ssa`、`sub`、`sup`、`vtt` | 既有字幕图标 |
| 文本/文档 | `cfg`、`conf`、`csv`、`doc`、`docx`、`epub`、`htm`、`html`、`ini`、`json`、`log`、`md`、`nfo`、`odt`、`pdf`、`ppt`、`pptx`、`rtf`、`tex`、`txt`、`xls`、`xlsx`、`xml`、`yaml`、`yml` | 文本文档图标 |
| 压缩包 | `7z`、`bz2`、`cab`、`gz`、`iso`、`rar`、`tar`、`tbz`、`tbz2`、`tgz`、`txz`、`xz`、`zip`、`zipx`、`zst`；以及 `.7z.NNN`、`.zNN`、`.rNN`、`.partN.rar` | 压缩包图标 |
| 未知 | 其余普通文件 | 通用文件图标 |

`.partN.rar`、`.7z.NNN`、`.zNN` 和 `.rNN` 的 `N` 只接受十进制数字。压缩包分类仅决定视觉图标；
“解压到当前文件夹”仍只由既有 ZIP、7z、RAR 及受支持分卷能力决定。例如 `tar` 可以显示压缩包
图标，但不能因此出现未实现的解压操作。

### 图标与缩略图

- 图标使用 VectorDrawable，不增加第三方依赖。
- 统一使用既有 `ui_acc` 着色，保持 V3.5 浅暖蓝主题。
- 视频绑定时先显示视频文件图标，再发起既有缩略图请求。
- 缩略图成功时清除 tint 并显示 Bitmap。
- 缩略图失败、被取消、没有 loader 或 ViewHolder 被复用时，保留或恢复视频文件图标。
- 非视频文件不发起视频缩略图请求。
- 文件类型图标不改变文件的单击、长按、删除或解压权限。

## 逐层滚动位置

### 数据模型

`BrowserLocationKey`：

- `rootId`：SMB 根 ID；根列表固定使用 `0`。
- `normalizedPath`：去除首尾分隔符、合并空段后的相对路径；根目录为空字符串。

`BrowserScrollAnchor`：

- `entryName` 和 `isDirectory`：离开时第一个可见目录项的稳定身份。
- `fallbackPosition`：该项当时的 adapter 位置。
- `topOffsetPx`：该项顶部相对 RecyclerView 内容顶部的偏移。

进程内 `BrowserScrollMemory` 使用访问顺序 LRU，最多保存 128 个位置，只保存值对象，不持有
Activity、Fragment、View、Adapter 或 Context。进程结束后清空符合本切片范围。

### 保存时机

在改变当前位置前保存当前锚点：

- 根列表进入某个 SMB 根。
- 当前目录进入子目录。
- 点击面包屑跳转祖先目录。
- 系统 Back 或工具栏返回上一级。
- 点击视频启动播放器。
- `onDestroyView()` 清理 View 引用前。

保存动作必须发生在修改 `currentRoot`、`pathSegments` 或提交新列表之前。

### 恢复时机

目录异步加载成功后按以下顺序恢复：

1. 应用显示隐藏和当前排序。
2. 提交 adapter 数据。
3. 应用列表或网格 `LayoutManager`。
4. 在 RecyclerView 下一次布局回调中恢复锚点。

先按 `entryName + isDirectory` 在新列表中查找；找到后恢复该项及 `topOffsetPx`。若目录内容已
变化且锚点项消失，则把 `fallbackPosition` 限制在新列表范围内；空列表回到顶部。恢复动作绑定
当前目录加载代次，迟到的旧目录响应不得滚动新目录。

`GridLayoutManager` 继承 `LinearLayoutManager`，列表和网格均使用
`scrollToPositionWithOffset()`。切换视图模式后使用该模式自己的当前位置；本切片不跨模式换算
视觉行号。

## 当前目录视频播放列表

### 列表来源

点击视频时，`BrowserPlaybackPlanner` 从当前目录原始 `currentEntries` 生成计划：

1. 按当前根的 `showHidden` 去除隐藏项。
2. 读取同一根的 `SortField`、`SortDir` 和自然排序开关。
3. 调用既有 `SortManager.sort()`。
4. 使用统一分类器保留全部视频。
5. 在完整排序结果中定位被点击视频的起播索引。

临时搜索文本和 `EntryType.VIDEO` 筛选只影响当前屏幕，不参与播放列表生成。播放列表保持完整
排序，不把点击项旋转到第一项。

### 计划与 Intent

`BrowserPlaybackPlan` 至少包含：

- 按顺序排列的 `nassmb://` URI。
- `startIndex`。
- 被点击 URI。
- 返回用 `rootId` 和父目录路径。

多于一个视频时，以 `ACTION_SEND_MULTIPLE` 和 `Intent.EXTRA_STREAM` 传入 URI 列表；单个视频
继续使用 `ACTION_VIEW`。浏览器同时传入：

- `EXTRA_PLAYLIST_START_INDEX`。
- `EXTRA_PLAYLIST_START_URI`。
- `EXTRA_FOREGROUND_PLAYBACK_REQUEST=true`。
- 既有 `EXTRA_RETURN_TO_BROWSER`、`EXTRA_RETURN_ROOT_ID` 和
  `EXTRA_RETURN_PARENT_PATH`。

### 起播索引

`MPVActivity` 解析多 URI 时先丢弃不能安全解析的项，再优先通过点击 URI 在实际列表中重算索引；
找不到时使用仍在范围内的传入索引，否则回退到 0。只有一个有效项时降级为单文件。

新建播放器实例时，在 `MPVLib.init()` 前设置 `playlist-start`，避免先播放列表第一项。复用
播放器时，在加载内存 M3U 前设置同名运行时属性，并由一个一次性
`PendingPlaylistStartController` 在首次 `START_FILE` 核对 `playlist-count` 和
`playlist-pos`：

- 已在目标项：清除 pending，恢复 `playlist-start=auto`，继续既有历史和轨道流程。
- 尚未在目标项且目标有效：先执行 `playlist-play-index <index>` 并返回，不为错误首项建立历史会话。
- 目标无效：回退第 0 项，清除 pending 后继续。

mpv 官方手册明确 `playlist-start` 为从 0 开始的初始播放索引，`playlist-play-index` 用于启动
指定列表项，`playlist-prev/next` 用于前后切换：
[mpv manual](https://mpv.io/manual/master/)。

### 上一项和下一项

保留现有 `playlistPrev()`、`playlistNext()`、通知按钮及历史切换栅栏。播放列表创建成功后，
这些入口自然切换当前目录内的前后视频。首项按“上一项”和末项按“下一项”继续遵循 mpv 现有
weak 行为，不新增循环。

## 播放器返回浏览器

### 浏览器来源前台请求

`EXTRA_FOREGROUND_PLAYBACK_REQUEST=true` 时，`MPVActivity.onNewIntent()` 必须：

- 复用现有 mpv 实例并切换到新播放计划。
- 不进入后台追加/替换分支。
- 不调用 `moveTaskToBack(true)`。
- 继续执行既有历史切换、代次失效、删除保护和 MediaSession 更新。

来自其他应用且没有该 extra 的 Intent 保持现有后台追加/替换行为。

### 集中返回策略

`finishWithResult()` 仍是工具栏 Back、系统 Back、播放列表退出确认、mpv `SHUTDOWN` 和删除成功
等路径的集中出口。在调用 `finish()` 前：

1. 正常设置原 Activity Result 和播放位置/删除结果。
2. 若当前 Intent 标记返回浏览器且 `rootId > 0`，构造 `FileBrowserActivity` Intent。
3. 带入 `EXTRA_ROOT_ID` 和 `EXTRA_INITIAL_PATH`。
4. 使用 `FLAG_ACTIVITY_REORDER_TO_FRONT | FLAG_ACTIVITY_SINGLE_TOP` 启动浏览器。
5. 最后结束播放器。

浏览器实例仍存在时复用；已被 `singleTask` 清除时重建。`FileBrowserActivity.onNewIntent()`
调用 `setIntent()`，把根和目录交给现有 `FileBrowserFragment`；新建实例由 `onCreate()` 使用
同一解析规则。Fragment 加载目标目录后从进程会话滚动存储恢复位置。

`MPVActivity` 的清单 `singleTask` 和 `FileBrowserActivity` 的清单启动模式均不修改。真机若出现
两个浏览器实例、跨任务重复或返回仍落主界面，视为实现失败，必须根据实际 `dumpsys activity`
修订，不能用额外 `CLEAR_TOP` 掩盖。

### 删除兼容

当前媒体删除成功仍通过 `finishWithResult()` 返回 `EXTRA_MEDIA_DELETED=true`，浏览器继续刷新
当前目录。集中返回策略只能启动一次浏览器，不得在删除专用分支再次启动，避免双重导航。删除
失败或超时继续停留播放器并恢复播放，不触发浏览器返回。

## 降级和错误处理

| 场景 | 处理 |
|---|---|
| 当前目录只有一个视频 | 使用单文件 `ACTION_VIEW`，上一项/下一项保持无可切换 |
| 点击项在构造计划前消失 | 仅尝试播放被点击 URI，不伪造其他索引 |
| 部分 URI 解析失败 | 从有效 URI 重建列表，并按点击 URI重算索引 |
| 起播索引越界 | 点击 URI 可定位则使用其实际索引，否则回退 0 |
| 滚动锚点项被删除 | 使用限制到列表范围内的旧 adapter 位置 |
| 目录为空 | 显示既有空目录状态并回到顶部 |
| 返回目标 SMB 根不存在 | 显示根列表或既有稳定错误，不静默跳主界面 |
| 返回目录加载失败 | 保持文件浏览器和面包屑，显示既有 SMB 错误 |
| 未知扩展名实际可由 mpv 播放 | 显示通用文件图标，不进入目录视频播放列表 |

## 性能与安全边界

- 文件类型判断只处理文件名，不增加 SMB 请求。
- 播放列表只复用当前已加载目录项，不重新枚举目录。
- 滚动存储上限 128，避免无界内存增长。
- 不在日志中输出 SMB 凭据；URI 继续使用 root ID 方案。
- 不修改 5555 参考机，不清除 5556 应用数据。
- 目录加载、缩略图和文件夹计数的取消语义保持不变。

## 验收标准

### Host/JVM

- 统一分类器覆盖大小写、常见视频、文本、图片、字幕、音频、普通压缩包和分卷压缩包。
- `SmbEntry.isVideo()`、搜索、缩略图和播放计划均使用同一分类器。
- 每个目录键独立保存并恢复稳定锚点；锚点丢失时降级正确。
- 六种排序组合生成的播放顺序与 `SortManager` 一致，搜索条件不改变计划。
- 起播索引按点击 URI 校正，上一项/下一项不再面对单项列表。
- 浏览器来源新 Intent 不走后台 `moveTaskToBack(true)`。
- 所有集中退出路径执行一次浏览器恢复，删除结果仍可交付。

### 5556 真机

- 列表和网格模式下连续进入至少三层目录，每层滚动后逐级返回，均回到原锚点。
- 混合文件目录显示正确分类图标；视频缩略图失败时显示视频图标。
- 每种当前排序下，从中间视频起播，上一项和下一项严格对应同目录排序。
- 显示隐藏关闭时隐藏视频不入列表；开启时按排序加入。
- 搜索命中单个视频时，播放列表仍包含当前目录全部可见视频。
- 新建播放器和已存在后台播放器两条路径均在点击项起播。
- 系统 Back、工具栏 Back 和删除成功返回原根、原目录、原滚动位置。
- `dumpsys activity activities` 中没有重复浏览器实例或异常跨任务栈。
- 无新增 Fatal、ANR、历史串媒体、删除回归或配置丢失。

## 状态边界

- 自动化测试与 Debug APK 构建通过，只能记为 `CODE_COMPLETE_HOST_PASS`。
- 5556 真实 SMB、真实点击和任务栈矩阵全部通过后，才能记为 `DEVICE_PASS`。
- 旧截图、旧日志、Robolectric、ADB XML 或构建成功不能替代真机视觉与导航验收。
- 当前全量单测基线存在与本切片无关的 7-Zip 供应链清单失败；实施时必须重新运行并确认失败
  签名没有扩大，不能把全量状态写成 PASS。
