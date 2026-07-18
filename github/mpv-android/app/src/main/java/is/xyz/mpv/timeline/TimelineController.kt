package `is`.xyz.mpv.timeline

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.R
import `is`.xyz.mpv.player.SeekController

/**
 * 单一时间线控制器：坐标 / Scrub / 预览 / exact seek；SeekBar 路径永不拆除。
 */
class TimelineController(
    private val host: Host,
    private val preview: TimelinePreviewProvider,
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
        fun showScrubOverlay(bitmap: Bitmap?)
        fun hideScrubOverlay()
        fun showDetail(show: Boolean)
        fun isDetailVisible(): Boolean
        fun miniStrip(): TimelineStripView?
        fun detailStrip(): TimelineStripView?
        fun onTimelineSeekCommitted(t: Double)
        fun gestureLock(): TimelineGestureLock
        fun setUserOperatingTimeline(active: Boolean)
        /** 详视顶栏 HUD：当前/总长 · 可见窗口（捏合时可见秒数会变） */
        fun setDetailHud(text: String)
    }

    val stateMachine = ScrubStateMachine()
    val gestureLock get() = host.gestureLock()
    var model: TimelineCoordinateModel = TimelineCoordinateModel(1.0, 1000f, 10f)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var lastPreview: Bitmap? = null
    private var commitTimeout: Runnable? = null
    private val planner = ThumbnailSlotPlanner()

    /** Spec 07：30–60ms 合并预览请求，减轻主实例 keyframe seek 卡顿。 */
    private var pendingPreviewT: Double? = null
    private var previewThrottlePosted = false
    private val previewThrottleMs = 50L
    private val previewThrottleRunnable = Runnable {
        previewThrottlePosted = false
        val target = pendingPreviewT ?: return@Runnable
        if (!stateMachine.scrubActive) return@Runnable
        if (bitmapForTime(target) != null) {
            refreshSlotsFromCacheOnly()
            return@Runnable
        }
        val gen = stateMachine.onMoveRequest()
        preview.request(gen, target, 120) { g, bmp ->
            if (stateMachine.discardIfStalePreview(g)) return@request
            if (!stateMachine.acceptPreview(g)) return@request
            if (bmp != null) {
                lastPreview = bmp
                host.showScrubOverlay(bmp)
                putNearbyCache(target, bmp)
                refreshSlotsFromCacheOnly()
            } else {
                host.showScrubOverlay(lastPreview)
            }
        }
    }

    fun isEnabled(): Boolean = enabled

    fun onDurationOrViewport(duration: Double, viewportPx: Float) {
        val t = model.playheadT
        val prevD = model.densityPxPerSec
        val vp = viewportPx.coerceAtLeast(1f)
        model = TimelineCoordinateModel(duration.coerceAtLeast(0.1), vp, prevD)
        model.playheadT = t
        val (minD, maxD) = model.clampDensityBounds()
        val mid = (vp / 20f).coerceIn(minD, maxD)
        // 片长未就绪时密度可能被撑到极大；越界或贴边都回到约 20s 可见
        if (prevD < minD || prevD > maxD || prevD <= minD * 1.15f || prevD <= 10.5f) {
            model.setDensityPxPerSec(mid)
        } else {
            model.setDensityPxPerSec(prevD.coerceIn(minD, maxD))
        }
        rebindViews()
    }

    fun onPlaybackTime(timePos: Double) {
        if (stateMachine.scrubActive) return
        model.playheadT = timePos
        host.miniStrip()?.invalidate()
        host.detailStrip()?.invalidate()
        refreshSlotsFromCacheOnly()
    }

    fun openDetail() {
        if (!enabled) {
            Toast.makeText(host.context(), R.string.timeline_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        host.showDetail(true)
        host.miniStrip()?.visibility = View.GONE
        rebindViews()
        refreshSlotsFromCacheOnly()
        // 打开详视时抓一帧铺底，避免下方预览区整片死黑
        host.showScrubOverlay(lastPreview)
        preview.grabCurrent(160) { bmp ->
            if (!host.isDetailVisible() || stateMachine.scrubActive) return@grabCurrent
            if (bmp != null) {
                lastPreview = bmp
                host.showScrubOverlay(bmp)
                putNearbyCache(host.timePosSec(), bmp)
                refreshSlotsFromCacheOnly()
            }
        }
    }

    fun closeDetail() {
        if (stateMachine.scrubActive) {
            cancelScrub()
        }
        host.showDetail(false)
        host.miniStrip()?.visibility = View.VISIBLE
        rebindViews()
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
            override fun onDensityChanged() {
                // 缩放只改 d：标尺刻度变密/变疏即反馈；仅查缓存，禁止 MainGrab seek 填槽
                rebindViews()
                refreshSlotsFromCacheOnly()
                refreshDetailHud()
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
        rebindViews()
    }

    private fun rebindViews() {
        host.miniStrip()?.bindModel(model)
        host.detailStrip()?.bindModel(model)
        refreshDetailHud()
    }

    private fun refreshDetailHud() {
        if (!host.isDetailVisible()) return
        val text = host.detailStrip()?.formatHud().orEmpty()
        if (text.isNotEmpty()) host.setDetailHud(text)
    }

    private fun beginScrub() {
        if (!enabled) return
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
        stateMachine.onPointerDown(snap)
        host.setPaused(true)
        host.setMuted(true)
        // 先铺最近帧/当前帧，禁止空遮罩黑闪
        host.showScrubOverlay(lastPreview)
        bitmapForTime(snap.timePosSec)?.let {
            lastPreview = it
            host.showScrubOverlay(it)
        }
        preview.grabCurrent(120) { bmp ->
            if (!stateMachine.scrubActive) return@grabCurrent
            if (bmp != null) {
                lastPreview = bmp
                host.showScrubOverlay(bmp)
                putNearbyCache(snap.timePosSec, bmp)
                refreshSlotsFromCacheOnly()
            }
        }
        stateMachine.onEnteredScrubbing()
    }

    private fun moveScrub(t: Double) {
        if (!stateMachine.scrubActive) return
        model.playheadT = t
        // 缓存命中立即刷新遮罩与槽位；未命中保留上一帧（禁止黑闪）
        val cached = bitmapForTime(t)
        if (cached != null) {
            lastPreview = cached
            host.showScrubOverlay(cached)
        } else {
            host.showScrubOverlay(lastPreview)
        }
        rebindViews()
        schedulePreview(t)
    }

    private fun schedulePreview(t: Double) {
        pendingPreviewT = t
        if (previewThrottlePosted) return
        previewThrottlePosted = true
        main.postDelayed(previewThrottleRunnable, previewThrottleMs)
    }

    private fun endScrub(t: Double) {
        if (!stateMachine.scrubActive) return
        model.playheadT = t
        pendingPreviewT = null
        previewThrottlePosted = false
        main.removeCallbacks(previewThrottleRunnable)
        preview.cancelAll()
        val gen = stateMachine.onPointerUp()
        commitSeek(t, gen)
    }

    private fun cancelScrub() {
        pendingPreviewT = null
        previewThrottlePosted = false
        main.removeCallbacks(previewThrottleRunnable)
        if (!stateMachine.scrubActive) {
            gestureLock.release(GestureLockOwner.TIMELINE)
            host.setUserOperatingTimeline(false)
            setOperatingFlag(false)
            return
        }
        preview.cancelAll()
        stateMachine.onCancel() // → RESTORING，保留 snapshot
        finishRestoreAfterAbort(restoreTimePos = true)
    }

    private fun commitSeek(t: Double, gen: Long) {
        MpvCommandGate.execute {
            try {
                MPVLib.command(arrayOf("seek", "$t", "absolute+exact"))
            } catch (_: Throwable) {
                main.post {
                    if (stateMachine.discardIfStaleSeek(gen)) return@post
                    stateMachine.onSeekFailed()
                    Toast.makeText(host.context(), R.string.timeline_seek_failed, Toast.LENGTH_SHORT).show()
                    // 失败经 RESTORING：回原 time-pos，释锁，避免卡在 Scrub
                    finishRestoreAfterAbort(restoreTimePos = true)
                }
                return@execute
            }
            main.post {
                if (!stateMachine.acceptSeekFrame(gen)) return@post
                // 以 time-pos 容差确认；超时降级进入 RESTORING
                commitTimeout?.let { main.removeCallbacks(it) }
                val timeout = Runnable { finishRestore(gen) }
                commitTimeout = timeout
                main.postDelayed(timeout, 800)
                // 立即尝试一次
                maybeConfirmSeek(gen, t)
            }
        }
    }

    fun onMpvTimePos(timePos: Double) {
        if (stateMachine.phase != ScrubPhase.COMMITTING_SEEK) return
        val target = model.playheadT
        if (kotlin.math.abs(timePos - target) <= 1.5) {
            finishRestore(stateMachine.seekGeneration)
        }
    }

    private fun maybeConfirmSeek(gen: Long, target: Double) {
        val pos = host.timePosSec()
        if (kotlin.math.abs(pos - target) <= 1.5) {
            finishRestore(gen)
        }
    }

    private fun finishRestore(gen: Long) {
        if (stateMachine.discardIfStaleSeek(gen) && stateMachine.phase == ScrubPhase.COMMITTING_SEEK) {
            // 仍可能是当前 gen 已被确认
        }
        if (stateMachine.phase != ScrubPhase.COMMITTING_SEEK &&
            stateMachine.phase != ScrubPhase.RESTORING
        ) return
        if (stateMachine.phase == ScrubPhase.COMMITTING_SEEK) {
            stateMachine.onSeekFrameConfirmed()
        }
        commitTimeout?.let { main.removeCallbacks(it) }
        commitTimeout = null
        val snap = stateMachine.snapshot
        // 08：先确保主 Surface 可见（遮罩隐藏）再恢复 mute/speed/play
        host.hideScrubOverlay()
        restoreFrom(snap, seekTimePos = false)
        stateMachine.onRestored()
        gestureLock.release(GestureLockOwner.TIMELINE)
        host.setUserOperatingTimeline(false)
        setOperatingFlag(false)
        host.onTimelineSeekCommitted(model.playheadT)
        refreshSlotsFromCacheOnly()
    }

    /** CANCEL / Seek 失败：经 RESTORING 回 OFF，并 seek 回拖动前位置 */
    private fun finishRestoreAfterAbort(restoreTimePos: Boolean) {
        if (stateMachine.phase != ScrubPhase.RESTORING && stateMachine.phase != ScrubPhase.OFF) {
            stateMachine.onCancel()
        }
        commitTimeout?.let { main.removeCallbacks(it) }
        commitTimeout = null
        val snap = stateMachine.snapshot
        host.hideScrubOverlay()
        restoreFrom(snap, seekTimePos = restoreTimePos)
        if (snap != null) {
            model.playheadT = snap.timePosSec
            rebindViews()
        }
        stateMachine.onRestored()
        gestureLock.release(GestureLockOwner.TIMELINE)
        host.setUserOperatingTimeline(false)
        setOperatingFlag(false)
    }

    private fun restoreFrom(snap: ScrubSnapshot?, seekTimePos: Boolean) {
        if (snap == null) return
        if (seekTimePos) {
            MpvCommandGate.execute {
                try {
                    MPVLib.command(arrayOf("seek", "${snap.timePosSec}", "absolute+exact"))
                } catch (_: Throwable) { /* 降级：仍恢复 mute/speed */ }
            }
        }
        host.setMuted(snap.wasMuted)
        host.setPlaybackSpeed(snap.speed)
        host.setPaused(!snap.wasPlaying)
    }

    private fun bitmapForTime(t: Double): Bitmap? {
        val key = TimelineThumbnailKeys.forTime(model, planner, t)
        return memoryCache.get(key) as? Bitmap
    }

    private fun putNearbyCache(t: Double, bmp: Bitmap) {
        val key = TimelineThumbnailKeys.forTime(model, planner, t)
        memoryCache.put(key, bmp, bmp.byteCount)
    }

    /** 非 Scrub：仅缓存命中，禁止 MainGrab seek */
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
        cancelScrub()
        preview.release()
        memoryCache.clear()
        lastPreview = null
    }

    companion object {
        @Volatile
        var operatingTimeline: Boolean = false
            private set

        fun formatTime(t: Double): String = SeekController.formatTime(t)

        internal fun setOperatingFlag(active: Boolean) {
            operatingTimeline = active
        }
    }
}
