## 对抗审核 V1-UI-2
VERDICT: PASS_WITH_FIXES

---

### A. 需求对照（屏⑬–㉑）

| 屏 | 结论 | 依据 |
|---|---|---|
| ⑬ 主框架 | ✅ | `player.xml` 顶栏 `‹`/标题/`topTimeTxt`/`overflowBtn`；底栏 `botRow5` 五列；`CONTROLS_DISPLAY_TIMEOUT=3000L` |
| ⑭ 调速+气泡 | ✅ | `SpeedPanelController` 8 档 + `SpeedPresets`；`SeekController` 拖动态气泡，松手 `absolute+exact` |
| ⑮ 菜单 | ✅ | `panel_player_menu.xml` 7 项；占位项 Toast 文案符合 2.4 契约 |
| ⑯ 音轨 | ✅ | `AudioTrackPanel` + `panel_audio_tracks.xml`（Decoded/Bitstream V2 later） |
| ⑰ 字幕 | ✅ | `SubtitlePanel`：轨/Off/大小/延迟/双字幕/外挂 |
| ⑱ 比例旋转 | ✅ | `AspectRotatePanel` 六模式 + 四旋转 + `toggleMirror` |
| ⑲⑳ 降级 | ✅ | `view_timeline_placeholder.xml` 纯视觉；菜单 Enter timeline → Toast |
| ㉑ 手势 | ✅ | `GestureZone` 1/3；pref 默认 `seek/playpause/seek`；水平滑动 Seek 保留 |

**硬门禁抽查：**
- SeekBar 拖动中不写 `timePos` ✅
- 松手 `MPVLib.command(arrayOf("seek", "$t", "absolute+exact"))` ✅
- 新菜单 Decode/Timeline/Diagnostics 无假实现 ✅
- UI 经 `MPVLib`/`MPVView`，`player/` 无直连 libmpv ✅

---

### B. 模块/调用链

```
overflowBtn → PlayerMenuPopup
  ├─ Audio/Sub/Aspect → *Panel → MPVView 属性 / MPVLib.setProperty*
  └─ Decode/Timeline/Diagnostics → Toast（关闭菜单）

speedChip → SpeedPanelController → player.playbackSpeed

SeekBar → SeekController（拖动态）→ onStop → MPVLib.command(seek, absolute+exact)

TouchGestures → GestureZone.resolve → MPVActivity.onPropertyChange
  ├─ SeekFixed → MPVLib.command(seek, relative)  // 双击 ±10s（既有逻辑）
  └─ Seek → MPVLib.command / player.timePos（smooth 模式，与 SeekBar 语义分离，符合计划 2.5）
```

**占位 Toast：** `"Coming in Settings"` / `"Timeline coming in V2"` — 与计划一致，点击后 `dismiss()` 菜单。

**单测：** `player/*Test.kt` 共 16 个 `@Test`，本机 `gradlew :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.*"` BUILD SUCCESSFUL。

---

### C. 回归风险

| 风险 | 级别 | 说明 |
|---|---|---|
| Task 15 真机项无证据 | Important | #10 vaapi、#11 密码 logcat、#12 属性抽查均未附结果 |
| 纯音频 `useAudioUI` | Important | `controlsShouldBeVisible()` 含 `useAudioUI`，纯音频永不 3s 隐藏 |
| 旧用户手势 pref | Important | 仅改 default 字符串；已保存非默认值的 SharedPreferences 不会迁移 |
| MENU 键旧菜单 | Important | `KEYCODE_MENU` → `openTopMenu()` 仍可 `pickDecoder`/stats，绕过 V3.5 占位契约 |
| 面板零单测 | Minor | `*Panel.kt`/`PlayerMenuPopup` 无仪器或单测覆盖 |
| `onNewIntent($intent)` | Minor | 全量 Intent 日志，若 extra 含凭证有泄漏面（既有代码，非本切片新增） |
| 气泡未跟 thumb | Minor | `seekBubble` 固定 `center_horizontal`，计划标注可选 |

---

### Critical
（无代码级红线违规）

实现未触碰 Overlay 三条红线：底座 mpv、UI 不直连 libmpv、新菜单占位不写 `hwdec`/不启 Scrub。SeekBar 松手路径符合 `absolute+exact` 硬门禁。

---

### Important
1. **Task 15 仪器验收缺失**：#10 硬解回归、#11 密码 grep、#12 命令可追溯均无提交证据，切片不能视为完全闭环。
2. **纯音频场景 #3 可能失败**：`updateAudioUI()` 在 `useAudioUI=true` 时调用 `showControls()` 且 `controlsShouldBeVisible()` 恒 true，顶底栏不会 3s 自动隐藏。
3. **TV/遥控器路径**：`KEYCODE_MENU`/`KEYCODE_GUIDE` 仍走 `openTopMenu()`（含 `pickDecoder()`、`stats` script-binding），与屏⑮占位策略不一致。
4. **手势 pref 无迁移**：仅新装用户获得 `seek/playpause/seek`；升级用户若曾自定义双击行为，#8 验收可能不符合预期。

---

### Minor
1. `TimelinePlaceholderView.kt` 仅为文档常量，实际 UI 全在 XML——可接受但略冗余。
2. 计划中的 `gestureOverlay` 未单独建层，触摸仍走 `MPVView`——功能等价。
3. `seekBubble` 未对齐 thumb 横向位置。
4. `MediaSession.onSeekTo` 仍用 `player.timePos=`（既有路径，非 SeekBar 验收盘）。

---

### 验收表勾选（#1–#12 每项 ✅/⚠️/❌ + 一句）

| # | 项 | 结论 | 一句说明 |
|---|---|---|---|
| 1 | 顶栏 | ✅ | `backBtn`+`titleTxt`+`topTimeTxt`+`overflowBtn` 同行结构已落地。 |
| 2 | 底栏 | ✅ | `botRow5` 五列：prev/speedChip/play/playlist/next，play 更大。 |
| 3 | 3s 隐藏 | ⚠️ | 常量已改 3000ms 且 `topBar`+`bottomControls` 联动；纯音频绕过，缺设备录屏。 |
| 4 | 调速 | ✅ | 8 档面板 + 当前高亮 + `speedChip` 文案经 `SpeedPresets.formatLabel`。 |
| 5 | 进度条 Seek | ✅ | 拖动仅气泡/不 seek；松手 `absolute+exact`；`userIsOperatingSeekbar` 守卫 progress 回写。 |
| 6 | 菜单占位 | ✅ | 7 项齐全；三项占位仅 Toast 并关闭菜单，无假面板/持久写入。 |
| 7 | 音轨/字幕/比例 | ⚠️ | 接线完整（aid/sid/sub-scale/vf 等），但缺真机切换响应证据。 |
| 8 | 手势 | ⚠️ | 三分区+默认 pref 已改；双击 ±10s 为既有硬编码；缺设备双击/滑动验证。 |
| 9 | 时间线占位 | ✅ | 44dp 占位条+红线+label，`clickable=false`，菜单 Toast 降级。 |
| 10 | 硬解回归 | ⚠️ | UI 未改 `hwdec` 初始化路径，但无 logcat vaapi-copy 回归记录。 |
| 11 | 密码/URI | ⚠️ | 新代码未见密码日志；`nassmb://` 不含 `user:pass@` 设计未在本轮 grep 验证。 |
| 12 | 命令可追溯 | ⚠️ | 代码路径正确，但无调速/Seek/切轨后属性或 logcat 抽查记录。 |

---

**总结：** 代码实现与 V2 计划高度一致，纯逻辑单测全绿，可进入⑦文档/⑧ commit；**建议补跑 Task 15 真机清单（至少 #3/#5/#7/#10/#11）后再标切片完成**。若纯音频 3s 隐藏属产品预期外行为，需在 `controlsShouldBeVisible()` 中收窄 `useAudioUI` 豁免范围。

[REDACTED]