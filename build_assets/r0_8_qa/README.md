# R0-8 内环⑦ 真机验收操作手册

**修订历史:**
- V1 (2026-07-22): 初建。配套 R0-8 VAAPI 硬解切片真机验收。

## 0. 前置条件

- 5556 Redroid 容器已启动（`adb connect 192.168.192.159:5556` 成功）
- 5556 设备 ABI 为 x86_64（脚本会自动校验）
- 测试媒体已就位：
  - 4K HEVC HDR10 REMUX（≥40GB）- 用于三证据采集
  - 100GB 30min 稳定性测试片段 - 用于 30min 回归
- fnOS SMB 服务可用，5556 已配置 SMB 凭证

## 1. APK 安装（`install_apk.sh`）

```powershell
wsl -d Ubuntu bash /mnt/e/Qin/ai/redroid_player/build_assets/r0_8_qa/install_apk.sh
```

脚本会：
1. 连接 5556 设备
2. 校验 ABI = x86_64
3. 安装 `build_output/r0_8_qa/app-default-universal-debug.apk`
4. 启动 HomeActivity
5. 抓取启动日志

## 2. 三证据采集（`capture_evidence.sh`）

**前置**: 手动启动 4K HEVC HDR10 REMUX 媒体播放，等待画面稳定（约 10 秒）。

```powershell
wsl -d Ubuntu bash /mnt/e/Qin/ai/redroid_player/build_assets/r0_8_qa/capture_evidence.sh
```

采集内容：
| 证据 | 要求 | 判定方式 |
| --- | --- | --- |
| 证据1 logcat | `Using hardware decoding (vaapi-copy)` 或 `Trying hardware decoding via hevc-vaapi-copy` | 脚本自动判定 PASS/FAIL |
| 证据2 截图 | 正常画面（无花屏/绿屏/黑屏） | 人工目视 |
| 证据3 GPU 频率 | ≥700MHz（播放时） | 脚本自动判定 PASS/WARN |

输出目录：`build_output/r0_8_qa/three_evidence/`

## 3. HUD fallback 三模式验证（`verify_hud_fallback.sh`）

**前置**: 启动任意视频播放。

```powershell
wsl -d Ubuntu bash /mnt/e/Qin/ai/redroid_player/build_assets/r0_8_qa/verify_hud_fallback.sh
```

验证三种模式：
| 模式 | 期望 HUD 显示 | 期望 fallback 文案 |
| --- | --- | --- |
| VAAPI_COPY | `vaapi-copy` | 无 |
| SOFTWARE | `no` | 无 |
| AUTO（x86_64） | `vaapi-copy` | 无 |

**注意**: 脚本通过 `am broadcast` 切换解码模式，如果应用未实现该广播接收器，需手动在「设置 → 解码模式」中切换后运行截图采集部分。

输出目录：`build_output/r0_8_qa/hud_fallback/`

## 4. 100GB 30min 稳定性回归（`monitor_30min_r0_8.ps1`）

**前置**: 手动启动 100GB 30min 测试片段播放，立即运行监控脚本。

```powershell
powershell -ExecutionPolicy Bypass -File "e:\Qin\ai\redroid_player\build_assets\r0_8_qa\monitor_30min_r0_8.ps1"
```

脚本每 5min 采集：
- HUD 截图
- logcat 段（mpv/smb/vaapi 相关，最后 500 行）
- meminfo（内存泄漏趋势）
- GPU 频率
- CPU 占用（top）
- 进程状态
- Critical 错误检查（failed to start / eof-reached / SIGSEGV / ANR）

总耗时约 30 分钟。结束后输出 `summary.txt`，需人工核对：
1. 无 EOF 提前
2. 无 `failed to start` 解码错误
3. CPU 占用较软解下降 ≥40%
4. meminfo TOTAL 30min 内增长 <10%
5. HUD 始终显示 `vaapi-copy`（无 fallback）

输出目录：`build_output/r0_8_qa/stability_30min/`

## 5. 验收判定

| 项 | PASS 条件 | 状态 |
| --- | --- | --- |
| 证据1 logcat VAAPI | 自动 PASS | 待测 |
| 证据2 稳定帧 | 人工目视无花屏 | 待测 |
| 证据3 GPU 频率 | ≥700MHz | 待测 |
| HUD VAAPI_COPY | 显示 vaapi-copy 无 fallback | 待测 |
| HUD SOFTWARE | 显示 no 无 fallback | 待测 |
| HUD AUTO | 显示 vaapi-copy 无 fallback | 待测 |
| 30min 无 EOF | 无 eof-received 提前 | 待测 |
| 30min 无解码错误 | 无 failed to start | 待测 |
| 30min CPU 下降 ≥40% | 较软解基线 | 待测 |
| 30min 内存增长 <10% | meminfo TOTAL | 待测 |

全部 PASS 后方可进入内环⑧ commit。
