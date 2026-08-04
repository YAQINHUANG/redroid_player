# V2 鍥哄畾涓嚎鏃堕棿绾?Implementation Plan

**淇鍘嗗彶:**

- V1 (2026-07-16): 鍒濈増銆傚熀绾?`2da49dc`锛涜鏍?07/08锛涗换鍔?11鈥?4锛汷verlay 閫€鍑恒€屾椂闂寸嚎鍙氦浜?+ 闄嶇骇鍥為€€銆嶃€?- V2 (2026-07-16): 鏁村悎鈶㈠璁″垝锛堣寖鍥?/ 鏋舵瀯鍙屽疄渚?/ 鎵嬪娍鐘舵€佹満锛変慨璁⑩€斺€旇鏂囨湯銆孷2 瀹¤鍒掑悎骞躲€嶃€?

<!-- 历史文件已有乱码和不平衡行内代码标记；保留原始语义空格。 -->
<!-- markdownlint-disable MD038 -->

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 鍦?mpv-android 涓婁氦浠樺彲浜や簰鐨勫浐瀹氫腑绾挎椂闂寸嚎锛堟嫋鍔ㄦ敼 `T`銆佸弻鎸囨敼瀵嗗害 `d`銆丼crub 鐘舵€佹満 + `absolute+exact` 鎻愪氦锛夛紝缂╃暐鍥?棰勮鍙檷绾э紝SeekBar 濮嬬粓鍙敤銆?
**Architecture:** 鏂板缓 `is.xyz.mpv.timeline` 绾€昏緫鍖咃紙鍧愭爣銆佺姸鎬佹満銆佺紦瀛橀敭銆乬eneration锛? `TimelineStripView` 鑷畾涔?View锛沗MPVActivity` / 鑿滃崟鎺ョ嚎锛涢瑙堣蛋 `TimelinePreviewProvider` 鎺ュ彛銆傚洜 `MPVLib` 涓鸿繘绋嬪唴鍗曚緥锛?*绗簩 mpv 瀹炰緥榛樿鍏抽棴**锛涘惎鐢ㄦ椂浠呭厑璁?1 涓瑙堜細璇濓紝鍐呭瓨/纾佺洏纭笂闄愶紝澶辫触淇濈暀鏈€杩戝抚绂佹榛戦棯銆?
**Tech Stack:** Kotlin + View/XML + JUnit锛圵indows `:app:testDefaultDebugUnitTest`锛? 鏃㈡湁`MPVLib`/`MPVView`锛堝惈`grabThumbnail`锛?

## Global Constraints

- 搴曞骇鍐荤粨 mpv-android锛涚姝㈡柊鎾斁鍣ㄤ緷璧栵紱UI/鎺у埗鍙粡 `MPVLib` / `MPVView`
- Seek 鎻愪氦蹇呴』 `absolute+exact`锛堜笌 `SeekController` 涓€鑷达級
- SMB 瀵嗙爜绂佹杩涘叆鏃ュ織銆乁RI銆丠UD銆?*缂╃暐鍥剧紦瀛橀敭**銆乀oast銆佸叧浜庡鍑猴紱璺緞缁?`PathRedactor`
- 鐣岄潰寮哄埗绠€浣撲腑鏂囷紱娉ㄩ噴涓枃锛沀TF-8 鏃?BOM
- 绂佹瓒婄晫 V1.5 / 閲嶅仛璁剧疆璇婃柇 / 鎾斁鍒楄〃鎷栨嫿 / 鏀惰棌鈽呭彲鍚庣疆锛堜换鍔?15锛?- 浠ｇ爜鍦?`github/mpv-android/`锛坲ntracked锛夛紱鈶ч粯璁ゅ彧 commit tracked 鏂囨。

---

## 1. 鑼冨洿涓庢帓闄?

### 1.1 绾冲叆锛堜换鍔?11鈥?4锛変笌璁″垝 Task 鏄犲皠

| 鏂囨。浠诲姟 | 璁″垝 Task | 浜や粯 |
| --- | --- | --- |
| 11 | Task 1銆?銆? | 鍧愭爣妯″瀷銆佽繛缁缉鏀撅紙鏁寸墖鈫攡10s锛夈€侀灏剧┖鐧姐€佹挱鏀炬椂 `time-pos` 椹卞姩锛堜笉鍙嶅悜椹卞姩锛? |
| 12 | Task 3銆?銆?*3b** | 鍙鑼冨洿+宸﹀彸涓€灞忔Ы浣嶈皟搴︼紱鍐呭瓨 LRU锛涚鐩橀厤棰濓紱鎸囩汗澶辨晥閿? |
| 13 | Task 2銆? | Scrub 鐘舵€佹満 + generation + 绮剧‘鎻愪氦 + Seek 澶辫触淇濈暀棰勮/閲嶈瘯 |
| 14 | Task 5銆? | 鎵嬪娍闅旂锛涜棰戝尯 1/3 / 闀挎寜鍊嶉€?/ 鍙屽嚮璺宠浆涓嶉€€鍖? |

### 1.2 鎺掗櫎

- V1.5 澶嶅埗/绉诲姩/绮樿创鏉?鍐茬獊/鍚庡彴浼犺緭
- 浠诲姟 15 鏀惰棌/HDR/鎾斁鍒楄〃缂栬緫锛堝悗缃級
- 鏂版挱鏀惧櫒搴?/ 鐩磋繛 libmpv
- 鎿呰嚜 push锛涙暣鏍?`git add github/`
- **灞忊懗 绔犺妭鐐归€?/ 鍙犲眰绔犺妭棰勮绐?*锛堥潪浠诲姟 11鈥?4锛沄2.1锛?- **鍚庡彴鐢熸垚鏇撮珮娓呯缉鐣ュ抚**锛?7 鍙€夎繘闃讹紱V2.1锛?

### 1.3 棰勮瀹炰緥璧勬簮涓婇檺锛堝啓姝伙級

| 椤? | 鍊? |
| --- | --- |
| `TIMELINE_SECONDARY_MPV_ENABLED` | **BuildConfig 缂栬瘧甯搁噺 = false**锛沄2 **涓嶅疄鐜?* `SecondaryMpvPreviewProvider`锛涜寮€鍒欏己鍒惰蛋 MainGrab/Disabled锛?*绂佹**绗簩 `mpv_create`锛坣ative 鏈氨缁級 |
| 棰勮瀹炵幇 | Scrub 涓細`MainGrabThumbnailProvider`锛坄absolute+keyframes` + 宸ヤ綔绾跨▼ `grabThumbnail`锛夛紱鎻愪氦浠?`absolute+exact` |
| **闈?Scrub 濉Ы** | secondary=false 鏃?**绂佹**瀵逛富瀹炰緥 seek锛涗粎鍐呭瓨/纾佺洏鍛戒腑銆佸崐閫忔槑鍗犱綅銆佹垨銆屽綋鍓?`time-pos` 闄勮繎宸叉姄涓€甯с€嶏紱鎵归噺鍚庡彴鎶藉抚浠?secondary=true锛圴2 涓嶅彲杈撅級 |
| 鍚屾椂棰勮浼氳瘽 | 鈮?1锛涘叧闂椂闂寸嚎 / Activity destroy锛歚cancelAll` + `release` + **娓呯┖鍐呭瓨 LRU**锛堢鐩樺彲淇濈暀锛? |
| 鍐呭瓨 LRU | 鏈€澶?**48** 寮?Bitmap锛屾垨鍚堣绾?**24 MiB**锛堝厛鍒板厛闄愶級 |
| 纾佺洏閰嶉 | `context.cacheDir/timeline_thumbs` **80 MiB**锛涜秴闄愭寜 LRU 鍒犳枃浠? |
| 棰勮杈撳嚭灏哄 | 闀胯竟 鈮?**160 px** |
| 鑺傛祦 | 棰勮璇锋眰鍚堝苟闂撮殧 **50 ms**锛堝榻?07 鐨?30鈥?0ms锛夛紱鍙繚鐣欐渶鏂?`previewGeneration` |
| `MpvCommandGate` | 鎵€鏈?Timeline/SeekBar/鎵嬪娍鐩稿叧 `MPVLib.command` 涓?`grabThumbnail` **缁忓崟绾跨▼闃熷垪涓茶**锛沜ommit 鍓?`cancelAll()` 棰勮 |
| 鎬诲紑鍏? | `timeline_enabled` 榛樿 true锛沠alse 鏃?Toast銆屾椂闂寸嚎宸插叧闂€? `cancelAll`/`release`锛?*姘镐笉**鎷嗛櫎 SeekBar listener |

### 1.4 SeekBar 鍏卞瓨銆佷簰鏂ヤ笌鍙岃鍥捐亴璐?

- 搴曟爮 `playbackSeekbar` **閫昏緫璺緞濮嬬粓淇濈暀**锛堜笉鏇挎崲 listener锛夛紱璇﹁鍥炬墦寮€鏃跺簳鏍忓彲 `GONE`锛岃瑙嗗浘鍐呬互鏉″甫鏉炬墜 `absolute+exact` 浣滀负绛夋晥 seek锛涘叧闂瑙嗗浘鍚?SeekBar 鎭㈠
- **鍗曚竴 `TimelineController`**锛涜瑙嗗浘涓轰富浜や簰闈紱搴曟爮杩蜂綘鏉′簰鏂ワ紙璇﹁鍥惧彲瑙佹椂 `GONE`锛?- **杩蜂綘鏉℃墜鍔垮啓姝?*锛氫綅绉?&lt; trigger 鈫?**浠呭紑璇﹁鍥俱€佷笉杩?Scrub**锛涙í婊?鈮?trigger 鈫?**杩蜂綘鏉?Scrub銆佷笉寮€璇﹁鍥?*锛?*鎹忓悎浠呰瑙嗗浘**锛堣糠浣犳潯鍙?pan/Scrub锛?-**`gestureLocked 鈭?{NONE, VIDEO, TIMELINE, SEEKBAR}`**锛歱layer `ACTION_DOWN` 鍗崇疆 VIDEO 鑷?UP/CANCEL锛涙椂闂寸嚎缃?TIMELINE锛汼eekBar 鎷栧姩缃?SEEKBAR锛沗TouchGestures.onTouchEvent` 鍦?TIMELINE|SEEKBAR 鏃?return false
- **`userIsOperatingTimeline`锛坰crubActive / phase鈮燨FF锛?*锛氱姝?`time-pos` 鍥炲啓 SeekBar/椤舵爮锛汼eekBar 蹇界暐 commit锛沗smoothSeekGesture`/`pausedForSeek` return锛沗BackgroundPlaybackService.grabThumbnail` 璺宠繃
- Scrub 鏈熼棿涓荤敾闈細**鍏ㄥ睆鍗婇€忔槑閬僵鎴栭瑙?Bitmap 鐩栦綇涓?Surface**
- Provider/Controller 寮傚父鍙奖鍝嶆椂闂寸嚎 UI锛汼eekController 璺緞涓庝粖鏃ヤ竴鑷?- 鑿滃崟銆岃繘鍏ユ椂闂寸嚎銆嶁啋 璇﹁鍥撅紱浠?`timeline_enabled=false` 鏃?Toast
- **鏈垏鐗囦笉瀹炵幇闀挎寜鍊嶉€?*锛堜唬鐮佸皻鏃狅級锛涘洖褰掑熀绾夸负锛氫笉鏀瑰潖 `TouchGestures`/`GestureZone` 1/3 涓庡弻鍑?SeekFixed

### 1.5 鏋勫缓鍒嗗伐

| 鐜 | 鐢ㄩ€? |
| --- | --- |
| Windows | `:app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.*` + 鐩稿叧 player 鍥炲綊 |
| WSL Ubuntu | 鍏ㄩ噺鍚?SMB APK锛坄build_assets/build_mpv_apk_wsl.sh`锛夛紱鐪熸満楠屾敹 |
| 鐪熸満绂荤嚎 | 鏂囨。鏍囥€岀湡鏈哄緟琛ャ€嶏紱涓嶉檷鍗曟祴/浠ｇ爜闂ㄧ |

---

## 2. 鏂囦欢缁撴瀯

```text
is.xyz.mpv.timeline/
鈹溾攢鈹€ TimelineCoordinateModel.kt   # T/d銆亁鈫攖銆佺缉鏀句腑蹇冧笉婕傘€佽竟鐣屽～鍏?鈹溾攢鈹€ ScrubStateMachine.kt         # 鐘舵€?+ seek/preview generation
鈹溾攢鈹€ ThumbnailCacheKey.kt         # 鎸囩汗閿紙鏃犲瘑鐮侊級
鈹溾攢鈹€ ThumbnailMemoryCache.kt      # 鍐呭瓨 LRU
鈹溾攢鈹€ ThumbnailDiskCache.kt        # 纾佺洏閰嶉
鈹溾攢鈹€ ThumbnailSlotPlanner.kt      # 鍙绐?宸﹀彸涓€灞忔Ы浣嶅垪琛紙浠诲姟 12锛?鈹溾攢鈹€ TimelinePreviewProvider.kt   # 鎺ュ彛 + Disabled / MainGrab
鈹溾攢鈹€ TimelineController.kt        # 鍗曚竴瀹炰緥锛氭挱鏀鹃┍鍔?/ Scrub / Seek锛涚粦瀹氳糠浣犳潯+璇﹁鍥?鈹斺攢鈹€ TimelineStripView.kt         # 鑷畾涔?View锛堜腑绾裤€佹墜鍔裤€佺粯鍒讹紱鐭潯涓庤瑙嗗浘鍏辩敤锛?
淇敼锛?- MPVActivity.kt                 # 鑿滃崟銆乼ime-pos銆佽瑙嗗浘銆佹墜鍔块攣
- PlayerMenuPopup.kt             # onEnterTimeline 鍥炶皟
- player.xml                     # 鏇挎崲 placeholder 鈫?TimelineStripView
- view_timeline_detail.xml       # 鏂板缓璇﹁鍥撅紙灞忊懖锛?- values/strings.xml + zh-rCN    # 涓枃鏂囨锛涘急鍖?coming_v2
- 鍒犻櫎/鏇挎崲 TimelinePlaceholderView 鐢ㄩ€?
```

---

## 3. 浠诲姟

### Task 1: 鍧愭爣妯″瀷锛圱DD锛?

**Files:**

- Create: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineCoordinateModel.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineCoordinateModelTest.kt`

**Interfaces:**

- Produces: `class TimelineCoordinateModel(durationSec: Double, viewportWidthPx: Float, densityPxPerSec: Float)`
  - `var playheadT: Double`锛堜腑绾挎椂闂达級
  - `fun timeToX(t: Double): Float` 鈫?`x0 + (t - T) * d`
  - `fun xToTime(x: Float): Double`
  - `fun panByDx(dxPx: Float)`锛氬唴瀹瑰彸绉?鈫?T 鍑忓皬锛堟嫋鍐呭锛?  - `fun zoomBy(factor: Float)`锛氭敼 `d`锛?*T 涓嶅彉**锛涘唴閮?clamp 鍒?`[minD, maxD]`
  - **缂╂斁涓婁笅鐣岋紙瑙勬牸 07锛?*锛歚maxD = viewportWidthPx / 10f`锛堢害 10 绉掑彲瑙侊級锛沗minD = viewportWidthPx / max(durationSec, 1e-3).toFloat()`锛堟暣鐗囧彲瑙侊級锛涙毚闇?`fun clampDensityBounds(): Pair<Float, Float>`
  - `fun visibleRange(): Pair<Double, Double>`锛氬彲瑙佹椂闂寸獥
  - `fun contentPaddingSec(): Pair<Double, Double>`锛氫娇 0 涓?duration 鍙惤涓嚎 鈫?鍚勭害 `viewportWidth/(2*d)` 绉掔┖鐧?
- [ ] **Step 1: 鍐欏け璐ユ祴璇?*

```kotlin
@Test
fun timeToX_centerIsPlayhead() {
    val m = TimelineCoordinateModel(100.0, 1000f, 10f) // d=10 px/s
    m.playheadT = 50.0
    assertEquals(500f, m.timeToX(50.0), 0.01f)
    assertEquals(600f, m.timeToX(60.0), 0.01f)
}

@Test
fun panByDx_changesT_notDensity() {
    val m = TimelineCoordinateModel(100.0, 1000f, 10f)
    m.playheadT = 50.0
    m.panByDx(20f) // 鍐呭鍙崇Щ 20px 鈫?T -= 2s
    assertEquals(48.0, m.playheadT, 0.01)
    assertEquals(10f, m.densityPxPerSec, 0.01f)
}

@Test
fun zoom_keepsPlayheadT() {
    val m = TimelineCoordinateModel(100.0, 1000f, 10f)
    m.playheadT = 40.0
    m.zoomBy(2f)
    assertEquals(40.0, m.playheadT, 0.01)
    assertEquals(20f, m.densityPxPerSec, 0.01f)
}

@Test
fun densityBounds_fullFilmToTenSeconds() {
    val m = TimelineCoordinateModel(100.0, 1000f, 10f)
    val (minD, maxD) = m.clampDensityBounds()
    assertEquals(10f, minD, 0.01f)   // 1000/100
    assertEquals(100f, maxD, 0.01f)  // 1000/10
    m.zoomBy(100f)
    assertEquals(100f, m.densityPxPerSec, 0.01f)
    m.zoomBy(0.001f)
    assertEquals(10f, m.densityPxPerSec, 0.01f)
}

@Test
fun padding_allowsBoundaryAtCenter() {
    val m = TimelineCoordinateModel(100.0, 1000f, 10f)
    val (left, right) = m.contentPaddingSec()
    assertEquals(50.0, left, 0.01)  // 1000/(2*10)
    assertEquals(50.0, right, 0.01)
    m.playheadT = 0.0
    assertEquals(500f, m.timeToX(0.0), 0.01f)
}
```

- [x] **Step 2: 璺戞祴纭 RED** 鈥?`.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.TimelineCoordinateModelTest`
- [x] **Step 3: 鏈€灏忓疄鐜?*
- [x] **Step 4: GREEN**

---

### Task 2: Scrub 鐘舵€佹満 + generation锛圱DD锛?

**Files:**

- Create: `.../timeline/ScrubStateMachine.kt`
- Test: `.../timeline/ScrubStateMachineTest.kt`

**Interfaces:**

- Produces:

```kotlin
enum class ScrubPhase { OFF, ENTERING, SCRUBBING, REQUESTING_PREVIEW, COMMITTING_SEEK, RESTORING }

data class ScrubSnapshot(
    val wasPlaying: Boolean,
    val wasMuted: Boolean,
    val speed: Double
)

class ScrubStateMachine {
    var phase: ScrubPhase
    var seekGeneration: Long
    var previewGeneration: Long
    var snapshot: ScrubSnapshot?
    fun onPointerDown(snapshot: ScrubSnapshot): Long // 鈫?ENTERING, bump seek+preview gen
    fun onEnteredScrubbing() // ENTERING鈫扴CRUBBING
    fun onMoveRequest(): Long // bump previewGeneration 鈫?REQUESTING_PREVIEW
    fun acceptPreview(gen: Long): Boolean // 鎴愬姛鍒欏洖 SCRUBBING
    fun discardIfStalePreview(gen: Long): Boolean // 涓㈠純鍚庤嫢鍦?REQUESTING 鍒欏洖 SCRUBBING
    fun onPointerUp(): Long // 鈫?COMMITTING_SEEK, bump seekGeneration
    fun acceptSeekFrame(gen: Long): Boolean
    fun discardIfStaleSeek(gen: Long): Boolean
    fun onSeekFrameConfirmed() // 鈫?RESTORING
    fun onSeekFailed() // 淇濈暀鍙噸璇曪紱鍙洖 SCRUBBING 鎴栫粡 RESTORING 瀹夊叏閫€鍑?    fun onCancel() // CANCEL/鍏宠瑙嗗浘/destroy 鈫?缁?RESTORING 鍥?OFF 骞舵仮澶?snapshot
    fun onRestored() // 鈫?OFF
}
```

- [x] **Step 1: 澶辫触娴嬭瘯** 鈥?杩囨湡 preview/seek 涓㈠純锛汣ANCEL锛汼eek 澶辫触锛汻EQUESTING鈫擲CRUBBING锛涘畬鏁?OFF鈫掆€︹啋OFF
- [x] **Step 2: RED**
- [x] **Step 3: 瀹炵幇**
- [x] **Step 4: GREEN**

---

### Task 3: 缂╃暐鍥剧紦瀛橀敭 + 鍐呭瓨 LRU锛圱DD锛?

**Files:**

- Create: `ThumbnailCacheKey.kt`, `ThumbnailMemoryCache.kt`
- Test: `ThumbnailCacheKeyTest.kt`, `ThumbnailMemoryCacheTest.kt`

**Interfaces:**

```kotlin
data class ThumbnailCacheKey(
    val connectionId: String, // rootId 鎴?"local"锛涚姝㈠惈瀵嗙爜
    val share: String,
    val pathRedacted: String, // PathRedactor.redact 鍚庤矾寰?    val sizeBytes: Long,
    val mtimeMs: Long,
    val densityBucket: Int,   // 缂╂斁绛夌骇閲忓寲
    val timeBucketSec: Long,  // 鏃堕棿妗?    val outW: Int,
    val outH: Int
) {
    fun fingerprint(): String // 绋冲畾鍝堝笇瀛楃涓诧紝鏂█涓嶅惈 ":" 瀵嗙爜褰㈡€?}

class ThumbnailMemoryCache(maxEntries: Int = 48, maxBytes: Long = 24L * 1024 * 1024) {
    fun get(key: ThumbnailCacheKey): Any? // 娴嬭瘯鐢ㄥ崰浣嶅璞★紱瀹炵幇鍙敤 Bitmap 鍖呰
    fun put(key: ThumbnailCacheKey, value: Any, byteSize: Int)
    fun size(): Int
}
```

- [ ] **Step 1: 娴嬭瘯** 鈥?鎸囩汗鍙樺寲閿笉鍚岋紱閿瓧绗︿覆鏃?password锛汱RU 娣樻卑锛涜秴 maxBytes 娣樻卑
- [ ] **Step 2鈥?: RED鈫掑疄鐜扳啋GREEN**

---

### Task 4: 纾佺洏缂撳瓨閰嶉锛圱DD锛?

**Files:**

- Create: `ThumbnailDiskCache.kt`锛堢函閫昏緫锛氳矾寰勫懡鍚?+ 閰嶉瑁佸壀鍒楄〃锛孖/O 鍙敞鍏ワ級
- Test: `ThumbnailDiskCacheTest.kt`

**Interfaces:**

```kotlin
interface FileOps {
    fun listFiles(): List<DiskEntry> // path, bytes, lastAccessMs
    fun delete(path: String)
}
data class DiskEntry(val path: String, val bytes: Long, val lastAccessMs: Long)

class ThumbnailDiskCache(private val ops: FileOps, private val quotaBytes: Long = 80L * 1024 * 1024) {
    fun fileNameFor(key: ThumbnailCacheKey): String
    fun enforceQuota() // 鎸?lastAccess 鍗囧簭鍒犲埌閰嶉鍐?}
```

- [ ] RED鈫扜REEN锛氳秴閰嶉鍒犻櫎鏈€鏃э紱fileName 绋冲畾涓旀棤鍑嵁

---

### Task 3b: 缂╃暐鍥炬Ы浣嶈皟搴︼紙TDD锛屼换鍔?12锛?

**Files:**

- Create: `ThumbnailSlotPlanner.kt`
- Test: `ThumbnailSlotPlannerTest.kt`

**Interfaces:**

```kotlin
data class ThumbSlot(val timeBucketSec: Long, val tCenter: Double)

class ThumbnailSlotPlanner(
    private val slotWidthPx: Float = 80f
) {
    /** 鍙绐?+ 宸﹀彸鍚勪竴灞忥紱闈?Scrub 鏃剁敱 Controller 鍛ㄦ湡鎬ц皟鐢?*/
    fun plan(model: TimelineCoordinateModel): List<ThumbSlot>
}
```

- [ ] 娴嬭瘯锛歚plan` 瑕嗙洊 `visibleRange`骞跺乏鍙冲悇鎵╀竴灞忓搴﹀搴旂鏁帮紱妲戒綅鎸?`timeBucket` 鍘婚噸
- [ ] Controller锛氶潪 Scrub 鏃舵寜 plan **浠?*鏌ュ唴瀛?纾佺洏锛涙湭鍛戒腑鐢诲崐閫忔槑鍗犱綅锛?*绂佹** MainGrab seek 涓诲疄渚嬶級锛汼crub 鏃朵紭鍏堥瑙?gen锛涗粎褰撳墠 `time-pos` 闄勮繎鍙『鎵嬬紦瀛樹竴甯?

---

### Task 5: TimelineStripView + 鎵嬪娍闅旂

**Files:**

- Create: `TimelineStripView.kt`, `res/layout` 鏇存柊 `player.xml`
- Modify: `MPVActivity.kt`锛堣Е鎽歌浆鍙戯級銆佸彲閫夎交閲忔祴璇?`TimelineGestureLockTest.kt`锛堢函鐘舵€侊級

**琛屼负:**

- `TimelineStripView.onTouchEvent` 娑堣垂鎵嬪娍骞?`requestDisallowInterceptTouchEvent(true)`锛堥潪鐖剁骇 onIntercept锛?- 鍗曟寚妯粦 鈮?trigger锛歚panByDx` + Scrub锛涜糠浣犳潯鍗曞嚮 &lt; trigger锛氫粎鍥炶皟寮€璇﹁鍥?- 鍙屾寚鎹忓悎锛歚zoomBy`锛?*浠呰瑙嗗浘**锛夛紱杩蜂綘鏉″拷鐣?pinch
- `gestureLocked=TIMELINE` 鑷?UP/CANCEL锛沗MPVActivity` player listener 鏌ラ攣锛涜瑙嗗浘鍏ㄥ睆鏃跺睆钄?player 鎵嬪娍
- 缁樺埗锛氫腑绾裤€佹Ы浣嶏紙缂撳瓨 Bitmap / 鍗婇€忔槑鍗犱綅 + 鍒诲害锛夈€侀灏剧┖鐧?
- [ ] 瀹炵幇 View + 鏇挎崲 placeholder锛沗TimelineGestureLock` 鍗曟祴

---

### Task 6: TimelineController + 棰勮 Provider + Seek 鎻愪氦

**Files:**

- Create: `TimelineController.kt`, `TimelinePreviewProvider.kt`
- Modify: `MPVActivity.kt`

**ENTERING锛堝榻?08锛?** 璁板綍 `ScrubSnapshot` 鈫?`paused=true` + `mute=true`锛堟垨 volume=0锛夆啋 鏄剧ず棰勮灞?閬僵 鈫?`onEnteredScrubbing()`锛涜 `userIsOperatingTimeline=true`

**鎭㈠椤哄簭 RESTORING锛?8锛?**

1. 淇濇寔鏆傚仠+闈欓煶锛沗cancelAll()` 棰勮  
2. 缁?`MpvCommandGate`锛歚seek absolute+exact`  
3. EventObserver锛歚time-pos` 瀹瑰樊 + SEEK/PLAYBACK_RESTART 纭 `seekGeneration`锛涜秴鏃朵粛杩?RESTORING  
4. 闅愯棌棰勮灞?閬僵锛岀‘璁や富 Surface 宸叉樉绀?
5. 鎭㈠ mute 鈫?鎭㈠ `speed` 鈫?鑻?`wasPlaying` 鍒?play 鈫?`onRestored()` / 娓呴攣  
浠绘剰 CANCEL/澶辫触/destroy **蹇呴』**璧板畬 RESTORING

**棰勮:**

```kotlin
interface TimelinePreviewProvider {
    fun request(gen: Long, t: Double, outSize: Int, cb: (gen: Long, bitmap: Any?) -> Unit)
    fun cancelAll()
    fun release()
}
class DisabledPreviewProvider : TimelinePreviewProvider // 绔嬪嵆 cb(gen, null)锛孶I 淇濈暀鏈€杩戝抚
class MainGrabThumbnailProvider(...) // 宸ヤ綔绾跨▼ + Gate锛歬eyframes + grabThumbnail锛沀I 绾跨▼鏍￠獙 gen
// V2 涓嶅疄鐜?SecondaryMpvPreviewProvider
```

- [ ] Controller 椹卞姩鐘舵€佹満锛涙挱鏀炬椂 `playheadT = time-pos`锛堥潪 Scrub 涓旈潪 scrubActive锛?- [ ] 璇﹁鍥炬墦寮€/鍏抽棴锛汼crub 閬僵涓荤敾闈?- [x] `onPointerUp` 鈫?`cancelAll()` 鈫?exact seek锛涙櫄鍒?preview 涓€寰?discard
- [ ] **Seek 澶辫触**锛歚onSeekFailed()` 鈫?淇濈暀棰勮+Toast `timeline_seek_failed`锛涗粛椤昏兘閫€鍑哄埌鍙仮澶嶇姸鎬侊紱SeekBar 鍙敤
- [ ] 鍗曟祴/浠櫒锛歅rovider 鎶涢敊鍚?SeekBar 浠嶅彲 `absolute+exact` commit

---

### Task 7: 鑿滃崟鍏ュ彛 + 璇﹁鍥?+ 鏂囨

**Files:**

- Modify: `PlayerMenuPopup.kt` 鈥?`Callbacks.onEnterTimeline()`
- Create: `view_timeline_detail.xml`锛堥《鏍忋€屾椂闂寸嚎銆? 澶ф潯 + 鍏抽棴锛?- Modify: `strings.xml` / `values-zh-rCN`锛歚timeline_title`銆乣timeline_unavailable`锛沗timeline_coming_v2` 浠呮€诲紑鍏冲叧闂椂浣跨敤

- [ ] 鑿滃崟鎺ョ湡瀹炵幇
- [ ] 涓枃纭紪鐮佹娊鏌ラ€氳繃

---

### Task 8: 鍗曟祴濂椾欢 + 鍥炲綊

- [ ] `.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.timeline.*`
- [ ] `.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.player.SeekControllerTest`
- [ ] `.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.player.GestureZoneTest`
- [ ] `.\gradlew.bat :app:testDefaultDebugUnitTest --tests is.xyz.mpv.player.SpeedPresetsTest`
- [ ] 鎵嬪伐/鐪熸満锛堣澶囧湪绾匡級锛氳棰戝尯 1/3 妯粦 Seek銆佸弻鍑昏烦杞笉閫€鍖栵紱纭 `TouchGestures`/`GestureZone` 璺緞鏈鏀瑰潖锛堥暱鎸夊€嶉€熼潪鏈垏鐗囷級
- [ ] 鏈熸湜锛氬叏閮?GREEN

---

### Task 9: 鏂囨。鍚屾锛堚懄锛変笌 commit锛堚懅锛?

- [ ] 鏇存柊 `docs/design/23`銆乣19`銆乣27`銆佹湰璁″垝 checkbox
- [ ] commit 浠?docs锛涗腑鏂?message锛涗笉 push锛涗唬鐮佽矾寰勫啓鏄庡湪 23

---

## 4. 楠屾敹瀵圭収锛圖oD锛?

| 椤? | 楠岃瘉 |
| --- | --- |
| 涓嚎妯″瀷 | 鍗曟祴 + 鎷栧姩鏀?T / 缂╂斁 T 涓嶆紓锛沗maxD=viewport/10`銆乣minD=viewport/duration` |
| Scrub + exact | 鏉炬墜鍚?absolute+exact锛沢eneration 涓㈠純鍗曟祴 |
| ENTERING 鍓嶇疆 | pause+mute+棰勮灞傚彲瑙佸悗鎵嶈繘 SCRUBBING |
| Seek 澶辫触 | 淇濈暀棰勮+閲嶈瘯 Toast锛汼eekBar 浠嶅彲鐢? |
| 缂╃暐鍥?闄嶇骇 | 妲戒綅 plan 鍗曟祴锛涚紦瀛橀敭锛涢瑙堝け璐ヤ繚鐣欐渶杩戝抚锛汼eekBar 鍙敤 |
| 鎵嬪娍闅旂 | NONE/VIDEO/TIMELINE/SEEKBAR锛?/3 涓庡弻鍑讳笉閫€鍖栵紱杩蜂綘鏉″崟鍑烩墵Scrub |
| 鍙岃鍥? | 鍗曚竴 Controller锛涜瑙嗗浘涓讳氦浜掞紱搴曟爮杩蜂綘鏉′簰鏂? |
| 瀵嗙爜 | 缂撳瓨閿?鏃ュ織鏃犲瘑鐮侊紱PathRedactor |
| 涓枃 | 鏂版枃妗堝湪 strings |

---

## 5. V2 瀹¤鍒掑悎骞讹紙鈶?鍚庡～鍐欙級

### 5.1 鑼冨洿瀹★紙[瀹¤鍒?鑼冨洿瓒婄晫](54818626-a091-4eb8-a7d3-244c152279f1)锛?

- 缁撹锛歚PASS_WITH_FIXES`锛汣ritical=0锛汭mportant I1鈥揑5 宸插苟鍏ヤ笂鏂囷紙Task 3b銆佸瘑搴︿笂涓嬬晫銆乀ask 8 鎵嬪娍鍥炲綊銆丼eek 澶辫触銆佸弻瑙嗗浘鑱岃矗銆佹帓闄も懗/楂樻竻鍚庡彴锛?- [x] 鑼冨洿瀹￠€氳繃锛堟棤 V1.5 瓒婄晫锛汭1鈥揑5 宸蹭慨璁級

### 5.2 鏋舵瀯瀹★紙[瀹¤鍒?鍙屽疄渚嬫灦鏋刔(b43506a5-e37a-46de-9303-8920579bc6e2) + [瀹¤鍒?鏋舵瀯鍙屽疄渚媇(e4885689-edb8-4064-8390-0a74e08c3632)锛?

- 涓よ矾缁撹鍧囦负 `PASS_WITH_FIXES`锛汣ritical 宸插苟鍏?搂1.3/搂1.4/Task 3b/5/6锛?  - 闈?Scrub 绂?MainGrab seek锛沗MpvCommandGate`锛沗userIsOperatingTimeline` 浜掓枼锛涗富鐢婚潰閬僵锛汦ventObserver 纭 seek锛泂econdary 缂栬瘧鏈熸锛涘～妲戒粎缂撳瓨/鍗犱綅锛汻ESTORING 蹇呰揪锛涘伐浣滅嚎绋?grab
- [x] 鏋舵瀯瀹￠€氳繃锛堝弻瀹炰緥榛樿鍏?+ 涓婇檺鍐欐锛汣 椤瑰凡淇锛?

### 5.3 鎵嬪娍/鐘舵€佹満瀹★紙[瀹¤鍒?鎵嬪娍鐘舵€佹満](8b6fc0f2-e24c-45e8-9c02-bbc29be9f072)锛?

- 缁撹锛歚PASS_WITH_FIXES`锛汣1/C2 + I1鈥揑5 宸插苟鍏?搂1.4銆乀ask 2/5/6/8锛堣糠浣犳潯璇箟銆佸洓鎬侀攣銆乧ancel/fail銆佹崗鍚堜粎璇﹁鍥俱€侀暱鎸夊€嶉€熼潪鍩虹嚎锛?- [x] 鎵嬪娍/鐘舵€佹満瀹￠€氳繃
- [x] **璁″垝鎵瑰噯锛屽彲杩涘叆鈶?*锛堢敤鎴蜂笉鍦ㄧ嚎锛歅HASE-WORKFLOW 鍚堝苟鍚庣户缁級

---

## 6. V3 手势复审补丁（2026-07-16）

来源：[审计划-手势状态机](664ec6de-de25-4891-9029-ae9ec519a320) · 结论 `PASS_WITH_FIXES`（Critical=0）。

### 修订（Important → 实现/验收须遵守）

| ID | 条文 |
| --- | --- |
| I1 | **Task 5 四态锁对称**：`SeekBar.onStartTrackingTouch`→`SEEKBAR`；`player` DOWN→`VIDEO`；`TimelineStripView` 在 `VIDEO\|SEEKBAR` 时忽略；UP/CANCEL→`NONE`。 |
| I2 | **Task 6 阶段**：`cancelAll` + `absolute+exact` 属 `COMMITTING_SEEK`；帧确认后才进 `RESTORING`。顺序：确认帧 → 隐藏预览/主 Surface 可见 → 恢复 mute →（可选 speed）→ play。 |
| I3 | **§1.1 / 任务 14**：删除「长按倍速不退化」。本切片不实现长按倍速；回归基线仅 `GestureZone` 1/3 + 双击 `SeekFixed` + 横滑 Seek（相对文档 19 任务 14 的缩窄）。 |
| I4 | **捏合不进 Scrub**：详视图双指 `zoomBy` 不得 `onPointerDown`/pause/mute/bump seek gen；仅改密度 `d`。 |
| I5 | **底栏命中区**：`player.xml` 迷你条与 `playbackSeekbar` 命中不重叠（margin/高度），避免底栏双 Seek。 |

<!-- markdownlint-enable MD038 -->

### Nice（不阻塞）

- N1：`onSeekFailed` 可重试时回 `SCRUBBING`；关详视/destroy 走 `onCancel`→RESTORING（实现已优先 abort 恢复释锁，可保留）。
- N2：08 `RECONNECTING`×Scrub 留 V2.1。

- [x] 手势复审 Important 已写入本计划 V3（实现侧大部分已落地；I5 命中区与 I1 对称接线以代码/真机再核）。
