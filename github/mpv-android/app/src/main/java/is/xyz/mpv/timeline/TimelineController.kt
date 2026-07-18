package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R
import `is`.xyz.mpv.player.SeekController
import kotlin.math.abs

class TimelineController(
    private val host: Host,
    @Suppress("UNUSED_PARAMETER") preview: TimelinePreviewProvider? = null,
    private val memoryCache: ThumbnailMemoryCache = ThumbnailMemoryCache(),
    private val enabled: Boolean = true
) {
    interface Host {
        fun context(): android.content.Context
        fun isPaused(): Boolean
        fun setPaused(paused: Boolean)
        fun isMuted(): Boolean
        fun setMuted(muted: Boolean)
        fun playbackSpeed(): Double
        fun setPlaybackSpeed(speed: Double)
        fun durationSec(): Double
        fun timePosSec(): Double
        fun showDetail(show: Boolean)
        fun isDetailVisible(): Boolean
        fun miniStrip(): TimelineStripView?
        fun detailStrip(): TimelineStripView?
        fun onTimelineSeekCommitted(t: Double)
        fun gestureLock(): TimelineGestureLock
        fun setUserOperatingTimeline(active: Boolean)
        fun setDetailHud(text: String)
    }

    val gestureLock get() = host.gestureLock()
    var model: TimelineCoordinateModel = TimelineCoordinateModel(1.0, 1000f, 10f)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val coordinator = TimelineSeekCoordinator(previewIntervalMs = PREVIEW_INTERVAL_MS)
    private val planner = ThumbnailSlotPlanner()
    private val uiCoalescer = TimelineUiFrameCoalescer { callback ->
        val timelineView = host.miniStrip() ?: host.detailStrip()
        if (timelineView != null) timelineView.postOnAnimation(callback) else main.post(callback)
    }

    private var snapshot: ScrubSnapshot? = null
    private var exactInFlight: Boolean = false
    private var previewSeekInFlight: Boolean = false
    private var densityWasPlaying: Boolean? = null
    private var commitTimeout: Runnable? = null
    private var previewIntervalWake: Runnable? = null
    private var refreshSlotsRequested: Boolean = false
    private var densityGestureActive: Boolean = false
    private var uiRebindCount: Int = 0

    internal val uiRebindCountForTest: Int
        get() = uiRebindCount
    internal val isScrubbingForTest: Boolean
        get() = coordinator.scrubbingActive
    internal val isPreviewSuspendedForTest: Boolean
        get() = coordinator.previewSuspendedForTest

    private val isSeeking: Boolean
        get() = coordinator.scrubbingActive || exactInFlight

    fun isEnabled(): Boolean = enabled

    fun onDurationOrViewport(duration: Double, viewportPx: Float) {
        val t = model.playheadT
        val prevD = model.densityPxPerSec
        val vp = viewportPx.coerceAtLeast(1f)
        val dur = duration.coerceAtLeast(10.0)
        model = TimelineCoordinateModel(dur, vp, prevD)
        model.playheadT = t.coerceIn(0.0, dur)
        val (minD, maxD) = model.clampDensityBounds()
        val mid = (vp / 20f).coerceIn(minD, maxD)
        if (prevD < minD || prevD > maxD || prevD <= minD * 1.05f) {
            model.setDensityPxPerSec(mid)
        } else {
            model.setDensityPxPerSec(prevD.coerceIn(minD, maxD))
        }
        scheduleUiRefresh()
    }

    fun onPlaybackTime(timePos: Double) {
        if (isSeeking) return
        model.playheadT = timePos
        scheduleUiRefresh()
    }

    fun openDetail() {
        if (!enabled) {
            Toast.makeText(host.context(), R.string.timeline_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        host.showDetail(true)
        host.miniStrip()?.visibility = View.GONE
        scheduleUiRefresh()
    }

    fun closeDetail() {
        if (coordinator.scrubbingActive) {
            cancelScrub()
        }
        host.showDetail(false)
        host.miniStrip()?.visibility = View.VISIBLE
        scheduleUiRefresh()
    }

    fun attachStripListeners() {
        val listener = object : TimelineStripView.Listener {
            override fun onScrubStart() = beginScrub()
            override fun onScrubMove(t: Double) = moveScrub(t)
            override fun onScrubEnd(t: Double) = endScrub(t)
            override fun onScrubCancel() = cancelScrub()
            override fun onOpenDetailRequested() {
                if (!host.isDetailVisible()) openDetail()
            }
            override fun onDensityGestureStart() = beginDensityGesture()
            override fun onDensityGestureEnd() {
                endDensityGesture()
                scheduleUiRefresh(refreshSlots = true)
            }
            override fun onDensityChanged() {
                // 详情条带自身已更新模型，只需触发当前画面的重绘。
                host.detailStrip()?.invalidate()
            }
        }
        host.miniStrip()?.apply {
            this.listener = listener
            miniMode = true
            allowPinch = false
        }
        host.detailStrip()?.apply {
            this.listener = listener
            miniMode = false
            allowPinch = true
        }
        scheduleUiRefresh()
    }

    private fun scheduleUiRefresh(refreshSlots: Boolean = true) {
        if (densityGestureActive && refreshSlots) {
            return
        }
        refreshSlotsRequested = refreshSlotsRequested || refreshSlots
        uiCoalescer.schedule {
            rebindViews()
            if (refreshSlotsRequested) {
                refreshSlotsRequested = false
                refreshSlotsFromCacheOnly()
            }
        }
    }

    private fun rebindViewsLightweight() {
        host.miniStrip()?.bindModel(model)
        host.detailStrip()?.bindModel(model)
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

    private fun beginScrub() {
        if (!enabled) return
        if (!coordinator.canBegin || exactInFlight) return
        if (!gestureLock.tryAcquire(GestureLockOwner.TIMELINE) &&
            gestureLock.owner != GestureLockOwner.TIMELINE
        ) return
        host.setUserOperatingTimeline(true)
        setOperatingFlag(true)
        val snap = ScrubSnapshot(
            wasPlaying = !host.isPaused(),
            wasMuted = host.isMuted(),
            speed = host.playbackSpeed(),
            timePosSec = host.timePosSec()
        )
        snapshot = snap
        if (snap.wasPlaying) {
            host.setPaused(true)
        }
        coordinator.begin(snap.timePosSec)
    }

    private fun beginDensityGesture() {
        if (!enabled || densityGestureActive) return
        densityGestureActive = true
        densityWasPlaying = !host.isPaused()
        refreshSlotsRequested = false
        coordinator.suspendPreview()
        host.setPaused(true)
    }

    private fun endDensityGesture() {
        if (!densityGestureActive) return
        densityGestureActive = false
        val wasPlaying = densityWasPlaying
        densityWasPlaying = null
        coordinator.resumePreview()
        if (wasPlaying != null && !isSeeking) {
            host.setPaused(!wasPlaying)
        }
    }

    private fun moveScrub(t: Double) {
        if (!coordinator.scrubbingActive) return
        model.playheadT = t
        scheduleUiRefresh()
        val action = coordinator.move(t)
        handlePreviewAction(action)
    }

    private fun endScrub(t: Double) {
        if (!coordinator.scrubbingActive) return
        model.playheadT = t
        clearPreviewIntervalWake()
        val action = coordinator.end(t)
        if (action is TimelineSeekAction.Exact) {
            dispatchExactSeek(action)
        }
    }

    private fun cancelScrub() {
        if (!coordinator.scrubbingActive) {
            gestureLock.release(GestureLockOwner.TIMELINE)
            host.setUserOperatingTimeline(false)
            setOperatingFlag(false)
            return
        }
        clearPreviewIntervalWake()
        val action = coordinator.cancel()
        if (action is TimelineSeekAction.Exact) {
            dispatchExactSeek(action)
        }
    }

    private fun dispatchFastSeek(action: TimelineSeekAction.Fast) {
        val cmd = buildSeekCommand(action)
        previewSeekInFlight = true
        MpvCommandGate.execute {
            try {
                MPVLib.command(cmd)
            } catch (_: Throwable) {
                main.post {
                    previewSeekInFlight = false
                    val next = coordinator.onFastSeekFinished()
                    handlePreviewAction(next)
                }
            }
        }
    }

    fun onMpvPlaybackRestart() {
        if (!previewSeekInFlight) return
        previewSeekInFlight = false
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

    private fun dispatchExactSeek(action: TimelineSeekAction.Exact) {
        clearPreviewIntervalWake()
        exactInFlight = true
        val target = action.timeSec
        model.playheadT = target
        val cmd = buildSeekCommand(action)
        MpvCommandGate.execute {
            try {
                MPVLib.command(cmd)
            } catch (_: Throwable) {
                main.post { failExactSeek() }
                return@execute
            }
            main.post {
                if (!exactInFlight) return@post
                commitTimeout?.let { main.removeCallbacks(it) }
                val timeout = Runnable { failExactSeek() }
                commitTimeout = timeout
                main.postDelayed(timeout, EXACT_CONFIRM_TIMEOUT_MS)
                maybeConfirmExactSeek(target)
            }
        }
    }

    private fun maybeConfirmExactSeek(target: Double) {
        val pos = host.timePosSec()
        if (abs(pos - target) <= EXACT_CONFIRM_TOLERANCE_SEC) {
            confirmExactSeek()
        }
    }

    fun onMpvTimePos(timePos: Double) {
        if (!exactInFlight) return
        val target = model.playheadT
        if (abs(timePos - target) <= EXACT_CONFIRM_TOLERANCE_SEC) {
            confirmExactSeek()
        }
    }

    private fun confirmExactSeek() {
        if (!exactInFlight) return
        exactInFlight = false
        commitTimeout?.let { main.removeCallbacks(it) }
        commitTimeout = null
        val snap = snapshot
        snapshot = null
        coordinator.onExactSeekConfirmed()
        gestureLock.release(GestureLockOwner.TIMELINE)
        host.setUserOperatingTimeline(false)
        setOperatingFlag(false)
        val shouldResume = snap?.wasPlaying == true && densityWasPlaying == null
        if (shouldResume) {
            host.setPaused(false)
        }
        host.onTimelineSeekCommitted(model.playheadT)
        scheduleUiRefresh()
    }

    private fun failExactSeek() {
        if (!exactInFlight) return
        exactInFlight = false
        commitTimeout?.let { main.removeCallbacks(it) }
        commitTimeout = null
        snapshot = null
        coordinator.onExactSeekConfirmed()
        gestureLock.release(GestureLockOwner.TIMELINE)
        host.setUserOperatingTimeline(false)
        setOperatingFlag(false)
        Toast.makeText(host.context(), R.string.timeline_seek_failed, Toast.LENGTH_SHORT).show()
        scheduleUiRefresh()
    }

    private fun refreshSlotsFromCacheOnly() {
        val slots = planner.plan(model)
        val map = HashMap<Long, Bitmap>()
        for (s in slots) {
            val key = TimelineThumbnailKeys.forBucket(model, s.timeBucketSec)
            val v = memoryCache.get(key) as? Bitmap
            if (v != null) map[s.timeBucketSec] = v
        }
        host.miniStrip()?.setSlotBitmaps(map)
        host.detailStrip()?.setSlotBitmaps(map)
    }

    fun release() {
        clearPreviewIntervalWake()
        previewSeekInFlight = false
        cancelScrub()
        memoryCache.clear()
    }

    companion object {
        internal const val EXACT_CONFIRM_TOLERANCE_SEC = 1.5
        internal const val EXACT_CONFIRM_TIMEOUT_MS = 3_000L
        internal const val PREVIEW_INTERVAL_MS = 500L

        @Volatile
        var operatingTimeline: Boolean = false
            private set

        fun formatTime(t: Double): String = SeekController.formatTime(t)

        internal fun buildSeekCommand(action: TimelineSeekAction): Array<String> = when (action) {
            is TimelineSeekAction.Fast -> arrayOf("seek", "${action.timeSec}", "absolute+exact")
            is TimelineSeekAction.Exact -> arrayOf("seek", "${action.timeSec}", "absolute+exact")
        }

        internal fun setOperatingFlag(active: Boolean) {
            operatingTimeline = active
        }
    }

    internal fun beginScrubForTest() = beginScrub()
    internal fun moveScrubForTest(t: Double) = moveScrub(t)
    internal fun endScrubForTest(t: Double) = endScrub(t)
    internal fun beginDensityGestureForTest() = beginDensityGesture()
    internal fun endDensityGestureForTest() = endDensityGesture()
}
