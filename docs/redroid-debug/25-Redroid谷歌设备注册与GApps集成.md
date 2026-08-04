# Redroid 调试 · 谷歌设备注册与 GApps 集成

**修订历史:**

- V1 (2026-07-13): 初始 GApps 集成与设备注册调试记录。
- V2 (2026-07-13): 从产品设计目录移至独立 Redroid 调试目录；明确其不属于播放器功能、SMB 或硬解技术路线。

> 范围：独立 Redroid 环境调试，不是播放器产品依赖；播放器设计文档不引用 GApps、GMS 或 Play 认证作为前置条件。
>
> 目标：在 redroid（Android in Docker，本项目 x86_64）上跑起 Google 服务，
> 解决 Play 商店 “This device isn’t Play Protect certified” / “设备未认证” 问题，
> 完成“谷歌设备注册”。

---

## 0. 先决条件：redroid 官方镜像**没有** GMS

redroid 官方镜像（`redroid/redroid:xx.x.x`）是纯 AOSP，**不含 Google 移动服务**。
只有刷了 GApps 之后，才会出现“设备未认证”的注册入口。
所以流程是：**先刷 GApps → 取 GSF ID → 网页注册 → 清数据重启 → 登录**。

---

## 1. 刷 GApps（三选一）

### 方案 A：官方构建（推荐，可复现，适合项目）

redroid 官方提供 `android-builder-docker`，把 OpenGApps 烤进镜像：
<https://github.com/remote-android/redroid-doc/tree/master/android-builder-docker>
按 README 构建出带 GMS 的镜像后，像普通 redroid 一样 `docker run`。

### 方案 B：一键脚本 redroid-script（最快）

```bash
# 在 Linux 构建机/WSL 上，给指定 Android 版本加 OpenGApps
python redroid.py -a 11.0.0 -g
# 同时加 Magisk/ Widevine DRM 可: -gmnw
# 构建出的镜像 tag 形如 redroid/redroid:11.0.0-gapps-...
```

参考：<https://github.com/abing7k/redroid-script>

### 方案 C：预构建镜像（第三方，省事）

- `abing7k/redroid:a11_gapps_ndk_amd`（Android 11 + GApps + NDK，x86_64）
- `darknightlab/redroid-gms:14.0.0-latest`（Android 14，见其 Dockerfile.a14）

> 注意：OpenGApps 已停止更新，高版本 Android（13+）建议用 **MindTheGapps**
> （<https://gitlab.com/MindTheGapps/vendor_gapps）。下载架构务必选> **x86_64**。

### 启动容器务必持久化 /data

```bash
docker run -itd --rm --privileged \
  -v ~/data:/data \
  -p 5555:5555 \
  redroid/redroid:11.0.0-gapps-... \
  androidboot.redroid_gpu_mode=host
```

`/data` 必须挂载持久卷！GSF ID 存在 `/data`，**不持久化则每次重启 ID 变化，注册失效**。

---

## 2. 取 GSF ID（注册要填的值）

> 实测结论（本机 redroid：**Android 13 / redroid13_x86_64**，已刷 GApps）：
>
> - `settings get secure android_id` 返回的是**框架 Android ID**（hex，如 `ab299b0de54dc6fc`，
>   转十进制 ≠ GSF ID），**不要**拿它去注册。
> - `content://com.google.android.gsf.gservices/get/gsf_id` 在本 GApps 构建里返回
>   `No result found`（provider 缓存未初始化），也读不到。
> - **正确来源**：GSF Android ID 存在
>   `/data/data/com.google.android.gsf/databases/gservices.db` 的 `main` 表，键名 `android_id`，
>   值即**十进制** GSF ID。需 `adb root` 才能读。

本项目工具 `./get_gsf_id.py` 已用 sqlite 直读（最稳），连 `192.168.192.159:5555` 自动取：

```bat
C:\Users\huang\.workbuddy\binaries\python\versions\3.13.12\python.exe ./get_gsf_id.py
```

输出示例：

```text
>>> [GSF Android ID / 注册用] = 4130739413037392178
    复制这串十进制数字到 https://www.google.com/android/uncertified/ 提交。
```

手动等价方式（需 root）：

```bat
adb root
adb shell sqlite3 /data/data/com.google.android.gsf/databases/gservices.db ^
  "SELECT value FROM main WHERE name='android_id';"
:: 直接得到十进制 GSF ID，拿去注册
```

---

## 3. 网页注册（必须你本人操作，需要谷歌账号）

1. 在**电脑浏览器**登录你要在 redroid 上使用的那个谷歌账号。
2. 打开 <https://www.google.com/android/uncertified/>
3. 把第 2 步的 **GSF ID 十进制** 粘贴进去，提交。
4. 等待：通常几分钟即可，偶尔需 10~30 分钟（极端情况 24h）。

> 关键：注册页提交的谷歌账号，必须和 redroid 上要登录的是**同一个**。

---

## 4. 注册后：清数据 + 重启 + 登录

在 redroid 上（adb 或 scrcpy 界面）：

```bat
adb shell pm clear com.android.vending            :: Google Play 商店
adb shell pm clear com.google.android.gms         :: Google Play 服务
adb shell pm clear com.google.android.gsf         :: Google 服务框架
adb reboot
```

重启后打开 Play 商店，用**同一个**谷歌账号登录，应提示“已认证”。

---

## 5. 常见坑

| 现象 | 原因/解法 |
| ------ | ----------- |
| 注册页提交后还是未认证 | 等更久（几分钟~30 分，极端 24h）；确认提交的谷歌账号与 redroid 上登录的是**同一个**；确认清了 3 个数据并重启 |
| 把 `settings android_id` 注册了没用 | 那是框架 Android ID，不是 GSF ID。必须用 §2 的 gservices `android_id`（十进制） |
| `content query .../get/gsf_id` 无结果 | 本 GApps 构建 provider 缓存未初始化，改用具 §2 的 sqlite 直读 |
| GSF ID 每次重启都变 | `/data` 没持久化（见第 1 步 `-v ~/data:/data`）。GSF ID 存在 `/data`，不持久化则注册失效 |
| 某些 App 装不了/闪退 | GApps 版本与 Android 版本不匹配；换 MindTheGapps 或对应版本 |
| DRM 受限（Netflix 等） | redroid 通常只有 Widevine L3，需 `-w` 加 Widevine 或接受限制 |
| SafetyNet/Play Integrity 失败 | redroid 非认证设备，基础认证可过，强校验（银行类）基本过不了 |
| 旁加载应用秒退 / Play 显示“不适合设备” | 见 §7 旁加载带 Play 保护壳的应用 |

---

## 6. 与本项目的边界

本项目是 NAS 视频播放器 POC。是否需要 GMS 取决于功能：

- 投屏(Cast)、Firebase、登录类 SDK、应用内购 → 需要 GApps + 注册。
- 纯本地/SMB 播放 → 不需要，可跳过本流程。

如需在自动化部署里集成，建议在 `deploy_to_redroid.bat` 之外另建
`deploy_gapps_redroid.bat`（启动带 GApps 的镜像 + 持久化 /data）。

---

## 7. 旁加载带 Play 保护壳的应用（以 Grok 为例）

> 场景：Play 商店显示“此应用不适合您的设备”；或旁加载后打开秒退，logcat 报
> `LicenseClient: Local install check failed due to wrong installer.`

### 7.1 现象与根因

- 新版 Grok 已移除 x86/x86_64 原生库，只提供 `arm64-v8a` / `armeabi-v7a`。Play 商店因架构 / 设备指纹（`test-keys`）/ 区域过滤直接不显示安装入口。
- 即便 redroid 内置 ARM 兼容层（`libndk_translation.so`，`ro.product.cpu.abilist` 含 `arm64-v8a`），旁加载默认 `adb install` 的 installer 是 `com.android.shell`，应用内置的 **PairIP LicenseCheck** 校验来源失败 → 弹 `LicenseActivity` → 退出。

### 7.2 正确做法（XAPK + 伪装 Play 来源）

1. 下载 XAPK（以 Grok 为例，包名 `ai.x.grok`）：

   ```bash
   curl -L -A "Mozilla/5.0" -o grok.xapk "https://d.apkpure.com/b/XAPK/ai.x.grok?version=latest"
   python -c "import zipfile, os; zipfile.ZipFile('grok.xapk').extractall('grok_extract')"
   ```

   得到 split：`ai.x.grok.apk`(base) + `config.arm64_v8a.apk`(ARM 原生库) + 语言/密度 splits。
2. **关键**：用 `-i com.android.vending` 把安装来源伪装成 Play 商店：

   ```bat
   adb install-multiple -r -i com.android.vending ^
     ai.x.grok.apk config.arm64_v8a.apk config.en.apk config.mdpi.apk
   ```

3. 验证：

   ```bat
   adb shell dumpsys package ai.x.grok | findstr installerPackageName
   :: 应输出 installerPackageName=com.android.vending
   adb shell am start -n ai.x.grok/.main.GrokActivity
   ```

   启动后 logcat 应见 `LicenseClient: Connected to the licensing service.`，不再有 `wrong installer`。
   运行截图见 `./grok_running.png`。

### 7.3 一键工具

- `./install_apk_as_play.py`：自动下载 XAPK、解压、伪装 Play 来源安装：

  ```bat
  python install_apk_as_play.py ai.x.grok 192.168.192.159:5555
  ```

- `./get_gsf_id.py`：取 GSF ID（见 §2）。

### 7.4 常见坑（补充）

| 现象 | 原因/解法 |
| ------ | ----------- |
| Play 商店找不到该应用 | 区域隐藏或设备过滤；只能旁加载，且需容器有 `arm64-v8a` 兼容层 |
| 旁加载后秒退，`wrong installer` | 漏了 `-i com.android.vending`；卸载后用该参数重装 |
| arm64 应用启动后 native 崩溃 | 容器缺 ARM 兼容层，确认 `libndk_translation.so`/`libhoudini.so` 存在 |
| 升级/重装后仍秒退 | 旧 installer 残留；先 `adb uninstall` 再带 `-i com.android.vending` 重装 |
| `INSTALL_FAILED_INVALID_APK` | split 需 base + 全部 config 一起 `install-multiple` |

---

## 8. 工具清单（本目录）

| 文件 | 作用 |
| ------ | ------ |
| `./get_gsf_id.py` | 一键取 GSF ID（sqlite 直读，需 root adb） |
| `./install_apk_as_play.py` | 一键下载 XAPK 并伪装 Play 来源安装任意包 |
| `./grok_running.png` | Grok 在 redroid 上正常运行的截图（验证 §7） |
| `.workbuddy/skills/redroid-sideload-play-protected-apk/SKILL.md` | 可复用 skill：同类 Play 保护壳应用旁加载 |

---

## 9. 相关文档

- **应用闪退/视频绿屏**：`docs/redroid-debug/26-Redroid应用闪退与视频绿屏问题.md`
  - X(Twitter) `libyoga.so` 崩溃修复
  - 抖音/VLC 视频绿线/彩条的根治方案（换 patched redroid 镜像）
