# 时间线交付基线对抗审查（E 内环⑥ / 外环 1）

**修订历史:**

- V1 (2026-07-20): 主项目管理 Agent 对已入库基线 `b5d2b9c` 做代码/文档/UI 对抗审查；主工作流 `code-review-bugfix`，叠加 `code-review-and-quality` / `verification-before-completion`。本轮仅文档与进度同步，**未改业务源码**、**未 push**；5556 装机因纯文档跳过（见 §6）。
- V2 (2026-07-20): V50 跨切片审查发现 §4 「黑底紫主题仍未获视觉验收」为事实错误。R0-5-B 已于 2026-07-19 落地 V3.5 浅暖蓝（`ui_acc=#185FA5`、`ui_acc2=#85B7EB`，三套隔离主题 `AppTheme` / `AppTheme.Browser` / `AppTheme.Preference`），「黑底紫色」描述自 V18 起即过期。本条修正为「V3.5 浅暖蓝已落地」。其他结论不变。

---

## 审核结论

**通过（0 Critical / 0 High；附开放债与文档漂移修复）。**

| 分级 | 数量 |
| --- | --- |
| Critical | **0** |
| High | **0** |
| Medium | **2**（文档漂移；播放中空槽观感债） |
| Low / Cosmetic | **3** |
| 开放债（非本轮改码） | PLAY-A 历史停播 UX 已由选项 A（PLAY-ZERO）代码关闭；B/C 方案未选；A/D 弱旁证；R0-7 禁触 |

**不得**标「时间线完整交付 Closed」或 Task E 全契约 4.1–4.4 Closed（A/D 仍弱旁证；B/C 为用户目视关、logcat 可选）。

---

## 审查范围与方法

| 项 | 事实 |
| --- | --- |
| 基线 HEAD | `b5d2b9c`（父链含 `d7a82a1` Task A→D + `2be5cc9` 迷你条/历史 PLAY-A） |
| 工作区 | 干净（仅未跟踪 `.codegraph/`，禁止提交） |
| 计划 | `docs/superpowers/plans/2026-07-20-timeline-complete-performance-recovery.md` V9 |
| 既有切片审查 | A/B/C/D 对抗审查均为通过；PM 复审 V3；E 人工 QA V3 |
| 技能 | `codex-engineering-workflows` → `code-review-bugfix`；`code-review-and-quality`；`verification-before-completion` |
| codegraph | explore：`TimelineController` Idle/SEEK-B/`canFillThumbnails`/PLAY-A stub/`FilmstripSlotGeometry`/`DisabledPreviewProvider`/`zoomBySpanVelocity`；search：`MainGrabThumbnailProvider` 仅测试残留 |
| 基线测试 | `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` → **BUILD SUCCESSFUL**（2026-07-20 本会话） |

**方法：** 对照 AGENTS 时间线红线、计划 §3.0 补图门禁、PROGRESS 阻断表；抽查生产可达路径；核对 UI dimen 与几何常量；区分已确认事实与推测。

---

## 1. 交付面覆盖表

| # | 覆盖项 | 结果 | 事实摘要 |
| --- | --- | --- | --- |
| 1 | Idle 补图 | **Pass** | `maybeScheduleIdleFill`：`!paused` 早退、禁 grab；仅暂停 + `canFillThumbnails` + `filmstripVisible` 可 grab；失败后转 SEEK-B |
| 2 | SEEK-B / 游标冻结 | **Pass** | `maybeSchedulePausedAdjacentFill` 经 `canFillThumbnails`；`frozenPlayheadT` / `playheadAnchorT` 钉锚；缩放/Scrub 起手 `dispatchRestore=false` |
| 3 | 迷你条 `filmstripVisible` | **Pass** | `isFilmstripVisible`：详情或迷你条 `VISIBLE`；无 View 时退化放行（单测） |
| 4 | PLAY-A / owned-pause | **Pass（已废止）** | `maybeSchedulePlayingLookaheadFill` 永久 no-op；owned/cooldown/planner 已删；单测锁定零副作用 |
| 5 | PERF-4X | **Pass** | `shouldSkipPlayingIdleFill` 仅 playing∧speed≥2；暂停 `treatAsPaused` 仍可补图 |
| 6 | 固定 1:1 / fitCenter | **Pass** | `FilmstripSlotGeometry.contentAspect=1.0`；dimen 槽 48×48、迷你 68、详情 82；`FilmstripBitmapFit.fitCenter` / `scaleToSlot` fitInside |
| 7 | Scrub 主 Surface | **Pass** | `DisabledPreviewProvider`；`PREVIEW_INTERVAL_MS=500`；无 `MainGrabThumbnailProvider` 生产类 |
| 8 | 缩放零 seek/解码 | **Pass** | `beginDensityGesture` abandon 填槽；热路径 `zoomBySpanVelocity` + 本 View `invalidate`；松手后仅 `canFill` 时补图 |
| 9 | 红线 R0-7 / libsmb2 | **Pass（未触碰）** | 本轮无相关 diff；仍为独立仓 Critical 债 |

---

## 2. PLAY-A 停播 UX 债（明确裁定）

| 项 | 裁定 |
| --- | --- |
| 历史现象 | V39 入库 PLAY-A：播放中 `pause→seek→grab→restore→resume`，用户质疑出图停播约 1～2s |
| 选项 A/B/C | 用户当时未口头选型；恢复计划 V2 **默认选定选项 A**（删除/短路播放中 seek 填槽）并已由 Task A 落地 |
| 当前代码 | 选项 A **已生效**；本轮**禁止**擅自复活 PLAY-A 或大改补图策略 |
| 开放债 | ① 若 5556 仍复现「播放中无故停播」→ 按 **Critical 回归** 另开 hotfix；② 选项 A 代价：播放中可见空槽增多——记为 **Medium UX 债**，须新计划+用户选型后再做（候选：占位视觉 / 第二实例等，**禁止** owned-pause SEEK） |
| 选项 B/C | 仍未选；不得本轮实现 |

---

## 3. 文档与进度一致性

| 检查 | 结果 | 动作 |
| --- | --- | --- |
| PROGRESS「当前基线」仍写 `d7a82a1` / 阶段段写 `00274c1` | **漂移** | 本轮更正为 `b5d2b9c` |
| R0-THUMB-FILL 写「PLAY-A 工作区废止未 commit」 | **撒谎残留** | 更正：已随 `d7a82a1` 入库 |
| 是否宣称时间线完整 Closed | **诚实** | 未宣称；保持 Open |
| B/C 用户关 vs logcat | **一致** | 目视关；logcat 可选 |
| A/D 弱旁证 | **一致** | 不得单独 Closed |

---

## 4. UI Token / 胶片几何

| 项 | 事实 | 分级 |
| --- | --- | --- |
| 生产路径 `player.xml` | 迷你/详情条高引用 `@dimen/timeline_*`（68/82） | Pass |
| `dimens.xml` ↔ `FilmstripSlotGeometry` | 48 槽宽、1:1 槽高、条高公式一致 | Pass |
| 孤儿布局 `view_timeline_detail.xml` | 仍硬编码详情条 `168dp`，**无 inflate 引用** | Low / Cosmetic（清理债；不构成运行时漂移） |
| 黑底紫主题 | ~~仍未获视觉验收（历史债）~~ **[V2 修正]** V3.5 浅暖蓝已落地（R0-5-B 入库；`ui_acc=#185FA5`、三套隔离主题）；此条原描述为 V18 之前状态，V48 审查时未及时同步 | Low（非本基线阻断） |

---

## 5. 分级问题清单

### Medium

| ID | 事实 | 影响 | 建议 |
| --- | --- | --- | --- |
| M1 | PROGRESS HEAD/基线/R0-THUMB-FILL 表述滞后于 `b5d2b9c` | Agent 误判「未 commit」或错误基线 | 本轮 V48 同步（已做） |
| M2 | PLAY-ZERO 后播放中胶片空槽更常见 | 观感；非正确性 | 下一切片评估；禁止复活 PLAY-A |

### Low / Cosmetic

| ID | 事实 | 建议 |
| --- | --- | --- |
| L1 | PLAY-A 空 stub + `ForTest` 仍保留 | 可选死代码清理（独立小切片） |
| L2 | `view_timeline_detail.xml` 168dp 孤儿 | 删除或改 dimen 对齐 |
| L3 | A/D 缺目视；B/C 缺 logcat | 可选补采，不阻塞 B/C 用户关 |

### 非本轮（保持）

| ID | 级别 | 说明 |
| --- | --- | --- |
| R0-7 | Critical | libsmb2 凭证；**禁止擅自触碰** |
| 标尺帧缓存 | 可选债 | PERF-4X 后续 |
| Scrub 深度增强 | 暂缓 | 用户曾暂缓；当前 B 目视已关 |

---

## 6. 验证

| 命令/项 | 结果 |
| --- | --- |
| `:app:testDefaultDebugUnitTest :app:assembleDefaultDebug` | **BUILD SUCCESSFUL**（约 46s） |
| 业务源码改动 | **无** |
| 5556 装机 | **跳过**（纯文档/进度+审查；说明：无代码修复路径需复测） |
| 5555 | 未触碰 |

---

## 7. 下一切片建议

1. **推荐 ID：`R0-TL-PLAYING-STRIP-UX`**  
   - 先在 5556 回归确认选项 A：1× 4K SMB 播放 ≥30s 无 Controller 主动停播。  
   - 再评估播放中空槽是否可接受；不可接受则 `writing-plans`（禁止 owned-pause SEEK）。  
2. 可选并行债：孤儿布局清理、PLAY-A stub 删除、A/D 目视补强、标尺缓存。  
3. **勿**并行 R0-7；**勿**复活 MainGrab Scrub；**勿 push** 除非用户授权。

---

## 8. 门禁裁定

| 门禁 | 裁定 |
| --- | --- |
| 内环⑥（本基线） | **通过**（无未修 Critical/High） |
| Task E 全契约 Closed | **否** |
| 时间线完整交付 Closed | **否** |
| 允许文档 commit | **是**（用户已授权） |
