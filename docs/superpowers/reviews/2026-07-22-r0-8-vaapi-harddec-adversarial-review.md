# R0-8 VAAPI 硬解 — 内环⑥对抗审查报告

**修订历史:**

- V1 (2026-07-22): LOW-CLEANUP-1 切片补做；对照 `git show c3eff32` + 计划 §10.4/§11 + `build_output/r0_8_qa/` 证据。

**审查对象:** 切片 `R0-8` commit `c3eff32`  
**审查角色:** 独立只读复核（由 LOW-CLEANUP-1 开发 agent 编排；修码范围门禁见计划 V3 Task A）  
**结论:** **PASS-WARN**（0 Critical / 0 未修复 High；1 Medium 记入已知偏差，不升本切片 Must-Fix）

---

## 1. 审查范围

| 项 | 路径/命令 |
| --- | --- |
| Diff | `git show c3eff32`（32 files, +1209/−44） |
| 计划 | `docs/superpowers/plans/2026-07-22-r0-8-vaapi-harddec.md` V5 §10.4 / §11 |
| 证据真源 | `build_output/r0_8_qa/`（three_evidence / hud_fallback / stability_30min） |
| 脚本（非证据） | `build_assets/r0_8_qa/` |
| 进度 | `docs/PROJECT-PROGRESS.md` V55/V56 |

---

## 2. §11 验收准则逐项

| # | 准则 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | `libmpv.so` 含 vaapi 符号 | PASS（V55 已记；本轮未重跑 nm） | V55 修订 + APK 内 so 打包 |
| 2 | APK 内打包 VAAPI `.so` | PASS | `build_output/r0_8_qa/*.apk`；V55 记录 6 so |
| 3 | DecodeMode 枚举 6 项 | PASS | `DecodeMode.kt` + `DecodeModeTest` `entries.size==6` |
| 4 | `MPVView.HWDECS` 含 vaapi-copy,vaapi | PASS | c3eff32 diff `MPVView.kt` |
| 5 | HUD fallback 覆盖 VAAPI/VAAPI_COPY/MEDIACODEC_COPY | PASS | `DiagnosticsHudControllerFallbackTest` + 真机 HUD 三模式截图 |
| 6 | strings/arrays（values + zh-rCN）含 vaapi 键 | PASS | c3eff32 已加；LOW-CLEANUP-1 另做 label 软对齐 |
| 7 | 5556 三证据 | PASS（证据3 为 GPU 频率/CPU 对比路径，见 V55） | `three_evidence/evidence1_logcat_*.txt`：`Using hardware decoding (vaapi-copy)` + `Initialized VAAPI: version 1.22`；截图 `evidence2_screen*.png` |
| 8 | 30min 稳定性回归 | PASS | `stability_30min/summary.txt`：Critical error files=0；mem 371→396MB（+6.6%） |
| 9 | 单测通过 | PASS | V55 + 本审查时点基线绿 |
| 10 | PROJECT-PROGRESS → V55 | PASS | 已入库 |
| 11 | 对抗审查报告 PASS | **本文件补齐** | 原缺失 → LOW-CLEANUP-1 补做 |
| 12 | commit 中文、未 push | PASS | `c3eff32` 中文 message；分支未要求 push |

---

## 3. 五纬度审查

### 3.1 需求

R0-8 目标（x86_64 Redroid 启用 VAAPI-copy、AUTO ABI 分流、`effectiveHwdec()` 统一、HUD fallback）与 diff/证据一致。V54 硬解 FAIL Critical Blocker 已解除。

### 3.2 模块

- Layer1：`mpv.sh`/`ffmpeg.sh`/`patch_*.py`/`Android.mk`/`mpv-android.sh` 与计划 V4/V5 Must-Fix 对齐。
- Layer2：`DecodeMode.effectiveHwdec()`、`DecodeModePanel.applyMode`、`MPVView` 共用 ABI 检测；V5 Critical Bug（切回 AUTO 丢 VAAPI 链）已修，真机 `05_auto_after_switch_logcat.txt` 可见 `hwdec="vaapi-copy,vaapi,mediacodec,mediacodec-copy"`。

### 3.3 交叉

- `shouldShowFallback` 对 VAAPI / VAAPI_COPY / MEDIACODEC_COPY 语义分离，与枚举 6 项一致。
- 未触碰 `github/libsmb2/`（R0-7）。
- 5555 未被安装/改配置（V55 记录）。

### 3.4 回归

- 30min：无崩溃/ANR 类 Critical 文件；HUD 保持 vaapi-copy。
- HUD 三模式：VAAPI_COPY / SOFTWARE / AUTO 截图+logcat 齐。

### 3.5 文档

- 计划 V5、PROGRESS V55 已同步。
- **原缺口**：内环⑥报告未生成（§11.11）— 本文件关闭该流程债。
- 旁注：`docs/superpowers/reviews/2026-07-22-v54-v55-cross-slice-adversarial-review.md` 在 git 中为 0 字节空文件（V56 文档债，非 R0-8 本身）。

---

## 4. 问题分级

| ID | 级别 | 说明 | 处置 |
| --- | --- | --- | --- |
| M-1 | Medium | 三证据中 GPU 负载 / 稳定帧指标采集不完整（V56 已记）；证据3 以 GPU 频率 + CPU 对比闭环 | **不**升 LOW-CLEANUP-1 代码 Must-Fix；记入已知偏差 |
| — | Critical | 无 | — |
| — | High | 无 | — |

---

## 5. 修码范围门禁确认

按 LOW-CLEANUP-1 计划 V3：发现需改 native / `effectiveHwdec` / ABI / prefs 回退链的新 C/H 须另开切片。本审查**未发现**此类新 C/H。

---

## 6. 结论

**PASS-WARN**：R0-8 功能与真机证据足以支撑切片完成声明；流程债（内环⑥报告缺失）由本文件关闭。V2 完整交付仍不可 Closed（100GB 偏差、SMB 断线弱旁证、A/D 弱旁证等保持）。
