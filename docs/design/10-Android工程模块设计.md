# 10 · Android 工程模块设计

**修订历史:**

- V1 (2026-07-13): 定义 Kotlin 模块、依赖方向和 Android 入口。
- V2 (2026-07-13): feature-browser 明确"多 NAS 根 + 通用文件夹视图"（视频+子文件夹混合、单击播放、长按删除/信息），与文档 06/11 对齐。
- V3 (2026-07-13): V1 收敛为浏览与基础文件操作；后台复制/移动和传输前台服务后置 V1.5。
- V4 (2026-07-14): 第二轮对抗性审核——补 `core-player-libvlc` 模块，`core-player-api` 升级为底座抽象层；`core-player-mpv` 不再是唯一播放实现。
- V5 (2026-07-15): 底座冻结为 mpv-android 单底座——移除 `core-player-libvlc`；feature-browser 补 V3.5 UI 原型同步功能（快速访问/回收站/搜索/多选/视图排序/上下文菜单拆分/打开方式）；补 feature-diagnostics 和 feature-playlist 模块描述。
- V6 (2026-07-15): 第七轮原型同步审核——修正 feature-browser 正文与 V1/V1.5 边界：多选在 V1 仅批量删除；回收站依赖同共享回收路径；搜索只过滤当前已加载目录。

## 模块

```text
app
core-model
core-storage
core-smb-api
core-player-api          ← 底座抽象接口 (PlayerCore)
core-player-mpv          ← MpvCore 实现 (libmpv + JNI)，唯一播放实现
core-media
feature-browser          ← 文件浏览（本地+SMB统一）
feature-player           ← 播放界面+手势+控制栏
feature-timeline         ← 固定中线时间线（V2）
feature-diagnostics      ← 诊断HUD + 媒体/源信息
feature-playlist         ← 播放列表 + 收藏 + 历史续播
feature-settings         ← 设置 + SMB/URL管理 + 手势参数
```

`core-model` 只放连接、资源、媒体、播放和诊断快照；`core-*api` 不依赖 Android UI；Feature 模块依赖 API 和 UseCase，不直接调用 JNI。`core-player-mpv` 是唯一允许持有 libmpv 句柄的 Kotlin 模块，实现 `core-player-api` 的 `PlayerCore` 接口。`PlayerCore` 抽象接口保留但 V1 只有 `MpvCore` 一个实现。

### feature-browser（同一 NAS 多 SMB 文件夹根 + 通用文件夹视图）

对齐 UI 原型 V3.5 屏 ①–⑫（`docs/design/ui-prototype-v3.html`）：

- **无独立主界面**：文件浏览器即首页（屏 ①），顶部固定快速访问 + 浏览入口（本地/NAS）+ 最近播放。
- **侧栏抽屉**（屏 ②）：主页 / 本地文件夹 / 回收站 / NAS 多根 / 固定快速访问 / 设置。
- **根选择**：侧栏展示已添加的同一 NAS 上的多个 SMB 文件夹（多根），用户选择当前浏览根；同一 NAS 多根复用认证会话。
- **通用视图**（屏 ③）：选定根内按通用文件管理器展示——`FolderEntry` 与 `VideoEntry` 混合列表，文件夹恒在文件前，支持名称/修改时间/大小/自然数字排序；面包屑路径**可点击分段跳转**；顶栏 `‹` 返回上层。
- **单击播放**：点击 `VideoEntry` → 转为 `nassmb://` 资源 ID → 启动 `feature-player`。
- **多选模式**（屏 ④）：顶栏 `☑` 进入选择模式；每行勾选框 + `▣` 全选/反选 + 计数；V1 底部工具栏只提供批量删除与取消，逐项结果回显。复制/移动、批量重命名和“更多”中的传输操作属于 V1.5。
- **长按菜单**（屏 ⑤）：文件夹 = 添加书签/属性/设置；视频 = 分享/添加书签/打开为(播放)/属性/设置。
- **固定快速访问**（屏 ⑩）：长按「添加书签」固定到首页快速访问栏；管理页可取消固定与重排序。
- **回收站**（屏 ⑪）：只有根配置并验证同共享回收路径时，删除才进入回收站并支持恢复/彻底删除/清空/30天清理；无该能力时显示永久删除确认。
- **搜索**（屏 ⑫）：V1 实时过滤当前已加载目录，支持名称/类型筛选；当前共享递归和全部 NAS 搜索依赖后续索引能力，不在 V1。
- **视图与排序设置**（屏 ⑧）：列表/网格/详情视图；名称/时间/大小排序；自然数字排序；显示隐藏文件/缩略图。
- **操作对话框**（屏 ⑦）：属性（大小/时长/编码/路径）、重命名、删除确认（完整路径+二次确认）、新建文件夹。
- **复制/移动粘贴条**（屏 ⑥，V1.5）：选择目标目录后底部显示 取消/贴上。
- **V1.5 传输列表**（屏 ㉕）：后台 move/copy 与传输面板在 V1.5 实现。
- `feature-browser` 的 V1 只消费 Native SMB 层 DTO（目录/信息/重命名/删除/新建文件夹），不直连 libsmb2，不持凭据；V1.5 再扩展移动、复制和传输进度。

## 存储

Room 保存连接元数据、媒体根路径、收藏、历史、播放列表和缩略图索引；DataStore 保存排序、默认倍率、缓存档位和诊断开关；SMB 密码保存为 Keystore 保护的密文，不进入普通表字段。

## Intent

播放 Activity 注册 `ACTION_VIEW`、`CATEGORY_DEFAULT` 和 `video/*`，分别覆盖 `content`、`file`、`http`、`https` 需要的组合。Android 12 及以上显式设置 `android:exported`。收到外部 URI 后先判断可读权限，再交给 LocalUriSource；`nassmb` 只处理本应用定义的资源 ID，不把凭据放入 URI。

## 生命周期

Activity/Compose 层只观察状态流；播放器在配置变化时由 Controller 保持或重建，Surface 重新绑定不等于重建 SMB 句柄。后台播放是否启用由 V1 设为显式配置，不作为隐式服务启动。

## 测试边界

每个模块有纯 JVM 测试；JNI 和 Surface 使用目标 Redroid（当前 Android 13）仪器测试；文件浏览、Intent、Keystore 使用目标 API 级别集成测试，Android 12 兼容性另列验证。
