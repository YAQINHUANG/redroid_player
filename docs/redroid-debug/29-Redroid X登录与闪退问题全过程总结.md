# Redroid X（Twitter）登录与闪退问题全过程总结

**修订历史:**

- V1 (2026-07-14): 初始版本，记录本会话完整问题链、方案、待办。
- V2 (2026-07-14 晚): 续诊补充 §10，纠正"网络限制"与"仅缺 x86_64 库"两处判断；补 `.disable_magisk` 根因与根治步骤。
- V3 (2026-07-14 深夜): 续诊补充 §11，完整记录三重叠加根因定位、resetprop vs system.prop bootloop 机制差异、三种 Zygisk 方案逐一测试全败实录，及最终务实方案推荐。

## 一、问题全景

本会话围绕 X（Twitter）在 redroid 容器中无法正常使用的问题展开，先后解决两个独立但相关的故障：

1. **登录层错误**：X 拒绝登录，提示 "Please use official X apps to proceed or try again later." — 根因是 Play Integrity 设备完整性校验失败。
2. **运行层崩溃**：X 安装到设备后打开即闪退 — 根因是 X 12.7.1 的 JNA native 库 `libjnidispatch.so` 缺失 x86_64 版本。

两个问题在时间线上交错出现，先解登录（Play Integrity），登录验证期间 X 又发生闪退，再解闪退（JNA 缺失），最后回到登录验证。

## 二、整体步骤流程

```text
[0] 基线确认
    └─ redroid 容器在线：192.168.192.159:5555
    └─ 镜像：erstt/redroid:13.0.0_ndk_litegapps_ChromeOS
    └─ Magisk: Magisk Delta（带 magiskhide 命令）
    └─ 设备已被前序 agent 安装过 X 12.7.1，但用户反馈闪退+无法登录

[1] 登录错误诊断
    ├─ 现象：X 提示 "Please use official X apps to proceed or try again later."
    ├─ 根因分析：
    │   ├─ Play Integrity 设备完整性校验：ro.build.fingerprint、ro.product.model、
    │   │   ro.hardware、ro.debuggable、ro.tags、ro.build.flash.locked、verifiedbootstate
    │   └─ redroid 暴露的指纹/属性会导致 DEVICE_INTEGRITY verdict = NONE
    └─ 验证方式：cormirror、spc、YASNAC 等在线工具检测 fingerprint

[2] 设备属性伪装（第一轮）
    ├─ 方案 A：直接修改 7 个分区的 build.prop
    │   ├─ /system/build.prop
    │   ├─ /vendor/build.prop
    │   ├─ /system/product/etc/build.prop
    │   ├─ /vendor/odm/etc/build.prop
    │   ├─ /system/system_ext/etc/build.prop
    │   ├─ /vendor/vendor_dlkm/etc/build.prop
    │   └─ /system/system_dlkm/etc/build.prop
    ├─ 方案 B：docker-compose.yml 启动参数（kernel cmdline）
    │   └─ androidboot.hardware=panther / androidboot.flash.locked=1 /
    │      androidboot.verifiedbootstate=green
    └─ 失败：docker compose down/up 会重建 overlay，丢失 build.prop 改动；
             启动参数也仅在系统首次 init 时生效一次

[3] PIF（PlayIntegrityFix）模块引入
    ├─ 思路：Magisk + Zygisk + PIF 在每个 app fork 时 hook Build 字段 + Keystore 证书
    ├─ 当前设备 PIF 模块版本：v4.7（KOWX712 分支，inject 方法）
    ├─ 关键配置文件：/data/adb/modules/playintegrityfix/pif.prop
    │   ├─ spoofBuild=true（开启 Build 字段欺骗）
    │   └─ spoofProps=false（系统属性欺骗关闭）
    ├─ 检查 PIF Zygisk 库结构
    │   ├─ /data/adb/modules/playintegrityfix/zygisk/
    │   ├─ arm64-v8a.so       ✓
    │   ├─ armeabi-v7a.so     ✓
    │   └─ x86_64.so          ✗ 缺失！
    ├─ Zygisk 注入检查
    │   ├─ /sbin/.magisk/zygisk/libzygisk.so.64 = x86-64 ELF ✓
    │   ├─ GMS 进程 (PID 1704) maps：无 zygisk 注入 ✗
    │   └─ 根因：PIF 旧版只编译了 ARM 库，无法在 redroid x86_64 上加载
    └─ 解决尝试：下载新版 chiteroman/PlayIntegrityFix v17.8
        └─ 因网络限制 GitHub 直连失败，需走 ghproxy/gitcode 镜像

[4] 自研 device_spoof Magisk 模块（绕过 PIF Zygisk 兼容性问题）
    ├─ 模块结构
    │   ├─ /data/adb/modules/device_spoof/module.prop
    │   │   └─ id=device_spoof / name=Device Spoof (Pixel 7) / version=v1.0
    │   ├─ /data/adb/modules/device_spoof/system.prop
    │   │   └─ 全部 ro.product.* / ro.build.fingerprint / ro.build.tags /
    │   │      ro.debuggable / ro.secure 等
    │   ├─ /data/adb/modules/device_spoof/post-fs-data.sh
    │   │   └─ 用 resetprop -n 强制设置 7 大分区所有 product/odm/system_ext/
    │   │      vendor_dlkm/system_dlkm 等子分区的 .model/.brand/.device/
    │   │      .manufacturer/.name 字段，build.fingerprint =
    │   │      google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys
    │   └─ /data/adb/modules/device_spoof/service.sh
    │       └─ 开机后等待 boot_completed 再二次应用 + 杀 GMS
    └─ 关键命令
        ├─ resetprop -n ro.build.fingerprint "google/panther/panther:13/..."
        ├─ resetprop -n ro.hardware "panther"
        ├─ resetprop -n ro.boot.hardware "panther"
        ├─ resetprop -n ro.debuggable "0"
        ├─ resetprop -n ro.secure "1"
        └─ 删除 ro.boot.redroid_* 系列属性

[5] MagiskHide 配置（避免 root 暴露）
    ├─ magisk --denylist status → True（默认已启用）
    ├─ magiskhide add com.google.android.gms
    ├─ magiskhide add com.google.android.gms.unstable
    ├─ magiskhide add com.android.vending
    └─ magiskhide add com.twitter.android

[6] 运行时属性清理（一次性脚本，应对 build.prop 持久化失效）
    ├─ apply_spoof.sh
    │   └─ 循环设置 product.*、product.odm.*、product.product.*、
    │      product.system.*、product.system_ext.*、product.vendor.*、
    │      vendor.product.*、product.vendor_dlkm.*、system_dlkm.*
    ├─ fix_remaining.sh
    │   └─ 强制重置 vendor_dlkm / system_dlkm / odm / system_ext 子分区
    │      的 build.fingerprint / description / tags / type
    └─ 验证：getprop | grep -iE 'redroid|test-keys|userdebug|generic_x86' → 空

[7] X 闪退发现
    ├─ 用户操作：卸载旧 X → 谷歌商店重装新 X → 打开闪退
    ├─ 重启前属性检查
    │   ├─ ro.product.model = Pixel 7 ✓
    │   ├─ ro.build.fingerprint = google/panther/panther:13/... ✓
    │   ├─ ro.debuggable = 0 ✓
    │   └─ MagiskHide 已配置 ✓
    └─ 启动 X 抓日志
        ├─ adb shell am start -W -n com.twitter.android/.StartActivity
        ├─ X 进程能起来（Displayed +2s257ms），但 ~5 秒后 UI 绘制时崩溃
        └─ X 重新启动 → 立刻崩 → 反复如此

[8] X 闪退根因定位
    ├─ AndroidRuntime 异常链
    │   └─ Compose UI dispatchDraw 链触发信号采集协程
    │   └─ so.prelude.android.sdk.UniffiRustCallStatus.<init>
    │   └─ com.sun.jna.Structure.<init>
    │   └─ java.lang.UnsatisfiedLinkError
    │   └─ Native library (com/sun/jna/android-x86-64/libjnidispatch.so)
    │      not found in resource path (.)
    └─ APK 内 native 库盘点
        ├─ X 版本：12.7.1-release.0 (versionCode=312071000)
        ├─ primaryCpuAbi=x86_64（设备）
        ├─ base.apk 中无 .so
        ├─ split_config.x86_64.apk 中只有 lib/x86_64/libc++_shared.so
        └─ **完全没有 libjnidispatch.so**（ARM APK 里也没有）

[9] JNA libjnidispatch.so 注入修复
    ├─ JNA 加载机制
    │   └─ System.loadLibrary("jnidispatch") 搜索顺序：
    │      1. System property jna.boot.library.path
    │      2. System property com.sun.jna.lib.path
    │      3. nativeLibraryDir (ApplicationInfo.nativeLibraryDir)
    ├─ 解决：JNA 5.13.0（maven central）下载 → 提取 linux-x86-64/libjnidispatch.so
    │   ├─ 仓库: repo1.maven.org/maven2/net/java/dev/jna/jna/5.13.0/
    │   └─ 提取: com/sun/jna/linux-x86-64/libjnidispatch.so
    ├─ 推送 /data/local/tmp/libjnidispatch.so
    └─ 复制到 /data/app/~~QC24.../lib/x86_64/libjnidispatch.so
        ├─ chmod 755 / chown system:system
        └─ am force-stop com.twitter.android → am start 验证

[10] X 启动验证（当前状态）
    ├─ X 进程 PID 17291，CPU 占用 351 MB（X Lite 正常运行特征）
    ├─ ELAPSED：稳定运行（不立即崩溃）
    ├─ XLiteActivity 处于 resumed 状态
    ├─ AndroidRuntime FATAL EXCEPTION 消失
    ├─ JNA UnsatisfiedLinkError 不再出现
    └─ 仅剩：用户实测登录是否仍报 "Please use official X apps"
```

## 三、遇到的问题

| # | 问题 | 表现 | 根因 |
|---|------|------|------|
| 1 | docker compose down/up 丢失 build.prop 改动 | overlay 文件系统重置，system 分区只读无法再写 | Docker overlay 设计 |
| 2 | androidboot.hardware=panther 未生效 | ro.boot.hardware 仍为 redroid | erstt 镜像硬编码覆盖 |
| 3 | ro.debuggable=1 仍被 PIF 检查到 | 首次 build.prop 改动遗漏此字段 | 手工编辑遗漏 |
| 4 | adb 设备 unauthorized | adb root 后 SSH key 不匹配 | 容器内未注入宿主公钥 |
| 5 | PIF 4.7 模块缺 x86_64 zygisk .so | Zygisk 注入失败，PIF 完全无效 | 旧 PIF 分支未编译 x86_64 |
| 6 | PIF 新版 v17.8 无法下载 | GitHub 404 + 直连超时 | 国内网络 |
| 7 | 系统重启后属性全部回弹 | ro.product.model = redroid13_x86_64 | Magisk post-fs-data 早于 init 属性固化 |
| 8 | 多个子分区 fingerprint 未修改 | vendor_dlkm / system_dlkm / product / odm 仍是 redroid | 第一轮 fix 脚本 grep 模式漏匹配 |
| 9 | X 闪退 | 启动后 5 秒崩溃 | JNA libjnidispatch.so 缺失 |
| 10 | X 12.7.1 APK 不含 jnidispatch | split_config.x86_64.apk 只有 libc++_shared.so | X 官方 SDK 打包问题 |
| 11 | container 内无 x86_64 libjnidispatch | 抖音等 ARM APK 无法借鉴 | redroid x86_64 用户群太小 |
| 12 | Maven 仓库 JNA 5.13.0 需 WebFetch/Invoke-WebRequest | 浏览器内 fetch 失败，jar 文件被当作非 zip | PowerShell 工具链 |

## 四、解决方案

### 4.1 已完成 — 设备属性伪装

- 创建 [device_spoof Magisk 模块](../device_spoof/)：
  - `module.prop` + `system.prop` + `post-fs-data.sh` + `service.sh`
  - 全部基于 Pixel 7 (panther) Android 13 TQ3A.230901.001 真机指纹
  - 覆盖 system / vendor / product / odm / system_ext / vendor_dlkm / system_dlkm 7 大分区
- 一次性脚本 [apply_spoof.sh](../apply_spoof.sh) / [fix_remaining.sh](../fix_remaining.sh) 用于 docker compose 重建后快速恢复
- 验证命令：`resetprop | grep -iE 'redroid|test-keys|userdebug|generic_x86'` → 空

### 4.2 已完成 — MagiskHide

- 启用 denylist：`magisk --denylist status` → True
- 添加隐藏包：
  - `com.google.android.gms`
  - `com.google.android.gms.unstable`
  - `com.android.vending`
  - `com.twitter.android`

### 4.3 已完成 — X JNA native 库注入

- 下载 JNA 5.13.0：<https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.13.0/jna-5.13.0.jar>
- 提取 `com/sun/jna/linux-x86-64/libjnidispatch.so`（134KB，x86-64 ELF）
- 推送并复制到 X 的 nativeLibraryDir：

  ```bash

  adb push libjnidispatch.so /data/local/tmp/
  adb shell su -c "cp /data/local/tmp/libjnidispatch.so \
    /data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-o1JrujPyX1WlkNsAhgFFTg==/lib/x86_64/"
  adb shell su -c "chmod 755 ...; chown system:system ..."

  ```

- 重启 X 后稳定运行，无 AndroidRuntime FATAL，无 UnsatisfiedLinkError

## 五、剩余未解决的问题

### 5.1 X 登录验证未完成

- **状态（2026-07-14 晚）**：闪退已修复；登录根因已定位并**修复落地**（PIF v17 含 x86_64 + 移除 `.disable_magisk` 激活 Zygisk + Pixel 7 伪装）。当前因 `adb reboot` 后 adbd 掉线，待用户重启容器后由 agent 远程验证。
- **可能失败原因**：
  - Play Integrity DEVICE_INTEGRITY verdict 仍可能为 NONE
    - 当前仅靠系统属性伪装，zygisk 层未注入到 GMS 进程
    - PIF 模块因缺 x86_64 .so 形同虚设
    - MagiskHide 隐藏了 GMS 进程对 root 的感知，但 Build 字段仍可能从 zygote 缓存读取旧值
  - GMS Keystore 硬件证书验证
    - redroid 的 Keystore 是软件模拟，X 12.x 会触发硬件密钥指纹不匹配
    - 需 Tricky Store / keybox 注入或 PIF 完整 zygisk 注入
- **下一步**：
  - 用户测试登录并反馈
  - 若仍报 "Please use official X apps"：需获取 PIF v17.8 x86_64 版（GitHub 镜像/本地编译）

### 5.2 持久化问题

- 当前 device_spoof 模块的 `post-fs-data.sh` 在 init 早期执行，但 redroid 容器重启后可能部分属性被重新覆盖
- **风险**：docker compose 重启 → overlay 重建 → Magisk 模块重挂载（/data 持久）→ 但系统分区的 init 进程可能硬编码某些属性
- **缓解**：service.sh 等待 boot_completed 后再二次应用 + 杀 GMS
- **未完全验证**：是否需要每次 docker 重启都手动跑 apply_spoof.sh

### 5.3 PIF x86_64 库缺失 —— 【已解决，见 §10.2】

- **已解决（2026-07-14 晚）**：改用 `osm0sis/PlayIntegrityFork` v17（直连 GitHub 下载，绕过 Clash 代理），其 `zygisk/` 含 `x86_64.so`，已手动覆盖安装到设备。旧 v4.7 备份于 `downloads/pif/old_v47_backup.tgz`。
- （历史）官方 chiteroman/PlayIntegrityFix v17.8 应已支持全 ABI，但本会话未成功下载（网络限制）
- 旧版 v4.7（KOWX712 inject 分支）只有 ARM 库
- **解决路径**：
  - 用 ghproxy.net / ghfast.top / gitcode.com 镜像下载 v17.8
  - 或本地基于 chiteroman 源码编译 x86_64 zygisk 库
  - 或切换到 PlayIntegrityNEXT (shmzhang) 等其他支持 x86_64 的分支

### 5.4 X 12.7.1 启动到登录页之间的中间流程

- JNA 崩溃已修，但 Signals SDK（`so.prelude.android.sdk.signals`）在 UI 渲染时懒加载
- 验证不充分：当前只看到 X 启动到 XLiteActivity resumed，未确认首页能完整渲染（Compose UI）
- **风险**：若 Signals SDK 仍有问题，滑动/点击可能再次崩

### 5.5 设备注册问题（关联）

- 根据前序文档 25/26，GMS 注册可能仍是问题源
- 本次未检查 Google Play Services 是否已通过 device registration
- **可能需要**：先跑 get_gsf_id.py 获取 GSF ID，再注册到设备白名单

## 六、关键文件清单

| 路径 | 用途 |
| ------ | ------ |
| `docs/redroid-debug/29-Redroid X登录与闪退问题全过程总结.md` | 本文档 |
| `device_spoof/module.prop` | Magisk 模块描述 |
| `device_spoof/system.prop` | 静态属性配置 |
| `device_spoof/post-fs-data.sh` | init 早期 resetprop |
| `device_spoof/service.sh` | 启动后二次应用 |
| `apply_spoof.sh` | 一次性全属性伪装脚本 |
| `fix_remaining.sh` | 子分区属性补全脚本 |
| `fix_all_props.sh` | 全部 fingerprint 强制修正 |
| `check_x_crash.sh` | X 崩溃诊断脚本 |
| `check_x_libs.sh` / `check_x_libs2.sh` | X native 库检查脚本 |
| `find_jnidispatch.sh` | JNA lib 查找脚本 |
| `inject_jna.sh` | JNA lib 注入 + 验证脚本 |
| `jna-5.13.0.zip` | JNA 5.13.0 离线 jar 包（解压后取 linux-x86-64/libjnidispatch.so） |
| `jna_extract/com/sun/jna/linux-x86-64/libjnidispatch.so` | x86_64 JNA native lib（134KB） |
| `/data/app/~~QC24qdJK2eXxyVCQ7ZKdCA==/com.twitter.android-.../lib/x86_64/libjnidispatch.so` | 已注入到 X 的 nativeLibDir |

## 七、用户操作清单

1. **当前**：在 redroid 设备 192.168.192.159:5555 上手动点击 X 测试登录
2. **如果登录成功**：本任务完成，记录到文档 25/26 的修复链路
3. **如果仍报 "Please use official X apps"**：
   - 选项 A：获取 PIF v17.8 x86_64 版并替换 v4.7
   - 选项 B：注册 GSF ID 到白名单
   - 选项 C：换用 LSPosed + PlayIntegrityNEXT 模块
4. **如果 X 启动到首页后再次崩**：
   - 检查 logcat 是否有新的 native lib 缺失
   - 同样思路从 maven 下载对应 .so 注入

## 八、验证检查点

```text

[ ] 重启后设备 ro.product.model = Pixel 7（开机持久，前稿 [x] 实为 live 伪装非持久）
[ ] 重启后设备 ro.build.fingerprint = google/panther/panther:13/TQ3A.230901.001/...（开机持久）
[ ] 重启后设备 ro.debuggable = 0
[ ] 重启后设备 ro.tags = release-keys
[ ] /data/adb/.disable_magisk 已删除（Magisk 模块+Zygisk 生效，见 §10.2）
[ ] /data/adb/zygisk 存在（Zygisk 激活）
[ ] GMS 进程 maps 含 zygisk 注入（x86_64.so 已注入 GMS，见 §10.3）
[x] X 启动不立即崩溃（JNA 已注入，见 §4.3）
[x] X 进程未出现 AndroidRuntime FATAL
[x] X 进程未出现 UnsatisfiedLinkError
[ ] X 登录页能正常打开（UI 渲染未崩）
[ ] X 登录成功（Play Integrity 通过，deviceIntegrity=MEETS）
[ ] X 实际进入 timeline

```

## 十、本轮根治进展与状态（2026-07-14 晚）

> 本节由后续 agent 续诊补充，纠正前稿两处判断：① PIF 下载失败不是"国内网络"问题，而是走了 Clash 代理 7897 被墙；② 真正让 PIF/device_spoof 全程无效的不是单纯"zygisk 层未注入"，而是 **`/data/adb/.disable_magisk` 存在导致 Magisk 整体处于禁用态**（模块不加载 + Zygisk 不激活）。

### 10.1 当前问题（根因最终定位）

X 登录报 **"Please use official X apps to proceed"** = Play Integrity 的 `DEVICE_INTEGRITY = NONE`。由两个**叠加**因素导致：

1. **PIF 旧版 v4.7 缺 x86_64 zygisk 库**
   - GMS 在本 redroid 上是 `primaryCpuAbi=x86_64`，Play Integrity 的 verdict 在 GMS 进程内计算。
   - PIF 必须通过 **zygisk 把 `zygisk/x86_64.so` 注入 GMS 进程**才能 hook 并伪造 verdict。
   - 旧 PIF v4.7 的 `zygisk/` 只有 `arm64-v8a.so` + `armeabi-v7a.so`，**无 x86_64** → 永远注入不了 GMS → verdict 不过。
   - 这是 x86_64 容器特有的 ABI 缺口，与 app 签名/来源无关（arm64 重装已解决闪退）。

2. **`/data/adb/.disable_magisk` 让 Magisk 整体失效（关键叠加因素）**
   - 该文件（0 字节）存在时，Magisk 进入"禁用态"：**模块 post-fs-data 不执行 + Zygisk 不激活**。
   - 实测：设备开机后 `ro.build.fingerprint` 仍是 `google/redroid_x86_64/...:userdebug/test-keys`、`ro.build.tags=test-keys`、`ro.debuggable=1` —— 说明 `device_spoof` 与 PIF 的 `post-fs-data.sh` **根本没跑过**。
   - 但 `magisk.db` 里 `zygisk=1`（用户其实开着 Zygisk 设置），只是被 `.disable_magisk` 压制。
   - 现场验证：手动 `sh /data/adb/modules/device_spoof/post-fs-data.sh` → 指纹立刻变 Pixel 7、`release-keys`、`debuggable=0`，证明脚本本身没问题，纯粹是开机没被执行。

> 结论：前稿把"登录失败"只归因为"缺 x86_64 zygisk 库"不完整；**即便补了 x86_64 库，只要 `.disable_magisk` 还在，模块和 Zygisk 都不会生效**，X 照样失败。两者必须同时解决。

### 10.2 解决方案（已全部落地到设备 /data/adb，重启即生效）

1. **拿到含 x86_64 的 PIF**
   - 网络打通：Clash 代理 `7897` 会拦截 GitHub（之前下到的 `pif_try.zip` 实为 CloudWAF "访问被拦截"页）；**直连 `github.com` 返回 200**。
   - 原 `chiteroman/PlayIntegrityFix`、`shmzhang/PlayIntegrityNEXT` 仓库已 404；改用 fork **`osm0sis/PlayIntegrityFork`**。
   - 下载 `PlayIntegrityFork-v17.zip`（285KB，直连）：其 `zygisk/` 含全部 4 ABI，其中 **`zygisk/x86_64.so`（171KB）** 齐全。
   - 下载方式：`curl -sL -A "<UA>" 直连`（不走代理）。本地留存 `downloads/pif/PlayIntegrityFork-v17.zip`。

2. **替换 PIF 模块**
   - `magisk --install-module` 对同一 `id=playintegrityfix` 模块**不能干净覆盖**（只更新 module.prop，zygisk 仍是旧 v4.7 文件）。
   - 改为手动覆盖：`su -c 'rm -rf /data/adb/modules/playintegrityfix && cp -rf <解压目录>/. /data/adb/modules/playintegrityfix/ && chmod -R 755 ...'`。
   - 旧 v4.7 已 `tar` 备份到 `downloads/pif/old_v47_backup.tgz`。

3. **写 Pixel 7 配置 `custom.pif.prop`**
   - 内容：`FINGERPRINT=google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys`，`spoofBuild/spoofProps/spoofProvider=1` 等，与 `device_spoof` 指纹完全一致。
   - 推到 `/data/adb/modules/playintegrityfix/custom.pif.prop`（本地 `downloads/pif/custom.pif.prop`）。

4. **解除 Magisk 禁用态 + 激活 Zygisk（根治叠加因素）**
   - `su -c 'rm -f /data/adb/.disable_magisk'` → 模块 post-fs-data 将正常执行。
   - `su -c 'touch /data/adb/zygisk'` → 确保 Zygisk 激活（db 里 `zygisk=1` 但此前被 `.disable_magisk` 压制）。
   - 二者均**幂等、可逆**（要关 Magisk 再把 `.disable_magisk` 放回去即可）。

5. **重启**
   - 已 `adb reboot`。PIF v17 的 `post-fs-data.sh` 还会把 GMS/Play 移出 Magisk DenyList（保证 zygisk 能注入 GMS），并强制 `ro.debuggable=0 / ro.build.tags=release-keys`。

> 改动全部落在容器 `/data/adb`（持久层），容器重启后依然有效，不需重做。

### 10.3 未完成 / 待验证

- **[阻塞] 设备 adbd 在 `adb reboot` 后掉线**：本 redroid 的已知怪癖——`adb reboot` 重启 Android 后 `adbd` 常常不自动回到 5555（连接被拒 10061），需**重启容器**（不是 adb reboot）才能恢复。本轮 `adb reboot` 后设备再次掉线，需用户再重启一次 redroid 容器。
- **待验证清单（容器重启、设备回来后，由 agent 远程执行）**：
  1. `getprop ro.build.fingerprint` → 应为 `google/panther/panther:13/TQ3A.230901.001/10750268:user/release-keys`（证明 device_spoof 模块已开机执行）。
  2. `/data/adb/zygisk` 存在（Zygisk 激活）。
  3. GMS 进程 maps 含 `zygisk` 注入（证明 x86_64.so 已注入 GMS）。
  4. 启动 X，`uiautomator dump` 抓屏确认**不再**出现 "use official X app" 报错文案；或直接用账号密码登录验证。
  5. （可选）装 Play Integrity Checker 旁证 `deviceIntegrity=MEETS_DEVICE_INTEGRITY`。
- **若仍失败**：依次排查 ① Zygisk 是否真注入 GMS（看 maps / logcat 里 PIF 日志）；② `custom.pif.prop` 是否被正确读取；③ X 是否走了 Google 一键登录（建议改用账号密码登录，见 §5.1）。

### 10.4 对前稿的纠正

| 前稿说法 | 实际情况 |
| --- | --- |
| PIF 新版"因国内网络 GitHub 直连失败" | Clash 代理 7897 拦截 GitHub；**直连 github.com 正常（200）**，已用 osm0sis fork 直连下到 v17 |
| 根因仅"缺 x86_64 zygisk 库" | 叠加 **`.disable_magisk` 让 Magisk 整体禁用**（模块不加载+Zygisk 不激活），两者必须同时解 |
| "Zygisk 注入检查：GMS maps 无注入" | 那是 `.disable_magisk` 导致 Zygisk 没激活的表象，非 PIF 库本身问题 |
| §5.3 "PIF x86_64 库缺失，待镜像/编译" | **已解决**：osm0sis/PlayIntegrityFork v17 含 x86_64，已落地 |

---

## 十一、完整排查实录与最终结论（2026-07-14 晚，续诊后半程）

> 本节记录从"PIF 已安装但 X 仍失败"到最终结论的完整过程。涵盖：三重叠加根因的最终定位、`resetprop` vs `system.prop` 的 bootloop 机制差异、三种 Zygisk 注入方案的逐一尝试与失败、以及最终务实方案的选择。

### 11.1 三重叠加根因的最终定位

前稿 §10.1 已定位到 PIF 缺 x86_64 库 + `.disable_magisk`。但在用户重启容器后 X **仍然失败**，续查发现还有更深的叠加因素：

**因素 3：`device_spoof/disable` + `playintegrityfix/disable` 模块级禁用**

两个模块目录内各有一个 `disable` 文件（0 字节），在 Magisk 中表示模块被跳过。打开后发现设备开机后指纹仍是 redroid test-keys —— device_spoof 和 PIF 的 post-fs-data 根本没被执行。

**因素 4：`magisk.db` 中 `anti_bootloop=1` 导致 disable 文件反复复活**

删掉 disable 文件 → 重启容器 → disable 文件**又回来了**！根因：Magisk 的 `anti_bootloop=1` 在容器 `docker restart`（SIGTERM 关闭）后检测到"开机失败"，自动重建 disable 文件来保护。

修复：`sqlite3 /data/adb/magisk.db "UPDATE settings SET value=0 WHERE key='anti_bootloop';"`

**因素 5：`/data/adb/zygisk` 被我 `touch` 成了文件而非目录**

Magisk 需要它是一个**目录**来挂载模块 zygisk libs。文件阻止了 Magisk 创建目录 → Zygisk 无法激活。

修复：`rm -f /data/adb/zygisk`（删除错误标记，让 Magisk 开机自建）。

**因素 6：device_spoof 的 `post-fs-data.sh` 包含 bootloop 杀手行**

在 test-keys 构建的 redroid 上，`post-fs-data` 阶段通过 `resetprop -n ro.debuggable 0` 和 `ro.secure 1` 会导致 adbd 授权异常 → bootloop。

修复：创建安全版 device_spoof，只设产品身份和指纹，不碰 debuggable/tags/secure。

**因素 7：`system.prop` vs `resetprop` 的机制差异（关键发现）**

同样的属性（`ro.debuggable=0`），通过 Magisk 的 `system.prop`（静态属性方式）设置**设备能正常启动**，但通过 `post-fs-data.sh` 中的 `resetprop`（运行时代码方式）设置则**bootloop**。这是本 session 最重要的发现——属性设置的**时机**决定了安全性。

### 11.2 网络困境全解

| 问题 | 前稿判断 | 实际 |
| ------ | ---------- | ------ |
| GitHub 无法下载 PIF | "国内网络" | Clash 代理 `7897` 拦截 GitHub（pif_try.zip 实为 CloudWAF "访问被拦截"页）；**直连 github.com 返回 200** |
| chiteroman PIF 仓库 404 | 镜像问题 | 原仓库已被删除/归档，shmzhang 也 404；改用 **osm0sis/PlayIntegrityFork** |
| API 获取 release 信息 | 需 ghproxy | 直接用 HTML `expanded_assets` 页面抓取 zip 链接 |
| APK 下载（X 10.84.0） | 多个源 | APKCombo/APKPure/APKMirror/uptodown 全部 403 或 404；需用户手动下载 |

### 11.3 容器环境实录

- **NAS**：`yanNas`（fnOS），Docker Compose 管理
- **容器名**：`redroid13-stable`
- **镜像**：`erstt/redroid:13.0.0_ndk_magisk_litegapps_ChromeOS`
- **/data**：持久卷 `/vol5/1000/redroid-data-a13-clean:/data`（bind mount，容器重建不丢）
- **docker exec**：可用（`docker exec redroid13-stable sh -c '...'`），此途径用于 bootloop 恢复
- **Magisk**：Magisk Delta v25210（`fdac22ba-delta`），带 `su/resetprop/magiskhide`
- **adb reboot 怪癖**：`adb reboot` 后 adbd 不回 5555（连接拒 10061），必须 `docker restart` 恢复

### 11.4 Zygisk 注入方案逐一测试（全部失败）

#### 11.4.1 Magisk 内置 Zygisk

| 项目 | 状态 |
| ------ | ------ |
| `magisk.db` 中 `zygisk=1` | ✅ |
| `/sbin/.magisk/zygisk/libzygisk.so.64` 存在 | ✅ 310KB x86_64 ELF |
| `/data/adb/zygisk` 标记 | 试过文件→目录→删除，均无效 |
| zygote64 maps 含 zygisk | ❌ 始终为空 |
| GMS maps 含 zygisk | ❌ 始终为空 |
| **根因** | redroid 是容器，无传统 boot image → Magisk 无法通过 ramdisk patch 将 libzygisk 注入 zygote |

#### 11.4.2 ReZygisk（独立 Zygisk 实现，PerformanC/ReZygisk v1.0.0）

| 步骤 | 结果 |
| ------ | ------ |
| 下载 `ReZygisk-v1.0.0-release.zip` | ✅ 506KB，含 `lib/x86_64/libzygisk.so`(82KB) |
| Magisk 安装 | ❌ 要求 Magisk v26402+（v25210 太旧） |
| 手动安装（绕过版本检查） | ✅ 复制到 `/data/adb/modules/rezygisk/` |
| `zygisk-ptrace64 monitor` 进程启动 | ✅ PID 运行中 |
| `/data/adb/rezygisk/init_monitor` socket | ✅ 存在 |
| `ptrace_scope=1` → 设为 `0` | ✅ 允许 ptrace attach |
| strace 验证可 ptrace zygote | ✅ `strace -p <zygote>` 成功 |
| zygote64 maps 含 zygisk | ❌ 始终为空 |
| monitor 的 ptrace 调用（strace 全程监控） | **0 次** —— monitor 根本没做任何 ptrace 操作 |
| **根因** | monitor 创建 socket 后进入 `epoll_wait` 等待连接，但始终**无人连接** socket → 注入流程从未触发。怀疑 ReZygisk v1.0.0 的 Magisk 通信机制在 Delta v25210 上不兼容（`zygiskd64 root` 报告 "No root implementation found"）。 |

#### 11.4.3 Riru（app_process 替换方案）

| 步骤 | 结果 |
| ------ | ------ |
| 下载 Riru core v26.1.7 | ✅ 170KB，含 `lib/x86_64/libriru.so`(58KB) |
| 下载 Displax safetynet-fix v2.4.0-MOD_1.3 Riru 版 | ✅ 26KB，含 `lib/x86_64/libsafetynetfix.so`(10KB) |
| Magisk 安装 Riru core | ✅ |
| Magisk 安装 safetynet-fix（Magisk 未完整提取 Riru 模块） | 手动补装文件 |
| `system.prop` 中 `ro.debuggable=0` 生效 | ✅ 设备正常启动！**关键发现：system.prop 方式安全** |
| `/data/adb/riru` 存在 | ✅ |
| app_process 替换 | ❌ `/data/adb/modules/riru-core/system/bin/` 目录不存在，app_process 未被替换 |
| zygote64 maps 含 riru | ❌ |
| **根因** | Riru core 的 `system/` overlay 目录未被 Magisk Delta 正确部署 → app_process 没有替换 → libriru.so 从未加载 |

### 11.5 key-value 总结

| 发现 | 重要性 |
| ------ | -------- |
| `resetprop ro.debuggable=0` 在 post-fs-data 阶段导致 bootloop | 🔴 致命 |
| `system.prop` 设 `ro.debuggable=0` **安全** | 🟢 可用 |
| Magisk 内置 Zygisk 在 redroid 上**根本不可能工作** | 🔴 |
| ReZygisk ptrace 注入在 redroid 上**不工作** | 🔴 |
| Riru app_process 替换在 Magisk Delta 上**不工作** | 🔴 |
| Clash 代理 7897 拦截 GitHub，直连正常 | 🟡 网络知识 |
| `docker restart` 触发 anti_bootloop 误判 | 🟡 |
| `/data` bind mount 持久 → `docker compose down/up` 安全 | 🟢 |
| `docker exec` 是 bootloop 恢复通道 | 🟢 |

### 11.6 当前设备最终状态

```text

模块状态：
  device_spoof      → 禁用（safe 版已写，bootloop 风险）
  playintegrityfix  → 禁用（v17, safe 版 post-fs-data, custom.pif.prop Pixel7, x86_64.so 在）
  rezygisk          → 禁用（v1.0.0, 手动安装, bin/zygiskd64 + lib64/libzygisk.so 在）
  riru-core         → 启用（v26.1.7, app_process 替换未生效）
  safetynet-fix     → 启用（Riru 版, 未加载）

系统属性（当前开机生效，来自 safetynet-fix 的 system.prop）：
  ro.debuggable = 0
  ro.build.tags = release-keys
  ro.secure = 1
  ro.build.type = user
  ro.build.fingerprint = google/redroid_x86_64/...:userdebug/test-keys（未改变）

```

### 11.7 未完成与最终方案推荐

- **[未解决] Play Integrity deviceIntegrity 无法通过**：三种 Zygisk 注入方案（Magisk 内置/ReZygisk/Riru）在 redroid 容器上全部失败。无法将 PIF/safetynet-fix 注入 GMS 来伪造 verdict。
- **[进行中] X 10.84.0 降级**：最后一个不要求 Play Integrity 的 X 版本。需要用户手动下载 APK（所有在线源被墙/404）。
- **[备选] 浏览器 x.com**：零配置，立即可用。
- **[备选] 更换 redroid 镜像**：找已验证 Zygisk 可用的 redroid 构建（如带 KernelSU 的版本）。
- **[已解决] ro.debuggable=0 安全生效**：通过 system.prop 方式，设备正常启动，无 bootloop。
- **[技术债务] 容器恢复流程已建立**：`docker exec redroid13-stable sh -c 'touch .../disable'` + `docker restart` 可快速恢复。

## 九、参考

- [27-Redroid抖音绿线问题深度调研与解决方案.md](27-Redroid抖音绿线问题深度调研与解决方案.md)
- [26-Redroid应用闪退与视频绿屏问题.md](26-Redroid应用闪退与视频绿屏问题.md)
- [25-Redroid谷歌设备注册与GApps集成.md](25-Redroid谷歌设备注册与GApps集成.md)
- chiteroman/PlayIntegrityFix: <https://github.com/chiteroman/PlayIntegrityFix>
- JNA 5.13.0: <https://github.com/java-native-access/jna>
- Pixel 7 (panther) Android 13 TQ3A.230901.001 真实指纹模板
