# R0-THUMB-FILL 缩略图性能与资源闭环实施计划

**修订历史:**

- V1 (2026-08-01): 基于第一性成本模型建立 HEADLESS 缩略图输出尺寸、JNI
  分配、UI 发布、生命周期释放和 5556 受控 A/B 闭环计划。
- V2 (2026-08-01): 增加暂停即显与缩放即时刷新的优先切片；保留密度相关的精确
  缓存键，新增按实际媒体时间的弱引用近邻显示，明确先交互后 JNI/资源优化。
- V3 (2026-08-01): 完成本地暂停即显、逐槽发布、按媒体时间近邻显示、160×90
  双尺寸输出合同和 JNI 直写 RGBA Bitmap；686 项单测、WSL2 NDK 重建与 APK 构建
  通过，5556 最终包安装、真实 4K SMB 和物理双指仍为 Required。

**Goal:** 在不改变播放、Scrub、双指状态机、播放历史、删除和 SMB 配置语义的前提下，
让暂停后的时间线下一帧显示缓存并渐进精确填槽，让双指缩放无 I/O 地连续显示已有
时间近邻图，再完成 160×90、JNI、缓存和生命周期资源闭环。

**Architecture:** 保留现有主播放器、HEADLESS 填槽和密度精确缓存键；详情 View 在
双指边界建立按实际媒体时间排序的弱引用快照，手势中只做无分配二分查找和本地重绘。
暂停填槽以一次 cache-only 重映射开始，精确帧只逐槽发布；后续再把 native 输出和
Bitmap 生命周期收敛到最终资源预算。

**Tech Stack:** Kotlin、Android View/Bitmap、Robolectric/JUnit、JNI C++、libmpv
`0.41.0-UNKNOWN`、FFmpeg/libavfilter、libsmb2、WSL2 NDK r29、PowerShell、ADB。

**Global Constraints:**

- 只允许测试 `192.168.192.159:5556`；5555 只读。
- 真机只允许通用 APK `install -r`；禁止卸载、`pm clear`、配置写入。
- 双指期间暂停主播放器，零 seek、截图、解码和 SMB I/O；松手只完整刷新一次。
- 播放中 HEADLESS 抽帧必须为 0；Scrub 继续使用主播放器真实 Surface。
- 每次源码更新后执行 `codegraph.cmd sync`；未经授权不执行 Git 写操作。

---

> **For agentic workers:** REQUIRED SUB-SKILL: Use
> superpowers:test-driven-development to implement each RED→GREEN slice, then
> use code-review-and-quality and superpowers:verification-before-completion
> before reporting completion.

**目标:** 在不改变播放、Scrub 和双指缩放语义的前提下，减少播放器时间线暂停
缩略图的解码后像素量、JNI 临时分配、主线程整表刷新和后台 UI 资源驻留，并以
`192.168.192.159:5556` 的真实 4K SMB 媒体完成可复核 A/B。

**架构:** 保留单个无 Surface 的 HEADLESS mpv，仅用于暂停后的胶片缓存填槽。
数据在 mpv 滤镜出口即收敛到最终 `160×90` 盒，JNI 直接写入一个最终
`ARGB_8888` Bitmap，Controller 写入既有 LRU 后仅增量发布当前槽。UI 隐藏时
取消填槽并释放可重建缩略图资源；播放中、Scrub 和双指期间继续零 HEADLESS 请求。

**技术栈:** Kotlin、Android View/Bitmap、Robolectric/JUnit、JNI C++、libmpv
`0.41.0-UNKNOWN`、FFmpeg/libavfilter、libsmb2、WSL2 NDK r29、PowerShell、ADB。

**工作流:** `codex-engineering-workflows` 选择 `performance-optimization` 为主工作流；
切片内强制使用 `superpowers:test-driven-development`，交付前使用
`code-review-and-quality` 与 `superpowers:verification-before-completion`。

---

## 1. 范围和不可变约束

### 1.1 本切片包含

- 播放器时间线暂停状态下的 `HEADLESS-MPV-THUMB` 抽帧、Bitmap 生成、内存缓存、
  两条时间线的槽位发布和生命周期释放。
- 当前基线 APK 与候选 APK 的同机、同媒体、同位置、同密度受控 A/B。
- 真实 4K SMB 暂停填槽延迟、主线程刷新次数、Bitmap/缓存字节、进程内存增量和
  HEADLESS 会话释放证据。
- 播放中、Scrub、双指、删除静默期和 Activity 退出的零副作用回归。

### 1.2 本切片不包含

- 文件浏览器封面或目录缩略图；它与播放器时间线没有共用当前性能热路径。
- 多设备同步、云端同步、播放历史增强和删除失败低频边界。
- 重新验收已关闭的 3×/4×播放、Scrub 或真实物理双指；若实现误触这些代码，
  对应门禁立即重新标记 `Required`。
- 80–100 GB、30 分钟长 Remux；该产品长期门禁按用户决定继续延期。
- 缩略图磁盘缓存、Bitmap 池、`RGB_565`、播放中预填、代理媒体或第三个播放器。
- 修改 `github/libmpv`、`github/libsmb2`、`github/mpvKt` 等独立第三方仓。

### 1.3 硬约束

- 只允许测试 `192.168.192.159:5556`。`5555` 只读且本切片绝不连接、安装、停止、
  清数据或写入。
- 真机只允许通用 APK 的 `install -r`；禁止 `uninstall`、`pm clear`、配置写入和
  为制造冷缓存而清应用数据。
- 不得用 `screenshot-raw`、`grabThumbnail`、全屏 Bitmap 或第二播放器实现 Scrub。
  当前 `screenshot-raw` 只允许继续存在于暂停 HEADLESS 缓存路径。
- 双指期间主播放器暂停，且不得新增 seek、截图、解码或缩略图 SMB 请求；每帧只允许
  详情时间线本地重绘，松手后仍只允许一次完整刷新并恢复原播放态。
- 播放中不得运行 HEADLESS 抽帧。本切片不得为提高首图速度而恢复播放中填槽。
- HEADLESS 每批结束继续 `releaseSession()`；没有资源证据不得改成常驻已加载媒体。
- 每次源码更新后运行 `codegraph.cmd sync`。未经用户明确授权不执行 `git add`、
  `git commit`、`git push`、分支、标签或其他 Git 写操作。
- 注释使用中文，用户文案使用简体中文，文件保存为 UTF-8。

## 2. 第一性原理成本模型

### 2.1 唯一需要优化的因果链

```text
SMB 随机定位
  → demux/keyframe seek
  → 4K 解码到 CPU 可访问帧
  → mpv vf 输出
  → screenshot-raw 像素节点
  → JNI 格式转换与 Bitmap 分配
  → Kotlin 尺寸收敛
  → LRU 写入
  → 时间线槽位发布与重绘
```

性能优化必须在这条链上减少可测成本。与这条链无关的缓存层、播放器实现或 UI
重构不进入本切片。

### 2.2 当前源码已确认的成本

- **F1：输出尺寸重复。**
  `FilmstripThumbnailWorker.DECODE_DIMENSION=384`，最终缓存键固定
  `160×90`。16:9 单帧先产生 `384×216`，再缩到 `160×90`。
- **F2：缩放上下文重复。** `thumbnail_headless.cpp` 每帧调用
  `sws_getContext()` / `sws_freeContext()`。
- **F3：像素载荷重复。** JNI 先分配 `jintArray`，再由
  `Bitmap.createBitmap(int[])` 复制，同一输出同时存在数组和 Bitmap。
- **F4：整表刷新重复。** `applyCacheFillFrame()` 每成功一槽都调用
  `refreshSlotsFromCacheOnly()`，重新规划、扫缓存、建 Map、替换两条时间线。
- **F5：Map 复制重复。** `TimelineStripView.upsertSlotBitmap()` 已是增量
  API，但内部仍在每槽复制整张 Map。
- **F6：字节上限失去约束力。** 缓存最多 48 项、24 MiB；最终 48 张
  `160×90×4` 仅约 2.64 MiB，正常路径实际由条目数限流。
- **F7：demux 是配置上限。** HEADLESS 前向上限 16 MiB、后向上限
  4 MiB；这不是已分配量，不能仅凭常量盲目降低。
- **F8：生命周期方向正确。** 每批结束执行 `releaseSession()`，Controller
  释放时清空缓存并销毁实例；应先验证释放后的 PSS，而非先改常驻策略。

16:9 单帧像素载荷的静态下界对比：

- 当前 HEADLESS 返回 Bitmap：`384 × 216 × 4 = 331,776` 字节。
- 最终时间线 Bitmap：`160 × 90 × 4 = 57,600` 字节。
- 仅尺寸对齐即可让返回像素载荷减少约 82.6%；删除 `jintArray` 后还可避免一份
  同尺寸中转副本。该比例是尺寸推导，不冒充真机峰值内存实测。

### 2.3 优化原则

1. **尽早缩小数据。** 在 mpv 滤镜出口而非 Kotlin 末端收敛到最终显示盒。
2. **最终对象只分配一次。** JNI 直接生成缓存所需 Bitmap，不经 `jintArray`。
3. **增量结果只做增量发布。** 一槽完成只更新该槽，不重建整个可见窗口。
4. **只保留有复用价值的资源。** 批内复用 HEADLESS，会话批末释放；UI 隐藏时清理
   可重建 Bitmap，不阻塞主线程等待 native。
5. **相对基线决策。** 网络 seek、解码、像素处理和 UI 成本分开观测；若墙钟由 SMB
   主导，不能把静态分配减少写成填槽延迟已提升。

### 2.4 可证伪假设

- **H1：输出盒前移可消除 Kotlin 二次缩放。**
  生产 HEADLESS 10 轮要求 `fallbackScaleCount=0`。未通过时保留
  `scaleToSlot()` 兜底并检查滤镜输出，不删除安全兜底。
- **H2：`rgba` 可直接写 Android `RGBA_8888` Bitmap。**
  用横屏、竖屏、宽屏和真实 4K 检查颜色、方向、比例。未通过时改用
  BGR0→锁定 Bitmap 的缓存 `SwsContext`，仍禁止 `jintArray`。
- **H3：逐槽 upsert 可消除暂停填槽整表刷新。**
  Controller 测试要求 N 槽成功时完整刷新增量为 0。未通过时定位残留
  完整刷新，不以合并 invalidate 掩盖。
- **H4：UI 隐藏释放能降低资源且不产生后台 I/O。**
  隐藏后要求缓存为 0、worker 取消，且不再调度新 decode/SMB 请求。
  隐藏前已在途的请求单独计数，必须在取消上限内结束且不得回写缓存。
  未通过时回退生命周期接线，只保留有证据的缓存上限。
- **H5：现有批末 stop 足以回收 decoder/demux 增量。**
  比较填槽前、峰值和结束 30 秒后的 PSS。未通过时另开受控“批末销毁”
  实验，本切片不得直接强制每批重建 mpv。

## 3. 权威依据和版本边界

- 当前 vendored mpv 源码为 `0.41.0-UNKNOWN`、提交 `e5486b9`；其本地手册明确
  `screenshot-raw` 返回 `w`、`h`、`stride`、`format`、`data`，支持 `rgba`，且
  `stride` 可能为负。实现必须逐行按 stride 复制，并在释放 `mpv_node` 前完成读取。
  公开说明见 [mpv input command manual](https://mpv.io/manual/master/#command-interface-screenshot-raw)。
- 当前 mpv 手册建议在名字冲突时用 `lavfi-` 前缀选择 libavfilter。缩放盒使用
  `force_original_aspect_ratio=decrease` 和偶数尺寸约束，参数语义以
  [FFmpeg scale filter](https://ffmpeg.org/ffmpeg-filters.html#scale) 为准。
- Android NDK 的 `ANDROID_BITMAP_FORMAT_RGBA_8888` 与 `AndroidBitmap_lockPixels()`
  提供可写像素地址；成功 lock 必须配对 unlock。见
  [Android NDK Bitmap reference](https://developer.android.com/ndk/reference/group/bitmap)。
- Android 官方建议在 `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND` 释放可重建的
  UI Bitmap；Android 14 起不再依赖旧 running-level 回调。见
  [Manage your app's memory](https://developer.android.com/topic/performance/memory)。
- 若 `rgba` 直写在当前设备发生颜色或 stride 回归，唯一允许的回退是
  `sws_getCachedContext()` 写入已锁定 Bitmap；该 API 会复用兼容上下文，定义见
  [FFmpeg swscale API](https://www.ffmpeg.org/doxygen/trunk/swscale_8h_source.html)。

## 4. 当前基线与实施前置门禁

计划编写时根仓 HEAD 为 `e264890`，工作区无已知源码改动；顺序执行的时间线单测、
全量单测和通用 APK 构建已通过。历史最终包曾记录真实 4K SMB 七槽约 1.27 秒，但它只作
样本设计参考，不作为本切片当前 A/B 基线。

2026-08-01 本轮只尝试连接 `192.168.192.159:5556`，返回 TCP `10061`；设备未出现在
`adb devices -l`，因此分辨率、当前包 PSS 和当前 APK 的 4K SMB 基线均未采集。开始修改
生产源码前必须先关闭以下前置门禁：

- [ ] `adb devices -l` 中 `192.168.192.159:5556` 为 `device`；脚本所有 ADB
  命令都显式 `-s 192.168.192.159:5556`。即使列表存在 5555，也只记录并忽略，
  不向 5555 发任何后续命令。
- [ ] 从当前 HEAD 构建并保存基线通用 APK、SHA-256、测试汇总和 native SHA-256 到
  `build_output/r0_thumb_perf_resource_qa/baseline/`，不得纳入 Git。
- [ ] 仅用 `install -r` 安装基线 APK，并记录安装前后
  `shared_prefs/smb_roots_manual.xml` 的 SHA-256；不得读取或输出凭证明文。
- [ ] 选定同一真实 4K SMB 媒体、同一暂停位置、同一时间线密度和至少 6 个冷槽；媒体
  证据只记录脱敏 ID、编码/分辨率、时长和大小，不记录凭证 URI。
- [ ] 完成 1 次预热和 10 次记录轮次。冷内存缓存通过正常返回文件夹再进入播放器制造，
  禁止 `pm clear`；每轮保存开始/末槽时间戳、输出尺寸、进程 meminfo 和异常日志。

前置门禁未完成时可以写 RED 测试，但不得宣称当前设备性能已改善，也不得把历史 1.27 秒
升级为本轮基线。

## 5. 验收矩阵与性能预算

### 5.1 验收矩阵

- **A1 当前包基线**
  - 证据：基线 APK/native 哈希、10 轮日志、meminfo、SMB 配置哈希。
  - 通过：同媒体、位置、密度；1 次预热后 10 次有效样本；无清数据。
- **A2 输出尺寸**
  - 证据：单测、native 日志、真实 4K 填槽。
  - 通过：每张 `width≤160`、`height≤90`，比例不拉伸；16:9 为
    `160×90`。
- **A3 JNI 分配**
  - 证据：源码审查、静态接线测试、native 构建。
  - 通过：HEADLESS 无 `NewIntArray`、`GetIntArrayElements`、每帧
    `sws_getContext`；每帧只创建一个最终 Bitmap。
- **A4 Kotlin 缩放**
  - 证据：Controller 计数测试和 10 轮日志。
  - 通过：正常 HEADLESS 的 `fallbackScaleCount=0`；异常尺寸仍由兜底收敛。
- **A5 增量发布**
  - 证据：Controller/View 测试和刷新计数。
  - 通过：N 个成功槽触发 N 次当前槽 upsert；完整刷新增量为 0；
    两条 View 均收到当前槽。
- **A6 缓存预算**
  - 证据：`ThumbnailMemoryCacheTest` 和批末统计。
  - 通过：48 张 `160×90 ARGB_8888` 全部可保留；像素字节不超过
    2,764,800；默认字节上限为 4 MiB。
- **A7 UI 隐藏**
  - 证据：生命周期测试和 5556 隐藏/恢复日志。
  - 通过：非阻塞取消、缓存/View 清空；隐藏后不再调度新 HEADLESS
    decode/缩略图 SMB；在途请求按取消窗口单列且不得回写。恢复后只在暂停且
    可见时重建。
- **A8 批末资源**
  - 证据：`releaseSession` 测试和 PSS 前/峰/后。
  - 通过：每批仅一次 release；10 轮无单调增长，候选结束 30 秒后的 PSS
    残差 p50 不得高于基线残差 p50 3 MiB 以上。单轮回到填槽前 3 MiB 内是
    优化目标，不作为不同 allocator 行为下的伪精确硬门槛。
- **A9 暂停正确性**
  - 证据：真实 4K SMB 和 `time-pos/full`。
  - 通过：至少 6 个冷槽；5 秒位置漂移不超过 0.25 秒；主 Surface 无
    缓存填槽 seek。
- **A10 播放负载**
  - 证据：真实 4K SMB 播放 60 秒日志。
  - 通过：HEADLESS load/seek/grab/decode 为 0；主播放连续，无新增
    FATAL/ANR。
- **A11 交互回归**
  - 证据：时间线完整测试。
  - 通过：Scrub 仍为主 Surface `absolute+exact`；双指/播放零副作用测试
    不降级；结束完整刷新仍为一次。
- **A12 安装边界**
  - 证据：ADB 命令清单和安装前后哈希。
  - 通过：只操作 5556、只 `install -r`；SMB 双根哈希不变；无卸载、
    清数据或配置写入。

### 5.2 A/B 统计口径

- A 为当前 HEAD `e264890` 构建的基线 APK，B 为完成全部候选改动后的最终 APK；用两包
  SHA-256 作为受控切换，不在最终生产代码保留 legacy/optimized 双实现开关。
- A/B 都在 5556、同一真实 4K SMB 文件、同一位置、同一时间线密度和同一可见冷槽数
  执行；各做 1 次预热和 10 次记录。
- 记录“首张可用缩略图”和“至少 6 张全部可用”的墙钟延迟，报告 p50、p95、最小、最大，
  不只挑最快一轮。
- 硬性非回退：候选六槽 p50 不得高于基线 105%，p95 不得高于基线 110%。
- 优化目标：六槽 p50 至少改善 10%；若 SMB seek 主导导致墙钟改善不足 10%，只有在
  JNI 中转分配、Kotlin 二次缩放和逐槽完整刷新全部归零，缩略图自有瞬时像素载荷
  至少降低 80%，且进程 PSS 无回退时，才可写“资源与主线程成本优化通过，墙钟改善
  未达目标”，不得写成延迟目标通过。
- PSS 使用相对增量：每轮采集填槽前、填槽峰值、完成 30 秒后；不得拿不同主播放器状态的
  绝对 PSS 直接比较。
- 若设备温度、主播放状态、网络错误或槽数不一致，该轮作废并注明原因，不补写推测值。

### 5.3 不因本切片重复的既有门禁

- 真实物理双指零 I/O 已在既有切片关闭。本切片会触及详情 View 缩放热路径和松手发布，
  因此必须重新执行真实物理双指；若再触及 `beginDensityGesture()`、`endDensityGesture()`、
  Scrub 状态机或播放恢复逻辑，ADB 单指不得替代。
- 3×/4×实际时间推进和 Scrub 真机精度已经关闭。本切片只做 60 秒播放负载保护；若出现
  播放连续性、seek 或主 Surface 回归，再将对应真机项标记 `Required`。

## 6. 目标设计

### 6.1 尺寸契约前移

把单个 `dimension` 改为明确的最终盒：

```kotlin
interface FilmstripFrameSource {
    fun decode(
        uri: String,
        tSec: Double,
        maxWidth: Int,
        maxHeight: Int,
    ): Bitmap?
}

source.decode(
    uri = uri,
    tSec = slot.tCenter,
    maxWidth = TimelineThumbnailKeys.OUT_W,
    maxHeight = TimelineThumbnailKeys.OUT_H,
)
```

JNI 同步改为：

```kotlin
external fun thumbSeekAndGrab(
    tSec: Double,
    maxWidth: Int,
    maxHeight: Int,
): Bitmap?
```

`thumbnail_headless.cpp` 在初始化时使用最终盒滤镜，参数在当前 mpv/FFmpeg 组合上先由
native 构建和 5556 日志验证：

```text
lavfi-scale=w=160:h=90:
force_original_aspect_ratio=decrease:force_divisible_by=2
```

不得只把 `384` 改成 `160` 后继续用“最长边 dimension”算法；该做法会把竖屏源放大到
高度 160，违反 `160×90` 盒约束。

### 6.2 JNI 最终 Bitmap 直写

首选路径：

1. HEADLESS 继续执行暂停 keyframe seek。
2. `screenshot-raw video rgba` 获取已经缩到最终盒的只读节点。
3. JNI 通过 `Bitmap.createBitmap(w, h, ARGB_8888)` 创建唯一最终对象。
4. `AndroidBitmap_getInfo()` 验证 `RGBA_8888` 和容量。
5. `AndroidBitmap_lockPixels()` 后按 mpv 的有符号 `stride` 逐行复制 `w×4` 字节。
6. 无论成功或失败都配对 unlock，并在最后释放 `mpv_node`。

禁止在首选路径出现：

- `jintArray` / `NewIntArray` / `GetIntArrayElements`；
- 每帧 `sws_getContext()`；
- 把整个 `stride` 直接 memcpy 到 Android Bitmap；
- 忽略负 stride、目标 rowBytes、异常尺寸或 JNI exception。

若 5556 的颜色/方向门禁失败，回退路径只允许：BGR0 节点 → 一个锁定的最终 Bitmap →
`sws_getCachedContext()` 直接写目标像素；上下文由 HEADLESS 单线程批内复用，并在
`thumbDestroy()` 释放。回退也不得恢复 `jintArray` 或 Kotlin 常态二次缩放。

### 6.3 逐槽增量发布

`TimelineController` 增加单一私有入口：

```kotlin
private fun publishSlotBitmap(bucket: Long, bitmap: Bitmap) {
    host.miniStrip()?.upsertSlotBitmap(bucket, bitmap)
    host.detailStrip()?.upsertSlotBitmap(bucket, bitmap)
}
```

`applyCacheFillFrame()` 与 HEADLESS 成功回调只执行 `memoryCache.put()` 和
`publishSlotBitmap()`。`refreshSlotsFromCacheOnly()` 继续保留给模型/密度/布局改变、
显式全量刷新和双指松手，不再作为每槽发布手段。

每个 `TimelineStripView` 自己持有可变 Map：

```kotlin
private val bitmaps = HashMap<Long, Bitmap>()

fun setSlotBitmaps(source: Map<Long, Bitmap>) {
    bitmaps.clear()
    bitmaps.putAll(source)
    invalidate()
}

fun upsertSlotBitmap(bucket: Long, bitmap: Bitmap) {
    if (bitmaps[bucket] === bitmap) return
    bitmaps[bucket] = bitmap
    invalidate()
}
```

View 不得共享 Controller 传入 Map 的可变所有权；完整刷新时每个 View 拷贝一次，增量
填槽时不再复制整表。

### 6.4 缓存和生命周期

- 保持 `maxEntries=48`，把默认 `maxBytes` 收敛为 4 MiB；48 张最终 16:9 Bitmap 仍可
  全部保留，尺寸回退时字节上限能实际触发。
- 给 `ThumbnailMemoryCache` 增加只读测试统计 `byteSizeForTest()`，不得把调试统计暴露为
  产品设置或用户文案。
- `MPVActivity.onTrimMemory(level)` 仅在 `level >= TRIM_MEMORY_UI_HIDDEN` 时通知
  Controller 释放缩略图 UI 资源，不处理已废弃 running-level 常量。
- Controller 的 UI 隐藏处理必须非阻塞：先禁止新填槽，调用 worker `cancel()`，清空 LRU
  和两个 View；不得在主线程调用 `releaseAndWait()` / `cancelAndWait()`。
- UI 再次可见时只恢复门禁和 cache-only 刷新；仅当主播放器暂停、非 Scrub、非双指、
  非删除静默期时才重新调度填槽。播放中恢复可见仍保持零 HEADLESS。
- `onDestroy()` 的 `releaseAndWait()`、批末 `releaseSession()` 和媒体删除 quiesce 语义
  不得削弱。

### 6.5 明确不做的“优化”

- 不把 Bitmap 改成 `RGB_565`：颜色和渐变质量风险高，当前 2.64 MiB 最终缓存不值得。
- 不增加 Bitmap 池：缓存 Bitmap 生命周期跨槽/跨绘制，复用可写对象容易造成错帧和
  recycled Bitmap 崩溃。
- 不启用当前未接线的 80 MiB 磁盘缓存：它不能减少首次 SMB seek，还引入失效、隐私和
  I/O 预算。
- 不盲降 16+4 MiB demux 上限：先采集实际 PSS 和网络延迟。若 A8 失败，再单独做
  16+4、8+2、4+1 MiB 三档受控实验，最终只保留一套配置。
- 不为 A/B 在生产包保留 legacy 路径或远程开关；基线/候选 APK 哈希就是实验边界。

## 7. 外环和切片内环

### 7.1 外环 1→5

1. **外环 1：事实核对。** 锁定当前 HEAD、源码链路、5556、真实媒体、基线 APK 和 SMB
   配置哈希。
2. **外环 2：计划与失败定义。** 以本计划的 A1–A12、p50/p95、PSS 和零副作用为唯一
   验收口径。
3. **外环 3：增量实现。** 按 Task 0A→5，每个行为改动先 RED，再最小 GREEN；一项未过
   不叠加下一项。
4. **外环 4：独立对抗审查。** 从代码、JNI 资源、UI、测试、文档、5556 边界六轴复核，
   开放 P0/P1 必须修复后重审。
5. **外环 5：总测与阶段判定。** 全量单测、JNI、APK、A/B、安装配置、lint 全绿后才可
   更新 `PROJECT-PROGRESS`；否则保持 `R0-THUMB-FILL Partial/Required`。

### 7.2 每个实现切片内环 ①→⑧

1. ① 锁定上下文、影响文件和不可变行为。
2. ② 写验收断言、性能预算和失败输出。
3. ③ 新增失败回归并运行，保存首个预期失败。
4. ④ 只写让该失败转绿的最小实现。
5. ⑤ 运行相邻回归、查看 diff、删除本切片产生的孤儿引用。
6. ⑥ 独立对抗审查；发现阻断项回到 ③。
7. ⑦ `codegraph.cmd sync`，同步正式文档修订历史和当前事实。
8. ⑧ 只在 5556 执行真机门禁，保存证据但不提交设备工件。

## 8. 实施任务

### Task 0：冻结当前 5556 基线和证据脚本

**文件:**

- Create: `build_assets/r0_thumb_perf_resource_qa/collect_headless_perf.ps1`
- Create: `build_assets/r0_thumb_perf_resource_qa/README.md`
- Evidence only: `build_output/r0_thumb_perf_resource_qa/baseline/`

- [ ] **①–②：写脚本安全合同。** 设备常量固定为 `192.168.192.159:5556`；先检查
  `adb devices -l`，目标不为 `device` 立即退出。脚本不得包含 5555 命令、凭证 URI、
  `uninstall`、`pm clear`、配置写入、`am force-stop` 或 `logcat -c`。
- [ ] **③：先做失败干跑。** 当前 5556 若仍返回 `10061`，脚本必须以非零退出并打印
  `Required: 5556 unavailable`，不得创建伪性能结果。
- [ ] **④：最小采集实现。** 记录 APK/native 哈希、安装前后 SMB 配置哈希、屏幕/密度、
  `dumpsys meminfo`、带起止时间的 logcat、每轮槽数和错误；只把证据写入
  `build_output/`。
- [ ] **⑤：建立 A 基线。** 从未改源码的当前 HEAD 构建基线，`install -r` 后执行
  1 次预热 + 10 次记录；计算首图和六槽 p50/p95。
- [ ] **⑥：脚本对抗检查。** 审查设备串号、敏感信息过滤、超时、非零退出和证据缺失
  分支；不得把部分轮次自动补成 Pass。
- [ ] **⑦：运行 `codegraph.cmd sync`。** 本 Task 新增脚本后同步索引；README 标注
  证据不入库和 5556 单设备边界。
- [ ] **⑧：关闭 A1。** 没有当前 5556 A 基线时，不进入“性能已改善”判定；可以继续
  本地 RED/GREEN，但最终状态保持 Required。

### Task 0A：实现暂停即显与缩放即时刷新闭环

**文件:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineProvisionalFrameIndex.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineProvisionalFrameIndexTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePausedCacheFillTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePinchZoomZeroSideEffectTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineStripViewZoomHotPathTest.kt`

**Interfaces:**

- `TimelineProvisionalFrameIndex<T>` 接收带实际 `centerSec` 的弱引用帧集合，提供
  `nearest(targetCenterSec, targetSlotDurationSec): T?`；查询只做数组二分，不分配集合。
- `TimelineStripView` 保持当前精确槽 Map 的私有所有权；增加手势边界快照、近邻绘制和
  `clearProvisionalFrames()`，不向 Controller 增加逐帧回调。
- `TimelineController` 在暂停事件中先请求一次 cache-only 映射；所有精确结果使用同一
  私有 `publishSlotBitmap()` 逐槽发布，临时图永远不写精确 LRU。

- [x] **①：锁定边界。** 只允许改时间线包；不得修改
  `TimelineThumbnailKeys` 的密度/槽位精确键语义，不得触碰播放、Scrub、历史、删除
  和 SMB 配置代码。
- [x] **②：写 RED。** 先增加 T1、T4、T5、T6、T7、T8、T9、T10、T11、T12 的
  失败测试：暂停先 cache-only、N 帧零整表刷新、密度桶碰撞保护、近邻区间、双指零
  I/O、松手一次刷新和暂停/播放分流。
- [x] **③：运行 RED。** 使用
  `:app:testDefaultDebugUnitTest --tests 'is.xyz.mpv.timeline.TimelineProvisionalFrameIndexTest'`
  和相关时间线类，首个失败必须来自缺少新接口或旧实现的整表刷新。
- [x] **④：最小 GREEN。** 先实现纯 Kotlin 索引，再接入 View 手势快照；随后加入
  暂停边界一次映射和逐槽发布。手势查询不得创建列表、Map、Rect 或日志。
- [x] **⑤：相邻验证。** 运行暂停、播放、Scrub、缩放热路径定向测试；检查晚到回调、
  URI 变化、释放和弱引用失效，不添加第二播放器或新的依赖。
- [x] **⑥：独立对抗审查。** 从错误时间复用、主线程尖峰、Bitmap 生命周期、状态恢复、
  计数口径和文件范围六轴审查；发现问题回到 RED。
- [x] **⑦：运行 `codegraph.cmd sync`。** 同步新增索引和 Controller/View 关系，
  再运行 `git diff --check` 与 markdownlint。
- [ ] **⑧：5556 真机 Required。** 设备可达后用真实物理双指连续放大/缩小，并在真实
  4K SMB 上验证暂停首帧、逐槽填充、播放中零 HEADLESS；ADB 单指不能替代。

定向命令：

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest `
  --tests 'is.xyz.mpv.timeline.TimelineProvisionalFrameIndexTest' `
  --tests 'is.xyz.mpv.timeline.TimelinePausedCacheFillTest' `
  --tests 'is.xyz.mpv.timeline.TimelinePinchZoomZeroSideEffectTest' `
  --tests 'is.xyz.mpv.timeline.TimelineStripViewZoomHotPathTest' `
  --tests 'is.xyz.mpv.timeline.TimelinePlaybackPerfTest' `
  --tests 'is.xyz.mpv.timeline.TimelineControllerScrubTest'
```

### Task 1：以失败测试锁定 `160×90` 输出合同

**文件:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/MPVLib.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/FilmstripFrameSource.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/FilmstripThumbnailWorker.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/RetrieverFilmstripFrameSource.kt`
- Modify: `github/mpv-android/app/src/main/jni/thumbnail_headless.cpp`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/FilmstripThumbnailWorkerTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/FilmstripBitmapFitTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/HeadlessNativeSafetyWiringTest.kt`

- [x] **①：锁定调用面。** `decode(uri,tSec,dimension)` 和
  `thumbSeekAndGrab(tSec,dimension)` 的所有实现、mock、测试一次性列全；不得保留两个
  含义不同的尺寸 API。
- [x] **②–③：写 RED。** Worker 测试断言 source 收到 `OUT_W=160`、`OUT_H=90`；
  native 接线测试断言 JNI 双尺寸签名、`lavfi-scale`、`decrease` 和偶数输出；横、竖、
  超宽输入都不得越过最终盒。先运行定向测试并确认因旧 `dimension=384` 失败。
- [x] **④：最小 GREEN。** 改为 `maxWidth/maxHeight` 合同；生产 HEADLESS 使用
  `TimelineThumbnailKeys.OUT_W/OUT_H`；Retriever 也按同一盒返回，不得继续忽略尺寸。
- [x] **⑤：保留安全兜底。** `TimelineController.scaleToSlot()` 暂不删除；增加测试计数，
  后续真机要求正常 HEADLESS 为 0 次兜底缩放。
- [x] **⑥：审查宽高比。** 拒绝把竖屏源拉成 160×90；输出必须 fit-inside，View 继续
  center-fit，不改变固定槽几何。
- [x] **⑦：运行定向测试和 `codegraph.cmd sync`。** 只在本 Task 全绿后进入 Task 2。
- [ ] **⑧：若 5556 可用，验证 native 初始化日志显示当前滤镜和 `≤160×90` 输出；
  不可用则标记 Required。**

定向命令：

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest `
  --tests 'is.xyz.mpv.timeline.FilmstripThumbnailWorkerTest' `
  --tests 'is.xyz.mpv.timeline.FilmstripBitmapFitTest' `
  --tests 'is.xyz.mpv.timeline.HeadlessNativeSafetyWiringTest'
```

### Task 2：删除 JNI 像素中转并直写最终 Bitmap

**文件:**

- Modify: `github/mpv-android/app/src/main/jni/jni_utils.h`
- Modify: `github/mpv-android/app/src/main/jni/jni_utils.cpp`
- Modify: `github/mpv-android/app/src/main/jni/thumbnail_headless.cpp`
- Modify: `github/mpv-android/app/src/main/jni/Android.mk`
- Create: `github/mpv-android/app/src/main/jni/thumbnail_rgba_copy.h`
- Create: `github/mpv-android/app/src/test/cpp/thumbnail_rgba_copy_test.cpp`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/HeadlessNativeSafetyWiringTest.kt`

- [x] **①–③：写 RED。** 静态接线测试要求 HEADLESS 使用 `rgba`、
  `AndroidBitmap_getInfo/lockPixels/unlockPixels` 和无 int-array 的 Bitmap 工厂；明确拒绝
  `NewIntArray`、`GetIntArrayElements`、`sws_getContext`。把逐行复制提取为无 JNI
  依赖的 C++ helper；host native 测试覆盖正 stride、行填充、负 stride、目标
  rowBytes 和越界尺寸。先确认旧代码或缺失 helper 时 RED。
- [x] **④：最小 GREEN。** 在 JNI utils 缓存 `Bitmap.createBitmap(width,height,config)`
  方法 ID；`Android.mk` 链接 `jnigraphics`；HEADLESS 逐行复制 `w×4` 有效像素，目标使用
  Android Bitmap 的 rowBytes。
- [x] **④：失败清理。** 任一 JNI 调用、Bitmap 格式、尺寸、lock 或 native 命令失败，
  必须配对释放已取得资源并返回 null；不得吞掉 pending JNI exception 后继续。
- [x] **⑤：删除仅由本改动产生的孤儿。** 从 `thumbnail_headless.cpp` 删除不再使用的
  swscale include/局部变量；不得删除 `thumbnail.cpp` 仍需要的 `libswscale` 链接。
- [ ] **⑥：颜色/stride 对抗审查。** 以本地纯函数测试审查行地址，以 5556 的真实画面
  检查红蓝通道、上下方向、横竖比例。若失败，按 6.2 的缓存 SwsContext 回退，禁止
  恢复 int-array。
- [x] **⑦：运行定向测试、WSL2 NDK r29 重建和 `codegraph.cmd sync`。** APK 内
  `libplayer.so` 必须与新产物哈希一致。
- [ ] **⑧：在 5556 做至少 6 槽真机检查；输出尺寸、颜色、方向任一错误都保持
  Required。**

Native 重建命令按项目规则执行：

```bash
mkdir -p ~/build/mpv-android-jni/tests
cp /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/\
thumbnail_rgba_copy.h ~/build/mpv-android-jni/
cp /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/test/cpp/\
thumbnail_rgba_copy_test.cpp ~/build/mpv-android-jni/tests/
g++ -std=c++11 -Wall -Wextra -Werror \
  -I ~/build/mpv-android-jni \
  ~/build/mpv-android-jni/tests/thumbnail_rgba_copy_test.cpp \
  -o ~/build/mpv-android-jni/tests/thumbnail_rgba_copy_test
~/build/mpv-android-jni/tests/thumbnail_rgba_copy_test

cp /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/*.cpp \
  ~/build/mpv-android-jni/
cp /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/*.h \
  ~/build/mpv-android-jni/
export PREFIX_X64=/home/huang/build/prefix-x86_64
cd ~/build/mpv-android-jni
/home/huang/build/android-ndk-r29/ndk-build TARGET_ARCH_ABI=x86_64 \
  NDK_PROJECT_PATH=$PWD APP_BUILD_SCRIPT=$PWD/Android.mk \
  NDK_APPLICATION_MK=$PWD/Application.mk PREFIX_X64=$PREFIX_X64
cp libs/x86_64/libplayer.so \
  /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jniLibs/x86_64/
```

### Task 3：把暂停填槽改为真正的逐槽增量发布

**文件:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelinePausedCacheFillTest.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineIdleThumbnailFillTest.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineStripBitmapPublicationTest.kt`

- [ ] **①–③：写 RED。** 让 3 个 HEADLESS 槽依次完成，断言缓存命中 3、两条 View 各
  收到 3 次 upsert、`slotRefreshCountForTest` 增量为 0；View 测试断言 upsert 不替换
  Map 实例且 `setSlotBitmaps()` 不持有调用方可变 Map。先确认旧实现因逐槽完整刷新失败。
- [ ] **④：最小 GREEN。** 新增 `publishSlotBitmap()`；HEADLESS cache fill 成功后仅 put
  和 upsert。把 View 的 Map 改为私有可变所有权，upsert 原地替换单键。
- [ ] **⑤：检查重复 invalidate。** 同一 bucket、同一 Bitmap 不需要重绘；不同 Bitmap
  只重绘对应 View 一次。不得引入跨线程访问，所有 View 变更继续在主线程。
- [ ] **⑥：交叉审查。** 播放中路径、Idle 当前帧、Scrub、双指松手完整刷新和 layout
  重绑语义不得改变；不得为追求计数删除必要的 model/density 全量刷新。
- [ ] **⑦：运行暂停填槽、播放、Scrub、双指定向套件并 `codegraph.cmd sync`。**
- [ ] **⑧：5556 日志中每成功一槽只有一次 cache put/slot publish，批内完整刷新为 0。**

定向命令：

```powershell
.\gradlew.bat :app:testDefaultDebugUnitTest `
  --tests 'is.xyz.mpv.timeline.TimelinePausedCacheFillTest' `
  --tests 'is.xyz.mpv.timeline.TimelineIdleThumbnailFillTest' `
  --tests 'is.xyz.mpv.timeline.TimelineStripBitmapPublicationTest' `
  --tests 'is.xyz.mpv.timeline.TimelinePlaybackPerfTest' `
  --tests 'is.xyz.mpv.timeline.TimelineControllerScrubTest' `
  --tests 'is.xyz.mpv.timeline.TimelinePinchZoomZeroSideEffectTest'
```

### Task 4：收敛缓存字节上限并响应 UI 隐藏

**文件:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/ThumbnailMemoryCache.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineController.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/ThumbnailMemoryCacheTest.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineThumbnailResourceReleaseTest.kt`
- Create: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/MPVActivityThumbnailTrimWiringTest.kt`

- [ ] **①–③：写 RED。** 缓存测试断言 48 张 57,600 字节仍全部保留、总像素字节为
  2,764,800、超过 4 MiB 时按 LRU 淘汰；Controller 测试断言 UI 隐藏后取消 worker、
  缓存/View 清空、隐藏期调度被拒绝、主线程不等待；Activity 接线测试锁定
  `TRIM_MEMORY_UI_HIDDEN`。
- [ ] **④：最小 GREEN。** 默认字节上限改为 4 MiB，增加只读测试统计；Controller
  增加可见门禁和非阻塞释放/恢复入口；Activity 在 trim 和 onStart 进行最小接线。
- [ ] **⑤：验证恢复。** UI 恢复且播放器暂停时可重新填槽；播放中恢复、Scrub、双指、
  删除静默期均不能启动 worker。不得在 `onTrimMemory()` 调 `releaseAndWait()`。
- [ ] **⑥：生命周期对抗审查。** 覆盖 trim→onStart、trim→onDestroy、解码在途→trim、
  连续 trim、删除 quiesce 与晚到回调；晚到 Bitmap 不得重新写回已清缓存。
- [ ] **⑦：运行时间线全套、生命周期相邻测试和 `codegraph.cmd sync`。**
- [ ] **⑧：5556 执行暂停填槽→隐藏 30 秒→恢复；检查缓存、PSS、零后台 HEADLESS I/O
  和恢复后的图片正确性。**

### Task 5：执行最终 A/B，并只按证据决定可选资源调优

**文件:**

- Modify: `build_assets/r0_thumb_perf_resource_qa/collect_headless_perf.ps1`
- Modify: `build_assets/r0_thumb_perf_resource_qa/README.md`
- Evidence only: `build_output/r0_thumb_perf_resource_qa/candidate/`
- Conditional Modify: `github/mpv-android/app/src/main/jni/thumbnail_headless.cpp`
- Conditional Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt`

- [ ] **①：冻结候选。** 完成 Tasks 1–4 后重新构建 native 和通用 APK，记录哈希；A/B
  期间不再改源码、媒体、密度、位置或采集脚本。
- [ ] **②：安装边界。** 读取 SMB 配置哈希，只执行
  `adb -s 192.168.192.159:5556 install -r <universal.apk>`，再次读哈希；任何变化立即
  中止，不自动修复或写回配置。
- [ ] **③–④：执行 B。** 同 A 基线做 1 次预热 + 10 次记录，计算首图、六槽 p50/p95、
  每轮 PSS 三点、输出字节、兜底缩放和完整刷新次数。
- [ ] **⑤：按 5.2 判定。** 分别报告墙钟、JNI/Kotlin 分配、主线程刷新和内存；不得用
  一个改善维度掩盖另一个回退。
- [ ] **⑥：H5 条件分支。** 只有 10 轮出现单调增长，或候选 30 秒残差 p50
  高于基线 3 MiB 以上，才建立批末销毁或 demux 16+4/8+2/4+1 MiB 的临时
  候选。要求首图和六槽 p95 均不回退超过 10%，且对应 PSS 指标至少改善 25%；
  不满足就保持现有 16+4 MiB 和批末 stop。
- [ ] **⑦：删除实验性双实现。** 最终源码只能留下获胜的一套固定策略；临时 APK 和日志
  只留在 `build_output`，随后 `codegraph.cmd sync`。
- [ ] **⑧：关闭 A2–A10/A12。** 缺当前 5556、真实 4K SMB、10 轮 A/B、PSS 或配置哈希
  任一证据时，状态必须写 `Required`，不得宣称性能闭环完成。

### Task 6：全量回归、独立审查和文档同步

**文件:**

- Create: `docs/superpowers/reviews/2026-08-01-r0-thumb-fill-performance-resource-adversarial-review.md`
- Modify: `docs/PROJECT-PROGRESS.md`
- Modify: `docs/superpowers/plans/2026-08-01-r0-thumb-fill-performance-resource.md`

- [ ] **①–⑤：全量软件门禁。** 顺序运行时间线套件、全量单测、WSL2 JNI 重建和通用
  APK 构建。Gradle 测试任务不得并行写同一 `test-results` 目录；超时只记 `UNKNOWN`，
  必须收集最终退出状态。
- [ ] **⑥：独立对抗审查。** 审查代码正确性、输出颜色/stride、资源释放、隐藏恢复、
  UI 两条时间线、性能统计公平性、Scrub/双指边界、5556 命令、文档事实和敏感信息。
  P0/P1 回到对应 RED 测试修复；P2 必须记录接受理由或后续切片。
- [ ] **⑦：同步文档。** 正式审查和 `PROJECT-PROGRESS.md` 标题后追加修订历史；仅在
  A1–A12 全部通过时把 `R0-THUMB-FILL` 改为 Closed。若墙钟目标未达但资源门禁通过，
  如实写 PASS-WARN/Partial，不删除具体差值。
- [ ] **⑦：运行 `codegraph.cmd sync`、markdownlint 和 `git diff --check`。** 检查最终
  diff 只包含本切片源码、测试、脚本和文档；APK、`.so`、日志、截图、设备导出物不入库。
- [ ] **⑧：最终 5556 复核。** 最终通用 APK 再次 `install -r`，复核 SMB 双根哈希、
  4K SMB 暂停填槽、60 秒播放零 HEADLESS、隐藏释放/恢复和无崩溃。全程不得操作 5555。
- [ ] **提交边界。** 只有用户明确授权后，才按文件 allowlist 暂存并使用中文详细 commit；
  默认不 push。

全量命令：

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug

Set-Location E:\Qin\ai\redroid_player
codegraph.cmd sync
git diff --check
$planDoc = 'docs/superpowers/plans/' +
  '2026-08-01-r0-thumb-fill-performance-resource.md'
$reviewDoc = 'docs/superpowers/reviews/' +
  '2026-08-01-r0-thumb-fill-performance-resource-adversarial-review.md'
npx.cmd markdownlint-cli2 $planDoc $reviewDoc 'docs/PROJECT-PROGRESS.md'
```

## 9. 最终交付判定

只有同时满足以下条件，才可报告“可进入下一阶段”：

- A1–A12 全部有当前源码和当前 5556 的可复核证据。
- 输出严格 fit-inside `160×90`，颜色、方向和宽高比正确。
- HEADLESS 无 int-array 中转，正常路径无 Kotlin 二次缩放，逐槽完整刷新为 0。
- 缓存像素预算、UI 隐藏释放和批末 PSS 恢复达到门槛。
- 真实 4K SMB A/B 无延迟回退，报告 p50/p95 和资源差值，不只报告静态推导。
- 播放中、Scrub、双指、删除静默和退出回归全绿；任何被触及的既有真机门禁已重验。
- 全量单测、JNI、APK、CodeGraph、markdownlint、`git diff --check` 全部通过。
- 最终 APK 只用 `install -r` 安装到 5556，SMB 双根配置哈希不变，5555 零操作。
- 独立对抗审查无开放 P0/P1，`PROJECT-PROGRESS.md` 与代码/证据一致。

若 5556 仍不可达，或缺真实 4K SMB A/B、PSS、颜色/方向、SMB 配置保留任一证据，交付
必须明确标记 `Required`；可以报告“计划/本地实现完成”，不得报告“性能闭环完成”。
