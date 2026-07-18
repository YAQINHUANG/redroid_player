## VERDICT

**CONDITIONAL GO（修订后执行）**

基线已验证：`local.properties` 存在，`gradlew :app:testDefaultDebugUnitTest` **BUILD SUCCESSFUL**。架构方向与 V1-UI-2 一致，Task 0→1–3→4→5 波次合理。但在 **PathRedaction TDD 用例缺失**、**Task 1 测试片段不可编译**、**Task 11 安全门禁过弱** 三处未修前，RED→GREEN 与安全验收存在假绿风险。

---

## Critical（必须修）

### C1. Task 2 PathRedaction：规则与样例实现不一致，且无 RED 用例

**问题：**
- §1.2 / Task 2 Rules 要求剥离 `encrypted` 字段、`nassmb://smb/***/…` 假 URI 脱敏；样例 `PathRedaction.kt` 仅处理 `user:pass@` 与 query `password=`，**未覆盖** encrypted JSON、`smb://` 凭证路径。
- Task 2 仅写「断言密码永不出现在输出」，**无具体 `@Test` 方法名与输入/期望**，RED 步骤不可机械执行。
- 现有 `SmbUriBuilder` 产出 `nassmb://smb/r<id>/path` **不含凭证**；TDD 须覆盖防御性场景（用户粘贴 `smb://user:secret@host/share`、query 参数、实体序列化误传），否则测绿不代表 HUD 安全。

**影响：** Task 5 Step 3「单元测已覆盖红线」无法成立；实现者会按样例抄完即绿，漏掉 §1.2 承诺。

### C2. Task 1 `store_roundTrip` 测试片段不可编译

**问题：** 计划写 `DecodeMode.parse` 注释占位，实现用 `fromPrefsValue`；`store_roundTrip` 无 `DecodeModeStore` 可测设计（需 Robolectric 或抽纯函数 `toPrefsValue()`）。

**影响：** 直接复制 Step 1 无法 RED，违背 TDD 门禁。

### C3. Task 11 安全扫描不足以兑现「密码不进 HUD/日志」

**问题：**
- 仅 `grep Log.*(pass|password|encryptedPass)` **漏检**：`toString()`、`"$entity"`、`smb_pass`/`KEY_PASS`、`Toast` 拼接、Native `ALOG*`（V1-UI-2 已有 `adb logcat` 验收）。
- Task 8 编辑走既有 `SmbConfigActivity`，其将明文写入 default `SharedPreferences`（`KEY_PASS`），与 `docs/design/11-Native层与SMB设计.md` §安全「P0 明文不得迁入 V1」冲突；计划未标注为已知债或迁移路径。

**影响：** 切片结束可过 grep 但仍存在明文 prefs / logcat 泄露路径。

---

## Important（强烈建议修）

### I1. HUD SMB 行架构未定义清

§2.3 要求 **host:port + 连接态**，Task 2 却只做 `PathRedaction.redact(fullPath)`。应对 `nassmb://smb/r1/...` 用 `SmbUriBuilder.parse` + `ManualSmbRootDao.getById` 拼 **host:port**；**禁止**把 `encryptedPass` 或解密密码传入 `DiagnosticsSnapshot`。

### I2. 并行表缺 `AndroidManifest.xml` 串行约束

Task 7/8/10 均可能注册 Activity；「Task 6/8/10 layout 可并行」对 layout 成立，**Manifest 须单 agent 串行合并**（建议 8→10→7 或统一 Manifest 子任务）。

### I3. Task 4 未明示扩展 `PlayerMenuPopup.Callbacks`

当前接口仅有 `onAudioTracks/onSubtitles/onAspectRotate/onPlaylist`；Task 4/5 需增 `onDecodeMode()`、`onDiagnostics()`，否则 4→5 接线歧义。

### I4. Task 7「手势 seek 时长 10/30/60」与代码不符

`pref_gestures.xml` **无** seek 时长 ListPreference（仅有 `seek_gesture_smooth` 与 gesture 映射）。计划写「确认已有，若无则补」过模糊——应明确 **本切片新增** 或 **移出范围**。

### I5. HUD 行数不一致

§2.3 列 **6** 字段（含 SMB），Task 5 Step 1 写「**5 行**」——layout/测试会对不齐。

### I6. Task 11 应复用 V1-UI-2 logcat 验收

源码 grep 不能替代运行时验收；应纳入 Task 11 Step 4/验收表 #9。

---

## Minor

- Task 1 注释 `DecodeMode.parse` vs 实现 `fromPrefsValue` 命名不统一。
- §5 波次末尾「⑦⑧」未在正文定义（推测为文档/commit 内环，建议脚注）。
- `DiagnosticsSnapshotTest` 无 `formatMbps` 边界用例（0、负数、极大值）。
- Task 3 `withSortOrders` 未处理缺失 id / 重复 id（可测异常或文档化前置条件）。

---

## 可粘贴修订

### 修订 A — 替换 Task 1 Step 1 测试块

```markdown
- [ ] **Step 1: 失败测试**（纯 JVM，不依赖 Robolectric）

```kotlin
@Test fun auto_mapsToChain() {
    assertEquals("vaapi,mediacodec,mediacodec-copy,no", DecodeMode.AUTO.toHwdecProperty())
}
@Test fun software_isNo() {
    assertEquals("no", DecodeMode.SOFTWARE.toHwdecProperty())
}
@Test fun fromPrefsValue_roundTrip() {
    for (mode in DecodeMode.entries) {
        assertEquals(mode, DecodeMode.fromPrefsValue(mode.toPrefsValue()))
    }
}
@Test fun unknownPrefsValue_fallsBackToAuto() {
    assertEquals(DecodeMode.AUTO, DecodeMode.fromPrefsValue(null))
    assertEquals(DecodeMode.AUTO, DecodeMode.fromPrefsValue("legacy-boolean"))
}
```

`DecodeModeStore` 仅做 Android 薄封装（读/写 `decode_mode`）；持久化 round-trip 由 `toPrefsValue()` + `fromPrefsValue()` 覆盖。
```

### 修订 B — 替换 Task 2（PathRedaction TDD 完整 RED 清单）

```markdown
### Task 2: PathRedaction + DiagnosticsSnapshot（TDD）

**PathRedaction 规则（按优先级）：**
1. `null`/blank → `"—"`
2. URI authority `user:pass@` → `***:***@`（含 `smb://`）
3. query `password|passwd|pass=` → 值替换为 `***`（仅匹配 `key=value` 形态）
4. JSON/调试串中的 `"encryptedPass":"…"` → `"encryptedPass":"***"`
5. 洁净 `nassmb://smb/r<id>/…` **原样保留**（无凭证嵌入）
6. **禁止**对 `SmbRootEntity` 整体 `toString()` 后展示；HUD SMB 行不走 full-path redaction

**Step 1: 失败测试（PathRedactionTest.kt）**

```kotlin
@Test fun cleanNassmb_unchanged() {
    val u = "nassmb://smb/r1/Movies/a.mkv"
    assertEquals(u, PathRedaction.redact(u))
}
@Test fun smbUserPass_inAuthority_redacted() {
    val u = "smb://admin:Secret123@192.168.1.10/share/movie.mkv"
    val r = PathRedaction.redact(u)
    assertFalse(r.contains("Secret123"))
    assertTrue(r.contains("***"))
}
@Test fun queryPassword_redacted() {
    assertEquals("http://x/?password=***", PathRedaction.redact("http://x/?password=abc"))
}
@Test fun encryptedPassJson_redacted() {
    val s = """{"host":"h","encryptedPass":"cipherblob"}"""
    val r = PathRedaction.redact(s)
    assertFalse(r.contains("cipherblob"))
    assertTrue(r.contains("encryptedPass"))
}
@Test fun redact_neverContainsKnownSecret() {
    val secret = "SuperSecret99"
    val inputs = listOf(
        "smb://u:$secret@host/s/f.mkv",
        "http://h?pass=$secret",
        """{"encryptedPass":"$secret"}"""
    )
    inputs.forEach { assertFalse(PathRedaction.redact(it).contains(secret)) }
}
```

**DiagnosticsSnapshotTest.kt**

```kotlin
@Test fun formatMbps_oneDecimal() {
    assertEquals("8.0 Mbps", DiagnosticsSnapshot.formatMbps(1_000_000L))
}
@Test fun smbStatus_usesHostPortOnly() {
    val snap = DiagnosticsSnapshot(/* path=nassmb..., host=192.168.0.1, port=445, connected=true */)
    assertFalse(snap.formatSmbLine().contains("encryptedPass"))
}
```

- [ ] **Step 2–4:** RED → 实现 → GREEN；**全部 PathRedactionTest 先于** Task 5 HUD 接线。
```

### 修订 C — Task 5 Step 3 补强

```markdown
- [ ] **Step 3:** filepath / 媒体路径绑定前 **必须** `PathRedaction.redact()`；SMB 行用 `DiagnosticsSnapshot.formatSmbLine()`（host:port + 状态），**禁止**绑定 `encryptedPass`、解密密码、`SmbRootEntity` 原始字段
- [ ] **Step 3b:** Code review 检查 `DiagnosticsHudController` / `MediaInfoDialog` 无 password 字段入参
```

### 修订 D — §5 并行与禁区（追加）

```markdown
| 可并行 | 禁并行 |
|---|---|
| Task 1–3 纯逻辑（Task 3 改 DAO 时仅单 agent） | 多 agent 改 `MPVActivity.kt` / `PlayerMenuPopup.kt` / `player.xml` |
| Task 6/8/10 **仅新建 layout/xml** | **`AndroidManifest.xml` 注册 Activity（Task 7/8/10 须串行或指定 Manifest owner）** |
| — | Task 4→5 串行接线 Activity |
| — | Task 8 编辑 SMB 根：**不得**经 `SmbConfigActivity` 明文 `KEY_PASS` 路径持久化；须复用 `ManualSmbRootDao` + `KeystoreCrypto`（或 Task 8 子步先迁移编辑页） |
```

### 修订 E — Task 4 追加 Callbacks 变更

```markdown
- [ ] **Step 0:** 扩展 `PlayerMenuPopup.Callbacks`：`onDecodeMode()`、`onDiagnostics()`；移除 menu 内 Toast 硬编码
- [ ] **Step 1–3:** …（余下不变）
```

### 修订 F — 替换 Task 11 Step 1 + 验收 #9

```markdown
- [ ] **Step 1 静态扫描：**
  - `rg -i "Log\.(d|i|w|e|v).*?(pass|password|encryptedPass|smb_pass|KEY_PASS)" github/mpv-android/app/src/main`
  - `rg "encryptedPass" github/mpv-android/app/src/main/java --glob '*Hud*' --glob '*Diagnostic*' --glob '*MediaInfo*'` → 期望 0（除 import/注释）
  - 禁止 `Toast`/`setText` 拼接含 `passEdit.text` 或解密结果
- [ ] **Step 1b 运行时（有真机/Redroid 时必做，否则记「待用户」）：**
```bat
adb logcat -c
REM 播放 SMB 根 ≥1min，开 HUD + 媒体信息
adb logcat -d | findstr /i "password passwd secret credential smb_pass SuperSecret"
REM 期望：无真实密码；HUD/MediaInfo 目视无明文
```
```

### 修订 G — Task 7 手势时长（二选一，建议 A）

```markdown
**手势 seek 时长：** 本切片 **不纳入**（V3.5 原型未绑定具体 pref key；`pref_gestures.xml` 无此项）。Task 7 删除「10/30/60」表述，仅验证既有 gesture 项可保存。

<!-- 若产品坚持纳入，改为： -->
- 新增 pref key `seek_gesture_seconds`，ListPreference 10/30/60，默认 10；MPVActivity 水平 seek 读取该值。
```

---

## RED→GREEN 可执行性速查

| Task | 可执行 | 说明 |
|------|--------|------|
| 0 | ✅ | 已验证 GREEN |
| 1 | ⚠️→✅ | 按修订 A 可 RED；现稿 `store_roundTrip` 不可编译 |
| 2 | ⚠️→✅ | 按修订 B 可 RED；现稿无失败测试 |
| 3 | ✅ | `SmbRootOrder` 纯函数 TDD 清晰 |
| 4–5 | ✅ | 串行；需修订 E + I1 |
| 6–10 | ✅ | UI 任务；Manifest 并行风险见 I2 |
| 11 | ⚠️→✅ | 按修订 F 才可兑现密码红线 |

---

**结论：** 计划骨架可用，**安全与 TDD 细节未达可机械执行标准**。合并修订 A/B/D/F 后批准执行；Task 8 与 `SmbConfigActivity` 明文 prefs 的冲突须在开工前选定「迁移编辑页」或「本切片仅列表/删/排、编辑延后」以免验收 #9 假通过。

[REDACTED]