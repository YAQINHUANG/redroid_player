# 浏览器刷新与搜索布局修复独立对抗审查

<!-- markdownlint-disable MD013 -->

**修订历史:**

- V1 (2026-08-01): 对复制/移动终态刷新、文件夹手动刷新按钮和搜索框收窄进行独立审查。
- V2 (2026-08-01): 用户在 5556 完成实体触控复验，三项浏览器行为均无问题，关闭本切片真机门禁。

## 审查范围

本审查覆盖 `FileBrowserFragment`、终态刷新策略、浏览器布局/资源、回归测试，以及不改变 SMB 双根配置、Native 和播放器时间线的边界。

## 结论

代码门禁和 5556 实体触控门禁均通过，无 P0/P1 阻断；本切片不以 ADB 单指操作替代实体触控验收。

| 维度 | 结论 | 证据与边界 |
| --- | --- | --- |
| 自动刷新范围 | PASS | 仅首次进入 `COMPLETED`、`FAILED` 或 `CANCELED` 时判断；COPY 匹配目标父目录，MOVE 同时匹配源/目标父目录，并比较 root ID。 |
| 重复通知 | PASS | Fragment 按任务 ID 保存上一个状态；同一终态再次通知不会再次调用 `loadCurrentDir()`。 |
| 路径边界 | PASS | 路径比较忽略首尾 `/`，空路径表示根目录；新增根目录、跨根和无关目录回归。 |
| 生命周期 | PASS | 回调复制任务快照后切回主线程；执行前检查 Activity、Fragment 和 View，避免视图销毁后的迟到回调访问失效控件。 |
| 手动刷新 | PASS | 仅浏览目录显示，根列表、选择模式和粘贴模式沿用文件夹操作栏显隐状态；点击只调用当前目录加载，不重置搜索、类型筛选或排序。 |
| 搜索布局 | PASS | `EditText` 与等权 `Space` 分配剩余宽度约各一半；实时过滤、当前文件夹范围和视频筛选保留。 |
| 性能/IO | PASS-WARN | 没有轮询或全局刷新；每个受影响任务的首次终态最多触发一次当前目录加载。多任务粘贴会按任务产生对应终态刷新，未额外引入合并调度。 |
| 设备边界 | PASS | 仅在 `192.168.192.159:5556` 使用 `install -r`；安装前后 SMB 双根配置哈希一致，用户已完成复制/移动、手动刷新和搜索布局实体触控复验。 |

## RED→GREEN 与构建证据

- `BrowserTransferRefreshPolicyTest` 首轮因策略不存在编译失败，符合 RED。
- 接线/布局回归首轮 9 tests 中 3 项失败，确认按钮、资源和搜索占位尚未实现。
- 定向回归最终通过：`BrowserTransferRefreshPolicyTest` 7 tests、`FileBrowserRefreshWiringTest` 3 tests，全部通过。
- 全量 `:app:testDefaultDebugUnitTest` 通过：96 个测试类、674 tests、0 failure、0 error、0 skipped。
- `:app:assembleDefaultDebug` 通过；APK SHA-256 为 `8c595fcbc5f4d0bafc1fe766146999ed4c2a87999b907fc9fb11dd839bdbe868`。
- WSL2 Ubuntu 的 NDK r29 `ndk-build -B` 通过；重建 `libplayer.so` SHA-256 为 `a76a8fdd60f5844576af52aa67d0dd257ff998a39668941e1bc90619f56d182a`，与当前 JNI 产物一致。

## 5556 证据

- 安装前 SMB 双根配置 `shared_prefs/smb_roots_manual.xml` SHA-256：`44f86c20a3bf650a9e0b619290fa2efaf9cca3bf6cb139d047acc288f3eb4110`。
- 最终通用 APK 仅以 `install -r` 安装到 `192.168.192.159:5556`；设备 `base.apk` SHA-256 与本地 APK 一致。
- 安装后 SMB 双根配置哈希保持不变；HomeActivity 成功恢复到前台。
- 未连接或操作 `192.168.192.159:5555`，未卸载、清除数据或写入 SMB 配置。

## 最终实体触控复验

用户已在 5556 的真实实体触控上完成以下复验，反馈均无问题：

1. 在小型隔离复制/移动场景完成操作，保持当前文件夹不退出，确认终态后列表自动更新。
2. 在当前文件夹点击“刷新”，确认列表立即重新加载且搜索关键字/筛选状态保留。
3. 确认搜索框约占搜索行剩余宽度一半，实时搜索、当前文件夹范围和视频筛选仍正常。

本切片真机门禁关闭；本轮按用户授权执行本地提交，不 push。
