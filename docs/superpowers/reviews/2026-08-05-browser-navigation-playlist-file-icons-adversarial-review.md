# V1.8 文件浏览导航、目录播放列表与类型图标对抗审查

**修订历史:**

- V1 (2026-08-05): 完成当前源码、Host 测试、APK、CodeGraph 和 5556 安装启动 smoke 的独立审查。
- V2 (2026-08-05): 用 5556 既有 SMB 真实路径复核中间项首播、前后切换、返回和滚动；发现并修复过渡期索引问题，Host 与 ADB 烟测收口，保留人工验收边界。

## 审查范围

- `FileBrowserFragment` 的逐层滚动保存与恢复。
- 当前目录视频筛选、排序、Intent 播放列表和点击项起播。
- 新建/复用 `MPVActivity` 的起播控制与前台语义。
- `finishWithResult()`、删除成功分支和 `FileBrowserActivity` 任务栈返回。
- 文件类型分类、TXT/文档、压缩包及未知文件图标。
- 既有历史、删除、后台播放和播放器销毁接线的回归风险。

## 审查结论

Host 代码门禁为 `PASS`，本轮设备烟测发现的两个 P1 行为问题均已按 RED→GREEN 修复：
中间项首播错误、以及 `playlist-pos` 过渡值导致的上一项/下一项错位。当前切片结论为
`CODE_COMPLETE_HOST_PASS / DEVICE_SMOKE_SUBSET_PASS / NOT_RUN_MANUAL`，不能写
`DEVICE_PASS` 或 `CLOSED`。

## 已核对事项

| 项目 | 结论 | 依据 |
|---|---|---|
| 类型判断 | PASS | `SmbEntry.isVideo()` 委托统一分类器；没有为本切片新增第二套视频扩展名表 |
| 图标绑定 | PASS | 非视频按分类设置占位图；视频先用视频图标，缩略图成功后才替换 Bitmap |
| 滚动恢复 | PASS | key 为根 ID 与规范化目录路径；身份锚点优先，位置 fallback 限制范围；Grid 复用 LinearLayoutManager 接口 |
| 播放列表 | PASS | 使用未过滤目录快照和 `SortManager`；Intent 保留目录排序顺序与点击项 URI/index |
| 首项校正 | PASS | 首个 `START_FILE` 在历史和轨道偏好会话前经 `PendingPlaylistStartController` 核对，并优先使用 `playlist-playing-pos` |
| 前后切换 | PASS | `PlaylistNavigationController` 按正在播放索引计算目标并调用 `playlist-play-index`；媒体键接入同一逻辑 |
| 前台复用 | PASS | 浏览器前台请求先设置 `playlist-start` 再 `loadfile replace`，不进入后台 `moveTaskToBack(true)` 分支 |
| 返回任务栈 | PASS | 统一使用 `REORDER_TO_FRONT` 和 `SINGLE_TOP`；浏览器 `onNewIntent` 交付现有 Fragment |
| 无关回归 | PASS | 相关旧回归与全量 Host 测试通过；未修改 manifest 的 `singleTask` |

## Host 证据

- `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug --rerun-tasks --console=plain` 退出码 0。
- 136 个 XML 结果文件；864 tests / 0 failure / 0 error / 0 skipped。
- APK：
  `github/mpv-android/app/build/outputs/apk/default/debug/app-default-universal-debug.apk`。
- APK SHA-256：
  `BF007CE19B722B4DCC6F1D9AC7554521D0C5D7CA357E7BB52234BCA788D40A3A`。
- `codegraph.cmd sync`、`codegraph.cmd status` 成功，索引报告 up to date。
- `git diff --check` 退出码 0。

## 设备证据边界

- 仅对 `192.168.192.159:5556` 执行 `adb install -r`，返回 `Success`，并启动
  `is.xyz.mpv/.home.HomeActivity`。
- 启动后顶层为 `FileBrowserActivity`，UI XML 能看到 SMB 根列表和 `172/172b` 条目；
  在 `172/transfer_test` 点击第二个视频后，真实日志确认首个打开项为第二个视频，媒体下一项为
  第三个视频，媒体上一项回到第二个视频，且命中 VAAPI。
- 播放器退出确认后顶层恢复为 `FileBrowserActivity`，UI XML 仍位于 `transfer_test`；从 `172`
  滚动后进入 `v15_acceptance_1/M97_current_apk`，连续返回后根目录仍处于原滚动区间。
- `192.168.192.159:5555` 未执行安装、启动、输入、停止、清数据或媒体写入。
- 现有 SMB 路径没有 txt/压缩包真实样本；因此未完成文档/压缩包人工图标视觉验收，也未完成
  专用夹具的六种视频顺序、三层列表/网格完整矩阵、复用播放器、SHUTDOWN 和删除回归。
- ADB 单击、滑动、媒体键和 UI XML 只属于 smoke/substitute 证据，不能替代真实触摸和人工视觉验收。

## 已知环境提示

`local.properties` 的 `sdk.dir` 指向不存在目录；本轮构建依赖显式设置的 `JAVA_HOME`、
`ANDROID_HOME` 和 `ANDROID_SDK_ROOT`，该提示不是本切片代码失败。

## 审查后处理

- 保留未授权 Git 工作区状态，不执行暂存、提交或推送。
- 真实专用夹具和人工验收准备好后，按测试计划补执行 ICON、网格/完整 SCROLL、八组 PLAYLIST、
  后台复用、SHUTDOWN 和 REGRESSION 矩阵；在此之前维持 `NOT_RUN_MANUAL`，不升级为 `DEVICE_PASS`。
