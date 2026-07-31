# R0-TIMELINE-PERF-4X 对抗审查

**修订历史:**

- V7 (2026-07-31): 最终复核以 P5 所用 APK 完成 NDK r29、Gradle `--rerun-tasks`、
  APK/Native/5556 `base.apk` 一致性与 SMB 配置哈希检查；根目录可见的 X-Men 文件为
  42.0 GB，仍不替代用户延期的 80–100 GB 长窗口。
- V6 (2026-07-31): 独立审计用户完成的 5556 播放态物理双指：8 组 begin/end 均为
  `true`，每组仅有 `pause=true` 与 `pause=false` 两条非标记日志，窗口内零 seek、
  截图、解码、headless 与 SMB I/O；用户明确延期 30 分钟、80–100 GB Remux，保留未验证。
- V5 (2026-07-31): 当前 5556 只读浏览两条保留 SMB 根确认，历史 X-Men 与 73.8 GB
  《头号玩家》目录均为空，唯一可见《黑鹰坠落》4K MKV 为 34.4 GB；长 Remux 介质
  不可用的结论由当前设备事实支持，继续保持 Required。
- V4 (2026-07-31): 补记最终 APK 的当前 5556 自动真机复测：3×、4×、非零 Scrub、
  暂停冷缓存填充与诊断 HUD 均重新采集；物理双指和长 Remux 保持 Required。
- V3 (2026-07-31): 复审双指审计边界日志：每次仅记录一对 begin/end，结束标记位于
  松手补图调度前；更新最终构建、安装与 594 项全量单测证据。
- V2 (2026-07-31): 补记当前最终 APK 的 5556 安装、4K SMB 自动化验收与仍需人工物理双指的边界。
- V1 (2026-07-30): 记录本轮独立代码审查、复审结论与未关闭的真实设备边界。

## 范围与证据

- 代码：`TimelineController`、`TimelineSeekCoordinator`、时间线 View 与相关单测。
- 设备：只读取并操作 `192.168.192.159:5556`；没有向 5555 发送设备命令。
- 软件门禁：全量 Gradle `87 XML / 594 tests / 0 failure / 0 error / 0 skipped`；
  WSL2 NDK r29 成功重建 `libplayer.so`；通用 Debug APK 构建成功。
- 安装：旧签名 APK 的首次 `install -r` 被拒绝；强制重打后最终 APK 仅使用
  `install -r` 成功覆盖到 5556。安装包 SHA-256 与构建 APK 一致，SMB 双根配置
  文件哈希不变，未卸载、未清数据、未写 SMB 配置。
- 当前最终 APK 真机：同一 `nassmb://` HEVC 3840×2160 文件在 10 秒窗口实测 3×为
  2.998×（5.000→35.000 秒）、4×为 3.993×（5.000→45.000 秒）；每个窗口的
  headless、主实例抽帧、SMB I/O 与崩溃均为 0。详情 Scrub 可见目标为 `1:20`，
  拖动中暂停在 80.066 秒，松手后恢复到 81.233 秒。暂停后位置 0.933 秒保持 5 秒
  零漂移，7 个冷缓存槽约 1.27 秒填完。HUD 显示 `vaapi-copy`、30 FPS、缓存与
  `nassmb`，无凭证泄露。
- P5 审计边界：生产代码只在双指 begin/end 各写一条 `TimelinePerf` 日志，结束标记
  先于松手后补图调度；单测断言重复 begin 不会增加标记。

## 已关闭问题

| 级别 | 问题 | 结论 |
| --- | --- | --- |
| Important | Scrub→Pinch 后迟到 `PLAYBACK_RESTART` 可能结算新 fast seek。 | `TimelineController` 对已放弃的 in-flight fast seek 设置 1.5 秒隔离窗口；窗口内忽略 restart，并延后最新 fast seek。独立复审确认该路径关闭。 |
| Important | 双指起手可能执行已排队的完整 UI 刷新。 | 起手调用 `uiCoalescer.cancel()`；回归证明已排队完整重绑不会在双指期间执行。 |
| Required | View 级真实输入未覆盖常见的双指抬起序列。 | 回归改为 `ACTION_DOWN → MOVE → POINTER_DOWN → MOVE → POINTER_UP → UP`，确认第二指接管不派发 Scrub cancel。 |
| Required | 真实物理双指零副作用未验收。 | 已关闭：用户在播放态完成 8 组，`pinch_begin/end` 均为 true；每组 pause→restore，精确窗口内零 seek、截图、解码、headless、SMB I/O。 |

## 静态结论

- Scrub 仍使用主播放器 `absolute+exact`；本轮未新增 `screenshot-raw`、
  `grabThumbnail`、全屏 Bitmap 覆盖或第二播放器 Scrub 接线。
- `grabThumbnail` 仅仍存在于暂停当前帧填槽和后台通知等非 Scrub 路径；
  `thumbSeekAndGrab` 仅为暂停后的 headless 缓存填槽。
- 双指起手取消 Idle/cache fill，并且手势期间不调度新的时间线 seek 或填槽；
  已在 native 的在途请求不能由静态测试证明为零，须由真机日志单独判定。

## 未关闭边界

| 级别 | 边界 | 退出条件 |
| --- | --- | --- |
| Deferred | 30 分钟、80–100 GB 4K Remux 长窗口未执行。 | 用户在 2026-07-31 明确延期；保持未验证的产品长期门禁，不以短样本或历史截图替代。 |

## 结论

独立复审已关闭本轮两个 Important 代码问题和真实物理双指门禁，未发现 Critical
或设备越界。按用户延期长 Remux 的本轮范围，`R0-TIMELINE-PERF-4X` 可进入下一阶段；
30 分钟、80–100 GB 4K Remux 仍是未验证的产品长期门禁。
