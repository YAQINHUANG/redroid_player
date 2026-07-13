# 19 · 编码 Agent 可直接执行的任务列表

**修订历史:**
- V1 (2026-07-13): 按阶段拆分可独立验收的编码任务。
- V2 (2026-07-13): 对齐双底座 POC 与解码顺序——P0 任务改为 mpvKt/mpv-android 双底座构建；DecoderPolicy 默认 `mediacodec→mediacodec-copy→no`，VA-API 为独立 POC 条件项（对齐文档 05/13/20）。

## P0：技术验证

1. 在 Linux 构建机分别固定 **mpvKt 与 mpv-android**（及 NDK、SDK、FFmpeg）提交，各自产出 x86_64 构建记录，并确认是否包含 VA-API 能力。
2. 建立最小 `core-player-mpv`，创建主 libmpv 实例并绑定 Surface。
3. 建立 `core-smb-native`，封装 libsmb2 连接、认证、打开、读、Seek、关闭和错误码。
4. 注册 `nassmb` Stream，覆盖 read/seek/size/cancel/close 生命周期测试。
5. 实现 DecoderPolicy，默认按 `mediacodec → mediacodec-copy → no（软解）` 选择路径；**VA-API 作为独立 POC 条件项**——仅当 P0 验证“解码器名含 vaapi/intel 且 `intel_gpu_top` Video>0% 且保持 10-bit”通过后才提升为自动顺序最前档。所有路径记录实际 codec 和回退原因。
6. 添加 SMB 顺序读取、随机读取、断线重连和吞吐采样。
7. 创建低分辨率预览实例，完成最新请求优先和结果代次校验。
8. 实现最小固定中线时间线和松手精确 Seek。
9. 输出 P0 测试报告；未通过项不得进入完整 UI。

## V1：基础播放器

10. 建立 Room/DataStore/Keystore 存储层，完成明文凭据扫描测试。
11. 实现多连接、多根路径、目录分页/排序、刷新、属性和文件操作。
12. 实现播放控制、音轨、字幕、历史、续播和播放列表。
13. 实现 Android `ACTION_VIEW` Intent 入口，覆盖 content/file/http/https。
14. 实现诊断页：Android、ABI、GPU、codec、缓存、读取速率和丢帧。

## V2：时间线与交互

15. 实现时间线坐标模型、连续缩放和边界填充。
16. 实现可见范围缩略图任务、内存 LRU、磁盘配额和文件指纹失效。
17. 实现 Scrub 状态机、节流、取消、精确提交和音视频恢复顺序。
18. 实现长按倍速、双击跳转、画面横滑与时间线手势隔离。
19. 实现收藏、HDR 源信息、缓存欠载状态和播放列表编辑。

## 稳定性与发布

20. 完成长播、100 GB 级 Seek、断线、低内存和 Surface 重建测试。
21. 完成许可证、NOTICE、源码提供和第三方二进制审计。
22. 生成发布 APK、校验 ABI、签名、版本和可重复构建记录。

每项任务必须包含测试步骤、日志字段、失败表现、验收标准和回滚开关；禁止在 P0 未通过前批量生成业务 UI 代码。
