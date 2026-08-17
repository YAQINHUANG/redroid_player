# APK、Native 与设备证据 Provenance

**修订历史:**

- V7 (2026-08-17): 按产品目标重新说明设备证据层级：Redroid Android 13 x86_64 是本项目目标运行时，
  因此当前 `10.144.144.1:5556` 的 APK、启动和只读 SMB 场景可以作为 Redroid 目标证据；它们不证明
  #6/#7 所要求的人工双指时间窗，但也不要求额外寻找非 Redroid 实体 Android。人工双指仍须单独记录，
  ADB 注入不得冒充人工触控。
- V6 (2026-08-17): 增加当前 Candidate 在 `10.144.144.1:5556` 上的只读 SMB 播放场景记录方式；
  `device-smb-playback-scenario.json` 必须与 Candidate provenance 的 APK SHA-256 精确绑定，
  只证明已配置 SMB 根的枚举/打开/播放启动，不升级为 #6/#7 人工双指、删除语义或发布级设备 PASS。
- V5 (2026-08-17): 根据用户提供的 5556 可达别名 `10.144.144.1:5556`，将设备 provenance、场景和
  故障矩阵入口扩展为显式双地址 allowlist；仍拒绝 5555、默认设备和所有未知序列号。新地址只表示本轮
  明确指定的 5556 入口，不改变设备证据必须与 APK SHA-256 精确绑定的要求。
- V4 (2026-08-13): 明确 Candidate 与 Release 分别重建时，必须从各自 APK 提取
  `lib/x86_64/libplayer.so` 到 `app/build/provenance/native/`，再用对应文件生成 manifest；禁止因另一变体
  覆盖 `src/main/jniLibs/x86_64/libplayer.so` 而串用 Native 哈希。
- V3 (2026-08-12): 增加当前工作树 Release 构建的 unsigned 与 `releaseEligible=false` 边界，
  明确构建成功、Candidate 设备绑定和发布级包证据不可互相替代。
- V2 (2026-08-12): 增加 5556 自动化场景记录，将启动日志、Activity 状态和人工触控证据分开绑定到同一 APK 哈希；更新本轮设备证据边界。
- V1 (2026-08-11): 建立 Source → Binary → Provenance → Device 的机器可读绑定流程，区分干净 HEAD、脏工作树和未运行设备证据。

## 目的

本流程把四类证据分开保存：

1. Source：Git commit 与 tree，以及必要时的工作树快照。
2. Binary：APK、APK 内 Native 和独立 Native 文件的 SHA-256。
3. Provenance：机器可读 JSON，把 Source 与 Binary 哈希绑定。
4. Device：已安装 APK 的精确哈希和场景证据状态。

Source 等价、Binary 等价、APK provenance 和设备证据不能互相替代。

## 生成本地工件记录

在 `github/mpv-android` 下，构建完成后执行：

```powershell
.\app\src\test\scripts\write_artifact_provenance.ps1 `
  -Variant defaultDebug `
  -ApkPath .\app\build\outputs\apk\default\debug\app-default-universal-debug.apk `
  -NativePath .\app\src\main\jniLibs\x86_64\libplayer.so
```

脚本会拒绝脏工作树。只有在需要记录本地未提交快照时才允许：

```powershell
.\app\src\test\scripts\write_artifact_provenance.ps1 `
  -Variant defaultDebug `
  -ApkPath .\app\build\outputs\apk\default\debug\app-default-universal-debug.apk `
  -NativePath .\app\src\main\jniLibs\x86_64\libplayer.so `
  -AllowDirtyWorktree
```

脏工作树记录的 `source.binding` 必须是
`HEAD_PLUS_WORKTREE_SNAPSHOT`，`releaseEligible` 必须为 `false`；它不能冒充
`CURRENT_HEAD` 产物。输出默认位于 `app/build/provenance/`，不应进入 Git。

脚本会拒绝 APK 内 `lib/x86_64/libplayer.so` 与独立 Native 哈希不一致的记录。

Candidate 和 Release 若分别运行 Native 构建，Native 二进制可能因构建变体或构建路径不同而有不同哈希。
此时应从各自 APK 提取 `lib/x86_64/libplayer.so`，分别保存为
`app/build/provenance/native/candidate-libplayer.so` 和 `release-libplayer.so`，并将对应文件传给
`-NativePath`；不能把后来被另一变体覆盖的 `src/main/jniLibs/x86_64/libplayer.so` 交叉绑定。

Release 构建也必须写入 provenance。当前工作树未提交时，即使
`:app:assembleDefaultRelease` 成功，输出为 unsigned APK，记录仍必须保持
`source.binding=HEAD_PLUS_WORKTREE_SNAPSHOT` 和 `releaseEligible=false`；它只能证明当前快照的
构建与 APK/Native 哈希关系，不能作为可发布包或设备发布验收。

## 设备绑定

在明确授权 5556 后，使用本地 provenance manifest 做只读比对：

```powershell
.\app\src\test\scripts\capture_device_provenance.ps1 `
  -ManifestPath .\app\build\provenance\Candidate.json `
  -Serial 10.144.144.1:5556
```

入口硬限制为 `192.168.192.159:5556` 或本轮明确提供的 `10.144.144.1:5556`，只读取 `pm path`、已安装 APK 的
SHA-256 和 `dumpsys package`；不得改动应用、配置或媒体。设备记录只有在安装包
SHA-256 与 provenance manifest 完全一致时才建立 `EXACT_APK_HASH_MATCH`。

场景日志、人工双指和 SMB/NAS 验收仍需单独记录，并绑定同一个设备 APK 哈希。
没有这些材料时只能写 `NOT_RUN` 或 `【外部条件阻断】`。

自动化启动场景使用：

```powershell
.\app\src\test\scripts\capture_device_scenario.ps1 `
  -ManifestPath .\app\build\provenance\Candidate.json `
  -Serial 10.144.144.1:5556
```

该脚本只允许上述两个显式 5556 地址，记录显式 Activity 启动、PID、进程日志、Activity 状态和 fatal/ANR
计数，并要求设备 APK 与 manifest 精确匹配。播放器入口可使用安全的系统媒体 URI 单独记录：

```powershell
.\app\src\test\scripts\capture_device_scenario.ps1 `
  -ManifestPath .\app\build\provenance\Candidate.json `
  -Serial 10.144.144.1:5556 `
  -Activity is.xyz.mpv/.MPVActivity `
  -IntentAction android.intent.action.VIEW `
  -IntentData file:///system/media/audio/ui/Effect_Tick.ogg `
  -OutputPath .\app\build\provenance\device-player-scenario.json
```

自动化启动记录不能证明 #6/#7 人工双指、真实 SMB/NAS 故障矩阵或发布级设备验收；这些
证据必须保持独立状态，不得因 `LAUNCH_PASS` 而升级为 `DEVICE_PASS`。

已明确授权使用现有 SMB 配置时，可以用不含凭据的 `nassmb` URI 单独记录只读播放启动：

```powershell
.\app\src\test\scripts\capture_device_scenario.ps1 `
  -ManifestPath .\app\build\provenance\Candidate.json `
  -Serial 10.144.144.1:5556 `
  -Activity is.xyz.mpv/.MPVActivity `
  -IntentAction android.intent.action.VIEW `
  -IntentData nassmb://smb/r1/transfer_test/timeline_4k_smb_100s.mp4 `
  -OutputPath .\app\build\provenance\device-smb-playback-scenario.json
```

该记录只允许观察 SMB 枚举、`smb_stream` 打开和播放器启动；不得借此执行删除、移动、回收站、
配置写入或用户媒体破坏性测试。日志中的凭据、加密密码和其他敏感配置不得写入报告。

## 本轮边界

本轮仍禁止 commit、push；允许的 5556 只用于当前 Candidate 的覆盖安装和只读证据采集，
不得清数据、卸载、修改真实 SMB 配置或操作用户媒体。脏工作树只能形成
`HEAD_PLUS_WORKTREE_SNAPSHOT` 证据，不能冒充 `CURRENT_HEAD` 发布级产物。历史 APK、旧 Native
哈希和旧设备 PASS 不得填充本轮 provenance。
