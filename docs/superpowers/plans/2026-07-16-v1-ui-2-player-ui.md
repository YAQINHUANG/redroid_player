# V1-UI-2 播放界面 Implementation Plan

**修订历史:**

- V2 (2026-07-16): 内环③三路只读审（范围/架构/测试）合并。关键：⑲⑳显式降级；Task 5+6 原子波次；手势默认 pref 必改；`toggleMirror` 保留非 hflip；菜单占位禁假实现；波次 3/4 禁止并行改 `MPVActivity`；Task 15 补 `absolute+exact`/密码 grep；Seek 松手不得用 `timePos=`。视为批准，进入④。
- V1 (2026-07-16): 初始版本。基于 HEAD `b0d8dc5`、UI 原型 V3.5 屏⑬–㉑、PRD V11、文档 07/08/10、现有 `MPVActivity`/`TouchGestures`/`player.xml` 产出。主工作流：`ui-refactor`。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 mpv-android 既有播放器壳重构为 V3.5 屏⑬–㉑ 的播放界面：顶栏时间同行、底栏 5 列控制、8 档调速、可拖动进度条+时间气泡、菜单/音轨/字幕/比例旋转面板、三分区手势，并为 V2 时间线预留框架。

**Architecture:** 继续在 `github/mpv-android` 单 module 内按包分层（`player/`），不拆 Gradle module。UI 只经 `MPVLib`/`MPVView` 属性与命令控制播放器，禁止直连 libmpv。纯逻辑（调速档位、分区判定、比例映射、Seek 气泡格式、延迟 Seek）先 TDD 落地，再改 `player.xml` + `MPVActivity` 接线。既有 `PlaylistDialog`/`SubTrackDialog` 能力复用并改面板外观；解码模式/诊断 HUD/完整设置 → V1-UI-3 占位；固定中线完整交互 → V2 占位。

**Tech Stack:** Kotlin + View/XML + ViewBinding + JUnit4（`:app:testDefaultDebugUnitTest`）+ libmpv via `MPVLib`

## Global Constraints

- 底座冻结 mpv-android；禁止引入新播放器库
- UI 不直连 libmpv，只经 `MPVLib` / `MPVView`
- SMB 密码禁止写入日志或 URI
- `github/mpv-android/` 为 untracked，改动直接在此目录
- commit message 中文；代码注释中文；用户可见文案强制简体中文（PRD V12；旧「英文」规则已废止）
- UTF-8 无 BOM；禁止擅自 push
- UX 唯一基线：`docs/design/ui-prototype-v3.html` V3.5
- 简洁优先：外科式修改，匹配现有风格

---

## 1. 范围与排除

### 1.1 纳入（屏⑬–㉑）

| 屏 | 功能 | V1-UI-2 实现 |
| --- | --- | --- |
| ⑬ | 播放主框架 | 顶栏 `‹`+标题+`pos/dur`+`⋮`；底栏 5 列；可拖动进度条；3s 自动隐藏 |
| ⑭ | 调速 + 拖动态 | 点速度弹出 8 档；拖进度条出时间气泡，松手 exact Seek |
| ⑮ | 播放器菜单 | 音轨/字幕/比例旋转/**解码占位**/列表/**时间线占位**/**诊断占位** |
| ⑯ | 音轨面板 | 列出 aid 轨并切换；音频透传标注 V2 后置 |
| ⑰ | 字幕面板 | 轨切换 + 大小 + 延迟；双字幕（secondary-sid） |
| ⑱ | 比例/旋转 | 自适应/16:9/4:3/原始/填充/9:16 + 0/90/180/270 + 镜像 |
| ⑲ | 固定中线时间线（详视图） | **不实现**。菜单「Enter timeline」→ Toast `Timeline coming in V2`；⑬ 底栏仅视觉占位（Task 14） |
| ⑳ | 时间线缩略图/章节/预览 | **不实现**（V2）。与 ⑲ 共用底栏占位条；不得实现章节点选、中央预览窗、全屏时间线模式 |
| ㉑ | 手势分区 | 左/中/右各 1/3；双击后退/暂停/前进；水平滑动 Seek；单击显隐（本切片沿用全屏单击，中区限定为后续优化） |

### 1.2 明确排除

- 固定中线完整 Scrub/缩略图/章节/第二实例预览 → **V2**
- 诊断 HUD / 媒体信息 / 解码模式面板 / 设置页 / SMB 根管理 / 打开方式 → **V1-UI-3**
- 播放列表编辑 / 历史续播界面 → **V1-UI-3**（本切片仅保留既有 `PlaylistDialog` 打开入口）
- 长按倍速、垂直亮度/音量手势产品化 → **V1 后补**（代码可保留既有垂直手势，但不作为本切片验收项；默认偏好可不改垂直行为）
- `speedChip` 长按切档（Task 6 可选）不属于本切片验收；不得实现 V2 长按倍速 UI
- 复制/移动/冲突/传输 → **V1.5**

### 1.3 硬门禁

- 不得偏离 V3.5 布局结构（时间置顶同行、5 列底栏、8 档调速、拖动气泡）
- 菜单中「解码模式 / 进入时间线 / 诊断信息」必须可见，点击仅 Toast/占位，不得假实现（禁止读写 `hwdec`、打开诊断/stats、启动 Scrub）
- Seek 松手必须用 `MPVLib.command(seek, t, absolute+exact)`，**不得**用 `player.timePos=`；拖动中不得把中间值写入播放历史
- 控制栏超时 **3000ms**（原型「3 秒自动隐藏」；现状 1500ms 必须改）
- 手势分区本切片采用等分 1/3（`x<W/3` / `W/3≤x<2W/3` / `x≥2W/3`），与原型 CSS 25/50/25 的差异以本决策为准
- 单击显隐：验收以「无操作 3s 隐藏后，单击画面可恢复控制栏」为准；中区限定单击为后续优化项
- 禁止新增 JNI / 原生 libmpv 句柄；UI 只允许经 `MPVView` 或 `MPVLib.setProperty*` / `MPVLib.command`

---

## 2. 架构决策

### 2.1 单 module 包分层

```text
is.xyz.mpv
├── MPVActivity.kt              # 改造：接线新布局/面板/手势
├── MPVView.kt                  # 小改：cycleSpeed 档位对齐 8 档
├── TouchGestures.kt            # 改：分区 1/3；单击 ToggleControls
├── player/                     # 本切片新增
│   ├── SpeedPresets.kt
│   ├── SeekController.kt       # 拖动态 + 气泡目标时间 + 松手 commit
│   ├── GestureZone.kt
│   ├── AspectOptions.kt
│   ├── SubtitleOptions.kt
│   ├── SpeedPanelController.kt
│   ├── PlayerMenuPopup.kt
│   ├── AudioTrackPanel.kt
│   ├── SubtitlePanel.kt
│   ├── AspectRotatePanel.kt
│   └── TimelinePlaceholderView.kt
└── res/layout/
    ├── player.xml              # 重写为 V3.5 结构
    ├── panel_speed.xml
    ├── panel_player_menu.xml
    ├── panel_audio_tracks.xml
    ├── panel_subtitles.xml
    ├── panel_aspect_rotate.xml
    └── view_timeline_placeholder.xml
```

### 2.2 手势分区比例（决策）

原型 CSS 为 `1fr 2fr 1fr`（约 25/50/25），但任务清单与 caption 写「左/中/右各 1/3」。**本切片采用等分 1/3**（`x < W/3` / `W/3..2W/3` / `>= 2W/3`），与用户切片清单一致。现有 `0.28/0.72` 阈值改为 `1/3`。

### 2.3 进度条 Seek 语义

| 阶段 | 行为 |
| --- | --- |
| `onStartTrackingTouch` | `userIsOperatingSeekbar=true`；显示气泡；暂停自动隐藏 |
| `onProgressChanged(fromUser)` | **不**立即 `timePos=`；只更新气泡目标时间与 fill |
| `onStopTrackingTouch` | `MPVLib.command(seek, t, absolute+exact)` 或 `player.timePos=t`；隐藏气泡；`showControls()` |

现状 `onProgressChanged` 直接写 `timePos` —— 本切片改为延迟提交。

### 2.4 菜单占位契约

| 菜单项 | 允许 | 禁止 |
| --- | --- | --- |
| Audio tracks | 打开本切片音轨面板 | — |
| Subtitles | 打开本切片字幕面板 | — |
| Aspect / Rotate | 打开本切片比例旋转面板 | — |
| Decode mode | Toast: `Coming in Settings`（V1-UI-3） | 读写 `hwdec`、打开解码面板、`pickDecoder`/`cycleHwdec` |
| Playlist | 打开既有 `PlaylistDialog` | — |
| Enter timeline | Toast: `Timeline coming in V2` | 绑定 Scrub 状态机 / 预览实例 |
| Diagnostics | Toast: `Coming in Settings`（V1-UI-3） | stats/script-binding/媒体信息面板 |

占位项点击后关闭菜单；不得出现空面板或 no-op 关闭。

### 2.4.1 旧 top menu 能力迁移

| 旧能力 | V1-UI-2 处置 |
| --- | --- |
| 外挂音轨/字幕 | 迁入音轨/字幕面板「Add external…」 |
| 播放列表 | 保留（底栏 + 菜单） |
| 章节 / 后台播放 / 方向 / Advanced | 写入排除：本切片不迁入 V3.5 主菜单；保留既有代码路径（可从 Advanced 隐藏入口访问，不作验收） |
| PiP / Lock | 不挤占顶栏；可保留代码路径，不作本切片验收 |

### 2.5 mpv 属性映射

| UI | mpv |
| --- | --- |
| 速度 | `speed` double |
| 音轨 | `aid` |
| 字幕主/副 | `sid` / `secondary-sid` |
| 字幕大小 | `sub-scale`：小 0.8 / 中 1.0 / 大 1.5 |
| 字幕延迟 | `sub-delay`（秒；UI 显示 ms） |
| 比例自适应 | `video-aspect-override=-1` + `panscan=0` |
| 16:9 / 4:3 / 9:16 | `video-aspect-override` 对应字符串 |
| 原始 | `video-aspect-override=-1` + `panscan=0`（与自适应同属性，UI 文案区分即可；原始强调不强制比例） |
| 填充 | `panscan=1` + `video-aspect-override=-1` |
| 旋转 | `video-rotate` = 0/90/180/270 |
| 镜像 | `vf` 增减 `hflip`（无则加，有则移除）；实现放 `AspectOptions.toggleMirror`，**必须 preserve 所有非 hflip token**（含 init 时 gradfun） |

AUTO vs ORIGINAL 均映射 `-1 + panscan=0`；选中态由面板本地 state 维护，不依赖 mpv 读回区分。

Seek 松手 commit 必须用 `MPVLib.command("seek", t, "absolute+exact")`，不得用 `player.timePos=`。水平手势 Seek 保持现有拖动即 seek，不与 SeekBar 延迟提交统一。

### 2.6 与既有控件迁移

| 旧 ID | 处置 |
| --- | --- |
| `playbackPositionTxt` / `playbackDurationTxt` | 合并为顶栏 `topTimeTxt`：`00:42:18 / 02:46:10` |
| `cycleAudioBtn` / `cycleSubsBtn` / `cycleDecoderBtn` | 从底栏移除；改由菜单进入面板 |
| `cycleSpeedBtn` | 变为底栏中列左的速度芯片 `speedChip` |
| `prevBtn` / `nextBtn` / `playBtn` | 保留语义，迁入 5 列网格 |
| `topMenuBtn` | 改为顶栏 `⋮`，打开新菜单 |
| `topLockBtn` / `topPiPBtn` | 保留可用则放菜单或次要入口；**不得挤占顶栏时间同行主结构**。建议：PiP/Lock 挪进 `⋮` 或高级菜单，V3.5 主路径不显示 |

---

## 3. 基线（内环①记录）

| 项 | 状态 |
| --- | --- |
| HEAD | `b0d8dc5`（V1-UI-1 第九轮审核） |
| 分支 | `main`；无 modified tracked 文件 |
| 脏树 | 全部 `??` untracked（含 `github/`、构建产物、调试脚本）——**不清理、不 commit 无关项** |
| 代码位置 | `github/mpv-android/`（untracked，直接改） |
| 单元测试基线 | V1-UI-1 留下 browser/smb/trash 等测试；Windows `local.properties` 的 `sdk.dir` 为空，本机 Gradle 测需先写 `sdk.dir=D:\\Dev\\Android\\sdk` 或走 WSL |
| 现有播放壳 | `player.xml` 底栏旧布局；`CONTROLS_DISPLAY_TIMEOUT=1500`；`SpeedPickerDialog` 为连续滑条非 8 档；手势区 28%/72% |

---

## 4. Tasks

### Task 0: 测试环境就绪

**Files:**

- Modify (如需要): `github/mpv-android/local.properties`（仅本地，勿 commit）
- Verify: `github/mpv-android/app/build.gradle` 已有 `testImplementation` + `includeAndroidResources`（V1-UI-1 Task 0）

- [ ] **Step 1: 确认/写入 sdk.dir（本地）**

```properties
sdk.dir=D\:\\Dev\\Android\\sdk
```

- [ ] **Step 2: 跑既有单测确认基线绿**

```bash
cd /mnt/e/Qin/ai/redroid_player/github/mpv-android
./gradlew :app:testDefaultDebugUnitTest
```

Windows 等价：

```bat
cd E:\Qin\ai\redroid_player\github\mpv-android
gradlew.bat :app:testDefaultDebugUnitTest
```

Expected: BUILD SUCCESSFUL；既有测试通过（基线约 45 个 `@Test`）。

- [ ] **Step 3: 不单独 commit**（环境文件不入库）

---

### Task 1: SpeedPresets（纯逻辑）

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/SpeedPresets.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/SpeedPresetsTest.kt`

**Interfaces:**

- Produces: `SpeedPresets.ALL: DoubleArray`；`nearestIndex(speed)`；`formatLabel(speed)` → `"1.0×"`；`nextAfter(speed)` 循环

- [ ] **Step 1: 写失败测试**

```kotlin
package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

class SpeedPresetsTest {
    @Test
    fun all_hasEightPresets() {
        assertArrayEquals(
            doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0),
            SpeedPresets.ALL,
            0.0
        )
    }

    @Test
    fun nearestIndex_exactAndBetween() {
        assertEquals(2, SpeedPresets.nearestIndex(1.0))
        assertEquals(5, SpeedPresets.nearestIndex(2.0))
        assertEquals(2, SpeedPresets.nearestIndex(1.05))
        assertEquals(0, SpeedPresets.nearestIndex(0.4))
    }

    @Test
    fun formatLabel_usesOneDecimalAndMultiplySign() {
        assertEquals("1.0×", SpeedPresets.formatLabel(1.0))
        assertEquals("0.5×", SpeedPresets.formatLabel(0.5))
        assertEquals("4.0×", SpeedPresets.formatLabel(4.0))
    }

    @Test
    fun nextAfter_cycles() {
        assertEquals(1.25, SpeedPresets.nextAfter(1.0), 0.0)
        assertEquals(0.5, SpeedPresets.nextAfter(4.0), 0.0)
    }
}
```

- [ ] **Step 2: 跑测确认 RED**

```bash
./gradlew :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.SpeedPresetsTest"
```

Expected: FAIL（类不存在）

- [ ] **Step 3: 最小实现**

```kotlin
package `is`.xyz.mpv.player

import kotlin.math.abs

object SpeedPresets {
    val ALL: DoubleArray = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0)

    fun nearestIndex(speed: Double): Int {
        var best = 0
        var bestDist = Double.MAX_VALUE
        for (i in ALL.indices) {
            val d = abs(ALL[i] - speed)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    fun formatLabel(speed: Double): String {
        val v = ALL[nearestIndex(speed)]
        return String.format("%.1f×", v)
    }

    fun nextAfter(speed: Double): Double {
        val i = nearestIndex(speed)
        return ALL[(i + 1) % ALL.size]
    }
}
```

- [ ] **Step 4: 跑测确认 GREEN**

- [ ] **Step 5: Commit（可选，切片末统一亦可）**

```bash
git add docs/superpowers/plans/2026-07-16-v1-ui-2-player-ui.md
# github/ 若用户要求纳入 git 再 add；默认按 Overlay 在切片⑧统一处理
```

---

### Task 2: SeekController（拖动气泡 + 延迟 Seek）

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/SeekController.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/SeekControllerTest.kt`

**Interfaces:**

- Produces: `data class SeekUiState(dragging: Boolean, targetSeconds: Double, bubbleText: String)`
- `onStart()` / `onProgress(progress: Int, durationSec: Double, precision: Int)` / `onStop(): Double?`（返回应 commit 的秒数）
- `formatTime(seconds: Double): String` → `HH:MM:SS`（≥1h）或 `MM:SS`

- [ ] **Step 1: 写失败测试**

```kotlin
package `is`.xyz.mpv.player

import org.junit.Assert.*
import org.junit.Test

class SeekControllerTest {
    private val c = SeekController(precision = 2)

    @Test
    fun formatTime_hoursAndMinutes() {
        assertEquals("00:42:18", SeekController.formatTime(2538.0))
        assertEquals("01:05:30", SeekController.formatTime(3930.0))
        assertEquals("00:00:05", SeekController.formatTime(5.0))
    }

    @Test
    fun drag_updatesBubble_withoutCommitUntilStop() {
        c.onStart()
        val mid = c.onProgress(progress = 100, durationSec = 100.0) // 50s if precision=2 → progress 200 = 100s
        assertTrue(mid.dragging)
        assertEquals(50.0, mid.targetSeconds, 0.01)
        assertEquals("00:00:50", mid.bubbleText)
        assertNull(c.pendingCommitOrNull())

        val committed = c.onStop()
        assertEquals(50.0, committed!!, 0.01)
        assertFalse(c.state.dragging)
    }

    @Test
    fun progress_clampedToDuration() {
        c.onStart()
        val s = c.onProgress(progress = 99999, durationSec = 10.0)
        assertEquals(10.0, s.targetSeconds, 0.01)
    }
}
```

注意：`precision=2` 时 `seconds = progress / 2.0`，与 `MPVActivity.SEEK_BAR_PRECISION` 一致。

- [ ] **Step 2: RED → Step 3 实现**

```kotlin
package `is`.xyz.mpv.player

data class SeekUiState(
    val dragging: Boolean,
    val targetSeconds: Double,
    val bubbleText: String
)

class SeekController(private val precision: Int = 2) {
    var state: SeekUiState = SeekUiState(false, 0.0, formatTime(0.0))
        private set

    fun onStart() {
        state = state.copy(dragging = true)
    }

    fun onProgress(progress: Int, durationSec: Double): SeekUiState {
        val raw = progress.toDouble() / precision
        val t = raw.coerceIn(0.0, durationSec.coerceAtLeast(0.0))
        state = SeekUiState(dragging = true, targetSeconds = t, bubbleText = formatTime(t))
        return state
    }

    fun pendingCommitOrNull(): Double? = null // 拖动中不暴露 commit

    fun onStop(): Double? {
        if (!state.dragging) return null
        val t = state.targetSeconds
        state = state.copy(dragging = false)
        return t
    }

    companion object {
        fun formatTime(seconds: Double): String {
            val total = seconds.toInt().coerceAtLeast(0)
            val h = total / 3600
            val m = (total % 3600) / 60
            val s = total % 60
            return String.format("%02d:%02d:%02d", h, m, s)
        }
    }
}
```

- [ ] **Step 4: GREEN**

---

### Task 3: GestureZone（三分区）

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/GestureZone.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/player/GestureZoneTest.kt`

**Interfaces:**

- `enum class Zone { LEFT, CENTER, RIGHT }`
- `fun resolve(x: Float, width: Float): Zone`

- [ ] **Step 1: 测试**

```kotlin
package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class GestureZoneTest {
    @Test
    fun equalThirds() {
        assertEquals(GestureZone.Zone.LEFT, GestureZone.resolve(0f, 900f))
        assertEquals(GestureZone.Zone.LEFT, GestureZone.resolve(299f, 900f))
        assertEquals(GestureZone.Zone.CENTER, GestureZone.resolve(300f, 900f))
        assertEquals(GestureZone.Zone.CENTER, GestureZone.resolve(599f, 900f))
        assertEquals(GestureZone.Zone.RIGHT, GestureZone.resolve(600f, 900f))
        assertEquals(GestureZone.Zone.RIGHT, GestureZone.resolve(899f, 900f))
    }
}
```

- [ ] **Step 2–4: RED → 实现 → GREEN**

```kotlin
package `is`.xyz.mpv.player

object GestureZone {
    enum class Zone { LEFT, CENTER, RIGHT }

    fun resolve(x: Float, width: Float): Zone {
        val w = width.coerceAtLeast(1f)
        val third = w / 3f
        return when {
            x < third -> Zone.LEFT
            x < third * 2f -> Zone.CENTER
            else -> Zone.RIGHT
        }
    }
}
```

---

### Task 4: AspectOptions / SubtitleOptions

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/AspectOptions.kt`
- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/player/SubtitleOptions.kt`
- Test: `.../AspectOptionsTest.kt`、`.../SubtitleOptionsTest.kt`

**Interfaces:**

- `AspectOptions.Mode` + `toMpvProps(): Pair<videoAspectOverride, panscan>`
- `AspectOptions.Rotation` degrees；`mirrorVfToken = "hflip"`
- `SubtitleOptions.Size { SMALL(0.8), MEDIUM(1.0), LARGE(1.5) }`；`msToSeconds` / `secondsToMs`

- [ ] **Step 1: 写失败测试**（完整 `AspectOptionsTest.kt` + `SubtitleOptionsTest.kt`，含 `toggleMirror`：空 vf 开启、已有 hflip 关闭、保留 `gradfun=radius=12`）
- [ ] **Step 2: RED**

```bash
./gradlew :app:testDefaultDebugUnitTest --tests "is.xyz.mpv.player.AspectOptionsTest" --tests "is.xyz.mpv.player.SubtitleOptionsTest"
```

Expected: FAIL（类不存在）

- [ ] **Step 3: 最小实现**（含 `AspectOptions.toggleMirror`）→ **Step 4: GREEN**

---

### Task 5: 重写 `player.xml`（屏⑬ 骨架）

**Files:**

- Modify: `github/mpv-android/app/src/main/res/layout/player.xml`
- Create: `github/mpv-android/app/src/main/res/layout/view_timeline_placeholder.xml`
- Modify: `github/mpv-android/app/src/main/res/values/strings.xml`（英文 UI 文案）

**结构（必须）：**

```text
RelativeLayout
├── MPVView#player
└── RelativeLayout#outside
    ├── LinearLayout#topBar（顶栏）
    │   ├── ImageButton#backBtn
    │   ├── TextView#titleTxt（ellipsize middle）
    │   ├── TextView#topTimeTxt（00:00:00 / 00:00:00）
    │   └── ImageButton#overflowBtn（⋮）
    ├── FrameLayout#gestureOverlay（可无内容，触摸走 player）
    ├── LinearLayout#bottomControls（底栏，初始 GONE/alpha 动画）
    │   ├── LinearLayout#botRow5（5 列）
    │   │   ├── ImageButton#prevBtn
    │   │   ├── TextView#speedChip（1.0×）
    │   │   ├── ImageButton#playBtn（居中更大）
    │   │   ├── ImageButton#playlistBtn
    │   │   └── ImageButton#nextBtn
    │   ├── include TimelinePlaceholder#timelinePlaceholder
    │   └── FrameLayout#seekContainer
    │       ├── SeekBar#playbackSeekbar
    │       └── TextView#seekBubble（默认 GONE）
    ├── TextView#gestureTextView
    └── （可选）unlockBtn 保留
```

- [ ] **Step 1: 重写 layout**，`botRow5` 用 `layout_weight` 五等分或 `GridLayout`；play 按钮 `layout_width/height` 明显大于两侧。
- [ ] **Step 2: Timeline placeholder** — 高度 ~44dp，中央红线 View，底部英文 label：`Timeline placeholder (V2)`。**不可点击 Seek**（避免与进度条冲突）；仅视觉预留。
- [ ] **Step 3–4: 与 Task 6 同一原子波次完成** — 布局 ID 变更 + `MPVActivity` 全量 binding 迁移（含 `fadeRunnable`、`updateAudioUI`、`dpadButtons`）同批完成；**本波次完成前禁止仪器冒烟与单独 commit**。纯音频场景：简化/禁用 `updateAudioUI` 动态搬移，固定 5 列布局。

**注意：** `controls` 旧容器改名为 `bottomControls`；所有 `binding.xxx` 引用必须一次改完。未就绪的 `overflowBtn`/`speedChip` 在 Task 6 可用 Toast stub，待 Task 7–8 接线。

---

### Task 6: MPVActivity 主框架接线（屏⑬）

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/MPVActivity.kt`
- Modify: `MPVView.kt`（`cycleSpeed` 改用 `SpeedPresets`）

**行为：**

1. `CONTROLS_DISPLAY_TIMEOUT = 3000L`
2. `updatePlaybackPos` / duration → 更新 `topTimeTxt` 为 `format / format`
3. `backBtn` → `onBackPressedDispatcher` / finish
4. `speedChip` 点击 → 打开 Speed 面板（Task 7；未就绪时 Toast stub）；长按 `nextAfter` **非验收**
5. `playlistBtn` → 既有 `openPlaylistMenu`
6. 移除底栏 audio/sub/decoder 按钮依赖；禁用/简化 `updateAudioUI` 动态搬移
7. `overflowBtn` → Task 8 菜单（未就绪时 Toast stub）
8. 自动隐藏覆盖 `topBar` + `bottomControls`

- [ ] **Step 1: 改 timeout 常量与 topTime 更新**

```kotlin
private fun updateTopTime(posSec: Int, durSec: Int) {
    binding.topTimeTxt.text = getString(
        R.string.ui_time_pair,
        SeekController.formatTime(posSec.toDouble()),
        SeekController.formatTime(durSec.toDouble())
    )
}
```

strings: `<string name="ui_time_pair">%1$s / %2$s</string>`

- [ ] **Step 2: showControls/hideControls 同时处理 topBar+bottomControls**
- [ ] **Step 3: 手动/仪器冒烟**：打开任意本地视频，确认顶栏时间、5 列、3s 隐藏。
- [ ] **Step 4: 单测不强制**（Activity）；回归依赖 Task 15。

---

### Task 7: 调速面板（屏⑭）

**Files:**

- Create: `res/layout/panel_speed.xml`
- Create: `player/SpeedPanelController.kt`（inflate + 高亮当前档）
- Modify: `MPVActivity.kt`

- [ ] **Step 1: layout** — 标题 `Playback speed` + 关闭；`GridLayout` 2×4 或横向 wrap 8 个 `TextView`/`MaterialButton`。
- [ ] **Step 2: 点击档位** → `player.playbackSpeed = value`；刷新 chip 文案；关闭面板；`showControls()`。
- [ ] **Step 3: 当前档加 selected 背景（`on` 态）。
- [ ] **Step 4: 用 `SpeedPresets` 驱动，禁止硬编码第二份数组。

---

### Task 8: 播放器菜单（屏⑮）

**Files:**

- Create: `res/layout/panel_player_menu.xml`
- Create: `player/PlayerMenuPopup.kt`
- Modify: `MPVActivity.kt`（替换/旁路 `openTopMenu` 的 V3.5 入口）

菜单英文文案：

```text
Audio tracks
Subtitles
Aspect / Rotate
Decode mode
Playlist
Enter timeline
Diagnostics
```

- [ ] **Step 1: PopupWindow 或 Dialog 锚定 overflow**
- [ ] **Step 2: 接线** 到 Task 9–11；占位项 Toast
- [ ] **Step 3: 保留高级能力**（外挂音轨/字幕添加）可放入字幕/音轨面板内的 “Add external…” 按钮，避免丢失功能

---

### Task 9: 音轨面板（屏⑯）

**Files:**

- Create: `panel_audio_tracks.xml` + `AudioTrackPanel.kt`
- Reuse: `MPVView.tracks["audio"]`、`player.aid`

- [ ] **Step 1: 列出轨** `name`/`lang`；当前 aid 打勾
- [ ] **Step 2: 点击切换 `player.aid = id`**
- [ ] **Step 3: 「Bitstream (SPDIF/HDMI)」行显示 `V2 later` 且不可选
- [ ] **Step 4: 「Decoded (PCM)」默认选中展示（信息行，非强制改 ao）

---

### Task 10: 字幕面板（屏⑰）

**Files:**

- Create: `panel_subtitles.xml` + `SubtitlePanel.kt`
- Reuse: sid / secondarySid / `sub-delay` / `sub-scale`

- [ ] **Step 1: 轨列表 + Off（sid=-1）**
- [ ] **Step 2: Size 三档 → `MPVLib.setPropertyDouble("sub-scale", …)`**
- [ ] **Step 3: Delay：`+`/`-` 步进 50ms 或点按打开小数框；写 `sub-delay`
- [ ] **Step 4: Dual subtitles：开关；开时显示副轨选择（写 `secondary-sid`）；关时 `secondary-sid=-1`
- [ ] **Step 5: Add external subtitle → 复用既有 file picker `sub-add`

---

### Task 11: 比例/旋转面板（屏⑱）

**Files:**

- Create: `panel_aspect_rotate.xml` + `AspectRotatePanel.kt`

- [ ] **Step 1: 六个 Mode 按钮 → `AspectOptions.Mode.toMpvProps()` 应用**；AUTO/ORIGINAL 选中态本地维护
- [ ] **Step 2: 旋转四档 → `MPVLib.setPropertyInt("video-rotate", deg)`**
- [ ] **Step 3: Mirror 开关 → 读 `MPVLib.getPropertyString("vf")`，调用 `AspectOptions.toggleMirror` 写回；单测已在 Task 4；面板打开时正确回显 `gradfun=...,hflip`

---

### Task 12: 进度条气泡 + 延迟 Seek（屏⑭ 拖动态）

**Files:**

- Modify: `MPVActivity.kt` seekBarChangeListener
- Use: `SeekController`

- [ ] **Step 1: 替换 listener**

```kotlin
private val seekController = SeekController(SEEK_BAR_PRECISION)

private val seekBarChangeListener = object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (!fromUser) return
        val dur = (psc.duration / 1000.0)
        val ui = seekController.onProgress(progress, dur)
        binding.seekBubble.visibility = View.VISIBLE
        binding.seekBubble.text = ui.bubbleText
        // 可选：把 bubble 的 translationX 对齐 thumb
    }
    override fun onStartTrackingTouch(seekBar: SeekBar) {
        userIsOperatingSeekbar = true
        seekController.onStart()
        showControls()
    }
    override fun onStopTrackingTouch(seekBar: SeekBar) {
        val t = seekController.onStop()
        if (t != null) {
            MPVLib.command(arrayOf("seek", "$t", "absolute+exact"))
        }
        binding.seekBubble.visibility = View.GONE
        userIsOperatingSeekbar = false
        showControls()
    }
}
```

- [ ] **Step 2: 非拖动时仍由 mpv 属性回调更新 seekbar progress**（保持现有 `updatePlaybackPos`，但 `if (!userIsOperatingSeekbar)`）

---

### Task 13: 手势三分区 + 单击显隐（屏㉑）

**Files:**

- Modify: `TouchGestures.kt`
- Modify: `MPVActivity.kt` `onPropertyChange`
- Optionally use `GestureZone.resolve`

- [ ] **Step 1: `processTap` 双击分区改用 `GestureZone.resolve(p.x, width)`**
- [ ] **Step 2: 不新增 `PropertyChange.ToggleControls`**；单击显隐继续用 Activity 既有 `mightWantToToggleControls`
- [ ] **Step 3: 必须修改** `pref_gesture_tap_left/center/right_default` 为 `seek` / `playpause` / `seek`（Task 15 #8 依赖此变更）
- [ ] **Step 4: 水平滑动 Seek** — 已有 `ControlSeek`，保留（拖动即 seek，不与 SeekBar 延迟提交统一）；垂直手势不作为验收
- [ ] **Step 5: 双击跳转时长** — 复用既有 prefs（若有 10/30/60），不新建配置 UI

---

### Task 14: 时间线框架预建（屏⑲–⑳ 降级）

**Files:**

- `TimelinePlaceholderView.kt` + layout include

- [ ] **Step 1: 占位 UI** 中央竖线 + 虚缩略图条（可用重复小 View 或纯色块）+ label
- [ ] **Step 2: **禁止**绑定 Scrub 状态机；点击忽略
- [ ] **Step 3: 文档注释标明 V2 接 `feature-timeline`

---

### Task 15: 构建验证与回归清单

**命令：**

```bash
# WSL2
cd /mnt/e/Qin/ai/redroid_player/github/mpv-android
DONT_BUILD_RELEASE=1 ../buildscripts/scripts/mpv-android.sh build
# 或仅 Kotlin/资源：
./gradlew :app:assembleDefaultDebug :app:testDefaultDebugUnitTest
```

**设备：**

```bat
D:\Dev\Android\sdk\platform-tools\adb.exe connect 192.168.192.159:5555
D:\Dev\Android\sdk\platform-tools\adb.exe install -r <apk>
D:\Dev\Android\sdk\platform-tools\adb.exe shell am start -n is.xyz.mpv/.MPVActivity -e filepath "nassmb://smb/<path>"
```

**验收清单：**

| # | 项 | 期望 |
| --- | --- | --- |
| 1 | 顶栏 | ‹ 标题 时间同行 ⋮ |
| 2 | 底栏 | 5 列：上一集\|速度\|▶\|列表\|下一集 |
| 3 | 3s 隐藏 | 无操作约 3s 后顶底栏消失；单击恢复 |
| 4 | 调速 | 8 档，当前高亮，chip 文案更新 |
| 5 | 进度条 Seek | 拖动显示气泡且播放位置不变；松手执行 `absolute+exact`；最终位置与气泡时间一致 |
| 6 | 菜单占位 | 7 项齐全；Decode mode / Enter timeline / Diagnostics 点击仅 Toast，不得打开假面板或写入持久配置 |
| 7 | 音轨/字幕/比例 | 可切换且画面/声音响应 |
| 8 | 手势 | 左/中/右 1/3：左双击后退、中双击暂停/播放、右双击前进；水平滑动 Seek |
| 9 | 时间线占位 | 可见但不 Scrub |
| 10 | 硬解回归 | logcat 仍可见 vaapi-copy（不因 UI 改动破坏） |
| 11 | 密码/URI | logcat 与启动 Intent 均不得出现 SMB 密码明文；`nassmb://` 不得含 `user:pass@` |
| 12 | 命令可追溯 | 调速/Seek/切轨后抽查 1 项属性或 logcat 可核对 |

**密码验收命令：**

```bat
adb logcat -c
REM 播放含凭证 SMB 根 ≥1min 后：
adb logcat -d | findstr /i "password passwd secret credential smb_pass"
REM 期望：无真实密码命中
```

---

## 5. 并行与禁区

建议执行波次（V2 修订）：

1. Task 0 → Task 1–4（可并行，仅 `player/` 新文件 + 对应 `*Test.kt`）
2. Task 5 → Task 6（**单 agent 原子波次**；禁止与任何 Task 并行改 `player.xml` / `MPVActivity.kt`；完成前禁止仪器冒烟）
3. Task 7–11（**单 agent 串行**；或「先并行仅新建 panel/layout，再单 agent 统一改 `MPVActivity.kt`」；**禁止**多 agent 同时改 `MPVActivity.kt`）
4. Task 12 → Task 13 → Task 14（**串行**；12/13 均触 `MPVActivity.kt`）
5. Task 15 → 内环⑥审核 → ⑦文档 → ⑧commit

| 可并行 | 禁并行 |
| --- | --- |
| Task 1–4 纯逻辑单测 | Task 5–6 同时改 `player.xml` + `MPVActivity` |
| Task 7–11 仅新建 panel/layout（不含 Activity） | 多 agent 同时改 `MPVActivity.kt` / `TouchGestures.kt` |
| — | Task 12 ∥ Task 13；`docs/design/23-*.md` 仅⑧串行更新 |

---

## 6. Self-Review

### Spec coverage

| 需求 | Task |
| --- | --- |
| 屏⑬ 主框架 | 5, 6 |
| 屏⑭ 调速+气泡 | 1, 7, 12 |
| 屏⑮ 菜单 | 8 |
| 屏⑯ 音轨 | 9 |
| 屏⑰ 字幕 | 10 |
| 屏⑱ 比例旋转 | 4, 11 |
| 屏⑲–⑳ 预留 | 14 |
| 屏㉑ 手势 | 3, 13 |
| 3s 隐藏 | 6 |
| 排除 V2/V1-UI-3 | 2.4 占位契约 |
| 不直连 libmpv | Global + 属性表 |

### Placeholder scan

无 TBD；占位项均有明确 Toast 文案与归属切片。

### Type consistency

`SpeedPresets.ALL`、`SeekController` precision=2、`GestureZone.Zone`、`AspectOptions.Mode` 在后续 Task 引用名一致。

---

## 7. 内环后续

- **③** ✅ 多 Agent 审本计划（范围/架构/测试）→ V2 修订 → **视为批准**
- **④** subagent-driven-development + TDD 按 Task 执行
- **⑤–⑥** 单测 + 真机清单 + 对抗审核
- **⑦** 更新 `23-项目进度与阶段状态.md` 至 V22+
- **⑧** 中文 commit；默认不 push

---

## 8. 完成判定（切片结束时填写）

1. 代码修改清单：见完成报告（player/ + player.xml + MPVActivity 等；github/ untracked）
2. 构建结果：`build_output/mpv-android-x86_64-v1-ui-2-debug.apk`；单测 BUILD SUCCESSFUL
3. 设备测试结果：待用户（设备 offline）
4. 进度文档修订：23 V22；27 V11
5. 已知问题/遗留：真机清单；纯音频隐藏；手势 pref 迁移
6. 下一切片：`V1-UI-3` 设置与诊断
