# Redroid NAS 播放器项目规则

**修订历史:**
- V1 (2026-07-18): 建立项目规则、仓库边界、设备角色和时间线门禁。
- V2 (2026-07-18): 增加 Windows 环境构建、安装、测试和故障排查教程。
- V3 (2026-07-20): UI 与文档对齐更新。R0-5-A/B/C 已落地，主题已从「黑底紫色」迁移至 V3.5 浅暖蓝（`ui_acc=#185FA5`、`ui_acc2=#85B7EB`），三套隔离主题 `AppTheme` / `AppTheme.Browser` / `AppTheme.Preference` 已入库；「黑底紫色未获视觉验收」描述过期，更新为「V3.5 浅暖蓝已落地，UI 切片仍须在计划中明确保留的原型屏、布局 token 和真实截图验收项」。
- V4 (2026-07-24): 增加 Native (JNI) 构建教程、VAAPI 硬解配置、时间线架构（HEADLESS-MPV-THUMB）、常见坑位汇总。

## 必读上下文

每个新任务开始前按顺序读取：

1. `docs/agent-workflow/PHASE-WORKFLOW.md`
2. `docs/PROJECT-AGENT-OVERLAY.md`
3. `docs/PROJECT-PROGRESS.md`
4. 与任务直接相关的设计、计划、审计和源码文件。

项目采用外环 1→5 与每个切片内环 ①→⑧。未完成内环 ⑥ 对抗审查、⑦文档同步和真机门禁，不得宣称切片完成或提交为可交付版本。

## 仓库与提交边界

- 根仓 `E:\Qin\ai\redroid_player` 是当前 Android 应用源码和项目文档的提交入口；`github/mpv-android` 不再作为独立 Git 仓提交，旧 Git 元数据仅作只读历史对照：`github/mpv-android/.git.bak.nested`。
- `github/libmpv`、`github/libsmb2`、`github/mpvKt` 是独立第三方仓，未经用户明确授权不得修改、提交或推送。
- 提交仅包含当前切片的源码、测试、配置和正式文档。禁止提交 APK、`build/`、`build_output/`、截图/录屏、下载包、SDK、native 二进制、设备导出物、旧 Git 元数据或凭证。
- commit message 使用简体中文；默认不 push。

## 设备角色

- `192.168.192.159:5555`：参考机，只读。禁止安装 APK、停止应用、清除数据、改配置或写入媒体。
- `192.168.192.159:5556`：新机，允许安装与测试。
- `192.168.192.195:*` 当前不作为测试依据，除非重新连接并经用户确认角色。

## 基线命令

在 `github/mpv-android` 目录执行：

```powershell
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

真机安装仅允许使用通用 APK，并且目标只能是 `192.168.192.159:5556`。

## 构建教程

### 1. 环境要求

- Windows PowerShell。
- JDK 21：`D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10`。
- Android SDK：`D:\Dev\Android\sdk`。
- 设备通过 ADB 连接；5555 只读，5556 可安装测试。

### 2. 单测与 Debug APK

```powershell
Set-Location E:\Qin\ai\redroid_player\github\mpv-android
$env:JAVA_HOME='D:\Dev\Tools\MicrosoftOpenJDK21\jdk-21.0.11+10'
$env:ANDROID_HOME='D:\Dev\Android\sdk'
$env:ANDROID_SDK_ROOT='D:\Dev\Android\sdk'
.\gradlew.bat :app:testDefaultDebugUnitTest :app:assembleDefaultDebug
```

通用 Debug APK 输出在：
`app\build\outputs\apk\default\debug\app-default-universal-debug.apk`。

### 3. 安装到新机并启动

```powershell
adb connect 192.168.192.159:5556
adb -s 192.168.192.159:5556 install -r app\build\outputs\apk\default\debug\app-default-universal-debug.apk
adb -s 192.168.192.159:5556 shell am start -n is.xyz.mpv/.home.HomeActivity
```

安装前先确认目标序列号是 `192.168.192.159:5556`；禁止把 `install`、`pm clear`、`am force-stop` 或媒体写入命令发往 5555。

### 4. 构建故障排查

- 出现 `sdk.dir` 不存在警告时，确认本教程中的 `ANDROID_HOME` 和 `ANDROID_SDK_ROOT` 已在当前 PowerShell 会话设置；不要提交机器私有的 `local.properties` 路径。
- Gradle 失败先单独运行失败任务，保留完整输出；不得跳过失败测试继续改代码。
- APK 安装失败先执行 `adb devices`，确认 5556 状态为 `device`，不要切换到 5555 重试。

## 时间线硬门禁

- 拖动预览使用主播放器真实 Surface；不得走 `screenshot-raw`、`grabThumbnail`、全屏 Bitmap 遮罩或第二播放器。
- 双指缩放期间播放器暂停；不得发 seek、截图、解码或 SMB 请求。
- 缩放每帧只能重绘当前详情时间线；不得重绑隐藏普通条带、详情条带或 HUD。
- 松手后只做一次必要的完整刷新并恢复原播放状态。
- 所有手势性能修复必须先有失败回归测试，并在 `192.168.192.159:5556` 使用真实双指和 4K SMB 媒体验证。ADB 单指不能替代双指验收。

## UI 与文档

- UI 参考为 `docs/design/ui-prototype-v3.html`。当前主题已迁移至 V3.5 浅暖蓝（R0-5-A/B/C 落地，`ui_acc=#185FA5`、`ui_acc2=#85B7EB`，三套隔离主题 `AppTheme` / `AppTheme.Browser` / `AppTheme.Preference`）；UI 切片开始前必须先在计划中明确保留的原型屏、布局 token 和真实截图验收项。
- 用户可见文案默认简体中文；代码注释中文，C 代码用户可见字符串英文；文件保存 UTF-8。
- 正式文档在标题后维护递增修订历史。`docs/PROJECT-PROGRESS.md` 是当前进度唯一事实源，`docs/design/` 的旧阶段描述仅作历史参考。
- 发现文档与代码冲突时，先记录为审计问题；未提交代码不得写成“已完成”。

## 开发与审核

- 每个行为改动遵循 RED→GREEN→REFACTOR；共享核心文件不得被多个 agent 并行修改。
- 开工前使用 `codex-engineering-workflows` 选择一个主工作流；性能问题补充 `performance-optimization`，UI 问题补充 `ui-refactor`，提交前使用 `code-review-and-quality` 与 `verification-before-completion`。
- 主项目管理 agent 独立审核 diff、复跑构建、检查文档与 UI 证据。开发 agent 的口头"通过"不构成验收。

---

## Native (JNI) 构建教程

### 架构说明

项目使用 mpv 作为播放底座，JNI 层位于 `github/mpv-android/app/src/main/jni/`：
- `main.cpp` — 主 mpv 实例管理（g_mpv）
- `thumbnail_headless.cpp` — 第二 mpv 无头实例（g_thumb），用于时间线缩略图抽帧
- `smb_stream.cpp` — nassmb:// 协议实现（libsmb2）
- `thumbnail.cpp` — 主播放器截帧（screenshot-raw + swscale）

### WSL ndk-build 流程

**前置条件**：WSL2 Ubuntu + NDK r29（已下载至 `~/build/android-ndk-r29`）

```bash
# 1. 复制 JNI 源码到 WSL 本地路径（禁止用 /mnt/ 路径）
cp /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/*.cpp ~/build/mpv-android-jni/
cp /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jni/*.h ~/build/mpv-android-jni/

# 2. 设置 PREFIX 指向预编译库
export PREFIX_X64=/home/huang/build/prefix-x86_64

# 3. 执行 ndk-build
cd ~/build/mpv-android-jni
/home/huang/build/android-ndk-r29/ndk-build TARGET_ARCH_ABI=x86_64 \
    NDK_PROJECT_PATH=$PWD \
    APP_BUILD_SCRIPT=$PWD/Android.mk \
    NDK_APPLICATION_MK=$PWD/Application.mk \
    PREFIX_X64=$PREFIX_X64

# 4. 复制产物回 Windows
cp libs/x86_64/libplayer.so /mnt/e/Qin/ai/redroid_player/github/mpv-android/app/src/main/jniLibs/x86_64/
```

### 预编译库位置

- **Windows**: `github/mpv-android/app/src/main/jniLibs/x86_64/`（17 个 .so 文件）
- **WSL**: `~/build/prefix-x86_64/lib/`（从 Windows 复制）
- **Recovery 备份**: `recovery/wsl_backup/buildscripts/deps/mpv/_build_x86_64/`（含 VAAPI 支持的 libmpv.so 8.2MB）

---

## VAAPI 硬解配置

### 关键要点

**libva 驱动路径问题**：libva 默认从 `/usr/local/lib/dri/` 加载驱动，但 Android app 的 `iHD_drv_video.so` 位于 native library 目录。**必须**在 JNI 层设置环境变量：

```cpp
// main.cpp prepare_environment() 和 thumbnail_headless.cpp thumbCreate()
jclass context_class = env->GetObjectClass(appctx);
jmethodID get_application_info = env->GetMethodID(context_class, "getApplicationInfo", "()Landroid/content/pm/ApplicationInfo;");
jobject app_info = env->CallObjectMethod(appctx, get_application_info);
// ... 获取 nativeLibraryDir ...
setenv("LIBVA_DRIVERS_PATH", native_lib_dir, 1);
setenv("LIBVA_DRIVER_NAME", "iHD", 1);
```

### 验证 VAAPI 是否工作

```bash
adb -s 192.168.192.159:5556 logcat -d mpv:V | grep -E "vaapi|hwdec|Using.*decod"
# 期望看到：
# [vaapi:v] Initialized VAAPI: version 1.22
# [vd:info] Using hardware decoding (vaapi-copy).
```

### libmpv.so 版本检查

```bash
# 检查是否含 VAAPI 支持
findstr /i "vaapi" github\mpv-android\app\src\main\jniLibs\x86_64\libmpv.so
# 有输出 = 含 VAAPI；无输出 = 需从 recovery 备份恢复
```

---

## 时间线架构（HEADLESS-MPV-THUMB）

### 双 mpv 实例设计

```
┌─────────────────────────────────────────────────────────────┐
│  主 mpv (g_mpv, vo=gpu)  ←→  用户正在看，绝不触碰          │
│                              ↓                              │
│  无头 mpv (g_thumb, vo=null)  ←→  独立抽帧，零干扰         │
│                              ↓                              │
│  FilmstripThumbnailWorker  →  memoryCache  →  时间线刷新   │
└─────────────────────────────────────────────────────────────┘
```

### 关键文件

| 文件 | 职责 |
|---|---|
| `thumbnail_headless.cpp` | JNI 第二实例（thumbCreate/Init/LoadFile/SeekAndGrab/Destroy） |
| `MpvHeadlessFilmstripFrameSource.kt` | Kotlin FilmstripFrameSource 实现 |
| `TimelineController.kt` | 填槽调度（canFillThumbnails/maybeSchedulePlayingLookaheadFill） |
| `FilmstripThumbnailWorker.kt` | 单线程串行抽帧队列 |

### 播放中填槽（PLAY-ZERO 豁免）

有 headless 源时允许播放中填槽：
- `canFillThumbnails()`: 有 `filmstripFrameSource` 时播放中也返回 true
- `maybeSchedulePlayingLookaheadFill()`: 2s 节流调度
- `applyCacheFillFrame()`: 有 headless 源时允许播放中应用帧

---

## 常见坑位汇总

### 1. WSL 路径问题

**症状**：WSL 中 `ls /mnt/e/...` 返回乱码（`ϵͳҲָ·`）

**原因**：WSL 访问 Windows 挂载路径有编码/权限问题

**解决**：始终将源码复制到 WSL 本地路径（如 `~/build/`）再操作

### 2. Windows CMD git commit 中文乱码

**症状**：`git commit -m "中文消息"` 报 `error: pathspec '...' did not match`

**解决**：
```bash
# 先写入临时文件
echo 中文消息 > .git_commit_msg.txt
git commit -F .git_commit_msg.txt
del .git_commit_msg.txt
```

### 3. VAAPI 驱动找不到

**症状**：logcat 显示 `libva: Trying to open /usr/local/lib/dri/iHD_drv_video.so` 但 `va_openDriver() returns -1`

**解决**：在 JNI 层设置 `LIBVA_DRIVERS_PATH` 为 app native library 目录（见上文 VAAPI 配置）

### 4. libmpv.so 无 VAAPI 支持

**症状**：`findstr /i "vaapi" libmpv.so` 无输出；logcat 显示 `Using software decoding`

**解决**：从 `recovery/wsl_backup/buildscripts/deps/mpv/_build_x86_64/libmpv.so`（8.2MB）恢复

### 5. ndk-build 找不到预编译库

**症状**：`Android NDK: ERROR: LOCAL_SRC_FILES points to a missing file`

**解决**：设置 `PREFIX_X64` 环境变量指向预编译库目录

### 6. APK 安装后版本不对

**症状**：`adb shell dumpsys package is.xyz.mpv | findstr version` 显示旧版本

**解决**：先卸载再安装
```bash
adb -s 192.168.192.159:5556 uninstall is.xyz.mpv
adb -s 192.168.192.159:5556 install app\build\outputs\apk\default\debug\app-default-universal-debug.apk
```

### 7. findstr 多关键词编码问题

**症状**：`findstr /i "word1 word2"` 报 `FINDSTR: 无法打开`

**解决**：用 `findstr "word1" | findstr "word2"` 管道或直接用 `grep`（WSL）
