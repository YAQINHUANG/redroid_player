# V1.8 文件浏览导航、目录播放列表与类型图标独立测试计划

<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1 (2026-08-05): 建立 Host、构建、5556 真实 SMB、任务栈和回归验收矩阵。
- V2 (2026-08-05): 记录 Host 全量测试、APK 构建、CodeGraph 和 5556 安装启动结果；真实 SMB 夹具及人工触控矩阵仍未执行。
- V3 (2026-08-05): 记录 5556 既有 SMB 的中间项首播、上一项、下一项、返回和逐层滚动 ADB 烟测；新增起播/切换索引回归，保留人工视觉和完整矩阵边界。

## 文档状态

- 当前状态：`CODE_COMPLETE_HOST_PASS / DEVICE_SMOKE_SUBSET_PASS / NOT_RUN_MANUAL`。
- Host 自动化和 APK 已执行并通过；5556 既有 `172/transfer_test` 真实 SMB 路径的播放、返回和滚动子集
  已用 ADB 烟测通过，但不代表人工触摸、人工视觉、网格或完整矩阵验收通过。
- 被测设计：
  `docs/superpowers/specs/2026-08-05-browser-navigation-playlist-file-icons-design.md`。
- 被测实施计划：
  `docs/superpowers/plans/2026-08-05-browser-navigation-playlist-file-icons.md`。

## 测试目标

独立确认以下结果：

1. 文件类型分类与图标覆盖需求范围，视频缩略图失败时回退正确。
2. 每个目录层级分别保存滚动锚点，列表和网格逐层返回均恢复。
3. 播放器内部列表包含当前目录全部可见视频，顺序与目录排序完全一致。
4. 从列表中间项起播后，上一项和下一项切换正确。
5. 新建播放器和复用后台播放器两条路径都显示点击项。
6. 播放器退出稳定返回原根、原目录和原滚动位置，不产生重复 Activity。
7. 历史、断电续播、当前媒体删除、后台播放和既有 SMB 错误行为无回归。

## 证据分层

| 层级 | 可证明 | 不可替代 |
|---|---|---|
| 纯 JVM 测试 | 分类、排序、锚点、索引、返回策略的确定性逻辑 | 真实 RecyclerView、mpv、任务栈 |
| 源码接线测试 | 关键调用存在且顺序符合契约 | Android 生命周期真实行为 |
| Debug APK 构建 | 工程可编译、资源可打包 | 功能可用 |
| ADB 日志/XML/截图 | 辅助定位、任务栈和可见状态 | 人工视觉和真实点击 |
| 5556 真实 SMB 操作 | 最终导航、播放、返回和视觉行为 | 5555 参考机或旧证据 |

自动化、构建和真机结论分别记录。只有全部真机门禁完成后才能写 `DEVICE_PASS`。

## 环境与安全边界

- 工作目录：`E:\Qin\ai\redroid_player\github\mpv-android`。
- JDK：`D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10`。
- Android SDK：`D:\Dev\Android\sdk`。
- 可写测试机：`192.168.192.159:5556`。
- 只读参考机：`192.168.192.159:5555`。
- 通用 APK：
  `app\build\outputs\apk\default\debug\app-default-universal-debug.apk`。
- 只使用 `adb -s 192.168.192.159:5556 install -r`；禁止卸载和清除应用数据。
- 禁止对 5555 执行 install、uninstall、force-stop、pm clear、am start、输入事件或媒体写入。
- 真机媒体使用专用 SMB 夹具目录；不得修改用户正式媒体。
- 证据写入 `build_output\v1.8-browser-navigation`，该目录不得提交。

## SMB 夹具

测试根显示名固定为 `V18_BROWSER_NAV_FIXTURE`，根内创建
`v18_browser_navigation_1`。夹具由 NAS 管理者在验收前准备；夹具未就绪时对应用例标
`BLOCKED_EXTERNAL_FIXTURE`，不能用本地文件替代。

### 深层滚动夹具

目录结构：

```text
v18_browser_navigation_1/
  scroll/
    L1-000/ ... L1-119/
    L1-080/
      L2-000/ ... L2-119/
      L2-070/
        L3-000/ ... L3-119/
        L3-060/
          leaf-000.txt ... leaf-119.txt
```

同名目录只出现一次；每层至少 120 项，足以在测试屏幕上产生明显滚动。目录排序设置为名称升序、
自然排序开启时，分别在 `L1-080`、`L2-070`、`L3-060` 附近保存锚点。

### 混合类型与播放顺序夹具

目录 `v18_browser_navigation_1/media` 至少包含：

| 名称 | 类型 | 大小顺序值 | 修改时间顺序值 |
|---|---|---:|---:|
| `alpha.AVI` | 视频 | 6 | 4 |
| `beta.webm` | 视频 | 2 | 12 |
| `gamma.M2TS` | 视频 | 10 | 8 |
| `legacy.rmvb` | 视频 | 4 | 10 |
| `video2.MP4` | 视频 | 12 | 6 |
| `video10.mkv` | 视频 | 8 | 2 |
| `.hidden.MOV` | 隐藏视频 | 14 | 14 |
| `note.txt` | 文本 | 任意 | 任意 |
| `manual.pdf` | 文档 | 任意 | 任意 |
| `archive.zip` | 压缩包且既有能力可识别 | 任意 | 任意 |
| `backup.tar` | 只显示压缩包图标 | 任意 | 任意 |
| `set.7z.001` | 分卷压缩包图标 | 任意 | 任意 |
| `photo.webp` | 图片 | 任意 | 任意 |
| `track.flac` | 音频 | 任意 | 任意 |
| `subtitle.srt` | 字幕 | 任意 | 任意 |
| `unknown.bin` | 未知文件 | 任意 | 任意 |
| `folder.mp4/` | 名称像视频的目录 | 不适用 | 不适用 |

六个非隐藏视频均应可实际播放至少 10 秒，内容画面或片头应能区分文件。大小顺序值和修改时间
顺序值只要求严格递增关系，不要求对应固定字节数或固定日期。

另准备 `delete-me.mp4` 作为一次性删除回归夹具。只有 NAS 管理者明确允许删除该专用文件时执行
删除用例；未授权时标 `BLOCKED_EXTERNAL_DELETE_AUTH`。

## Host 自动化测试

### AUTO-001 分类与图标

运行：

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.smb.SmbEntryTypeClassifierTest' --tests 'is.xyz.mpv.browser.BrowserEntryIconPolicyTest' --tests 'is.xyz.mpv.browser.BrowserThumbnailRequestTest' --rerun-tasks --console=plain
```

通过条件：

- 设计规格中的视频扩展名逐项通过大小写测试。
- 文本、压缩包、分卷、图片、音频、字幕、目录和未知类型通过。
- 只有视频发起缩略图；失败 placeholder 为视频图标。

### AUTO-002 逐层滚动状态

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserScrollMemoryTest' --tests 'is.xyz.mpv.browser.BrowserScrollRestoreWiringTest' --tests 'is.xyz.mpv.browser.BrowserBackNavigationTest' --rerun-tasks --console=plain
```

通过条件：

- 根列表、根目录、L1、L2、L3 的 key 相互独立。
- LRU 只保留最近 128 项。
- 身份命中优先于旧 position；身份丢失时 clamp；空列表不越界。
- 保存和恢复顺序符合实施计划，迟到加载代次被拒绝。

### AUTO-003 播放计划

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.browser.BrowserPlaybackPlannerTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackIntentFactoryTest' --tests 'is.xyz.mpv.browser.BrowserPlaybackWiringTest' --tests 'is.xyz.mpv.browser.SortManagerTest' --tests 'is.xyz.mpv.browser.SearchFilterTest' --rerun-tasks --console=plain
```

通过条件：

- NAME/MODIFIED/SIZE × ASC/DESC 均与 `SortManager` 一致。
- 自然排序开启时 `video2` 位于 `video10` 前；关闭时按普通字符串顺序。
- 搜索和类型筛选不缩小播放计划。
- 隐藏开关生效，非视频不进入列表。
- 多项 Intent 顺序、起播索引、点击 URI、前台请求和返回 extras 正确。

### AUTO-004 播放器起播与返回

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.player.PendingPlaylistStartControllerTest' --tests 'is.xyz.mpv.player.BrowserPlaybackIntentWiringTest' --tests 'is.xyz.mpv.player.BrowserReturnPolicyTest' --tests 'is.xyz.mpv.player.BrowserReturnWiringTest' --tests 'is.xyz.mpv.player.ActivityUiWiringTest' --tests 'is.xyz.mpv.player.PlaybackHistoryWiringTest' --tests 'is.xyz.mpv.player.PlayerDeleteWiringTest' --rerun-tasks --console=plain
```

通过条件：

- 点击 URI 优先校正索引，越界回退 0。
- 新实例在 init 前设置 `playlist-start`。
- 复用实例前台请求不调用 `moveTaskToBack(true)`。
- 错误首项的 `START_FILE` 不进入历史和轨道会话。
- `finishWithResult()` 只恢复一次浏览器，删除结果仍交付。

### AUTO-005 全量与 APK

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --console=plain
```

判定：

- 全量单测和 APK 都成功：`HOST_FULL_PASS`。
- 若且仅若仍是 2026-08-05 记录的同一
  `SevenZipSupplyChainContractTest > 源码清单只能引用仓库内的可追溯源码` 失败，且仍只缺
  `CRC.cpp`、`CrcReg.cpp`、`DynLimBuf.cpp`、`IntToString.cpp`、
  `LzFindPrepare.cpp`，同时 AUTO-001 至 AUTO-004 和 APK 成功：
  `HOST_TARGETED_PASS_WITH_KNOWN_BASELINE_FAILURE`。
- 测试数变化本身不是失败；任何新增失败、错误签名变化或 APK 失败：`HOST_FAIL`。

## 预期播放顺序

默认关闭“显示隐藏”。每行从第三项起播，验证一次上一项和下一项：

| 排序 | 完整预期顺序 | 起播项 | 上一项 | 下一项 |
|---|---|---|---|---|
| 名称升序，自然开启 | alpha、beta、gamma、legacy、video2、video10 | gamma | beta | legacy |
| 名称降序，自然开启 | video10、video2、legacy、gamma、beta、alpha | legacy | video2 | gamma |
| 名称升序，自然关闭 | alpha、beta、gamma、legacy、video10、video2 | gamma | beta | legacy |
| 名称降序，自然关闭 | video2、video10、legacy、gamma、beta、alpha | legacy | video10 | gamma |
| 大小升序 | beta、legacy、alpha、video10、gamma、video2 | alpha | legacy | video10 |
| 大小降序 | video2、gamma、video10、alpha、legacy、beta | video10 | gamma | alpha |
| 修改时间升序 | video10、alpha、video2、gamma、legacy、beta | video2 | alpha | gamma |
| 修改时间降序 | beta、legacy、gamma、video2、alpha、video10 | gamma | legacy | video2 |

显示隐藏开启后，`.hidden.MOV` 必须按同一比较器插入，不允许固定追加到首尾。

## 5556 安装与证据初始化

### DEVICE-000 设备和 APK 身份

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$device='192.168.192.159:5556'
$apk='app\build\outputs\apk\default\debug\app-default-universal-debug.apk'
adb connect $device
adb devices -l
Get-FileHash -Algorithm SHA256 -LiteralPath $apk
adb -s $device install -r $apk
adb -s $device shell dumpsys package is.xyz.mpv | Select-String -Pattern 'versionName|versionCode|lastUpdateTime'
```

通过条件：

- `adb devices -l` 中 5556 为 `device`。
- 安装目标命令明确含 `-s 192.168.192.159:5556`。
- `install -r` 返回 `Success`。
- 记录 APK SHA-256、包版本和安装时间。
- 命令历史中没有针对 5555 的写操作。

日志证据从安装完成时间开始读取，不清空全局 logcat：

```powershell
$startTime=Get-Date -Format 'MM-dd HH:mm:ss.fff'
adb -s $device shell am start -n is.xyz.mpv/.home.HomeActivity
```

## 5556 手工与任务栈矩阵

### ICON-001 混合类型图标

1. 通过真实触摸进入 `V18_BROWSER_NAV_FIXTURE/v18_browser_navigation_1/media`。
2. 分别在列表和网格模式查看所有夹具。
3. 等待视频缩略图；对一个无法生成缩略图的视频验证回退。
4. 长按 `backup.tar`，确认只有压缩包视觉图标，不因此出现未实现的解压能力。

通过条件：

- 目录、视频、音频、图片、字幕、文档、压缩包、未知八类视觉可区分。
- `note.txt` 为文档图标；`archive.zip`、`backup.tar`、`set.7z.001` 为压缩包图标。
- `folder.mp4` 始终为目录图标。
- 视频缩略图失败后不是空白、旧缩略图或通用播放箭头。
- 视觉结论由人工观察签字；截图只作辅助。

### SCROLL-001 列表三层逐级返回

1. 设置名称升序、自然排序开启、列表模式。
2. 在 `scroll` 滚动至 `L1-080` 附近，记录第一个可见项和顶部偏移，进入 `L1-080`。
3. 在 L1 滚动至 `L2-070` 附近并进入。
4. 在 L2 滚动至 `L3-060` 附近并进入。
5. 在 L3 叶子列表滚动至 `leaf-090.txt` 附近。
6. 连续按系统 Back，依次回到 L2、L1、scroll。

通过条件：每层第一个可见项与离开前相同，顶部偏移误差不超过 2 px；没有跳顶、串层或短暂恢复后
再次跳顶。

### SCROLL-002 网格三层逐级返回

重复 SCROLL-001，但使用网格模式。通过条件相同；锚点以首个可见 adapter 项为准。

### SCROLL-003 面包屑与内容变化降级

1. 在 L3 滚动后通过面包屑直接跳回 L1。
2. 再进入 L2/L3，确认各层记忆仍独立。
3. 由 NAS 管理者在专用夹具中临时移走已保存锚点项，再返回该层。

通过条件：面包屑目标恢复原位置；锚点项消失时落到合法邻近位置，不崩溃、不越界。没有 NAS
夹具写入权限时第 3 步标 `BLOCKED_EXTERNAL_FIXTURE_MUTATION`。

### PLAYLIST-001 八组排序

按“预期播放顺序”表逐行执行：

1. 设置指定排序。
2. 点击指定起播项。
3. 确认第一帧和标题属于起播项，而不是列表第一项。
4. 点击上一项，确认对应文件。
5. 返回起播项后点击下一项，确认对应文件。
6. 连续切换到首尾，确认顺序完整且不循环。

通过条件：八行全部与表一致；任一格式被漏掉、顺序不同、起播错误或按钮无响应均为 FAIL。

### PLAYLIST-002 搜索不缩小播放列表

1. 清除类型筛选，搜索 `gamma`，屏幕只显示 `gamma.M2TS`。
2. 点击该视频。
3. 验证上一项和下一项仍为当前排序下的目录相邻视频。
4. 改用“仅视频”筛选重复。

通过条件：搜索和类型筛选不改变内部播放列表；播放器仍有六个非隐藏视频。

### PLAYLIST-003 隐藏开关

1. 关闭显示隐藏，播放任意视频并遍历首尾。
2. 确认 `.hidden.MOV` 不出现。
3. 开启显示隐藏，重建播放列表并按当前排序遍历。

通过条件：隐藏视频只在开关开启后加入，并位于排序比较器决定的位置。

### PLAYLIST-004 既有 SMB 中间项烟测

使用 5556 既有 `172/transfer_test` 的三个同目录视频，点击第二项并记录 mpv 的 `Opening`
路径；随后发送媒体下一项和上一项按键，分别记录路径。

通过条件：第二项首播、第三项下一项、第二项上一项均与目录顺序一致。该用例使用 ADB 输入，
状态只能记为 `PASS_ADB_SUBSTITUTE`，不能替代人工按钮/触摸验收。

### RETURN-001 新建播放器返回

1. 在 media 目录滚动，使起播项位于屏幕中部。
2. 点击视频，等待实际播放。
3. 使用系统 Back 返回。
4. 重复一次，改用播放器工具栏 Back。

通过条件：两次均回到 `media`，原排序、视图模式、显示隐藏和滚动锚点不变，不出现主界面。

### RETURN-002 已存在后台播放器复用

1. 从浏览器播放 `alpha.AVI`。
2. 按 Home，使播放器实例按既有后台播放设置保留。
3. 在 5556 执行 `adb shell am start -n is.xyz.mpv/.home.HomeActivity`，再通过真实触摸进入文件浏览器。
4. 回到 media 目录，滚动后点击 `gamma.M2TS`。
5. 确认播放器立即处于前台并播放 gamma，不是后台追加后退回桌面。
6. 按 Back。

通过条件：点击项起播；不出现 `alpha` 短暂写入新历史会话；返回原 media 目录和锚点，不直接到
HomeActivity。

### RETURN-003 SHUTDOWN 与播放列表末尾

从非末项起播后逐项播放到末尾，让 mpv 自然结束；若播放器按既有设置自动触发 SHUTDOWN，
验证集中返回。若既有设置保持 idle，则通过正常 Back 结束并记录该事实，不人为改配置。

通过条件：实际发生的退出路径返回浏览器；不出现重复启动、黑屏或主界面。

### RETURN-004 任务栈唯一性

分别在 RETURN-001 播放中、RETURN-002 复用后、返回浏览器后三个时点执行：

```powershell
$stack=adb -s $device shell dumpsys activity activities
$stack | Select-String -Pattern 'is.xyz.mpv/.MPVActivity|is.xyz.mpv/.browser.FileBrowserActivity|is.xyz.mpv/.home.HomeActivity'
```

通过条件：

- 播放中最多一个 `MPVActivity`。
- 返回后没有活动中的 `MPVActivity`，且恰有一个 `FileBrowserActivity`。
- 不存在两个任务各持有一个浏览器实例。
- 返回后顶层 resumed Activity 为 `FileBrowserActivity`。

### SCROLL-004 既有 SMB 逐层烟测

使用 5556 既有 `172` 根目录滚动到中间位置，进入
`v15_acceptance_1/M97_current_apk`，连续返回并读取 UI XML 中可见条目。

通过条件：返回根目录仍位于滚动后的条目区间，且中间目录列表没有跳到其他层；该用例使用
ADB 滑动/按键，状态只能记为 `PASS_ADB_SUBSTITUTE`。

### REGRESSION-001 历史与断电续播

从目录播放列表中依次切换三个视频，每个播放超过 10 秒；返回后打开最近播放，确认三项 URI 和
位置对应实际视频。重进其中一项，确认续播不串到相邻列表项。

通过条件：没有为错误首项创建历史；切换前检查点正常落盘；续播 URI 与位置匹配。

### REGRESSION-002 后台播放和 MediaSession

播放列表中间项按 Home，使用通知栏上一项/下一项各切换一次，再回到播放器。

通过条件：通知按钮按同一播放列表切换；MediaSession 标题更新；回到播放器后 UI、历史和当前
路径一致。

### REGRESSION-003 删除失败恢复

对无删除权限或由测试环境注入稳定失败的专用媒体执行当前媒体删除。

通过条件：失败后仍留在播放器并恢复可播放状态，不返回浏览器、不丢历史。若没有安全的失败注入
方式，标 `BLOCKED_EXTERNAL_SAFE_INJECTION`，不得删除用户媒体制造失败。

### REGRESSION-004 删除成功返回

仅在获得专用夹具删除授权后播放 `delete-me.mp4` 并执行当前媒体删除。

通过条件：只删除该夹具；成功后返回 media 目录、刷新列表且保持邻近滚动位置；任务栈只有一个
浏览器；最近播放中不再出现该项。未授权则标 `BLOCKED_EXTERNAL_DELETE_AUTH`。

### REGRESSION-005 错误与稳定性

完成所有真机用例后收集：

```powershell
adb -s $device logcat -d -T $startTime | Select-String -Pattern 'FATAL EXCEPTION|ANR in|AndroidRuntime|IndexOutOfBoundsException|IllegalStateException|moveTaskToBack|playlist'
adb -s $device shell dumpsys activity activities
```

通过条件：

- 无与本切片相关的 Fatal、ANR、越界、View 销毁后回调或任务栈异常。
- `moveTaskToBack` 不发生在浏览器前台播放请求。
- SMB 错误仍显示在浏览器，不静默跳主界面。

## 视觉证据

至少保存以下 5556 截图，截图文件不提交：

- 列表模式混合类型图标。
- 网格模式混合类型图标。
- SCROLL-001 每层离开前和返回后成对截图。
- PLAYLIST-001 的起播、上一项和下一项。
- RETURN-002 返回后的目录与滚动位置。
- RETURN-004 的任务栈文本。

ADB 截图和 UI XML 仅用于辅助追踪；图标是否可辨、真实点击是否正确仍需人工验收记录。

## 结果记录模板

| 门禁 | 状态 | 证据要求 |
|---|---|---|
| AUTO-001 至 AUTO-004 | `PASS` | 全量测试覆盖分类、图标、滚动、播放计划、起播与返回接线 |
| AUTO-005 全量 | `PASS` | 136 个 XML 结果文件；864 tests / 0 failure / 0 error / 0 skipped |
| APK | `PASS` | `:app:assembleDefaultDebug`；SHA-256 `BF007CE19B722B4DCC6F1D9AC7554521D0C5D7CA357E7BB52234BCA788D40A3A` |
| ICON | `NOT_RUN_MANUAL` | 未找到 txt/压缩包真实样本；人工视觉记录和截图未执行 |
| SCROLL | `PASS_ADB_SUBSTITUTE` | 5556 既有 SMB 的根目录/中间目录返回 XML；列表/网格完整矩阵未执行 |
| PLAYLIST | `PASS_ADB_SUBSTITUTE` | 中间项、下一项、上一项真实路径日志；八组排序和人工按钮未执行 |
| RETURN | `PASS_ADB_SUBSTITUTE` | 返回后 `FileBrowserActivity`、`transfer_test` UI XML；复用/SHUTDOWN 未执行 |
| REGRESSION | `NOT_RUN_MANUAL` | 历史、后台、删除、Fatal/ANR |
| 5556 安装启动 smoke | `PASS` | 仅 `install -r` 与 `HomeActivity` 启动；当前顶层为 `FileBrowserActivity` |
| 5555 写保护 | `PASS` | 本轮未向 `192.168.192.159:5555` 发送写操作 |

状态只允许：`PASS`、`PASS_ADB_SUBSTITUTE`、`FAIL`、`NOT_RUN`、`NOT_RUN_DEVICE`、`NOT_RUN_MANUAL`、
`BLOCKED_EXTERNAL_FIXTURE`、`BLOCKED_EXTERNAL_DELETE_AUTH`、
`BLOCKED_EXTERNAL_SAFE_INJECTION`。每个 FAIL 必须记录首个错误、重现步骤和对应证据路径。

## 最终判定

- `HOST_FULL_PASS`：本切片定向、相关旧回归、全量单测和 APK 全部成功。
- `HOST_TARGETED_PASS_WITH_KNOWN_BASELINE_FAILURE`：只有已记录且签名完全不变的 7-Zip
  供应链失败，其余 Host 门禁和 APK 成功。
- `DEVICE_PASS`：ICON、SCROLL、PLAYLIST、RETURN 及所有非授权型回归均在 5556 通过，任务栈
  唯一且无 Fatal/ANR。
- `CLOSED`：Host 状态可接受、5556 `DEVICE_PASS`、独立对抗审查无 P0/P1、事实源文档同步。
- 任一真机核心项未运行或被阻塞时，最高只能是 `CODE_COMPLETE_HOST_PASS`，不得写
  `DEVICE_PASS` 或 `CLOSED`。

## 本轮实际证据

- Gradle 全量命令：
  `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --console=plain`，退出码 0；
  136 个 XML / 864 tests / 0 failure / 0 error / 0 skipped。
- APK：`github/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk`，
  SHA-256 为 `BF007CE19B722B4DCC6F1D9AC7554521D0C5D7CA357E7BB52234BCA788D40A3A`。
- 设备：`192.168.192.159:5556` 为 `device`，`adb install -r` 返回 `Success`；
  `192.168.192.159:5555` 未操作。
- 真实 SMB：`172/transfer_test` 的 3 项视频中，点击第二项日志首个打开路径为
  `timeline_4k_smb_100s(1)(1).mp4`；下一项为 `timeline_4k_smb_100s.mp4`；上一项回到
  `timeline_4k_smb_100s(1).mp4`；日志同时命中 `Initialized VAAPI` 和 `vaapi-copy`。
- 返回/滚动：确认返回后顶层为 `FileBrowserActivity`，UI 仍在 `transfer_test`；从 `172` 滚动后
  进入 `v15_acceptance_1/M97_current_apk`，连续返回后根目录仍显示滚动后的条目区间。
- 证据文件：`build_output\final-smoke-start-5556.log`、`final-smoke-next-5556.log`、
  `final-smoke-prev-5556.log`、`final-smoke-return-5556-ui.xml`、
  `final-smoke-back-root-5556-ui.xml`。
- ADB smoke 不替代专用夹具、人工触摸、人工图标视觉、网格、后台复用、SHUTDOWN、历史和删除矩阵。
- 约束：`local.properties` 的 `sdk.dir` 仍指向不存在目录，构建依赖本轮设置的
  `JAVA_HOME`、`ANDROID_HOME` 和 `ANDROID_SDK_ROOT` 环境变量。
