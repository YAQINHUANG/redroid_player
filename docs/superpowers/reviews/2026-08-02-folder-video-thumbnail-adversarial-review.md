# 文件夹视频缩略图对抗审查

**修订历史:**

<!-- markdownlint-disable MD013 -->

- V1 (2026-08-02): 完成文件夹视频缩略图代码、测试、JNI 生命周期和 5556 真机证据审查。

## 审查范围

- `BrowserThumbnailRequest`：SMB 路径、安全校验和缓存身份。
- `BrowserVideoThumbnailLoader`：串行队列、代次隔离、行回收取消、字节上限缓存和释放。
- `BrowserAdapter` / `FileBrowserFragment`：占位图、可见行绑定、播放器切换和返回恢复。
- 既有 `MpvHeadlessFilmstripFrameSource` 与 `thumbnail_headless.cpp` 的初始化及 Bitmap 输出。
- 对时间线 Scrub、双指缩放和主播放器的副作用回归。

## 发现与处置

| 级别 | 发现 | 处置 |
| --- | --- | --- |
| P0（已修复） | 浏览器首次创建 headless 时未执行 `init_methods_cache`，`thumbSeekAndGrab` 访问空 `Bitmap.Config` 类导致 ART `SIGABRT`。 | 在 `thumbCreate` 入口初始化 JNI 缓存；增加 Native wiring 回归；5556 重新安装并复测无崩溃。 |
| P1（未发现） | 队列旧代回调、RecyclerView 行回收、SMB 路径拼接、播放器切换释放。 | 代码检查、7 项特性/安全测试和 5556 日志均通过。 |
| P2（边界） | 网络极端阻塞超过浏览器 `closeAndWait` 2 秒的场景未做长时间故障注入。 | 当前实现先取消 headless，正常路径等待释放；本边界不写作长期 SMB 故障完全通过。 |

## 结果

- 目录项和非视频项继续使用原占位图；视频项只对可见行排队，结果回主线程并校验行键和列表代次。
- 缩略图使用 `rootId/path/size/mtime` 身份和 4 MiB LRU，不修改 SMB 配置，不写入媒体。
- 播放器打开前 headless 已释放；返回文件夹后 headless 可重新创建。未改时间线 Scrub、主 Surface 或双指手势热路径。
- 5556 `transfer_test` 的 3 个视频均显示真实缩略图，日志返回 `160x90`；主播放器随后保持 4K `vaapi-copy` 播放。
- 5555 未安装、未停止、未清除数据、未写配置；本轮未执行 Git 写操作。

## 审查结论

当前文件夹视频缩略图切片可关闭并进入后续阶段；保留 P2 网络极端阻塞和 80–100 GB 长窗口为真实边界，不将其写成已验证。
