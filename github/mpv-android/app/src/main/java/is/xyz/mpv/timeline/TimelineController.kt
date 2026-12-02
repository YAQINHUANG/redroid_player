package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.Toast
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R
import `is`.xyz.mpv.player.SeekController
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class TimelineController(
    private val host: Host,
    private val memoryCache: ThumbnailMemoryCache = ThumbnailMemoryCache(),
    private val enabled: Boolean = true,
    private val frameSource: CurrentFrameThumbnailSource = MpvCurrentFrameThumbnailSource,
    private val idleGrabDispatcher: IdleGrabDispatcher = MpvIdleGrabDispatcher,
    seekDispatcher: PausedFillSeekDispatcher? = null,
    private val filmstripFrameSource: FilmstripFrameSource? = null,
    private val filmstripWorkerExecutor: java.util.concurrent.Executor? = null,
    private val commandExecutor: ((Array<String>) -> Unit)? = null,
    private val metrics: TimelineMetrics? = null,
    private val trace: TimelineTrace? = null,
    private val exactSeekExecutor: ((Array<String>, Long) -> Int)? = null,
) {
    private val pausedFillSeekDispatcher: PausedFillSeekDispatcher =
        seekDispatcher ?: PausedFillSeekDispatcher { tSec ->
            dispatchPausedFillSeekCommand(tSec)
        }
    /** 当前播放 URI；cache-fill 抽帧用。 */
    private var playbackUri: String? = null
    // 正常控制器沿用既有暂停填槽契约；仅显式清空 URI 或删除静默阶段暂停媒体访问。
    @Volatile
    private var mediaAccessSuspended = false
    private val mediaAccessGeneration = AtomicLong(0L)
    @Volatile
    private var commandMediaGeneration = MpvCommandGate.currentMediaGeneration()
    private val thumbnailOwnerId = UUID.randomUUID().toString()
    private var playbackUriBound = false
    @Volatile
    private var thumbnailNamespace = "session"
    private data class ThumbnailMediaIdentity(
        val uri: String?,
        val localGeneration: Long,
        val commandGeneration: Long,
        val namespace: String
    )
    private var filmstripWorker: FilmstripThumbnailWorker? = null
    private var cacheFillActive: Boolean = false
    interface Host {
        fun context(): android.content.Context
        fun ownsCurrentMedia(): Boolean = true
        fun <T> withCurrentMedia(submit: () -> T): T? = if (ownsCurrentMedia()) submit() else null
        fun submitTimelineSeek(command: Array<String>, replyId: Long): Int =
            if (replyId == 0L) MPVLib.commandWithStatus(command) else MPVLib.commandAsync(command, replyId)
        fun clampTimelineSubmission(timeSec: Double): Double = timeSec
        fun onTransientSeekSettled(timeSec: Double, committed: Boolean) {}
        fun onTransientSeekAbandoned() {}
        fun isPaused(): Boolean
        fun isPausedForGesture(): Boolean = isPaused()
        fun onDensityGestureRequested() {}
        fun setPaused(paused: Boolean)
        fun isMuted(): Boolean
        fun setMuted(muted: Boolean)
        fun playbackSpeed(): Double
        fun setPlaybackSpeed(speed: Double)
        fun durationSec(): Double
        fun timePosSec(): Double
        fun currentSeekPositionSec(): Double? = timePosSec()
        fun showDetail(show: Boolean)
        fun isDetailVisible(): Boolean
        fun miniStrip(): TimelineStripView?
        fun detailStrip(): TimelineStripView?
        fun onTimelineSeekCommitted(t: Double)
        fun gestureLock(): TimelineGestureLock
        fun setUserOperatingTimeline(active: Boolean)
        fun setDetailHud(text: String)
        /** nassmb SEEK-B 填槽冻结遮罩；默认空实现供单测。 */
        fun showPlayerFillFreeze(bitmap: Bitmap?) {}
        fun hidePlayerFillFreeze() {}
    }

    val gestureLock get() = host.gestureLock()
    var model: TimelineCoordinateModel = TimelineCoordinateModel(1.0, 1000f, 10f)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val coordinator = TimelineSeekCoordinator(previewIntervalMs = PREVIEW_INTERVAL_MS)
    /** 与 TimelineStripView 同宽（48dp→px）；单测 Host 无 Context 时回退默认 px。 */
    private val planner = ThumbnailSlotPlanner(
        slotWidthPx = runCatching {
            host.context().resources.displayMetrics.density *
                FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP
        }.getOrDefault(ThumbnailSlotPlanner.DEFAULT_SLOT_WIDTH_PX)
    )
    private val uiCoalescer = TimelineUiFrameCoalescer { callback ->
        val timelineView = host.miniStrip() ?: host.detailStrip()
        if (timelineView != null) timelineView.postOnAnimation(callback) else main.post(callback)
    }

    private var snapshot: ScrubSnapshot? = null
    private enum class ExactSeekPhase { AWAITING_REPLY, AWAITING_SEEK, SEEKING, RESTARTED }

    private class ExactSeekRequest(
        val replyId: Long,
        val mediaGeneration: Long,
        val commandGeneration: Long,
        val gestureEpoch: Long,
        val cancelled: Boolean,
    ) {
        var phase = ExactSeekPhase.AWAITING_REPLY
    }

    @Volatile
    private var exactSeek: ExactSeekRequest? = null
    private val exactInFlight: Boolean get() = exactSeek != null
    private var previewSeekInFlight: Boolean = false
    // The command gate owns this FIFO. Pinch can defer execution of admitted host commands.
    private class HostCommand(val resumesPlayback: Boolean, val run: () -> Unit)
    private val deferredHostCommands = ArrayDeque<HostCommand>()
    private val pendingHostCommands = AtomicInteger()
    @Volatile
    private var densityDefersHostCommands = false
    @Volatile
    private var scrubDefersResume = false
    private var densityWasPlaying: Boolean? = null
    private var presentationActive = true
    @Volatile
    private var lastHostPaused: Boolean? = null
    private var commitTimeout: Runnable? = null
    private var previewIntervalWake: Runnable? = null
    private var refreshSlotsRequested: Boolean = false
    @Volatile
    private var densityGestureActive: Boolean = false
    @Volatile
    private var densityMediaQuiesced: Boolean = true
    @Volatile
    private var densityQuiescencePending: Boolean = false
    private var densityQuiescenceRequestId: Long = 0L
    private var densityQuiescenceTimeout: Runnable? = null
    private var uiRebindCount: Int = 0
    private var slotRefreshCount: Int = 0
    private var previewSeekTimeout: Runnable? = null
    private var previewSeekStartedAtMs: Long = 0L
    @Volatile
    private var previewSeekGeneration: Long = 0L
    @Volatile
    private var previewSeekCommandGeneration: Long = -1L
    private var previewRestartQuarantine: Runnable? = null
    private var deferredFastSeek: TimelineSeekAction.Fast? = null
    private var lastDetailHudSecond: Int = Int.MIN_VALUE
    private var playheadAnchorT: Double = 0.0
    private var playheadAnchorElapsedMs: Long = 0L
    private var playheadClock: () -> Long = { SystemClock.elapsedRealtime() }
    private var playheadFramePosted: Boolean = false
    private var renderMode: TimelineRenderMode = TimelineRenderMode.CANVAS_A
    private var released = false
    private var fillScheduler = IdleCurrentFrameFillScheduler()
    private var lastObservedFillBucket: Long = Long.MIN_VALUE
    @Volatile
    private var idleFillGeneration: Int = 0
    private var cacheFillGeneration = 0L
    private val adjacentPlanner = PausedAdjacentFillPlanner(maxSlots = MAX_PAUSED_VISIBLE_FILL_SLOTS)
    private val pausedFillSession = PausedAdjacentFillSession()
    private var pausedFillSeekInFlight: Boolean = false
    private var pausedFillSeekTimeout: Runnable? = null
    private var pausedFillCurrentSlot: ThumbSlot? = null
    private var pausedFillIdentity: ThumbnailMediaIdentity? = null

    internal val uiRebindCountForTest: Int
        get() = uiRebindCount
    internal val slotRefreshCountForTest: Int
        get() = slotRefreshCount
    internal val isPreviewSeekInFlightForTest: Boolean
        get() = previewSeekInFlight
    internal val isScrubbingForTest: Boolean
        get() = coordinator.scrubbingActive
    internal val isPreviewSuspendedForTest: Boolean
        get() = coordinator.previewSuspendedForTest
    internal val idleFillGenerationForTest: Int
        get() = idleFillGeneration
    internal val pausedFillActiveForTest: Boolean
        get() = pausedFillSession.active || cacheFillActive
    internal val renderModeForTest: TimelineRenderMode
        get() = renderMode
    internal val playheadFramePostedForTest: Boolean
        get() = playheadFramePosted

    private val isSeeking: Boolean
        get() = coordinator.scrubbingActive || exactInFlight

    fun isEnabled(): Boolean = enabled

    fun setTimelineRenderMode(mode: TimelineRenderMode) {
        val previousMode = renderMode
        renderMode = mode
        applyRenderMode()
        if (previousMode == TimelineRenderMode.PRODUCT_OFF_GONE && mode != TimelineRenderMode.PRODUCT_OFF_GONE) {
            setMiniStripVisibility(if (host.isDetailVisible()) View.GONE else View.VISIBLE)
        }
    }

    private fun applyRenderMode() {
        val mode = renderMode
        host.miniStrip()?.apply {
            attachMeasurement(metrics, trace)
            setRenderMode(mode)
        }
        host.detailStrip()?.apply {
            attachMeasurement(metrics, trace)
            setRenderMode(mode)
        }
    }

    /** Host 的 showDetail 可能直接改 mini strip；隐藏模式必须在该切换后继续保持 GONE。 */
    private fun setMiniStripVisibility(visibility: Int) {
        host.miniStrip()?.let { strip ->
            if (renderMode == TimelineRenderMode.PRODUCT_OFF_GONE) {
                strip.setRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
            } else {
                strip.visibility = visibility
            }
        }
    }

    fun onDurationOrViewport(duration: Double, viewportPx: Float) {
        val previous = model
        val t = if (!isSeeking && previous.playheadT == previous.durationSec && playheadAnchorT > previous.durationSec) {
            // A position reported before the duration may have been clipped for display.
            playheadAnchorT
        } else {
            previous.playheadT
        }
        val prevD = previous.densityPxPerSec
        val vp = viewportPx.coerceAtLeast(1f)
        val dur = duration.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        model = TimelineCoordinateModel(dur, vp, prevD, previous.mediaGeneration)
        model.hasPlaybackPosition = previous.hasPlaybackPosition
        model.playheadT = t.coerceIn(0.0, dur)
        val (minD, maxD) = model.clampDensityBounds()
        val mid = (vp / 20f).coerceIn(minD, maxD)
        if (prevD < minD || prevD > maxD || prevD <= minD * 1.05f) {
            model.setDensityPxPerSec(mid)
        } else {
            model.setDensityPxPerSec(prevD.coerceIn(minD, maxD))
        }
        confirmRestartedSeek()
        scheduleUiRefresh()
    }

    fun onPlaybackTime(timePos: Double) {
        if (!timePos.isFinite() || timePos < 0.0) return
        metrics?.recordOperation(TimelineOperationOrigin.PLAYER)
        if (exactSeek?.phase == ExactSeekPhase.RESTARTED) {
            confirmRestartedSeek(timePos)
            return
        }
        // 缩放期忽略播放进度；播放中只推进游标/刻度，禁止完整 rebind 与槽位扫描。
        if (isSeeking || densityGestureActive || !densityMediaQuiesced) return
        // 暂停邻槽 seek 填图：mpv time-pos 会跳到临时目标，UI 游标必须冻结在会话锚点。
        val frozen = pausedFillSession.frozenPlayheadT
        if (frozen != null) {
            model.playheadT = frozen
            playheadAnchorT = frozen
            playheadAnchorElapsedMs = playheadClock()
            schedulePlayheadPaint()
            return
        }
        coordinator.onPlaybackPositionObserved()
        model.hasPlaybackPosition = true
        playheadAnchorT = timePos
        playheadAnchorElapsedMs = playheadClock()
        model.playheadT = timePos
        schedulePlayheadPaint()
        // time-pos 换桶时也尝试 Idle；外推路径见 maybeScheduleIdleForPlayheadBucket。
        maybeScheduleIdleForPlayheadBucket()
    }

    /** 暂停时重新唤醒胶片条，承接隐藏期间未调度的缓存展示与补图。 */
    fun onFilmstripShown() {
        if (!isFilmstripVisible() || !canFillThumbnails()) return
        refreshSlotsFromCacheOnly()
        maybeScheduleIdleFill()
        main.post { maybeSchedulePausedAdjacentFill() }
    }

    fun openDetail() {
        if (!enabled) {
            Toast.makeText(host.context(), R.string.timeline_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        host.showDetail(true)
        setMiniStripVisibility(View.GONE)
        scheduleUiRefresh()
        maybeScheduleIdleFill()
        main.post { maybeSchedulePausedAdjacentFill() }
    }

    fun closeDetail() {
        if (coordinator.scrubbingActive) {
            cancelScrub()
        }
        cancelIdleFill()
        cancelPausedAdjacentFill(dispatchRestore = true)
        host.showDetail(false)
        setMiniStripVisibility(View.VISIBLE)
        scheduleUiRefresh()
        // 关详情后迷你条承接补图（与 openDetail 对称）。
        maybeScheduleIdleFill()
        main.post { maybeSchedulePausedAdjacentFill() }
    }

    fun attachStripListeners() {
        fun listenerFor(strip: TimelineStripView) = object : TimelineStripView.Listener {
            override fun captureScrubStart(visiblePosition: Double?) =
                this@TimelineController.captureScrubStart(strip, visiblePosition)
            override fun onScrubMove(t: Double) = moveScrub(t)
            override fun onScrubEnd(t: Double) = endScrub(t)
            override fun onScrubCancel() = cancelScrub()
            override fun onOpenDetailRequested() {
                if (!host.isDetailVisible()) openDetail()
            }
            override fun onDensityGestureStart() = beginDensityGesture()
            override fun canApplyDensityGesture() =
                densityGestureActive && densityMediaQuiesced && densityWasPlaying != null
            override fun onDensityGestureEnd() = endDensityGesture()
            override fun onDensityGestureCancel() = endDensityGesture(cancelled = true)
            override fun onDensityChanged() {
                // 详情条带自身已更新模型，只需触发当前画面的重绘。
                host.detailStrip()?.invalidate()
            }
        }
        host.miniStrip()?.apply {
            this.listener = listenerFor(this)
            miniMode = true
            allowPinch = false
        }
        host.detailStrip()?.apply {
            this.listener = listenerFor(this)
            miniMode = false
            allowPinch = true
        }
        applyRenderMode()
        scheduleUiRefresh()
    }

    private fun scheduleUiRefresh(refreshSlots: Boolean = true) {
        // 缩放期由详情条带自行 invalidate；避免播放/拖动回调在捏合中重绑或扫槽位。
        if (released || densityGestureActive || !densityMediaQuiesced) return
        metrics?.recordOperation(TimelineOperationOrigin.TIMELINE_RENDER)
        refreshSlotsRequested = refreshSlotsRequested || refreshSlots
        uiCoalescer.schedule {
            rebindViews()
            if (refreshSlotsRequested) {
                refreshSlotsRequested = false
                refreshSlotsFromCacheOnly()
            }
        }
    }

    /** 正常播放：只重绘当前可见条带；HUD 按整秒节流，避免 TextView 每帧 setText。 */
    private fun schedulePlayheadPaint() {
        if (released || densityGestureActive || !densityMediaQuiesced) return
        metrics?.recordOperation(TimelineOperationOrigin.TIMELINE_RENDER)
        uiCoalescer.schedule {
            if (!isSeeking && !densityGestureActive && !host.isPaused()) {
                model.playheadT = extrapolatedPlayhead()
            }
            val strip = if (host.isDetailVisible()) host.detailStrip() else host.miniStrip()
            if (strip != null) {
                if (strip.model !== model) {
                    strip.bindModel(model)
                } else {
                    strip.invalidate()
                }
            }
            // 外推游标换桶时调度 Idle，避免只等整秒 time-pos 导致播放头下空槽。
            maybeScheduleIdleForPlayheadBucket()
            maybeRefreshDetailHudForPlayhead()
            ensurePlayheadFrames()
        }
    }

    /**
     * 胶片条可见且播放头桶变化时尝试 Idle。
     * ≥2× 播放跳过（PERF-4X）；迷你/详情共用 filmstripVisible 门禁。
     */
    private fun maybeScheduleIdleForPlayheadBucket() {
        if (!isFilmstripVisible() || isSeeking || densityGestureActive) return
        val bucket = planner.bucketFor(model, model.playheadT)
        if (bucket == lastObservedFillBucket) return
        if (shouldSkipPlayingIdleFill()) {
            lastObservedFillBucket = bucket
            return
        }
        maybeScheduleIdleFill()
    }

    /**
     * 详情打开，或迷你条可见（含单测无 View 时详情关闭的退化放行）。
     */
    private fun isFilmstripVisible(): Boolean {
        if (host.isDetailVisible()) return true
        val mini = host.miniStrip() ?: return true
        return mini.visibility == View.VISIBLE
    }

    private fun extrapolatedPlayhead(): Double {
        val dtSec = (playheadClock() - playheadAnchorElapsedMs).coerceAtLeast(0L) / 1_000.0
        val raw = playheadAnchorT + dtSec * host.playbackSpeed()
        return raw.coerceIn(0.0, model.durationSec.coerceAtLeast(0.0))
    }

    /** 有可见条带时按显示帧外推，避免属性稀疏导致游标时快时慢；无条带时不挂帧以免测试空转。 */
    private fun ensurePlayheadFrames() {
        if (released || playheadFramePosted || host.isPaused() || isSeeking || densityGestureActive ||
            !renderMode.resolve().continuousFrameCallbackAllowed
        ) return
        val strip = host.miniStrip() ?: host.detailStrip() ?: return
        playheadFramePosted = true
        strip.postOnAnimation {
            playheadFramePosted = false
            if (released || host.isPaused() || isSeeking || densityGestureActive) return@postOnAnimation
            schedulePlayheadPaint()
        }
    }

    private fun maybeRefreshDetailHudForPlayhead() {
        if (!host.isDetailVisible()) return
        val sec = model.playheadT.toInt()
        if (sec == lastDetailHudSecond) return
        lastDetailHudSecond = sec
        refreshDetailHud()
    }

    private fun rebindViewsLightweight() {
        host.miniStrip()?.bindModel(model)
        host.detailStrip()?.bindModel(model)
        lastDetailHudSecond = Int.MIN_VALUE
        refreshDetailHud()
    }

    private fun rebindViews() {
        uiRebindCount++
        rebindViewsLightweight()
    }

    private fun refreshDetailHud() {
        if (!host.isDetailVisible()) return
        val text = host.detailStrip()?.formatHud().orEmpty()
        if (text.isNotEmpty()) host.setDetailHud(text)
    }

    private fun captureScrubStart(strip: TimelineStripView, visiblePosition: Double?): TimelineStripView.ScrubPress {
        val mediaGeneration = mediaAccessGeneration.get()
        val commandGeneration = commandMediaGeneration
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        val currentPosition = visiblePosition.takeIf {
            strip.representsPlayhead(model) &&
                (it != model.durationSec || playheadAnchorT <= model.durationSec)
        }
        val target = scrubCancellationAnchor(currentPosition)
        return TimelineStripView.ScrubPress(isCurrent = {
            !released && presentationActive && mediaGeneration == mediaAccessGeneration.get() &&
                commandGeneration == MpvCommandGate.currentMediaGeneration() &&
                gestureEpoch == MpvCommandGate.currentGestureEpoch()
        }, start = {
            if (target == null || !beginScrub(pressedTarget = target)) {
                false
            } else {
                if (strip.model !== model) strip.bindModel(model)
                model.playheadT = target
                true
            }
        })
    }

    private fun livePlaybackPosition() = host.currentSeekPositionSec()?.takeIf { it.isFinite() && it >= 0.0 }

    private fun scrubCancellationAnchor(visiblePosition: Double?): Double? {
        val position = pausedFillSession.frozenPlayheadT
            ?: visiblePosition
            ?: livePlaybackPosition()
            ?: playheadAnchorT.takeIf { model.hasPlaybackPosition }
            ?: if (!playbackUriBound) host.timePosSec() else null
        val target = if (isSeeking) coordinator.cancellationAnchor(position ?: playheadAnchorT) else position
        return target?.let(::clampSeekTime)
    }

    private fun clampSeekTime(timeSec: Double): Double {
        val duration = host.durationSec().takeIf { it.isFinite() && it > 0.0 }
        return timeSec.coerceIn(0.0, duration ?: Double.POSITIVE_INFINITY)
    }

    private fun beginScrub(pressedTarget: Double? = null): Boolean {
        if (!enabled || !presentationActive || mediaAccessSuspended ||
            !densityMediaQuiesced || densityGestureActive || !host.ownsCurrentMedia()
        ) return false
        if (!coordinator.canBegin && !exactInFlight) return false
        if (!gestureLock.tryAcquire(GestureLockOwner.TIMELINE) &&
            gestureLock.owner != GestureLockOwner.TIMELINE
        ) return false
        scrubDefersResume = true
        val wasPlaying = snapshot?.wasPlaying ?: !host.isPaused()
        if (exactInFlight) {
            clearExactSeek()
            coordinator.onExactSeekFinished(keepTarget = true)
        }
        metrics?.recordOperation(TimelineOperationOrigin.USER_SCRUB)
        cancelIdleFill()
        // Scrub 接管前放弃填槽（不二次 restore）；锚点供 snapshot，避免 time-pos 停在邻帧。
        val fillAnchor = cancelPausedAdjacentFill(dispatchRestore = false)
        host.setUserOperatingTimeline(true)
        setOperatingFlag(true)
        val snap = ScrubSnapshot(
            wasPlaying = wasPlaying,
            wasMuted = host.isMuted(),
            speed = host.playbackSpeed(),
            timePosSec = pressedTarget ?: clampSeekTime(fillAnchor ?: livePlaybackPosition() ?: host.timePosSec())
        )
        snapshot = snap
        if (snap.wasPlaying) {
            host.setPaused(true)
        }
        coordinator.begin(snap.timePosSec, pressedTarget)
        return true
    }

    private fun beginDensityGesture() {
        if (!enabled || !presentationActive || mediaAccessSuspended || densityGestureActive) return
        densityDefersHostCommands = true
        densityGestureActive = true
        host.onDensityGestureRequested()
        MpvCommandGate.invalidateGestureEpoch()
        val requestId = beginDensityQuiescenceRequest()
        densityWasPlaying = densityWasPlaying ?: snapshot?.wasPlaying ?: !host.isPausedForGesture()
        refreshSlotsRequested = false
        uiCoalescer.cancel()
        cancelIdleFill()
        abandonScrub()
        // The worker owns headless decode. The command queue owns main-player seeks and grabs.
        // After both acknowledge, work admitted before the gesture has exited.
        cancelPausedAdjacentFill(dispatchRestore = false) { confirmed ->
            MpvCommandGate.afterQueuedCommands {
                main.post { acknowledgeDensityQuiescence(requestId, confirmed) }
            }
        }
        coordinator.suspendPreview()
        Log.d(PERF_TAG, "pinch_begin wasPlaying=$densityWasPlaying")
    }

    private fun endDensityGesture(cancelled: Boolean = false) {
        if (cancelled && !densityMediaQuiesced) densityWasPlaying = null
        if (!densityGestureActive) return
        densityGestureActive = false
        MpvCommandGate.invalidateGestureEpoch()
        if (densityMediaQuiesced) {
            finishDensityGesture()
        } else if (!densityQuiescencePending) {
            releaseDeferredHostCommands()
        }
    }

    private fun finishDensityGesture() {
        val wasPlaying = densityWasPlaying
        densityWasPlaying = null
        coordinator.resumePreview()
        val hostCommandPending = pendingHostCommands.get() != 0
        releaseDeferredHostCommands()
        if (wasPlaying == true && presentationActive &&
            commandMediaGeneration == MpvCommandGate.currentMediaGeneration()
        ) {
            resumeAfterGesture()
        }
        Log.d(PERF_TAG, "pinch_end restorePlaying=$wasPlaying")
        scheduleUiRefresh()
        if (!hostCommandPending && canFillThumbnails()) {
            maybeScheduleIdleFill()
            maybeSchedulePausedAdjacentFill()
        }
    }

    private fun beginDensityQuiescenceRequest(): Long {
        val requestId = ++densityQuiescenceRequestId
        densityMediaQuiesced = false
        densityQuiescencePending = true
        densityQuiescenceTimeout?.let(main::removeCallbacks)
        val timeout = Runnable {
            if (requestId != densityQuiescenceRequestId || !densityQuiescencePending) return@Runnable
            failDensityQuiescence()
            Log.w(PERF_TAG, "pinch quiescence acknowledgement timeout")
        }
        densityQuiescenceTimeout = timeout
        main.postDelayed(timeout, DENSITY_QUIESCENCE_TIMEOUT_MS)
        return requestId
    }

    private fun acknowledgeDensityQuiescence(requestId: Long, confirmed: Boolean) {
        if (released || requestId != densityQuiescenceRequestId) return
        if (commandMediaGeneration != MpvCommandGate.currentMediaGeneration()) return
        densityQuiescenceTimeout?.let(main::removeCallbacks)
        densityQuiescenceTimeout = null
        if (!confirmed) {
            failDensityQuiescence()
            Log.w(PERF_TAG, "pinch quiescence failed")
            return
        }
        val shouldPause = densityQuiescencePending && densityGestureActive && presentationActive
        densityQuiescencePending = false
        if (shouldPause) host.setPaused(true)
        densityMediaQuiesced = true
        if (!densityGestureActive) finishDensityGesture()
    }

    private fun abandonScrub() {
        snapshot = null
        val wasScrubbing = coordinator.scrubbingActive
        coordinator.abortForDensityGesture()
        if (!wasScrubbing) return
        clearPreviewIntervalWake()
        clearPreviewSeekTimeout()
        if (previewSeekInFlight) armPreviewRestartQuarantine()
        previewSeekGeneration++
        previewSeekInFlight = false
        deferredFastSeek = null
        clearExactSeek()
        host.onTransientSeekAbandoned()
        releaseScrubControls()
    }

    private fun failDensityQuiescence() {
        densityWasPlaying = null
        densityQuiescencePending = false
        coordinator.resumePreview()
        if (!densityGestureActive) releaseDeferredHostCommands()
    }

    private fun resumeAfterGesture() {
        onHostResuming(onQuiesced = { if (presentationActive) host.setPaused(false) })
    }

    fun onHostPresentationPaused() {
        presentationActive = false
        MpvCommandGate.invalidateGestureEpoch()
        densityGestureActive = false
        failDensityQuiescence()
        abandonScrub()
        cancelIdleFill()
        cancelPausedAdjacentFill(dispatchRestore = false)
    }

    fun onHostPresentationResumed() {
        presentationActive = true
    }

    private fun invalidateDensityQuiescence() {
        densityQuiescenceRequestId++
        densityQuiescenceTimeout?.let(main::removeCallbacks)
        densityQuiescenceTimeout = null
        densityQuiescencePending = false
        densityMediaQuiesced = true
        releaseDeferredHostCommands()
    }

    private fun moveScrub(t: Double) {
        if (!coordinator.scrubbingActive) return
        val target = clampSeekTime(t)
        model.playheadT = target
        // 拖动中时间线必须连续跟随，但槽位缓存只在松手/缩放结束后刷新一次。
        scheduleUiRefresh(refreshSlots = false)
        val action = coordinator.move(target)
        handlePreviewAction(action)
    }

    private fun endScrub(t: Double) {
        if (!coordinator.scrubbingActive) return
        val target = clampSeekTime(t)
        model.playheadT = target
        clearPreviewIntervalWake()
        val action = coordinator.end(target)
        if (action is TimelineSeekAction.Exact) {
            dispatchExactSeek(action)
        }
    }

    private fun cancelScrub() {
        if (!coordinator.scrubbingActive) {
            releaseScrubControls()
            return
        }
        clearPreviewIntervalWake()
        val action = coordinator.cancel()
        if (action is TimelineSeekAction.Exact) {
            dispatchExactSeek(action)
        }
    }

    private fun dispatchFastSeek(action: TimelineSeekAction.Fast) {
        if (previewRestartQuarantine != null) {
            deferredFastSeek = action
            return
        }
        val cmd = buildSeekCommand(action.copy(timeSec = clampSeekTime(action.timeSec)))
        val generation = ++previewSeekGeneration
        val mediaGeneration = mediaAccessGeneration.get()
        val commandGeneration = commandMediaGeneration
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        previewSeekInFlight = true
        previewSeekStartedAtMs = SystemClock.uptimeMillis()
        armPreviewSeekTimeout(generation)
        MpvCommandGate.executeForMediaAndGestureGeneration(
            commandGeneration,
            gestureEpoch,
            block = {
                val result = runCatching {
                    host.withCurrentMedia {
                        if (mediaAccessSuspended || generation != previewSeekGeneration ||
                            mediaGeneration != mediaAccessGeneration.get() ||
                            !isCommandContextCurrent(commandGeneration, gestureEpoch) || densityGestureActive
                        ) return@withCurrentMedia null
                        previewSeekCommandGeneration = generation
                        cmd[1] = host.clampTimelineSubmission(action.timeSec).toString()
                        submitTimelineSeek(cmd)
                    }
                }.getOrDefault(-1)
                if (result == null || result < 0) {
                    main.post { completePreviewSeek(if (result == null) "stale" else "error", generation) }
                }
            },
            onRejected = { main.post { completePreviewSeek("stale", generation) } }
        )
    }

    fun onMpvSeekStarted() {
        val request = exactSeek ?: return
        if (request.phase == ExactSeekPhase.AWAITING_SEEK && isCurrentExactSeek(request)) {
            request.phase = ExactSeekPhase.SEEKING
        }
    }

    fun onMpvPlaybackRestart() {
        exactSeek?.let { request ->
            if (!isCurrentExactSeek(request)) {
                abandonScrub()
            } else if (request.phase == ExactSeekPhase.SEEKING) {
                // An older operation can restart after our reply, but before mpv starts
                // our seek. Once our seek restarts, mpv can land on a distant frame.
                request.phase = ExactSeekPhase.RESTARTED
                confirmRestartedSeek()
            }
            return
        }
        if (pausedFillSeekInFlight) {
            completePausedFillSeek(ok = true)
            return
        }
        if (previewRestartQuarantine != null) return
        if (previewSeekInFlight && previewSeekCommandGeneration != previewSeekGeneration) return
        completePreviewSeek("restart", previewSeekGeneration)
    }

    private fun confirmRestartedSeek(observedPosition: Double? = null) {
        val request = exactSeek ?: return
        if (request.phase != ExactSeekPhase.RESTARTED || !isCurrentExactSeek(request)) return
        val position = livePlaybackPosition() ?: observedPosition?.takeIf { it.isFinite() && it >= 0.0 }
        // Duration can still be an estimate at restart. Keep mpv's actual frame as the anchor.
        if (position != null) finishExactSeek(request, landedPosition = position)
    }

    fun onMpvCommandReply(replyId: Long, error: Int) {
        val request = exactSeek ?: return
        if (request.replyId != replyId || !isCurrentExactSeek(request)) return
        if (error < 0) {
            finishExactSeek(request, R.string.timeline_seek_failed)
        } else if (request.phase == ExactSeekPhase.AWAITING_REPLY) {
            request.phase = ExactSeekPhase.AWAITING_SEEK
        }
    }

    fun onHostPlaybackRequested() {
        MpvCommandGate.invalidateGestureEpoch()
        abandonScrub()
        densityWasPlaying = null
        if (densityGestureActive) endDensityGesture(cancelled = true)
    }

    fun onHostSeekRequested(dispatchSeek: () -> Unit) {
        val scrub = snapshot
        MpvCommandGate.invalidateGestureEpoch()
        abandonScrub()
        cancelIdleFill()
        cancelPausedAdjacentFill(dispatchRestore = false)
        enqueueHostCommand(command = dispatchSeek)
        if (scrub?.wasPlaying == true && presentationActive) {
            snapshot = scrub
            restorePlaybackAfterScrub(scrub)
        }
    }

    internal fun enqueueHostCommand(resumesPlayback: Boolean = false, command: () -> Unit) {
        if (released) return
        val timelineGeneration = mediaAccessGeneration.get()
        val mediaGeneration = MpvCommandGate.currentMediaGeneration()
        pendingHostCommands.incrementAndGet()
        MpvCommandGate.afterQueuedCommands {
            deferredHostCommands.addLast(HostCommand(resumesPlayback) {
                if (timelineGeneration == mediaAccessGeneration.get() &&
                    mediaGeneration == MpvCommandGate.currentMediaGeneration()
                ) command()
            })
            drainHostCommands()
        }
    }

    private fun drainHostCommands() {
        while (!densityDefersHostCommands) {
            val command = deferredHostCommands.firstOrNull() ?: return
            if (command.resumesPlayback && scrubDefersResume) return
            deferredHostCommands.removeFirst()
            try {
                command.run()
            } catch (error: Exception) {
                Log.w(PERF_TAG, "Host playback command failed", error)
            } finally {
                pendingHostCommands.decrementAndGet()
            }
        }
    }

    private fun releaseScrubControls() {
        gestureLock.release(GestureLockOwner.TIMELINE)
        host.setUserOperatingTimeline(false)
        setOperatingFlag(false)
        if (scrubDefersResume) {
            scrubDefersResume = false
            MpvCommandGate.afterQueuedCommands(::drainHostCommands)
        }
    }

    private fun releaseDeferredHostCommands() {
        if (!densityDefersHostCommands) return
        densityDefersHostCommands = false
        MpvCommandGate.afterQueuedCommands(::drainHostCommands)
    }

    fun onHostResuming(
        onQuiesced: (() -> Unit)? = null,
        onUnavailable: (() -> Unit)? = null,
        timeoutMs: Long? = RESUME_QUIESCENCE_TIMEOUT_MS,
        updatePauseState: Boolean = true,
        cancelOnGestureChange: Boolean = true,
    ) {
        if (updatePauseState) lastHostPaused = false
        cancelIdleFill()
        if (onQuiesced == null) {
            cancelPausedAdjacentFill(dispatchRestore = false)
            return
        }

        val generation = MpvCommandGate.currentMediaGeneration()
        val timelineGeneration = mediaAccessGeneration.get()
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        var settled = false
        fun isCurrent() = !released && generation == MpvCommandGate.currentMediaGeneration() &&
            timelineGeneration == mediaAccessGeneration.get() &&
            (!cancelOnGestureChange || gestureEpoch == MpvCommandGate.currentGestureEpoch())
        val timeout = timeoutMs?.let { delay ->
            Runnable {
                settled = true
                if (isCurrent()) onUnavailable?.invoke()
            }.also { main.postDelayed(it, delay) }
        }
        cancelPausedAdjacentFill(dispatchRestore = false) { confirmed ->
            MpvCommandGate.afterQueuedCommands {
                main.post {
                    if (!settled) {
                        settled = true
                        timeout?.let(main::removeCallbacks)
                        if (isCurrent()) {
                            if (confirmed) {
                                if (!densityGestureActive && !densityQuiescencePending) densityMediaQuiesced = true
                                onQuiesced()
                            } else {
                                onUnavailable?.invoke()
                            }
                        }
                    }
                }
            }
        }
    }

    /** A reported resume closes admission even while the host's pause property is catching up. */
    fun onHostPauseChanged(paused: Boolean) {
        if (!paused) {
            onHostResuming()
            return
        }
        val enteredPause = lastHostPaused != true
        lastHostPaused = true
        if (isFilmstripVisible()) {
            if (enteredPause) scheduleUiRefresh(refreshSlots = true)
            maybeScheduleIdleFill(treatAsPaused = true)
            if (enteredPause) {
                val generation = idleFillGeneration
                main.post {
                    if (generation == idleFillGeneration) maybeSchedulePausedAdjacentFill(treatAsPaused = true)
                }
            }
        }
    }

    private fun completePreviewSeek(reason: String = "timeout", generation: Long? = null) {
        if (!previewSeekInFlight) return
        if (generation != null && generation != previewSeekGeneration) return
        previewSeekInFlight = false
        clearPreviewSeekTimeout()
        if (Log.isLoggable(PERF_TAG, Log.VERBOSE)) {
            val elapsed = SystemClock.uptimeMillis() - previewSeekStartedAtMs
            Log.v(PERF_TAG, "previewSeek done reason=$reason elapsedMs=$elapsed slotRefresh=$slotRefreshCount")
        }
        val next = coordinator.onFastSeekFinished()
        handlePreviewAction(next)
    }

    private fun handlePreviewAction(action: TimelineSeekAction?) {
        when (action) {
            is TimelineSeekAction.Fast -> dispatchFastSeek(action)
            is TimelineSeekAction.Exact -> dispatchExactSeek(action)
            null -> schedulePreviewIntervalWake()
        }
    }

    private fun schedulePreviewIntervalWake() {
        val delay = coordinator.previewIntervalDelayMs() ?: return
        clearPreviewIntervalWake()
        val wake = Runnable {
            previewIntervalWake = null
            handlePreviewAction(coordinator.onPreviewIntervalElapsed())
        }
        previewIntervalWake = wake
        main.postDelayed(wake, delay)
    }

    private fun clearPreviewIntervalWake() {
        previewIntervalWake?.let { main.removeCallbacks(it) }
        previewIntervalWake = null
    }

    private fun armPreviewSeekTimeout(generation: Long = previewSeekGeneration) {
        clearPreviewSeekTimeout()
        val timeout = Runnable {
            previewSeekTimeout = null
            completePreviewSeek("timeout", generation)
        }
        previewSeekTimeout = timeout
        main.postDelayed(timeout, PREVIEW_SEEK_TIMEOUT_MS)
    }

    private fun clearPreviewSeekTimeout() {
        previewSeekTimeout?.let { main.removeCallbacks(it) }
        previewSeekTimeout = null
    }

    /**
     * 放弃已发出的 fast seek 后保留一个协议超时窗口。
     * 在该窗口内忽略迟到 restart，并延后下一轮 fast seek，避免旧事件结算新请求。
     */
    private fun armPreviewRestartQuarantine() {
        clearPreviewRestartQuarantine()
        val timeout = Runnable {
            previewRestartQuarantine = null
            val deferred = deferredFastSeek
            deferredFastSeek = null
            if (deferred != null && coordinator.scrubbingActive && !densityGestureActive && !exactInFlight) {
                dispatchFastSeek(deferred)
            }
        }
        previewRestartQuarantine = timeout
        main.postDelayed(timeout, PREVIEW_SEEK_TIMEOUT_MS)
    }

    private fun clearPreviewRestartQuarantine() {
        previewRestartQuarantine?.let { main.removeCallbacks(it) }
        previewRestartQuarantine = null
    }

    private fun dispatchExactSeek(action: TimelineSeekAction.Exact) {
        if (released || mediaAccessSuspended) return
        clearPreviewIntervalWake()
        clearExactSeek()
        val seek = action.copy(timeSec = clampSeekTime(action.timeSec))
        val request = ExactSeekRequest(
            nextExactReplyId.incrementAndGet(), mediaAccessGeneration.get(),
            commandMediaGeneration, MpvCommandGate.currentGestureEpoch(), seek.cancelled,
        )
        exactSeek = request
        model.playheadT = seek.timeSec

        val timeout = Runnable { finishExactSeek(request, R.string.timeline_seek_unconfirmed) }
        commitTimeout = timeout
        main.postDelayed(timeout, EXACT_CONFIRM_TIMEOUT_MS)
        MpvCommandGate.executeForMediaAndGestureGeneration(
            request.commandGeneration,
            request.gestureEpoch,
            block = {
                if (released || mediaAccessSuspended || !isCurrentExactSeek(request)) {
                    return@executeForMediaAndGestureGeneration
                }
                val status = runCatching {
                    host.withCurrentMedia {
                        if (!isCurrentExactSeek(request)) return@withCurrentMedia null
                        val bounded = seek.copy(timeSec = host.clampTimelineSubmission(seek.timeSec))
                        submitTimelineSeek(buildSeekCommand(bounded), request.replyId)
                    }
                }.getOrDefault(-1)
                if (status == null) {
                    main.post { if (exactSeek === request) abandonScrub() }
                } else if (status < 0) {
                    main.post { finishExactSeek(request, R.string.timeline_seek_failed) }
                }
            },
        )
    }

    private fun isCurrentExactSeek(request: ExactSeekRequest): Boolean =
        exactSeek === request && request.mediaGeneration == mediaAccessGeneration.get() &&
            isCommandContextCurrent(request.commandGeneration, request.gestureEpoch)

    private fun isCommandContextCurrent(generation: Long, gestureEpoch: Long): Boolean =
        generation == MpvCommandGate.currentMediaGeneration() &&
            gestureEpoch == MpvCommandGate.currentGestureEpoch()

    private fun submitTimelineSeek(command: Array<String>, replyId: Long = 0L): Int =
        if (replyId == 0L) {
            commandExecutor?.let { it(command); 0 } ?: host.submitTimelineSeek(command, replyId)
        } else {
            exactSeekExecutor?.invoke(command, replyId) ?: host.submitTimelineSeek(command, replyId)
        }

    private fun clearExactSeek() {
        exactSeek = null
        commitTimeout?.let(main::removeCallbacks)
        commitTimeout = null
    }

    private fun finishExactSeek(
        request: ExactSeekRequest,
        errorMessage: Int? = null,
        landedPosition: Double? = null,
    ) {
        if (exactSeek !== request) return
        if (!isCurrentExactSeek(request)) {
            abandonScrub()
            return
        }
        clearExactSeek()
        val snap = snapshot
        if (landedPosition != null) {
            host.onTransientSeekSettled(landedPosition, committed = !request.cancelled)
        } else {
            host.onTransientSeekAbandoned()
        }
        coordinator.onExactSeekFinished(keepTarget = landedPosition != null, landedPosition = landedPosition)
        releaseScrubControls()
        if (snap?.wasPlaying == true && densityWasPlaying == null && presentationActive) {
            restorePlaybackAfterScrub(snap)
        } else {
            snapshot = null
        }
        if (landedPosition != null) {
            model.hasPlaybackPosition = true
            model.playheadT = landedPosition
            playheadAnchorT = landedPosition
            playheadAnchorElapsedMs = playheadClock()
            host.onTimelineSeekCommitted(landedPosition)
        } else if (errorMessage != null) {
            model.playheadT = host.timePosSec()
            runCatching { Toast.makeText(host.context(), errorMessage, Toast.LENGTH_SHORT).show() }
        }
        scheduleUiRefresh()
        if (canFillThumbnails()) {
            maybeScheduleIdleFill()
            maybeSchedulePausedAdjacentFill()
        }
    }

    private fun restorePlaybackAfterScrub(snap: ScrubSnapshot) {
        // The scrub owns this pause until the queue drains or another action supersedes it.
        onHostResuming(onQuiesced = {
            if (snapshot === snap) {
                snapshot = null
                if (presentationActive) {
                    host.setPaused(false)
                    lastHostPaused = host.isPaused()
                }
            }
        }, onUnavailable = {
            if (snapshot === snap) snapshot = null
        }, timeoutMs = null, updatePauseState = false)
    }

    private fun captureThumbnailIdentity() = ThumbnailMediaIdentity(
        playbackUri, mediaAccessGeneration.get(), commandMediaGeneration, thumbnailNamespace
    )

    private fun isThumbnailIdentityCurrent(identity: ThumbnailMediaIdentity): Boolean =
        !released && !mediaAccessSuspended &&
            identity.localGeneration == mediaAccessGeneration.get() &&
            identity.commandGeneration == commandMediaGeneration &&
            identity.commandGeneration == MpvCommandGate.currentMediaGeneration() &&
            identity.namespace == thumbnailNamespace && identity.uri == playbackUri

    private fun thumbnailKey(bucket: Long, identity: ThumbnailMediaIdentity): ThumbnailCacheKey =
        TimelineThumbnailKeys.forBucket(model, bucket, identity.namespace)

    private fun cachedThumbnail(identity: ThumbnailMediaIdentity, key: ThumbnailCacheKey): Any? =
        if (isThumbnailIdentityCurrent(identity)) memoryCache.get(key) else null

    internal fun thumbnailKeyForTest(timeBucketSec: Long): ThumbnailCacheKey =
        thumbnailKey(timeBucketSec, captureThumbnailIdentity())

    private fun retireThumbnailNamespace() {
        // 从未显式绑定媒体的旧夹具共享默认键，不能替其他持有者清理。
        if (playbackUriBound) memoryCache.removeNamespace(thumbnailNamespace)
    }

    private fun refreshSlotsFromCacheOnly() {
        slotRefreshCount++
        val identity = captureThumbnailIdentity()
        if (!isThumbnailIdentityCurrent(identity)) {
            clearTimelineBitmaps()
            return
        }
        // plan 复用内部缓冲，这里立刻拷贝，避免后续绘制再次 plan 时内容被覆盖。
        val slots = planner.plan(model).toList()
        val map = HashMap<Long, Bitmap>()
        for (s in slots) {
            val key = thumbnailKey(s.timeBucketSec, identity)
            val v = cachedThumbnail(identity, key) as? Bitmap
            if (v != null) map[s.timeBucketSec] = v
        }
        if (!isThumbnailIdentityCurrent(identity)) {
            clearTimelineBitmaps()
            return
        }
        host.miniStrip()?.setSlotBitmaps(map)
        host.detailStrip()?.setSlotBitmaps(map)
    }

    /** 仅「播放中 && speed≥2」跳过 Idle；暂停（含 pause 事件权威）必须允许补图。 */
    private fun shouldSkipPlayingIdleFill(treatAsPaused: Boolean = false): Boolean {
        val paused = treatAsPaused || host.isPaused()
        return !paused && host.playbackSpeed() >= PLAYING_IDLE_SKIP_SPEED
    }

    /**
     * Task D 独占权威：缩略图补图（Idle grab / SEEK-B）是否允许。
     * ≡ §3.0 硬条件：非 Scrub/Pinch/CommittingExact/operating；恢复后仍暂停（或 pause 事件权威）。
     */
    private fun canFillThumbnails(treatAsPaused: Boolean = false): Boolean {
        if (!isThumbnailIdentityCurrent(captureThumbnailIdentity())) return false
        if (!presentationActive || densityGestureActive || !densityMediaQuiesced || lastHostPaused == false) return false
        if (pendingHostCommands.get() != 0) return false
        if (snapshot != null || coordinator.scrubbingActive) return false
        if (exactInFlight) return false
        if (operatingTimeline) return false
        return treatAsPaused || host.isPaused()
    }

    /**
     * IdleCurrentFrameFill：仅用户暂停时用当前已解码帧填播放头 bucket。
     * 禁止 seek；正常播放 / 缩放 / Scrub / operating 期间零调度。
     * @param treatAsPaused pause 事件权威：即使 host.isPaused() 短暂滞后也按已暂停处理
     * @return true 表示已派发 grab 或因 cache/热路径/播放禁 grab 无需再观察该桶
     */
    private fun maybeScheduleIdleFill(treatAsPaused: Boolean = false): Boolean {
        metrics?.recordOperation(TimelineOperationOrigin.TIMELINE_THUMBNAIL)
        if (densityGestureActive) {
            cancelIdleFill()
            return true
        }
        val paused = treatAsPaused || host.isPaused()
        val bucket = planner.bucketFor(model, model.playheadT)
        // 播放中只推进播放头；暂停后再调度缩略图填槽。
        if (!paused) {
            lastObservedFillBucket = bucket
            return true
        }
        // D：统一门禁；Scrub/Pinch/exact/operating 即使 treatAsPaused 也不得补图。
        if (!canFillThumbnails(treatAsPaused)) {
            cancelIdleFill()
            return true
        }
        // 高倍速播放中不抢帧填槽；暂停不受影响（不得仅凭 speed≥2 跳过）。
        if (shouldSkipPlayingIdleFill(treatAsPaused)) {
            return false
        }
        val identity = captureThumbnailIdentity()
        val key = thumbnailKey(bucket, identity)
        val cacheHit = cachedThumbnail(identity, key) != null
        if (!isThumbnailIdentityCurrent(identity)) return true
        val nowMs = SystemClock.elapsedRealtime()
        val filmstripVisible = isFilmstripVisible()
        val decision = fillScheduler.decide(
            filmstripVisible = filmstripVisible,
            densityGestureActive = densityGestureActive,
            scrubbing = coordinator.scrubbingActive,
            exactInFlight = exactInFlight,
            operatingTimeline = operatingTimeline,
            paused = paused,
            playheadT = model.playheadT,
            bucketForPlayhead = bucket,
            cacheAlreadyHasBucket = cacheHit,
            nowMs = nowMs
        )
        if (!decision.shouldGrab) {
            val hotBlocked = !filmstripVisible || coordinator.scrubbingActive ||
                exactInFlight || operatingTimeline
            if (cacheHit || hotBlocked) {
                lastObservedFillBucket = bucket
            }
            return cacheHit || hotBlocked
        }
        lastObservedFillBucket = bucket
        val captureBucket = decision.bucket
        val gen = ++idleFillGeneration
        val commandGeneration = commandMediaGeneration
        idleGrabDispatcher.dispatch {
            val blocked = commandGeneration != MpvCommandGate.currentMediaGeneration() ||
                !isThumbnailIdentityCurrent(identity) ||
                gen != idleFillGeneration || densityGestureActive || lastHostPaused == false ||
                operatingTimeline || coordinator.scrubbingActive || mediaAccessSuspended
            val raw = if (blocked) null else frameSource.grabCurrentFrame(IDLE_GRAB_DIMENSION)
            main.post {
                applyIdleGrabResult(identity, gen, captureBucket, key, raw, treatAsPaused)
            }
        }
        return true
    }

    private fun applyIdleGrabResult(
        identity: ThumbnailMediaIdentity,
        gen: Int,
        captureBucket: Long,
        key: ThumbnailCacheKey,
        raw: Bitmap?,
        treatAsPaused: Boolean = false
    ) {
        if (!isThumbnailIdentityCurrent(identity) || gen != idleFillGeneration) return
        val nowMs = SystemClock.elapsedRealtime()
        val stale = gen != idleFillGeneration || densityGestureActive || operatingTimeline ||
            coordinator.scrubbingActive || exactInFlight
        if (stale || raw == null) {
            fillScheduler.onGrabFinished(captureBucket, success = false, nowMs = nowMs)
            // Idle 失败时仍尝试邻槽 seek 填图（暂停路径）。
            maybeSchedulePausedAdjacentFill(treatAsPaused)
            return
        }
        val bmp = scaleToSlot(raw)
        if (!isThumbnailIdentityCurrent(identity)) return
        memoryCache.put(key, bmp, bmp.byteCount)
        val paused = treatAsPaused || host.isPaused()
        // 正常播放不得进入 Idle grab；若晚到回调时已恢复播放，仅 upsert cache 命中绘制。
        if (paused) {
            publishSlotBitmap(identity, captureBucket, bmp)
        } else {
            publishPlayingIdleBitmap(identity, captureBucket, bmp)
        }
        if (!isThumbnailIdentityCurrent(identity)) return
        fillScheduler.onGrabFinished(captureBucket, success = true, nowMs = nowMs)
        Log.d(PERF_TAG, "idleFill bucket=$captureBucket ok=true")
        maybeSchedulePausedAdjacentFill(treatAsPaused)
    }

    private fun publishPlayingIdleBitmap(identity: ThumbnailMediaIdentity, bucket: Long, bmp: Bitmap) {
        publishSlotBitmap(identity, bucket, bmp)
    }

    private fun publishSlotBitmap(identity: ThumbnailMediaIdentity, bucket: Long, bmp: Bitmap) {
        if (!isThumbnailIdentityCurrent(identity)) return
        host.miniStrip()?.upsertSlotBitmap(bucket, bmp)
        host.detailStrip()?.upsertSlotBitmap(bucket, bmp)
    }

    private fun scaleToSlot(src: Bitmap): Bitmap {
        // 保持源宽高比缩进 OUT_W×OUT_H；禁止 createScaledBitmap(src, OUT_W, OUT_H) 拉伸。
        val target = FilmstripBitmapFit.fitInsideSize(
            src.width,
            src.height,
            TimelineThumbnailKeys.OUT_W,
            TimelineThumbnailKeys.OUT_H
        )
        if (src.width == target.width && src.height == target.height) return src
        val scaled = Bitmap.createScaledBitmap(src, target.width, target.height, true)
        return scaled
    }

    private fun cancelIdleFill() {
        idleFillGeneration++
        fillScheduler.cancel()
    }

    /**
     * @param dispatchRestore true：cancel→Restoring 并 seek 回锚点；false：abandon（Scrub 接管）。
     * @return abandon 时的锚点时间；dispatchRestore 时返回 null。
     */
    private fun cancelPausedAdjacentFill(
        dispatchRestore: Boolean,
        onQuiesced: ((Boolean) -> Unit)? = null
    ): Double? {
        cancelCacheFill(onQuiesced)
        clearPausedFillSeekTimeout()
        pausedFillSeekInFlight = false
        pausedFillCurrentSlot = null
        if (!dispatchRestore) {
            val anchor = pausedFillSession.abandon()
            if (anchor != null) host.onTransientSeekAbandoned()
            pausedFillIdentity = null
            if (!cacheFillActive) setPausedAdjacentFillActive(false)
            host.hidePlayerFillFreeze()
            return anchor
        }
        val restore = pausedFillSession.cancel()
        if (restore != null) {
            setPausedAdjacentFillActive(true)
            beginPausedFillRestoreSeek(restore)
        } else if (!pausedFillSession.active && !cacheFillActive) {
            setPausedAdjacentFillActive(false)
            host.hidePlayerFillFreeze()
        }
        return null
    }

    private fun cancelCacheFill(onQuiesced: ((Boolean) -> Unit)? = null) {
        cacheFillGeneration++
        val worker = filmstripWorker
        if (worker != null && onQuiesced != null) {
            worker.cancelAndNotifyQuiesced(onQuiesced)
        } else if (worker != null && (cacheFillActive || worker.isBusy)) {
            worker.cancel()
        } else {
            onQuiesced?.invoke(true)
        }
        cacheFillActive = false
    }

    private fun maybeSchedulePausedAdjacentFill(treatAsPaused: Boolean = false) {
        if (shouldUseMainSeekFill()) {
            maybeSchedulePausedSeekFill(treatAsPaused)
        } else {
            maybeSchedulePausedCacheFill(treatAsPaused)
        }
    }

    /**
     * nassmb 上 MediaMetadataRetriever 对常见 4K MKV/HEVC 抽帧恒为 null；
     * 有独立抽帧源注入时走 Worker；无源时回退主 seek 填槽 + 冻结遮罩。
     */
    private fun shouldUseMainSeekFill(): Boolean {
        if (useMainSeekFill) return true
        val uri = playbackUri ?: return false
        return uri.startsWith("nassmb://") && filmstripFrameSource == null
    }

    /** R0-THUMB-RULER-CACHE：独立 FrameSource 填槽，零主 Surface seek。 */
    private fun maybeSchedulePausedCacheFill(treatAsPaused: Boolean = false) {
        if (!canFillThumbnails(treatAsPaused) || !isFilmstripVisible()) return
        if (cacheFillActive || pausedFillSession.active || fillScheduler.isInFlight) return
        val identity = captureThumbnailIdentity()
        val uri = identity.uri
        if (uri.isNullOrEmpty()) return
        val worker = ensureFilmstripWorker() ?: return
        val visible = planner.plan(model, visibleOnly = true).toList()
        if (visible.isEmpty()) return
        val playheadBucket = planner.bucketFor(model, model.playheadT)
        val slots = adjacentPlanner.pickEmptyAdjacent(visible, playheadBucket) { b ->
            cachedThumbnail(identity, thumbnailKey(b, identity)) != null
        }
        if (slots.isEmpty() || !isThumbnailIdentityCurrent(identity)) return
        val keys = slots.associate { it.timeBucketSec to thumbnailKey(it.timeBucketSec, identity) }
        val generation = ++cacheFillGeneration
        cacheFillActive = true
        setPausedAdjacentFillActive(true)
        Log.d(PERF_TAG, "cacheFill enqueue n=${slots.size}")
        worker.enqueue(
            uri = uri,
            slots = slots,
            onFrame = { slot, raw ->
                if (generation == cacheFillGeneration) {
                    applyCacheFillFrame(identity, slot, keys.getValue(slot.timeBucketSec), raw)
                }
            },
            onDone = {
                if (generation == cacheFillGeneration && isThumbnailIdentityCurrent(identity)) {
                    cacheFillActive = false
                    if (!pausedFillSession.active) setPausedAdjacentFillActive(false)
                }
            }
        )
    }

    private fun applyCacheFillFrame(
        identity: ThumbnailMediaIdentity,
        slot: ThumbSlot,
        key: ThumbnailCacheKey,
        raw: Bitmap?
    ) {
        if (!isThumbnailIdentityCurrent(identity) || !canFillThumbnails() || densityGestureActive ||
            coordinator.scrubbingActive || !host.isPaused()
        ) {
            return
        }
        if (raw == null) {
            Log.d(PERF_TAG, "cacheFill bucket=${slot.timeBucketSec} ok=false")
            return
        }
        val bmp = scaleToSlot(raw)
        if (!isThumbnailIdentityCurrent(identity)) return
        memoryCache.put(key, bmp, bmp.byteCount)
        publishSlotBitmap(identity, slot.timeBucketSec, bmp)
        Log.d(PERF_TAG, "cacheFill bucket=${slot.timeBucketSec} ok=true")
    }

    private fun ensureFilmstripWorker(): FilmstripThumbnailWorker? {
        filmstripWorker?.let { return it }
        val source = filmstripFrameSource ?: runCatching {
            RetrieverFilmstripFrameSource(host.context())
        }.getOrNull() ?: return null
        val exec = filmstripWorkerExecutor
        val created = if (exec != null) {
            FilmstripThumbnailWorker(source, exec)
        } else {
            FilmstripThumbnailWorker(source)
        }
        filmstripWorker = created
        return created
    }

    /** SEEK-B 旧路径：仅 kill-switch [useMainSeekFill]=true 时使用。 */
    private fun maybeSchedulePausedSeekFill(treatAsPaused: Boolean = false) {
        if (!canFillThumbnails(treatAsPaused) || !isFilmstripVisible()) return
        if (pausedFillSession.active || fillScheduler.isInFlight || cacheFillActive) return
        val identity = captureThumbnailIdentity()
        val visible = planner.plan(model, visibleOnly = true).toList()
        if (visible.isEmpty()) return
        val playheadBucket = planner.bucketFor(model, model.playheadT)
        val slots = adjacentPlanner.pickEmptyAdjacent(visible, playheadBucket) { b ->
            cachedThumbnail(identity, thumbnailKey(b, identity)) != null
        }
        if (!isThumbnailIdentityCurrent(identity)) return
        val start = pausedFillSession.tryStart(
            allowed = true,
            slots = slots,
            restoreT = model.playheadT
        )
        if (!start.accepted) return
        pausedFillIdentity = identity
        val gen = pausedFillSession.generation
        // 钉死 UI 游标锚点，避免后续 time-pos 回调把视口拖到邻槽。
        model.playheadT = start.restoreT
        playheadAnchorT = start.restoreT
        playheadAnchorElapsedMs = playheadClock()
        setPausedAdjacentFillActive(true)
        Log.d(PERF_TAG, "pausedFill(seek+freeze) enqueue n=${slots.size}")
        // 先抓当前帧盖住 Surface，再开始邻槽 seek，避免播放区闪跳。
        val first = start.first!!
        val commandGeneration = commandMediaGeneration
        idleGrabDispatcher.dispatch {
            val raw = if (commandGeneration != MpvCommandGate.currentMediaGeneration() ||
                !isThumbnailIdentityCurrent(identity) || gen != pausedFillSession.generation
            ) null else try {
                frameSource.grabCurrentFrame(FILL_FREEZE_DIMENSION)
            } catch (_: Throwable) {
                null
            }
            main.post {
                if (!isThumbnailIdentityCurrent(identity) || gen != pausedFillSession.generation ||
                    !pausedFillSession.active || densityGestureActive ||
                    coordinator.scrubbingActive || !host.isPaused()
                ) {
                    return@post
                }
                if (raw != null) {
                    host.showPlayerFillFreeze(raw)
                }
                beginPausedFillSeek(first)
            }
        }
    }

    private fun beginPausedFillSeek(slot: ThumbSlot) {
        val identity = pausedFillIdentity ?: return
        if (!isThumbnailIdentityCurrent(identity)) return
        pausedFillCurrentSlot = slot
        pausedFillSeekInFlight = true
        armPausedFillSeekTimeout()
        // 不改 model.playheadT：UI 游标留在 restore 锚点。
        pausedFillSeekDispatcher.dispatchSeek(slot.tCenter)
    }

    private fun beginPausedFillRestoreSeek(tSec: Double) {
        val identity = pausedFillIdentity ?: return
        if (!isThumbnailIdentityCurrent(identity)) return
        pausedFillCurrentSlot = null
        pausedFillSeekInFlight = true
        armPausedFillSeekTimeout()
        pausedFillSeekDispatcher.dispatchSeek(tSec)
    }

    private fun dispatchPausedFillSeekCommand(tSec: Double) {
        val identity = pausedFillIdentity ?: return
        val gen = pausedFillSession.generation
        val mediaGeneration = mediaAccessGeneration.get()
        val commandGeneration = commandMediaGeneration
        val gestureEpoch = MpvCommandGate.currentGestureEpoch()
        MpvCommandGate.executeForMediaAndGestureGeneration(
            commandGeneration,
            gestureEpoch,
            block = {
                val status = runCatching {
                    host.withCurrentMedia {
                        if (released || mediaAccessSuspended ||
                            !isThumbnailIdentityCurrent(identity) || gen != pausedFillSession.generation ||
                            mediaGeneration != mediaAccessGeneration.get() ||
                            !isCommandContextCurrent(commandGeneration, gestureEpoch) || densityGestureActive
                        ) return@withCurrentMedia null
                        val target = host.clampTimelineSubmission(tSec)
                        submitTimelineSeek(arrayOf("seek", target.toString(), "absolute+exact"))
                    }
                }.getOrDefault(-1)
                if (status == null || status < 0) {
                    main.post {
                        if (isThumbnailIdentityCurrent(identity) && gen == pausedFillSession.generation) {
                            completePausedFillSeek(ok = false)
                        }
                    }
                }
            },
            onRejected = {
                main.post {
                    if (isThumbnailIdentityCurrent(identity) && gen == pausedFillSession.generation) {
                        completePausedFillSeek(ok = false)
                    }
                }
            }
        )
    }

    private fun armPausedFillSeekTimeout() {
        clearPausedFillSeekTimeout()
        val identity = pausedFillIdentity ?: return
        val gen = pausedFillSession.generation
        val timeout = Runnable {
            if (!isThumbnailIdentityCurrent(identity) || gen != pausedFillSession.generation) {
                return@Runnable
            }
            pausedFillSeekTimeout = null
            completePausedFillSeek(ok = false)
        }
        pausedFillSeekTimeout = timeout
        main.postDelayed(timeout, PREVIEW_SEEK_TIMEOUT_MS)
    }

    private fun clearPausedFillSeekTimeout() {
        pausedFillSeekTimeout?.let { main.removeCallbacks(it) }
        pausedFillSeekTimeout = null
    }

    private fun completePausedFillSeek(ok: Boolean) {
        val identity = pausedFillIdentity ?: return
        if (!isThumbnailIdentityCurrent(identity)) return
        if (!pausedFillSeekInFlight) return
        pausedFillSeekInFlight = false
        clearPausedFillSeekTimeout()
        if (pausedFillSession.phase == PausedFillPhase.Restoring) {
            val restoreT = pausedFillSession.frozenPlayheadT
            val landed = if (ok && restoreT != null) {
                livePlaybackPosition()?.takeIf { kotlin.math.abs(it - restoreT) <= 0.5 }
            } else null
            if (landed != null) {
                host.onTransientSeekSettled(landed, committed = false)
            } else {
                host.onTransientSeekAbandoned()
            }
            pausedFillSession.onRestoreFinished()
            if (restoreT != null) {
                model.playheadT = restoreT
                playheadAnchorT = restoreT
                playheadAnchorElapsedMs = playheadClock()
            }
            setPausedAdjacentFillActive(false)
            host.hidePlayerFillFreeze()
            schedulePlayheadPaint()
            if (Log.isLoggable(PERF_TAG, Log.VERBOSE)) {
                Log.v(PERF_TAG, "pausedFill restore done ok=$ok")
            }
            return
        }
        if (densityGestureActive || coordinator.scrubbingActive || !host.isPaused()) {
            pausedFillSession.abandon()
            host.onTransientSeekAbandoned()
            setPausedAdjacentFillActive(false)
            host.hidePlayerFillFreeze()
            return
        }
        if (pausedFillSession.phase != PausedFillPhase.Seeking) return
        val shouldGrab = pausedFillSession.onSeekFinished(ok)
        if (shouldGrab) {
            dispatchPausedFillGrab()
        } else {
            handlePausedFillAdvance(pausedFillSession.onGrabFinished(false))
        }
    }

    private fun dispatchPausedFillGrab() {
        val identity = pausedFillIdentity ?: return
        if (!isThumbnailIdentityCurrent(identity)) return
        val slot = pausedFillCurrentSlot ?: run {
            handlePausedFillAdvance(pausedFillSession.onGrabFinished(false))
            return
        }
        val gen = pausedFillSession.generation
        val key = thumbnailKey(slot.timeBucketSec, identity)
        val commandGeneration = commandMediaGeneration
        idleGrabDispatcher.dispatch {
            // 不检查 operatingTimeline：暂停填槽使用 pausedAdjacentFillActive，允许 grab。
            val blocked = commandGeneration != MpvCommandGate.currentMediaGeneration() ||
                !isThumbnailIdentityCurrent(identity) ||
                gen != pausedFillSession.generation || densityGestureActive ||
                coordinator.scrubbingActive || mediaAccessSuspended || !host.isPaused()
            val raw = if (blocked) null else frameSource.grabCurrentFrame(IDLE_GRAB_DIMENSION)
            main.post {
                applyPausedFillGrab(identity, gen, slot, key, raw)
            }
        }
    }

    private fun applyPausedFillGrab(
        identity: ThumbnailMediaIdentity,
        gen: Int,
        slot: ThumbSlot,
        key: ThumbnailCacheKey,
        raw: Bitmap?
    ) {
        if (!isThumbnailIdentityCurrent(identity) || gen != pausedFillSession.generation) return
        val stale = gen != pausedFillSession.generation || densityGestureActive ||
            coordinator.scrubbingActive || !host.isPaused() ||
            pausedFillSession.phase != PausedFillPhase.Grabbing
        if (stale || raw == null) {
            if (pausedFillSession.phase == PausedFillPhase.Grabbing) {
                handlePausedFillAdvance(pausedFillSession.onGrabFinished(false))
            }
            if (Log.isLoggable(PERF_TAG, Log.VERBOSE)) {
                Log.v(PERF_TAG, "pausedFill bucket=${slot.timeBucketSec} ok=false")
            }
            return
        }
        val bmp = scaleToSlot(raw)
        if (!isThumbnailIdentityCurrent(identity)) return
        memoryCache.put(key, bmp, bmp.byteCount)
        publishSlotBitmap(identity, slot.timeBucketSec, bmp)
        if (Log.isLoggable(PERF_TAG, Log.VERBOSE)) {
            Log.v(PERF_TAG, "pausedFill bucket=${slot.timeBucketSec} ok=true")
        }
        if (isThumbnailIdentityCurrent(identity)) {
            handlePausedFillAdvance(pausedFillSession.onGrabFinished(true))
        }
    }

    private fun handlePausedFillAdvance(adv: PausedFillAdvance) {
        when {
            adv.nextSeek != null -> beginPausedFillSeek(adv.nextSeek)
            adv.restoreT != null -> beginPausedFillRestoreSeek(adv.restoreT)
            else -> setPausedAdjacentFillActive(false)
        }
    }

    fun setPlaybackUri(uri: String?) {
        if (released) return
        val currentCommandGeneration = MpvCommandGate.currentMediaGeneration()
        val mediaChanged = !playbackUriBound || playbackUri != uri ||
            commandMediaGeneration != currentCommandGeneration
        if (mediaChanged) {
            mediaAccessSuspended = true
            val generation = mediaAccessGeneration.incrementAndGet()
            playheadAnchorT = 0.0
            playheadAnchorElapsedMs = playheadClock()
            model = TimelineCoordinateModel(model.durationSec, model.viewportWidthPx, model.densityPxPerSec, generation)
            invalidateDensityQuiescence()
            retireThumbnailNamespace()
            clearTimelineBitmaps()
            clearPreviewIntervalWake()
            clearPreviewSeekTimeout()
            clearPreviewRestartQuarantine()
            clearPausedFillSeekTimeout()
            cancelIdleFill()
            fillScheduler = IdleCurrentFrameFillScheduler()
            lastObservedFillBucket = Long.MIN_VALUE
            cancelCacheFill()
            previewSeekGeneration++
            previewSeekInFlight = false
            previewSeekCommandGeneration = -1L
            deferredFastSeek = null
            clearExactSeek()
            lastHostPaused = null
            pausedFillSeekInFlight = false
            pausedFillCurrentSlot = null
            pausedFillSession.abandon()
            pausedFillIdentity = null
            setPausedAdjacentFillActive(false)
            host.hidePlayerFillFreeze()
            coordinator.abortForDensityGesture()
            snapshot = null
            densityGestureActive = false
            densityWasPlaying = null
            releaseScrubControls()
            thumbnailNamespace = "$thumbnailOwnerId:${mediaAccessGeneration.get()}"
        }
        playbackUri = uri
        commandMediaGeneration = currentCommandGeneration
        playbackUriBound = true
        mediaAccessSuspended = uri == null
    }

    private fun clearTimelineBitmaps() {
        host.miniStrip()?.clearTimelineBitmaps()
        host.detailStrip()?.clearTimelineBitmaps()
    }

    /** 删除当前媒体前立即封锁手势、排队 seek 与抽帧入口。 */
    fun quiesceMediaAccess() {
        mediaAccessGeneration.incrementAndGet()
        retireThumbnailNamespace()
        thumbnailNamespace = "$thumbnailOwnerId:${mediaAccessGeneration.get()}"
        playbackUriBound = true
        playbackUri = null
        mediaAccessSuspended = true
        lastHostPaused = null
        clearTimelineBitmaps()
        clearPreviewIntervalWake()
        clearPreviewSeekTimeout()
        previewSeekGeneration++
        previewSeekInFlight = false
        deferredFastSeek = null
        clearExactSeek()
        coordinator.abortForDensityGesture()
        snapshot = null
        invalidateDensityQuiescence()
        densityGestureActive = false
        densityWasPlaying = null
        releaseScrubControls()
        cancelIdleFill()
        cancelPausedAdjacentFill(dispatchRestore = false)
    }

    /** 在后台等待无头会话释放；超时返回 false，调用方不得继续删除。 */
    fun awaitMediaAccessQuiesced(timeoutMs: Long): Boolean =
        filmstripWorker?.cancelAndWait(timeoutMs) ?: true

    fun quiesceMediaAccessAndWait(): Boolean {
        quiesceMediaAccess()
        return awaitMediaAccessQuiesced(FilmstripThumbnailWorker.DEFAULT_CANCEL_WAIT_MS)
    }

    fun release() {
        releaseInternal()
    }

    fun releaseAndWait() {
        releaseInternal()
        filmstripWorker?.releaseAndWait()
        filmstripWorker = null
    }

    private fun releaseInternal() {
        if (released) return
        released = true
        mediaAccessGeneration.incrementAndGet()
        retireThumbnailNamespace()
        playbackUri = null
        mediaAccessSuspended = true
        clearExactSeek()
        snapshot = null
        invalidateDensityQuiescence()
        densityGestureActive = false
        densityWasPlaying = null
        coordinator.abortForDensityGesture()
        releaseScrubControls()
        lastHostPaused = null
        uiCoalescer.cancel()
        clearPreviewIntervalWake()
        clearPreviewSeekTimeout()
        clearPreviewRestartQuarantine()
        clearPausedFillSeekTimeout()
        previewSeekInFlight = false
        previewSeekGeneration++
        previewSeekCommandGeneration = -1L
        deferredFastSeek = null
        pausedFillSeekInFlight = false
        cancelIdleFill()
        cancelCacheFill()
        val worker = filmstripWorker
        if (worker != null) {
            worker.release()
        } else {
            filmstripFrameSource?.destroy()
        }
        pausedFillSession.abandon()
        pausedFillIdentity = null
        setPausedAdjacentFillActive(false)
        host.hidePlayerFillFreeze()
        cancelScrub()
        clearTimelineBitmaps()
    }

    companion object {
        internal const val EXACT_CONFIRM_TIMEOUT_MS = 5_000L
        private val nextExactReplyId = AtomicLong(0L)
        internal const val PREVIEW_INTERVAL_MS = 500L
        /** 预览 seek 等待 PLAYBACK_RESTART 的上限；超时后释放 in-flight 以追逐最新目标。 */
        internal const val PREVIEW_SEEK_TIMEOUT_MS = 1_500L
        private const val DENSITY_QUIESCENCE_TIMEOUT_MS = 1_000L
        private const val RESUME_QUIESCENCE_TIMEOUT_MS = 3_000L
        /** 播放倍速达到该阈值时跳过播放中 Idle 填槽（暂停仍可填）。 */
        internal const val PLAYING_IDLE_SKIP_SPEED = 2.0
        private const val IDLE_GRAB_DIMENSION = 384
        /** 填槽冻结遮罩抓取边长（全屏观感，不进胶片 cache）。 */
        private const val FILL_FREEZE_DIMENSION = 720
        /**
         * 暂停填槽硬上限（SEEK-B）：选槽仍受 `plan(visibleOnly=true)` 约束，
         * 实际最多填满当前可见窗空槽；48 仅防异常密度下队列失控。
         */
        private const val MAX_PAUSED_VISIBLE_FILL_SLOTS = 48
        private const val PERF_TAG = "TimelinePerf"
        /**
         * kill-switch：true 恢复 SEEK-B 主 seek 填槽（默认 false = 标尺帧缓存路径）。
         */
        @Volatile
        var useMainSeekFill: Boolean = false

        @Volatile
        var operatingTimeline: Boolean = false
            private set

        /** 暂停相邻填槽进行中；与 Scrub 的 operatingTimeline 分离，避免挡掉本会话 grab。 */
        @Volatile
        var pausedAdjacentFillActive: Boolean = false
            private set

        fun formatTime(t: Double): String = SeekController.formatTime(t)

        internal fun buildSeekCommand(action: TimelineSeekAction): Array<String> = when (action) {
            is TimelineSeekAction.Fast -> arrayOf("seek", "${action.timeSec}", "absolute+exact")
            is TimelineSeekAction.Exact -> arrayOf("seek", "${action.timeSec}", "absolute+exact")
        }

        internal fun setOperatingFlag(active: Boolean) {
            operatingTimeline = active
        }

        internal fun setPausedAdjacentFillActive(active: Boolean) {
            pausedAdjacentFillActive = active
        }
    }

    internal fun beginScrubForTest() = beginScrub()
    internal fun moveScrubForTest(t: Double) = moveScrub(t)
    internal fun endScrubForTest(t: Double) = endScrub(t)
    internal fun beginDensityGestureForTest() = beginDensityGesture()
    internal fun endDensityGestureForTest() = endDensityGesture()
    internal val densityMediaQuiescedForTest: Boolean
        get() = densityMediaQuiesced
    internal val densityQuiescencePendingForTest: Boolean
        get() = densityQuiescencePending
    internal fun maybeScheduleIdleFillForTest() = maybeScheduleIdleFill()
    internal fun maybeSchedulePausedAdjacentFillForTest() = maybeSchedulePausedAdjacentFill()
    internal fun canFillThumbnailsForTest(treatAsPaused: Boolean = false): Boolean =
        canFillThumbnails(treatAsPaused)

    /** 相位骨架；补图门禁以 [canFillThumbnails] 为准（IdlePaused / PostGestureSafeIdleFill）。 */
    internal fun interactionPhaseForTest(): TimelineInteractionPhase = resolveInteractionPhase()

    private fun resolveInteractionPhase(): TimelineInteractionPhase = when {
        densityGestureActive -> TimelineInteractionPhase.PinchZooming
        coordinator.scrubbingActive -> TimelineInteractionPhase.Scrubbing
        exactInFlight -> TimelineInteractionPhase.CommittingExact
        canFillThumbnails() && (fillScheduler.isInFlight || pausedFillSession.active || cacheFillActive) ->
            TimelineInteractionPhase.PostGestureSafeIdleFill
        host.isPaused() -> TimelineInteractionPhase.IdlePaused
        else -> TimelineInteractionPhase.IdlePlaying
    }

    /** 单测专用：武装预览 seek 超时，不依赖 native MPV 命令。 */
    internal fun armPreviewSeekTimeoutForTest() {
        previewSeekInFlight = true
        armPreviewSeekTimeout()
    }

    internal fun installPlayheadClockForTest(clock: () -> Long) {
        playheadClock = clock
    }

    internal fun tickPlayheadFrameForTest() {
        if (host.isPaused() || isSeeking || densityGestureActive) return
        model.playheadT = extrapolatedPlayhead()
        maybeScheduleIdleForPlayheadBucket()
    }

    internal fun ensurePlayheadFramesForTest() = ensurePlayheadFrames()

    internal fun extrapolatedPlayheadForTest(): Double = extrapolatedPlayhead()
}
