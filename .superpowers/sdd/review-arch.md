<timestamp>Thursday, Jul 16, 2026, 11:37 AM (UTC+8)</timestamp>
<user_query>
你是只读计划审核员。审阅 Redroid NAS 播放器切片 V1-UI-2 的实施计划，**只审架构与契约**。

## 必读
1. `E:/Qin/ai/redroid_player/docs/superpowers/plans/2026-07-16-v1-ui-2-player-ui.md`
2. `E:/Qin/ai/redroid_player/docs/design/10-Android工程模块设计.md`（feature-player）
3. `E:/Qin/ai/redroid_player/docs/design/08-播放与Scrub状态机.md`
4. 现有代码（抽读即可）:
   - `E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
   - `E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/TouchGestures.kt`
   - `E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/java/is/xyz/mpv/MPVView.kt`
   - `E:/Qin/ai/redroid_player/github/mpv-android/app/src/main/res/layout/player.xml`

## 审核问题
1. 是否坚持经 `MPVLib`/`MPVView`，无直连 libmpv？
2. 包结构 `player/` 是否与现有单 module 风格契合？是否有冲突的类名/职责？
3. Seek 延迟提交契约是否与现有 seekbar listener 可安全迁移？
4. 手势 1/3 与现有 TouchGestures 阈值改动是否清晰？
5. 菜单占位契约是否足够防假实现？
6. Aspect/字幕/镜像 vf 映射是否有坑？
7. Task 5 改 layout 后 Task 6 最小接线是否会留下危险半成品？

## 输出格式
```
## 架构审核结论
VERDICT: APPROVE | APPROVE_WITH_CHANGES | REJECT

### Critical
### Important
### Minor
### 建议修订（可直接粘贴进计划）
```

只读，不改文件。用中文。
</user_query>

====

## 架构审核结论

**VERDICT: APPROVE_WITH_CHANGES**

计划与 V1-UI-1 的单 module 包分层策略一致，MPV 访问边界、延迟 Seek、三分区手势的大方向正确；但 Task 5/6 的「最小接线」低估旧布局引用面，Task 13 默认手势与验收规格脱节，占位菜单与 vf 映射契约需补强。修订后可实施。

---

### Critical

**1. Task 5→6 拆分低估迁移面，中间态有运行风险**

`player.xml` 删除/重命名的不只是几个按钮 ID，而是整棵控件树：

| 旧 ID/结构 | 仍被引用处（现有 `MPVActivity.kt`） |
|---|---|
| `controls` / `top_controls` | `fadeRunnable`、`showControls`/`hideControls` |
| `controls_seekbar_group` / `controls_button_group` | `updateAudioUI()` 动态搬移 prev/next |
| `playbackPositionTxt` / `playbackDurationTxt` | `updatePlaybackPos` / `updatePlaybackDuration` |
| `cycleAudioBtn` 等 | `initListeners`、`updateAudioUI`、`dpadButtons` |

Task 5 Step 4 写「只保证编译通过的最小接线」，实际几乎等于半套 Task 6。若 Task 5 单独 commit/冒烟，极易出现：编译勉强过、自动隐藏失效、纯音频 UI 崩溃、进度/底栏无响应。**建议 Task 5+6 合并为同一不可拆分波次，并加门禁：该波次完成前禁止仪器测试与中间提交。**

**2. 手势验收规格与默认配置不一致**

屏㉑ 要求：左双击退、中双击暂停、右双击进。  
现有 `strings.xml` 默认：`pref_gesture_tap_left/center/right_default` 全是 `none`。  
Task 13 写「检查默认值，若不符则改」，但未列为硬步骤；按现状默认值，Task 15 第 8 项必挂。  
**必须在 Task 13 明确：修改三处 default 为 `seek` / `playpause` / `seek`（或等价映射），并写单测/资源断言。**

**3. vf 镜像与 init 滤镜冲突未写清**

`MPVView.initOptions()` 在 deband=gradfun 时会 `setOptionString("vf", "gradfun=radius=12")`。  
Task 11 镜像逻辑读/写运行时 `vf` 属性；若实现只处理 `hflip` 字符串、不保留其它 token，会 silently 去掉 gradfun。  
**契约应规定：`toggleMirror` 必须 preserve 非 hflip 滤镜；面板打开时需能正确回显 mirror 状态（如 `gradfun=...,hflip`）。**

---

### Important

**4. MPVLib / MPVView 边界：方向对，表述需收紧**

- 计划 Global Constraints 写「只经 MPVLib/MPVView，禁止直连 libmpv」——与 doc 10 的「feature 不持 libmpv 句柄」一致。
- 现有代码本就在 Activity 层大量用 `MPVLib.command/setProperty*`；`MPVView` 未封装 seek exact、vf、video-rotate、sub-scale。
- Task 12 用 `MPVLib.command(..., "absolute+exact")` 而非 `player.timePos=` 是正确的（setter 走 `setPropertyDouble("time-pos")`，语义不同）。

**建议修订：** 写清「禁止新增 JNI/原生 mpv 句柄；UI 层允许经 `MPVView` 属性或 `MPVLib` 命令/属性，优先复用 `MPVView` 已有封装」。

**5. `player/` 包结构契合，有小冲突与遗漏**

- 与 V1-UI-1 的 `data/`、`browser/` 等并列，无 Gradle 冲突，符合 doc 10 在单 module 内的过渡做法。
- 无类名硬冲突（`PlaylistDialog`/`SubTrackDialog` 留根包，新面板用 `*Panel`）。
- 计划内不一致：§2.1 列 `SpeedPanelView.kt`，Task 7 用 `SpeedPanelController.kt`。
- **旧 `openTopMenu` 能力迁移未覆盖：** 章节跳转、后台播放、屏幕方向、Advanced 菜单（stats/对比度等）。Task 8 只写「占位 + 音轨/字幕/列表」，有功能回归风险。需明确：迁入新菜单/子面板，或写入排除清单并保留隐藏入口。

**6. Seek 延迟提交契约：可安全迁移，但需补边界**

现有 listener 在 `onProgressChanged` 直接 `player.timePos=`（约 L98–104），与 `userIsOperatingSeekbar` + `updatePlaybackPos` 守卫可平滑切换。  
`SeekController` 的 `precision=2` 与 `SEEK_BAR_PRECISION` 一致，方向正确。

需补充：
- `onStartTrackingTouch` 应 `showControls()` 并暂停自动隐藏（计划 Task 12 有，Task 2 接口未强调）。
- 水平手势 Seek（`PropertyChange.Seek`）仍拖动中 seek（keyframes/exact），与进度条「松手 exact」并存——可接受，但应在计划中一句说明，避免 implementer 统一成延迟提交。
- `MediaSession.onSeekTo` 仍即时 `player.timePos=`（L1864–1866），不在本切片范围，但属已知语义分叉。

**7. 手势 1/3：分区清晰，Task 13 实现路径自相矛盾**

- `GestureZone` 等分 1/3 与 Task 3 单测边界清晰（900px：299→LEFT，300→CENTER，600→RIGHT）。
- Task 13 先提新增 `PropertyChange.ToggleControls`，又推荐保留 Activity 的 `mightWantToToggleControls`——implementer 易双轨实现。
- 单击显隐已在 `dispatchTouchEvent`（L864–868），双击分区在 `TouchGestures.processTap`（L124–128 的 0.28/0.72）。**应定稿：Task 13 只改 `processTap` 分区 + 默认 pref；不新增 ToggleControls enum。**

**8. 菜单占位契约：Toast 不够防假实现**

硬门禁（§1.3）要求占位项可见且仅 Toast，方向对。但缺：
- 禁止对占位项读写 `hwdec`、打开诊断/stats、启动 Scrub 状态机；
- Toast 后是否关闭菜单；
- 「Decode mode」不得接到现有 `pickDecoder()`/`cycleHwdec()`。

Task 8「保留外挂音轨/字幕」好；建议加「旧 top menu 能力对照表」，防止 silent 删除。

**9. Aspect/字幕/镜像映射有坑**

| 项 | 风险 |
|---|---|
| AUTO vs ORIGINAL | 均 `-1 + panscan=0`，mpv 无法区分；UI 须本地 remember，不能靠读属性回显 |
| `video-rotate` | 计划写 setPropertyInt；现有 observe 是 `video-params/rotate`——面板回显可能不准 |
| Mirror + gradfun vf | 见 Critical #3 |
| 双字幕 delay | `MPVView` 有 `secondarySubDelay`，Task 10 只写 `sub-delay` |
| sub-scale 回显 | 无读当前 scale 更新选中态的契约 |

**10. Task 5 layout + Task 6 接线：半成品风险可控但条件不足**

并行表正确禁止 Task 5–6 并行；但 Task 6 未完成时 `overflowBtn` 指向 Task 8，`speedChip` 指向 Task 7——若 Task 6 单独交付，会出现 dead click。  
**建议 Task 6 对未就绪入口用 no-op/Toast stub，或明确 Task 6 不包含 overflow/speed 点击接线。**

另：`updateAudioUI()` 依赖动态搬移 view group，与新固定 5 列布局可能根本不相容——需在 Task 5/6 决定纯音频场景的 UI 策略（简化底栏 or 保留兼容逻辑）。

---

### Minor

- `SeekController.formatTime` 恒为 `HH:MM:SS`，与现有 `Utils.prettyTime` 短时长格式不一致；顶栏 `topTimeTxt` 若复用需确认产品接受。
- `pendingCommitOrNull()` 样例恒返回 null，可删或改测试意图。
- PiP/Lock「挪进 ⋮」无具体 Task 归属。
- Task 15 硬解回归测的是播放链路，非 UI 入口；移除 `cycleDecoderBtn` 后无法在 UI 切换 hwdec——与 V1-UI-3 占位策略一致，但应在计划注明。

---

### 建议修订（可直接粘贴进计划）

```markdown
### 2.7 MPV 访问边界（修订）

- 禁止新增 JNI / 原生 libmpv 句柄访问。
- UI 层只允许经 `MPVView` 已有属性/方法，或 `MPVLib.setProperty*` / `MPVLib.command`。
- 优先 `MPVView`；Seek 松手 commit 必须用 `MPVLib.command("seek", t, "absolute+exact")`，不得用 `player.timePos=`。
- 水平手势 Seek 保持现有拖动即 seek 行为，不与 SeekBar 延迟提交统一。

### 2.4 菜单占位契约（增补）

| 菜单项 | 允许 | 禁止 |
|---|---|---|
| Decode mode | Toast: `Coming in Settings` | 读写 `hwdec`、打开解码面板 |
| Enter timeline | Toast: `Timeline coming in V2` | 绑定 Scrub 状态机 / 预览实例 |
| Diagnostics | Toast: `Coming in Settings` | stats/script-binding/媒体信息面板 |

占位项点击后关闭菜单；不得出现空面板或 no-op 关闭。

### 2.8 旧 top menu 能力迁移（新增）

| 旧能力 | V1-UI-2 处置 |
|---|---|
| 外挂音轨/字幕 | 迁入音轨/字幕面板「Add external…」 |
| 播放列表 | 保留（底栏 + 菜单） |
| 章节 / 后台播放 / 方向 / Advanced | **明确**迁入 ⋮ 子项 **或** 写入排除并保留代码路径 |

### Task 5/6 合并门禁（修订 Task 5 Step 4 + §5 波次）

- Task 5 与 Task 6 为**同一原子波次**：布局 ID 变更 + `MPVActivity` 全量 binding 迁移（含 `fadeRunnable`、`updateAudioUI`、`dpadButtons`）同 PR 完成。
- 该波次完成前：禁止仪器冒烟、禁止单独 commit。
- 纯音频 UI：新布局下 `updateAudioUI` 策略为 `<二选一写死>`：简化/禁用动态搬移 **或** 保留独立 audio 布局分支。

### Task 11 镜像 vf 契约（增补）

- `toggleMirror(currentVf, enable)` 必须 preserve 所有非 `hflip` token（含 init 时 gradfun）。
- 面板打开时从 `MPVLib.getPropertyString("vf")` 解析 mirror 状态；单测覆盖 `gradfun=...,hflip` 与 `hflip` only。
- AUTO/ORIGINAL 选中态由 `AspectRotatePanel` 本地 state 维护，不依赖 mpv 读回。

### Task 13 手势（定稿）

- **只改** `TouchGestures.processTap` 分区为 `GestureZone.resolve`（1/3）。
- **不新增** `PropertyChange.ToggleControls`；单击显隐继续用 `mightWantToToggleControls`。
- **必须**修改 `pref_gesture_tap_{left,center,right}_default` 为 `seek` / `playpause` / `seek`。
- Task 15 #8 依赖上述 default 变更。

### Task 10 字幕（增补）

- 双字幕开启时，delay 步进同步写 `sub-delay` 与 `secondary-sub-delay`（或 UI 注明仅主轨）。
- Size 三档需读 `sub-scale` 回显选中态。
```

[REDACTED]