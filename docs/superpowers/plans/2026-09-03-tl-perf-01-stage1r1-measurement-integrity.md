# TL-PERF-01 Stage 1R1 实施计划

**修订历史:**

- V1 (2026-09-03): 根据 Web A 对 Review SHA `cb2d973b03b0708550a03928150d60d040ee0ccc` 的 3 个 Required finding，建立测量完整性、窗口并发边界和 Canvas 热路径整改计划。
- V2 (2026-09-03): 完成本地 Stage 1R1 实现并以 `40c5113` 提交推送；记录全量 QA/Debug/assemble 结果和浏览器运行时阻断，HWC/Composer 与有效逐帧链路仍延期。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 修复 TL-PERF-01 Stage 1 的 3 个 Required 问题，使本地测量结果对身份、窗口边界、计数一致性和默认 Canvas 热路径保持可审计且 fail-closed。

**Architecture:** 将运行身份拆成可验证的 expected/observed 字段，Registry 结果使用不可伪造空值的类型化 run context，并让 Metrics 只接收与当前窗口绑定的 reconciliation。Metrics 使用带 generation 的窗口状态、writer admission 和 seal/drain 保护生命周期；每个渲染模式缓存唯一 resolution，默认 Canvas 不再解析时分配对象。

**Tech Stack:** Kotlin、Android/JVM unit test、Robolectric、JUnit 4、`AtomicLong`/`AtomicLongArray`/`AtomicInteger`、现有 Gradle 工具链。

**Spec:** `docs/superpowers/plans/2026-08-27-tl-perf-01-measurement-foundation.md` 第 3 节，以及 Web A C8 主审固定输出中的 `REQUIRED-01`、`REQUIRED-02`、`REQUIRED-03`。

## Global Constraints

- 只修改 Timeline 测量类、最小 View 接入和对应 JVM/Robolectric 测试；不修改 Native/JNI、SMB、第三方仓、播放/解码/seek、Docker、ADB、Redroid、scrcpy、5556、NAS 或用户媒体。
- HWC/Composer 实际呈现和有效逐帧合成证据保持 `DEFERRED / NOT_RUN`，不因本地测试升级为 PASS。
- 默认 `CANVAS_A` 行为保持不变；测量对象为 `null` 时不增加默认 Canvas 每帧对象构造。
- 测量窗口未启动、已停止、已 reset 或身份/证据不完整时必须 fail-closed；不得用 `PASS` 字符串、裸 Boolean、零帧或零值填补缺失证据。
- 测试先 RED 后 GREEN；并发回归使用 `CountDownLatch` 等确定性同步，不使用 `Thread.sleep()` 或随机循环制造竞态。
- 保留当前工作区既有 `docs/design/06-产品需求规格PRD.md` 修改和所有未跟踪 Stage 0C 工件；禁止 `git add -A`。

---

### Task 1: 身份绑定与 Registry 结构化完整性

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetricSnapshot.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetricRegistry.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetrics.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineMetricsTest.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineMetricRegistryTest.kt`

**Interfaces:**

- `TimelineApkRole.TIMELINE_QA_SEAM` 是固定角色枚举；`TimelineRunIdentity` 使用 expected/observed repository、branch、compare base、scope、freeze、Review SHA、Source Tree、audit/APK Git Head、typed role、salted device/sample hash 和 `TimelineRunContext`。
- `TimelineRunIdentity.bindingComplete` 只由字段非空、expected/observed 相等、audit Git Head 等于 APK Git Head、Review SHA 等于 APK Git Head、Source Tree 相等以及固定 role 推导；不接受调用方传入 `currentHeadApkBindingStatus`。
- `TimelineRunIdentity.formalEvidenceComplete` 固定为 `false`，因为当前切片没有可信 Surface/provenance/HWC 证据；它不接受 Boolean 参数。
- `TimelineRunContext.from(value)` 只接受首字符为字母或数字、长度 3 至 64、字符为字母数字、`.`、`_` 或 `-` 的非空 context；`TimelineRegistryResult` 和 `TimelineRegistryReconciliation` 使用该类型。
- `TimelineMetrics.start(runContext: TimelineRunContext? = null)` 保存当前窗口 context；`snapshot(identity, reconciliation)` 仅在 reconciliation 完整且与窗口 context 相等时设置 `requiredCasesStructurallyComplete=true`。
- 测试 seam 的精确签名为 `internal fun withAdmittedWriterForTest(block: () -> Unit)`；它只为确定性生命周期竞态测试保持一个已经准入的 writer，不改变生产调用路径。
- `TimelineRegistryReconciliation` 和 `TimelineMetricSnapshot` 的构造函数只允许本模块工厂/实现创建；调用方只能获得 `reconcile()` 或 `snapshot()` 的结果，不能直接填写 `complete=true`。

- [x] **Step 1: 写身份与结构化绑定的失败测试**

在 `TimelineMetricsTest.kt` 增加以下行为断言：

```kotlin
@Test
fun mismatchedGitHeads_cannotCompleteIdentity() {
    assertFalse(validIdentity().copy(apkBuildGitHead = "git-b").bindingComplete)
}

@Test
fun zeroFrameWindow_isNotLocallyComplete() {
    val metrics = TimelineMetrics()
    val context = TimelineRunContext.from("run-a")
    assertTrue(metrics.start(context))
    assertTrue(metrics.stop())

    val snapshot = metrics.snapshot(validIdentity(context), fullReconciliation(context))

    assertFalse(snapshot.localContractComplete)
    assertFalse(snapshot.complete)
}

@Test
fun completeRegistry_isStructuralOnly_andCannotBecomeFormalPass() {
    val metrics = TimelineMetrics()
    val context = TimelineRunContext.from("run-a")
    assertTrue(metrics.start(context))
    val start = metrics.beginFrame()
    metrics.endFrame(TimelineActualRenderer.CANVAS_A, start)
    assertTrue(metrics.stop())

    val snapshot = metrics.snapshot(validIdentity(context), fullReconciliation(context))

    assertTrue(snapshot.requiredCasesStructurallyComplete)
    assertTrue(snapshot.localContractComplete)
    assertFalse(snapshot.formalEvidenceComplete)
    assertFalse(snapshot.complete)
}
```

测试辅助方法固定如下，必须真实构造所有 expected required IDs 和完整身份字段；不得用手写 `PASS` 状态替代身份绑定：

```kotlin
private fun validIdentity(
    context: TimelineRunContext = TimelineRunContext.from("run-a"),
) = TimelineRunIdentity(
    runContextIdentity = context,
    expectedRepository = "YAQINHUANG/redroid_player",
    observedRepository = "YAQINHUANG/redroid_player",
    expectedBranch = "codex/tl-perf-01-stage1-20260903",
    observedBranch = "codex/tl-perf-01-stage1-20260903",
    expectedCompareBaseGitHead = "base",
    observedCompareBaseGitHead = "base",
    expectedScopeX = "scope-x",
    observedScopeX = "scope-x",
    expectedFreezeReference = "freeze",
    observedFreezeReference = "freeze",
    expectedReviewGitHead = "git-a",
    evidenceAuditGitHead = "git-a",
    apkBuildGitHead = "git-a",
    expectedSourceTreeIdentity = "tree-a",
    apkSourceTreeIdentity = "tree-a",
    apkRole = TimelineApkRole.TIMELINE_QA_SEAM,
    deviceIdHash = "device-a",
    sampleIdHash = "sample-a",
)

private fun fullReconciliation(context: TimelineRunContext) =
    TimelineMetricRegistry.reconcile(
        TimelineMetricRegistry.expectedRequiredTestIds().map {
            TimelineRegistryResult(it, context, TimelineCaseVerdict.PASS)
        },
        context,
    )
```

还必须增加 `TimelineRunContext.from(" ")` 抛出 `IllegalArgumentException` 的测试，以及使用另一个 context 的完整 reconciliation 传入当前窗口时 `requiredCasesStructurallyComplete=false` 的测试。

- [x] **Step 2: 运行定向测试确认 RED**

运行：

```powershell
Set-Location github/mpv-android
.\gradlew.bat :app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.TimelineMetricsTest' --tests 'is.xyz.mpv.timeline.TimelineMetricRegistryTest'
```

预期：编译或断言失败，失败原因应指向旧的裸 `requiredSetComplete`、旧的可伪造 identity 字段或缺少 typed context，而不是测试拼写错误。

- [x] **Step 3: 实现最小身份与 Registry 改造**

删除 `currentHeadApkBindingStatus`，加入 expected/observed 绑定字段、固定 `TimelineApkRole` 和 `TimelineRunContext`。让 reconciliation 携带自己的 context，并让 Metrics 只从 reconciliation 对象和当前窗口 context 推导结构完整性；把快照字段拆为 `requiredCasesStructurallyComplete`、`localContractComplete`、`formalEvidenceComplete` 和 `complete`。

- [x] **Step 4: 运行 Task 1 定向测试确认 GREEN**

重复 Step 2 命令；预期身份不一致、零帧和结构完整但正式证据缺失的测试通过，已有 required ID、unknown/duplicate/stale 和 unavailable metric 测试保持通过。

- [x] **Step 5: 记录 Task 1 检查结果**

运行 `git diff --check` 和定向测试摘要，确认只修改 Task 1 文件；不提交包含用户 WIP 的文件。

---

### Task 2: Metrics 窗口 generation、seal 和 drain

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetrics.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`
- Test: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineMetricsTest.kt`

**Interfaces:**

- 每次 `start()` 创建新的内部 `WindowState(generation)`；新窗口不继承旧窗口计数。
- 事件先对同一个 WindowState 做 writer admission，提交后 release；`stop()`/`reset()` 先 seal，再等待已准入 writer drain，之后才返回或丢弃窗口。
- `beginFrame()` 返回 primitive `Long`，并通过线程局部窗口绑定把 `endFrame()` 的写入固定到原窗口；未准入时返回 `NO_FRAME_START`。
- `TimelineStripView.onDraw()` 使用局部非空 Metrics 引用和 primitive sentinel，不走 `Long?` 逐帧装箱。

- [x] **Step 1: 写确定性生命周期竞态失败测试**

在 `TimelineMetricsTest.kt` 增加：

```kotlin
@Test
fun stop_waitsForAdmittedWriter_beforeReturning() {
    val metrics = TimelineMetrics()
    assertTrue(metrics.start())
    val admitted = CountDownLatch(1)
    val release = CountDownLatch(1)
    val stopReturned = CountDownLatch(1)
    val executor = Executors.newFixedThreadPool(2)
    try {
        executor.submit {
            metrics.withAdmittedWriterForTest {
                admitted.countDown()
                release.await(10, TimeUnit.SECONDS)
                metrics.recordOperation(TimelineOperationOrigin.PLAYER)
            }
        }
        assertTrue(admitted.await(10, TimeUnit.SECONDS))
        executor.submit {
            assertTrue(metrics.stop())
            stopReturned.countDown()
        }
        assertFalse(stopReturned.await(100, TimeUnit.MILLISECONDS))
        release.countDown()
        assertTrue(stopReturned.await(10, TimeUnit.SECONDS))
        assertEquals(1L, metrics.snapshot().operationCounts[TimelineOperationOrigin.PLAYER])
    } finally {
        release.countDown()
        executor.shutdownNow()
    }
}

@Test
fun reset_waitsForAdmittedWriter_andDiscardsOldWindow() {
    val metrics = TimelineMetrics()
    assertTrue(metrics.start())
    val admitted = CountDownLatch(1)
    val release = CountDownLatch(1)
    val resetReturned = CountDownLatch(1)
    val executor = Executors.newFixedThreadPool(2)
    try {
        executor.submit {
            metrics.withAdmittedWriterForTest {
                admitted.countDown()
                release.await(10, TimeUnit.SECONDS)
                metrics.recordOperation(TimelineOperationOrigin.TIMELINE_RENDER)
            }
        }
        assertTrue(admitted.await(10, TimeUnit.SECONDS))
        executor.submit {
            metrics.reset()
            resetReturned.countDown()
        }
        assertFalse(resetReturned.await(100, TimeUnit.MILLISECONDS))
        release.countDown()
        assertTrue(resetReturned.await(10, TimeUnit.SECONDS))
        assertEquals(0L, metrics.snapshot().operationCounts[TimelineOperationOrigin.TIMELINE_RENDER])
    } finally {
        release.countDown()
        executor.shutdownNow()
    }
}

@Test
fun samples_afterStop_areRejected_andRestartStartsEmptyWindow() {
    val metrics = TimelineMetrics()
    assertTrue(metrics.start())
    metrics.recordOperation(TimelineOperationOrigin.PLAYER)
    assertTrue(metrics.stop())
    metrics.recordOperation(TimelineOperationOrigin.PLAYER)
    assertTrue(metrics.start())
    assertEquals(0L, metrics.snapshot().operationCounts[TimelineOperationOrigin.PLAYER])
}
```

`reset_waitsForAdmittedWriter_andDiscardsOldWindow` 必须完整写出两个 latch 和断言，不依赖随机时序或 `sleep`。

- [ ] **Step 2: 运行竞态测试确认 RED**

运行：

```powershell
Set-Location github/mpv-android
.\gradlew.bat :app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.TimelineMetricsTest'
```

预期旧实现无法证明 stop 等待准入 writer，或在 restart 时仍携带旧窗口计数；任何超时都记录为失败，不通过扩大测试超时隐藏。

- [x] **Step 3: 实现 WindowState 与 lifecycle admission**

将计数器放入带 generation 的 WindowState；使用 `AtomicInteger` writer count、accepting seal 标记和条件通知完成 drain。所有 record、mode drift、begin/end frame 都只写入它们实际准入的 WindowState。`reset()` 丢弃已 drain 的旧状态；`snapshot()` 在 stopped 窗口读取不可变边界，在 running 窗口不宣称 local complete。

- [x] **Step 4: 运行竞态测试确认 GREEN**

重复 Step 2 命令；预期 stop/reset/restart 测试和原有并发计数测试全部通过，且 `frameDurationHistogram.sum()` 与 `actualRendererCounts` 总和能和 frame count 对齐。

- [x] **Step 5: 让 View 使用 primitive frame sentinel**

在 `TimelineStripView.onDraw()` 中局部捕获 `measurementMetrics`/`measurementTrace`；当 Metrics 不为空时保存 `Long`，否则使用 `TimelineMetrics.NO_FRAME_START`；在 `finally` 中只对有效 sentinel 调用 `endFrame()`，保持 trace 成对和异常路径释放 writer。

- [x] **Step 6: 运行 View/Timeline 定向测试**

运行：

```powershell
Set-Location github/mpv-android
.\gradlew.bat :app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.Timeline*Test'
```

预期现有 RenderMode、Controller、Trace、Surface isolation 测试保持通过；HWC、SurfaceFlinger 和有效逐帧证据仍不运行。

---

### Task 3: 缓存 TimelineRenderMode resolution

**Files:**

- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineRenderMode.kt`
- Modify: `github/mpv-android/app/src/test/java/is/xyz/mpv/timeline/TimelineRenderModeTest.kt`

**Interfaces:**

- 每个 enum entry 持有一个 immutable `TimelineRenderModeResolution`；`resolve()` 每次返回同一个实例。
- `CANVAS_A`、两种 OFF 和 `RENDERNODE_B` 的 actual renderer、draw/layout/callback policy 与 Stage 1 原合同完全一致。

- [x] **Step 1: 写 resolution identity 失败测试**

增加：

```kotlin
@Test
fun resolve_returnsStableCachedResolution() {
    assertSame(TimelineRenderMode.CANVAS_A.resolve(), TimelineRenderMode.CANVAS_A.resolve())
    assertSame(TimelineRenderMode.RENDERNODE_B.resolve(), TimelineRenderMode.RENDERNODE_B.resolve())
}
```

- [ ] **Step 2: 运行测试确认 RED**

运行：

```powershell
Set-Location github/mpv-android
.\gradlew.bat :app:testDefaultQaUnitTest --tests 'is.xyz.mpv.timeline.TimelineRenderModeTest'
```

预期：当前 `resolve()` 每次构造新对象，`assertSame` 失败。

- [x] **Step 3: 实现 enum entry 缓存**

把 actual renderer 和三个策略属性作为 enum 构造参数，构造每个 entry 的 immutable resolution；`resolve()` 直接返回缓存值。不得改变 requested/actual renderer 映射。

- [x] **Step 4: 运行模式与 View 测试确认 GREEN**

重复 Step 2，并运行 `TimelineStripViewRenderModeTest`；预期缓存 identity 和现有绘制/隐藏/回退行为全部通过。

---

### Task 4: 整改复核、文档同步与新 Review SHA

**Files:**

- Modify: `docs/superpowers/plans/2026-08-27-tl-perf-01-measurement-foundation.md`：追加 V4 修订记录和 Stage 1R1 结果/新接口说明。
- Modify: `docs/PROJECT-PROGRESS.md`：追加当前 Review SHA 的 Web A Required finding、整改状态和 HWC/逐帧延期边界。
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetricSnapshot.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetricRegistry.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineMetrics.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineRenderMode.kt`
- Modify: `github/mpv-android/app/src/main/java/is/xyz/mpv/timeline/TimelineStripView.kt`
- Test: 对应 Timeline JVM/Robolectric 测试文件。

- [x] **Step 1: 运行独立代码审核清单**

按正确性、可读性、架构、信任边界和性能五轴检查：

- identity 绑定从字段关系推导，没有可填写的 PASS 字段；
- reconciliation context 与 Metrics window context 相等才算 structural complete；
- frame/histogram/renderer/required metric 不变量成立；
- stop/reset/restart 没有 writer-after-return 或旧窗口串入；
- 默认 Canvas 的 `resolve()` 无每帧新对象，启用测量时没有 `Long?` frame start；
- 没有生产路径、第三方仓、设备/NAS/HWC 变更；
- 失败结果没有被过滤为缺失或 PASS。

- [x] **Step 2: 运行完整本地验证**

```powershell
Set-Location github/mpv-android
.\gradlew.bat :app:testDefaultQaUnitTest
.\gradlew.bat :app:testDefaultDebugUnitTest
.\gradlew.bat :app:assembleDefaultDebug
```

另外运行 Markdownlint、`git diff --check` 和 CodeGraph sync。命令输出必须绑定本次整改前后的真实 SHA；不得复用旧 Review SHA 的测试结论。

- [x] **Step 3: 核对差异白名单和本地出口**

用 `git diff --name-only cb2d973b03b0708550a03928150d60d040ee0ccc...HEAD` 核对只包含上述整改文件、计划和项目进度；再次确认 PRD 修改与 Stage 0C 未跟踪工件未被暂存。

- [ ] **Step 4: 生成新的 Fix/Review SHA 并推送**

当前出口记录：`40c5113` 已作为 Fix SHA 推送到
`codex/tl-perf-01-stage1-20260903`；新的 Web A Review 尚未发送，因为本地浏览器连接在预检阶段连续返回
`failed to write kernel assets: 系统找不到指定的路径。 (os error 3)`。因此不能把旧 Review 结论迁移到新 SHA，Task 4 Step 4 保持未完成。
Task 2/3 的新增回归测试已在当前实现上运行通过；未在实现完成后回放旧实现的独立 RED 证明，不将其写成额外通过证据。

完成独立代码审核、测试、构建、文档同步和差异核对后，使用中文版本 commit message，第一行带版本号，列出更新点和详细说明；只暂存精确 allowlist，推送当前分支。新的 SHA 必须重新进入 Web A/B 规定的后续复核，不能沿用旧 SHA 的 `CHANGES_REQUIRED` 或任何旧 PASS。

---

## 回滚与停止条件

若默认 Canvas 绘制行为、时间线布局、播放头回调、Trace 成对性或现有测试发生回归，立即停止当前切片并只回退本切片第一方变更。若发现需要修改 Native/JNI、SMB、第三方、播放核心、设备、NAS、HWC/Composer 或冻结契约，停止并报告新的范围/架构阻断；不得通过放宽断言或伪造证据继续。
