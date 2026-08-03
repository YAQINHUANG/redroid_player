# 当前项目并发与交付门禁对抗审查

**修订历史:**

- V1 (2026-08-03): 完成当前代码、文档、UI、构建与 5556 真机终审。
- V2 (2026-08-03): 将提交状态改为同切片交付边界，避免报告在提交后立即失真。

<!-- markdownlint-disable MD013 -->

## 结论

代码门禁通过，未剩余 Critical、High 或 Required 阻断。本报告与 V131 源码、测试和事实源组成同一份本地提交；该提交形成 V131 交付边界，未 push。下一切片可进入“技术债 B”，不需要清理或重建 SMB 配置。

## 审查基线与范围

- 基线提交：`2d0f980`，分支 `main`，未 push。
- 浏览器目录加载、文件夹计数、视频缩略图、RecyclerView 回收、生命周期与 headless Native 取消链路。
- `PROJECT-PROGRESS.md` 与当前 Git、自动化、APK、5556 UI 事实的一致性。
- 5556 仅执行通用 APK `install -r`、启动、刷新、下钻、返回和只读 UI/日志检查；未操作 5555、5554，未卸载、清数据或写 SMB 配置。

## 已修复问题

| 编号 | 级别 | 问题 | 修复与失败回归 |
| --- | --- | --- | --- |
| F1 | High | 慢速旧 `listDir/listRoots` 可在刷新、下钻或返回后覆盖新页面；条目与当前路径可能错配，后续点击存在作用于错误路径的风险。 | 新增 `BrowserDirectoryLoadGate`，所有目录入口捕获代次且提交 UI 前校验，销毁视图时失效；新增代次行为与 Fragment 接线回归。 |
| F2 | High | `cancelPending()` 可从工作线程外调用，但 `initialized` 无跨线程可见性，可能漏发 Native 取消并与主播放器争用 headless 实例。 | `initialized` 增加 `@Volatile`；静态安全回归先失败后通过。 |
| F3 | Medium | 文件夹计数旧查询在 `invalidateCache()` 后仍可写回缓存，后续同键请求读取过期数量。 | 缓存写入增加预期代次校验；回归通过第二次请求确实重新查询。 |
| F4 | Medium | 旧视频抽帧可在目录代次切换后重新写入 LRU，后续同键绑定显示旧帧。 | Bitmap 入缓存与当前代次检查合并在同一锁内；回归通过第二次请求确实重新抽帧。 |

## 五轴复审

| 维度 | 结果 | 判断 |
| --- | --- | --- |
| 正确性 | PASS | 目录、计数和缩略图只接受当前代次结果；刷新、下钻、返回不再被旧任务覆盖。 |
| 并发与生命周期 | PASS | 缓存判代与写入原子化；页面销毁失效目录请求；headless 初始化状态对取消线程可见。 |
| 安全 | PASS | 未改变 SMB 路径校验、凭证存储或写操作；未输出凭证。F1 的条目/路径错配风险已关闭。 |
| 性能 | PASS | 只增加常数级代次比较和一次同步缓存写；没有新线程、递归扫描或额外 SMB 请求。 |
| UI 与可访问性 | PASS | 本轮不改布局。5556 截图确认浅暖蓝文件列表、中文元信息、刷新与过滤控件无新增遮挡或错位。 |

## 自动化与构建证据

- 四项问题均以 RED→GREEN 验证；首个目录代次 RED 为测试源码无法解析 `BrowserDirectoryLoadGate`，实现后目标测试通过。
- 全量 `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug`：105 个 XML、715 tests、0 failure、0 error、0 skipped。
- 纯 C++ `thumbnail_rgba_copy_test` 以 `-Wall -Wextra -Werror` 通过。
- WSL2 Ubuntu + NDK r29 `ndk-build -B` 通过；临时输出 `libplayer.so` SHA-256 为 `518def40e2316554a77eb6f76f14bde6db6ea55f29a2e777d747dc8fc9e11d52`。本轮未改 Native 源码，未替换仓内 Native 产物。
- 通用 APK SHA-256 为 `861fb40e4f61a1a4073c6c90207834da9df935bb2e3ead2bf3949970b95bfd29`。

## 5556 真机证据

- 目标包仅以 `install -r` 覆盖安装；设备 `base.apk` 与本地 APK 哈希一致。
- 安装前后 `smb_roots_manual.xml` 均为 949 bytes，修改时间均为 2026-07-30 09:09；应用根列表仍显示 `172` 与 `172b`。设备 `run-as` 当前因 `packagelist_parse failed: Permission denied` 无法读取内容哈希，因此本轮只声明元数据与 UI 配置保留，不宣称完成哈希级证明。
- 在真实 `172` 目录连续 6 次刷新后立即进入 `M4_src`，最终停留在 `M4_src` 并显示 `empty 0 项`、`nested 2 项`；再连续 6 次刷新后立即返回，最终稳定显示 `172` 目录及 `0/1/2/4/6 项`、日期和 `241.6 MB` 等元信息。
- 当前目标崩溃过滤无 `FATAL EXCEPTION`、目标 AndroidRuntime 或 Native fatal signal。
- 该门禁是 ADB 驱动 UI 回归，不冒充物理触控；本轮没有手势行为改动，既有真实双指门禁不需要重做。

## 非阻断边界

- `local.properties` 的无效 `sdk.dir` 与 Android 35 非标准目录警告仍为既有 Low，构建依赖显式环境变量且本轮成功。
- 80–100 GB 4K Remux 长窗口、颜色/方向和资源专项按既有决策延期。
- 删除失败/停止超时低频异常维持用户已接受的 PASS-WARN，不属于本轮并发修复。
- 本报告只记录 V131 交付边界；包含本报告的提交未 push，技术债 B 不在该提交内。
