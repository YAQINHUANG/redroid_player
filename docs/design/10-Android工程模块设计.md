# 10 · Android 工程模块设计

**修订历史:**
- V1 (2026-07-13): 定义 Kotlin 模块、依赖方向和 Android 入口。
- V2 (2026-07-13): feature-browser 明确"多 NAS 根 + 通用文件夹视图"（视频+子文件夹混合、单击播放、长按删除/信息），与文档 06/11 对齐。
- V3 (2026-07-13): V1 收敛为浏览与基础文件操作；后台复制/移动和传输前台服务后置 V1.5。
- V4 (2026-07-14): 第二轮对抗性审核——补 `core-player-libvlc` 模块，`core-player-api` 升级为底座抽象层；`core-player-mpv` 不再是唯一播放实现。

## 模块

```text
app
core-model
core-storage
core-smb-api
core-player-api          ← 底座抽象接口 (PlayerCore)
core-player-mpv          ← MpvCore 实现 (libmpv + JNI)
core-player-libvlc       ← LibVlcCore 实现 (LibVLC AAR)
core-media
feature-browser
feature-player
feature-timeline
feature-diagnostics
```

`core-model` 只放连接、资源、媒体、播放和诊断快照；`core-*api` 不依赖 Android UI；Feature 模块依赖 API 和 UseCase，不直接调用 JNI。`core-player-mpv` 是唯一允许持有 libmpv 句柄的 Kotlin 模块；`core-player-libvlc` 是唯一允许持有 LibVLC `MediaPlayer` 引用的 Kotlin 模块。两者均实现 `core-player-api` 的 `PlayerCore` 接口。Phase 0 验证完成后冻结底座，移除未选中的实现。

### feature-browser（同一 NAS 多 SMB 文件夹根 + 通用文件夹视图）

- **根选择**：首屏/侧栏展示已添加的**同一 NAS 上的多个 SMB 文件夹**（多根），用户选择"当前播放的文件夹路径"作为浏览根；同一 NAS 多个根复用认证会话。
- **通用视图**：选定根内按通用文件管理器展示——`FolderEntry` 与 `VideoEntry` 混合列表，文件夹恒在文件前，支持名称/修改时间/大小排序；点击 `FolderEntry` 下钻，面包屑回退。
- **单击播放**：点击 `VideoEntry` → 转为 `nassmb://` 资源 ID → 启动 `feature-player`（见文档 06/11）。
- **长按菜单**：长按条目弹出操作（至少 `删除`、`查看信息`）；`查看信息` 展示 `VideoEntry` 属性，`删除` 走二次确认后调用 Native SMB 层 `delete`（见文档 11）。
- **V1.5 传输列表**：后台 move/copy 与传输面板在 V1.5 实现；在明确前台服务类型、取消和断线语义前不承诺后台不中断。
- `feature-browser` 的 V1 只消费 Native SMB 层 DTO（目录/信息/重命名/删除/新建文件夹），不直连 libsmb2，不持凭据；V1.5 再扩展移动、复制和传输进度。

## 存储

Room 保存连接元数据、媒体根路径、收藏、历史、播放列表和缩略图索引；DataStore 保存排序、默认倍率、缓存档位和诊断开关；SMB 密码保存为 Keystore 保护的密文，不进入普通表字段。

## Intent

播放 Activity 注册 `ACTION_VIEW`、`CATEGORY_DEFAULT` 和 `video/*`，分别覆盖 `content`、`file`、`http`、`https` 需要的组合。Android 12 及以上显式设置 `android:exported`。收到外部 URI 后先判断可读权限，再交给 LocalUriSource；`nassmb` 只处理本应用定义的资源 ID，不把凭据放入 URI。

## 生命周期

Activity/Compose 层只观察状态流；播放器在配置变化时由 Controller 保持或重建，Surface 重新绑定不等于重建 SMB 句柄。后台播放是否启用由 V1 设为显式配置，不作为隐式服务启动。

## 测试边界

每个模块有纯 JVM 测试；JNI 和 Surface 使用目标 Redroid（当前 Android 13）仪器测试；文件浏览、Intent、Keystore 使用目标 API 级别集成测试，Android 12 兼容性另列验证。
