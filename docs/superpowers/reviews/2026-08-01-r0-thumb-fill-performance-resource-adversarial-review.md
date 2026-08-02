# R0-THUMB-FILL 缩略图性能与资源闭环对抗审查

**修订历史:**

- V1 (2026-08-01): 完成本地代码、测试、性能路径、文档和真实设备边界的独立审查；
  本地软件门禁通过，真实 5556/4K SMB/物理双指证据保持 Required。

## 审查范围

- 暂停即显、精确帧逐槽发布和双指按媒体时间的临时帧显示。
- `160×90` 输出合同、HEADLESS `rgba`、JNI Bitmap 直写和 stride 边界。
- 播放、Scrub、URI 切换、释放、UI 两条时间线及资源生命周期。
- 文档事实、性能口径、设备限制和 Git/ADB 操作边界。

## 结论

本地软件审查为 `PASS-WARN`：未发现开放的 P0/P1；全量单测、Native 重建、APK、
CodeGraph、markdownlint 和 `git diff --check` 已通过。最终交付状态仍为 `Partial`，
因为最终 APK 尚未安装到 `192.168.192.159:5556`，真实 4K SMB、真实物理双指和
SMB 配置保留证据尚未取得。

## 当前证据

- Gradle 全量：97 个测试结果文件，686 tests，0 failure，0 error，0 skipped。
- WSL2 Ubuntu NDK r29 `x86_64` 重建通过；Native SHA-256：
  `f7968580e1ae750b0d08c807d146ded296cd33bc83817264bed49039a375e43`。
- 通用 Debug APK 构建通过；APK SHA-256：
  `a055f70b358fb6473b756199177a937e9c1c8cce9cb3a4d100f8c0706b22f62c`；APK 内嵌
  `libplayer.so` 与本地 Native 哈希一致。
- 纯 C++ RGBA 行复制测试覆盖正 stride、负 stride、目标行填充和越界尺寸并通过。
- CodeGraph 状态为 up-to-date；三份正式 Markdown 共 0 个 lint issue；`git diff --check`
  退出码为 0，仅有换行符提示。
- `adb connect 192.168.192.159:5556` 返回 `10061`；未连接、安装或操作 5555。

## 五轴审查

### 正确性

- 暂停边界只做一次 cache-only 映射；Idle/HEADLESS 成功帧逐槽 upsert，不再逐槽完整刷新。
- 双指起手先由 Controller 暂停主播放器，再建立弱引用临时帧快照；手势热路径只做
  实际媒体时间二分近邻查询和当前详情 View 重绘。
- URI 切换、删除静默和释放会清理两条时间线的精确图与临时图，避免跨媒体复用。
- `screenshot-raw` 的 flags 与 `rgba` 参数位置已按 libmpv 命令合同接线；失败路径配对
  Bitmap、像素锁和 mpv node 资源释放。

### 可读性与最小改动

- 新增索引、RGBA 行复制 helper 和输出尺寸合同均保持单一职责；未引入新依赖或第二
  播放器。
- 生产热路径未添加日志、集合复制或 Bitmap 创建；集合排序只发生在手势边界。
- 保留 `scaleToSlot()` 作为安全兜底，未以静态尺寸推导冒充真机输出证据。

### 架构与回归

- Scrub 仍使用既有主 Surface 路径；本切片没有向 Scrub 引入 screenshot、seek 或第二
  播放器。
- 播放中 HEADLESS 门禁、Scrub 状态机、双指暂停/恢复和 SMB 配置代码未被重构。
- 旧 Idle 测试中“成功必须完整刷新”的断言与新逐槽合同冲突，已改为断言完整刷新为 0；
  受影响套件和全量回归均通过。

### 安全与资源

- native 校验输出尺寸、stride、Bitmap 格式、目标 rowBytes 和源数据跨度；不再创建
  `jintArray`，不保留大尺寸中转像素副本。
- `AndroidBitmap_lockPixels`、`unlockPixels`、Bitmap local ref 和 mpv node 在成功及
  失败分支均有对应处理；未清除 pending JNI exception 后继续执行。
- 本次没有新增凭证、SMB 配置写入、设备媒体写入或 Git 写操作。

### 性能证据口径

- 软件证据证明输出尺寸前移、JNI 中转删除、逐槽发布和缩放热路径无 I/O；不能证明
  SMB 随机定位、4K 解码墙钟、PSS、掉帧或真机颜色方向已经改善。
- 80–100 GB 4K 长窗口按用户指示延期，不写作已通过。

## 已修复审查发现

- R1：首版把 `rgba` 放到 `screenshot-raw` flags 参数。
  处置：修正为 `video` flags + `rgba` format，静态测试和 NDK 重建通过。
- R2：既有 Idle 测试仍要求每帧完整刷新。
  处置：改为验证缓存成功且完整刷新为 0，全量测试通过。

## Required 边界

- 5556 当前不可达，最终通用 APK 尚未 `install -r`；不得报告最终包真机通过。
- 必须在 5556 真实 4K SMB 媒体验证暂停首帧、逐槽填充、播放连续性、HUD/日志和
  播放中零 HEADLESS 抽帧。
- 必须用真实物理双指连续放大/缩小验证期间暂停、零 seek/截图/解码/SMB I/O、每帧只
  重绘详情时间线、松手一次刷新和原播放状态恢复；ADB 单指不能替代。
- 必须复核最终安装前后 SMB 双根配置保留，以及 RGBA 颜色、上下方向、横竖比例和
  Bitmap 输出尺寸。

## 审查结论

`PASS-WARN / Partial`。本地软件实现可进入 5556 真机门禁阶段；在 Required 证据取得
前，不得宣称 R0-THUMB-FILL 性能闭环完成或进入下一阶段验收关闭。
