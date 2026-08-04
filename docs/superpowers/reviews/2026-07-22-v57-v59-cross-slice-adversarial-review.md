# 跨切片四维对抗审查报告（2026-07-22 V57/V58/V59）

**修订历史:**

- V1 (2026-07-22): 初始版本。外环 1+2+3 V57/V58/V59 三切片四维对抗审查汇总（代码 / 文档 / UI / PRD），对应 PROJECT-PROGRESS V60。主项目管理 agent（GLM-5.2）独审；4 个 search subagent 并行执行四维审查。

---

## 审查范围

| 维度 | 范围 | 主审 |
| --- | --- | --- |
| 代码 | 时间线硬门禁保持、R0-7 安全复审范围完整性、LOW-CLEANUP-1 改动正确性、HUD 字段化、ABI 分流 | search subagent |
| 文档 | PROJECT-PROGRESS.md HEAD/基线/版本号/证据章节与代码一致性 | search subagent |
| UI | `docs/design/ui-prototype-v3.html` 与 Android Layout/Fragment 屏级对齐；V3.5 浅暖蓝 Token 一致性 | search subagent |
| PRD | `docs/design/06-产品需求规格PRD.md` 与 V2 实现状态跑偏判定；V2 完整交付 Closed 条件 | search subagent |

主审：项目管理 agent（GLM-5.2）。审查日期：2026-07-22。基线 HEAD（审查前）=`85d5eab`（V59 R0-7 Closed 文档 commit），实际工作区已前进至 `83406ee`（V58/V59 文档 commit 已入库但顶层 HEAD 字段未同步）。

---

## 审核结论

**通过（0 新增 Critical / 0 新增 High；1 Medium 已处置 + 4 Low 不阻断）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| High | **0** |
| Medium | **1**（既有审查文档残留明文凭证，已 scrub） |
| Low / Cosmetic | **4**（孤儿布局、UI Indigo 残留、空文件、入口守卫未清理） |
| 开放债 | V2 完整交付仍不可标 Closed（5 项阻断保持） |

**不得**标「V2 完整交付 Closed」或 Task E 全契约 4.1–4.4 Closed。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 基线 HEAD（审查前） | `85d5eab`（V59 R0-7 Closed；父 `241c5c3`） |
| 实际 HEAD | `83406ee`（V59 文档 commit；父 `d7d3212`；祖父 `85d5eab`） |
| 工作区 | 干净（仅未跟踪 `.codegraph/`，禁止提交） |
| 三切片 commit | V57 LOW-CLEANUP-1 `9da0be1`；V58 R0-7 文件侧 `f48d1b8`；V59 R0-7 Closed `85d5eab` |
| 既有切片审查 | V57 `2026-07-22-low-cleanup-1-adversarial-review.md` PASS-WARN；V58 `2026-07-22-r0-7-adversarial-review.md` PASS-WARN；V59 安全审查 `2026-07-22-r0-7-credentials-security-review.md` V2.1 |
| 技能 | `codex-engineering-workflows` → `verification-before-completion`；`code-review-and-quality`；`security-and-hardening` |
| 基线测试 | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` → **BUILD SUCCESSFUL**（全量 UP-TO-DATE，2026-07-22 本会话） |
| 设备 | 5555 未触碰 ✓；5556 当前版本 `versionCode=8046`（V55 R0-8 装机） |

**方法：** 对照 AGENTS 红线、PROGRESS 阻断表、PRD §性能目标 + §验收原则；抽查生产可达路径；核对 UI Token 与几何常量；区分已确认事实与推测。

---

## 1. 交付面覆盖表

| # | 维度 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | 时间线硬门禁保持 | **Pass** | V57 LOW-CLEANUP-1 仅清理注释与死代码，未触及 H1–H4 硬门禁；`TouchGestures.kt:296` H3→H1 注释统一；`TimelineController.preview` 未用形参删除；`zoomByDeltaSpan` 死代码删除 |
| 2 | R0-7 安全复审完整性 | **Pass（已 scrub）** | V58 删除 `test_smb2.c`/`test_smb2_b.c`；libsmb2 `.gitignore` 追加忽略；V59 用户确认密码已更换；本审查发现 `2026-07-20-cross-slice-adversarial-review.md:22` 残留明文凭证，已 scrub 替换为 `<redacted>` |
| 3 | LOW-CLEANUP-1 改动正确性 | **Pass** | A–F 六项任务全部落地：R0-8 内环⑥补做报告、values-zh-rCN 28 key 补齐、DecodeModePanel Token 化、DecodeMode 6 项保留、HUD 字段化、TouchGestures 注释纠正 |
| 4 | HUD 字段化 | **Pass** | `DiagnosticsHudController` 5 个独立 TextView（decode/speed/dropped/cache/smb）+ noteView GONE；`view_diagnostics_hud.xml` 5 字段 + note + details 布局；`diag_speed`「速度」→「读取」对齐 R0-8 §11.3 |
| 5 | ABI 分流 | **Pass** | `DecodeMode.effectiveHwdec()` x86_64 → `vaapi-copy,vaapi,mediacodec,mediacodec-copy`；arm64 → `mediacodec,mediacodec-copy`；非 AUTO → 自身 hwdec；3 个 Robolectric 测试覆盖 |
| 6 | libsmb2 仓未触碰 | **Pass** | V57 未触碰 ✓；V58 用户授权后仅删除两含密文件 + .gitignore 追加 |
| 7 | 5555 未被改动 | **Pass** | 三切片均未对 5555 发任何命令 |

---

## 2. 文档与进度一致性

| 检查 | 结果 | 动作 |
| --- | --- | --- |
| PROGRESS「当前基线」表 HEAD 字段 `85d5eab` 落后实际 `83406ee` 2 个 commit | **漂移**（V52/V54/V55/V59 漂移类型再现，记为流程债） | 本轮 V60 同步：`85d5eab` → `83406ee`（父 `d7d3212`；祖父 `85d5eab`） |
| PROGRESS「当前阶段与下一切片」首行 HEAD 字段同上 | **漂移** | 同步 |
| 安全审查版本号引用 V2 vs 文件实际 V2.1 | **漂移** | 本轮 V60 修正：「证据与审计」章节 V59 R0-7 引用 `V2 → V2.1` |
| `2026-07-20-cross-slice-adversarial-review.md:22` 残留明文凭证 | **Critical 历史债**（R0-7 安全复审盲区） | 本轮 V60 scrub：明文 → `<redacted>`；状态行更新「V58 已删除两文件，R0-7 整项 Closed」 |
| 是否宣称 V2 完整 Closed | **诚实** | 未宣称；保持 Open |
| R0-7 状态 | **一致** | V59 Closed（用户确认密码已更换） |

---

## 3. UI Token / 几何对齐

| 项 | 事实 | 分级 |
| --- | --- | --- |
| 主题 V3.5 浅暖蓝 | `ui_acc=#185FA5`、`ui_acc2=#85B7EB`，三套隔离主题保持 | Pass |
| `DecodeModePanel` Token 化 | V57 已改 `R.color.player_decode_selected/unselected/ui_bar_on_dark`，去除 `0xFF3949AB` | Pass |
| `view_diagnostics_hud.xml` 字段化 | 5 TextView 独立 ID，对齐原型屏 ㉓ 诊断 HUD 分块 5 字段 | Pass |
| `AspectRotatePanel.kt:51,75` / `SpeedPanelController.kt:33` / `SubtitlePanel.kt:64` 仍存 `0xFF3949AB` Indigo 硬编码 | 与 V3.5 蓝冲突 | Low（V57 范围外，建议下一切片清理） |
| `view_timeline_detail.xml` 孤儿残留 | V50 起即标记为孤儿（无 inflate 引用，168dp 硬编码） | Low（建议下一切片删除） |
| 空文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md` | V56 审查文件 0 字节（IDE Command timeout），V57 已记录文档债 | Low（建议下一切片重填或删除） |

---

## 4. PRD 跑偏判定

| 项 | 结果 | 事实 |
| --- | --- | --- |
| PRD §性能目标 100GB 30min | **未跑偏** | V54 实测 42GB（偏差 47.5%，因媒体库无 100GB 片源）；V2-PERF-ACCEPT-2 候选补强 |
| PRD §验收原则 SMB 断线恢复 | **未跑偏** | V54 6 场景全部客户端侧模拟 PASS-WEAK；服务端侧模拟待 NAS 配合 |
| V2-INTERACT-1 5 项衍生交互 | **未跑偏** | V52 全部落地；V53 验证通过 |
| R0-8 VAAPI 硬解 | **未跑偏** | V55 三证据 + 30min 稳定性 PASS；HUD 三模式 fallback PASS |
| R0-7 libsmb2 凭证 | **未跑偏** | V58 文件处置 Closed；V59 用户确认密码轮换；R0-7 整项 Closed |
| A/D 弱旁证 | **保持** | 时间线 A 播放零副作用 / D 安全补图仍为弱旁证（logcat 倾向满足，缺目视/post-gesture） |

---

## 5. 分级问题清单

### Medium（已处置）

| ID | 事实 | 影响 | 处置 |
|---|---|---|---|
| M-1 | `docs/superpowers/reviews/2026-07-20-cross-slice-adversarial-review.md:22` 仍含明文 `admin123` / `QWEasd123..` / `192.168.192.159` / `172.22.0.1` | 历史审查文档继续作为凭证泄露源；R0-7 安全复审未覆盖既有审查文档 | 本轮 V60 scrub：明文 → `<redacted>`；状态行更新；修订历史追加 V2 |

### Low / Cosmetic

| ID | 事实 | 建议 |
| --- | --- | --- |
| L-1 | `view_timeline_detail.xml` 孤儿残留（无 inflate 引用，168dp 硬编码） | 下一切片删除 |
| L-2 | `AspectRotatePanel.kt:51,75` / `SpeedPanelController.kt:33` / `SubtitlePanel.kt:64` 仍存 `0xFF3949AB` Indigo 硬编码 | 下一切片 Token 化为 `@color/ui_acc` |
| L-3 | 空文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md` 在 git 中 0 字节 | 下一切片重填或 `git rm` |
| L-4 | `activityIsForeground` 入口守卫 13 处未清理（V53 L-1 沿用，保守修复） | 后续评估是否收敛 |

### 非本轮（保持）

| ID | 级别 | 说明 |
| --- | --- | --- |
| R0-8 M-1 | Medium | GPU 负载 + 稳定帧指标未采集（仅完成解码器名 + 丢帧 + 缓存 1/3） |
| V54 SMB 错误码 | Medium | browse session 路径未覆盖 |
| 100GB 媒体偏差 | Medium | 媒体库无 100GB 片源，实测 42GB |
| A/D 弱旁证 | Low | logcat 倾向满足，缺目视/post-gesture |

---

## 6. V2 完整交付判定

**仍不可标 Closed**（5 项阻断保持）：

1. **100GB 媒体偏差 47.5%**：实测 42GB，媒体库无 100GB 片源；需补采真实 100GB 媒体或用户授权降级。
2. **SMB 断线恢复 6 场景全部 PASS-WEAK**：客户端侧模拟；服务端侧模拟待 NAS 配合。
3. **错误码映射 PARTIAL**：播放 stream 路径无 CODE 前缀符合代码事实，browse session 路径未覆盖。
4. **A/D 弱旁证保持**：时间线 A 播放零副作用 / D 安全补图缺目视/post-gesture。
5. **R0-8 M-1 GPU 负载/稳定帧未采集**：仅完成解码器名 + 丢帧 + 缓存 1/3。

R0-7 整项 Closed（V59）✓；R0-8 内环⑥补做完成（V57 Task A）✓。

---

## 7. 验证

| 命令/项 | 结果 |
| --- | --- |
| `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` | **BUILD SUCCESSFUL**（全量 UP-TO-DATE） |
| 业务源码改动 | **无**（本轮纯文档/审查报告） |
| 5556 装机 | **跳过**（纯文档/审查；无代码修复路径需复测） |
| 5555 | 未触碰 |
| libsmb2 仓 | 未触碰 |

---

## 8. 下一切片建议

**主推 `DOC-SCRUB-1`**（文档与 UI 收尾，低风险快速清理）：

- L-1 删除 `view_timeline_detail.xml` 孤儿
- L-2 `AspectRotatePanel`/`SpeedPanelController`/`SubtitlePanel` Indigo → `@color/ui_acc` Token 化
- L-3 空文件 `2026-07-22-v54-v55-cross-slice-adversarial-review.md` 重填或 `git rm`
- L-4 `activityIsForeground` 入口守卫评估收敛（可选）

**备选 `V2-PERF-ACCEPT-2`**（V2 完整交付阻断项补强，需用户配合）：

- 100GB 媒体偏差补强（用户提供 100GB 片源或授权降级）
- R0-8 M-1 GPU 负载 + 稳定帧补采（5556 真机）
- SMB 断线恢复服务端侧模拟（NAS 配合）
- A/D 弱旁证目视补强（5556 真机）

**勿 push**（根仓与 libsmb2）直至用户另行要求。

---

## 9. 门禁裁定

| 门禁 | 裁定 |
| --- | --- |
| 内环⑥（本基线） | **通过**（无未修 Critical/High；M-1 已 scrub） |
| V2 完整交付 Closed | **否** |
| Task E 全契约 Closed | **否** |
| R0-7 整项 Closed | **是**（V59 用户确认密码已更换） |
| 允许文档 commit | **是**（待用户授权） |
