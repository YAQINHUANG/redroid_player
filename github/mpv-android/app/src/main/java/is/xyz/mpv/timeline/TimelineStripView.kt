package `is`.xyz.mpv.timeline

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.util.ArrayList
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * 固定中线时间线条（剪辑软件惯例）：
 * - 详视：上方时间标尺 + 下方胶片缩略图条 + 中线播放头（三角帽）
 * - 迷你：稀疏时间标尺 + 胶片条 + 中线
 * - 单指 Scrub；详视双指只改密度，绝不进入 Scrub / 不拉遮罩
 */
class TimelineStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    data class RulerStyle(val majorDivisor: Int, val minorDivisor: Int)

    class ScrubPress(val isCurrent: () -> Boolean, val start: () -> Boolean)

    interface Listener {
        /** Capture the cancellation position on press. Start only after horizontal drag admission. */
        fun captureScrubStart(visiblePosition: Double?): ScrubPress
        fun onScrubMove(t: Double)
        fun onScrubEnd(t: Double)
        fun onScrubCancel()
        fun onOpenDetailRequested()
        fun onDensityGestureStart()
        fun canApplyDensityGesture(): Boolean = true
        fun onDensityGestureEnd()
        fun onDensityGestureCancel() = onDensityGestureEnd()
        fun onDensityChanged()
    }

    var listener: Listener? = null
    var model: TimelineCoordinateModel? = null
    private var lastPaintedMedia = Long.MIN_VALUE
    private var lastPaintedPosition = Double.NaN
    var allowPinch: Boolean = false
    /** 迷你条：短点击开详视图；横滑进 Scrub */
    var miniMode: Boolean = true

    var renderMode: TimelineRenderMode = TimelineRenderMode.CANVAS_A
        private set

    private var measurementMetrics: TimelineMetrics? = null
    private var measurementTrace: TimelineTrace? = null
    private var visibilityBeforeModeGone: Int? = null
    private var contentDrawCount = 0
    private var lastActualRenderer = TimelineActualRenderer.CANVAS_A

    internal val layoutFingerprintForTest: TimelineLayoutFingerprint
        get() = TimelineLayoutFingerprint(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            measuredWidth = measuredWidth,
            measuredHeight = measuredHeight,
            visibility = visibility,
            translationX = translationX,
            translationY = translationY,
            z = z,
        )

    internal val contentDrawCountForTest: Int
        get() = contentDrawCount

    internal val lastActualRendererForTest: TimelineActualRenderer
        get() = lastActualRenderer

    internal fun attachMeasurement(metrics: TimelineMetrics?, trace: TimelineTrace?) {
        measurementMetrics = metrics
        measurementTrace = trace
    }

    fun setRenderMode(mode: TimelineRenderMode) {
        val previousMode = renderMode
        renderMode = mode
        if (mode == TimelineRenderMode.PRODUCT_OFF_GONE && previousMode != mode) {
            visibilityBeforeModeGone = visibility.takeIf { it != View.GONE }
            visibility = View.GONE
        } else if (mode == TimelineRenderMode.PRODUCT_OFF_GONE) {
            visibility = View.GONE
        } else if (previousMode == TimelineRenderMode.PRODUCT_OFF_GONE) {
            val previousVisibility = visibilityBeforeModeGone
            visibilityBeforeModeGone = null
            if (previousVisibility != null && visibility == View.GONE) {
                visibility = previousVisibility
            }
        }
        invalidate()
    }

    private val bitmaps = HashMap<Long, Bitmap>()
    private val provisionalFrames = TimelineProvisionalFrameIndex<Bitmap>()
    private var provisionalFallbackEnabled = false

    private val dens = resources.displayMetrics.density
    private fun dp(v: Float) = v * dens

    /** 与 Controller 同宽：DEFAULT_SLOT_WIDTH_DP → px，规划与绘制共用。 */
    private val slotPlanner = ThumbnailSlotPlanner(
        slotWidthPx = dp(FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP)
    )

    private val bmpDstRect = RectF()

    // 背景只覆盖已有信息，不遮挡空槽与条带间隙。
    private val rulerBaselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#66FFFFFF")
        strokeWidth = dp(1f)
        style = Paint.Style.STROKE
    }
    private val slotEmptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#662C2C2A")
        style = Paint.Style.FILL
    }
    private val labelBgPaint = Paint().apply { color = Color.parseColor("#CC2C2C2A") }
    private val labelBgRect = RectF()
    private val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6FFFFFF")
        strokeWidth = dp(1f)
        style = Paint.Style.STROKE
    }
    private val minorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#80FFFFFF")
        strokeWidth = dp(1f)
        style = Paint.Style.STROKE
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFFFFFF")
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }
    private val miniLabelPaint = Paint(labelPaint).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9f, resources.displayMetrics)
    }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFA32D2D")
        strokeWidth = dp(2f)
        style = Paint.Style.FILL_AND_STROKE
    }
    private val playheadBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6A32D2D")
        style = Paint.Style.FILL
    }
    private val playheadTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }

    private var downX = 0f
    private var originDownX = 0f
    private var scrubPress: ScrubPress? = null
    private var scrubStartAttempted = false
    private var scrubbing = false
    private var pinching = false
    /** 已通知控制器进入密度手势；用于 POINTER_DOWN/UP 与 ScaleDetector 去重。 */
    private var densityGestureActive = false
    private var densityFramesCaptured = false
    private val zoomFrames = TimelineZoomFrameCoordinator()
    private var zoomFramePosted = false
    /** 自管双指间距，绕过 ScaleGestureDetector spanSlop（中线小间距死区）。 */
    private var lastPinchSpanPx: Float = Float.NaN
    private var lastPinchEventTimeMs: Long = 0L
    private val tapSlop = dp(12f)
    private val playheadPath = Path()
    private val slotRect = RectF()

    internal val densityGestureActiveForTest: Boolean
        get() = densityGestureActive

    /**
     * 单测：模拟 onScale→帧协调→zoomBySpanVelocity。
     * Robolectric 未必驱动 Choreographer，故默认同步消费；`flush=false` 用于同帧聚合后再 [flushZoomFrameForTest]。
     */
    internal fun simulatePinchVelocityForTest(
        velocityPxPerSec: Float,
        eventTimeMs: Long,
        flush: Boolean = true,
    ) {
        zoomFrames.record(velocityPxPerSec, eventTimeMs)
        if (flush) {
            // 用事件时间+16ms 作为帧时刻，避免依赖 SystemClock / postOnAnimation。
            applyPendingZoomFrameForTest(eventTimeMs + 16L)
        }
    }

    internal fun flushZoomFrameForTest(frameTimeMs: Long) {
        applyPendingZoomFrameForTest(frameTimeMs)
    }

    private fun applyPendingZoomFrameForTest(frameTimeMs: Long) {
        zoomFramePosted = false
        val sample = zoomFrames.consumeFrame(frameTimeMs) ?: return
        model?.zoomBySpanVelocity(sample.velocityPxPerSec, sample.elapsedMs)
        invalidate()
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                if (!allowPinch) return false
                abortScrubForPinch()
                pinching = true
                // 速度样本由 onTouchEvent 自管 span 写入；此处勿 reset，避免吃掉已记录的小位移。
                startDensityGesture()
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                // 速度热路径改走自管 span（见 recordPinchSpanVelocity）；保留 Detector 仅作手势识别兼容。
                return allowPinch && pinching
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                pinching = false
            }
        }
    )

    private fun startDensityGesture() {
        if (densityGestureActive) return
        densityGestureActive = true
        densityFramesCaptured = false
        listener?.onDensityGestureStart()
        if (listener?.canApplyDensityGesture() != false) {
            densityFramesCaptured = true
            captureProvisionalFrames()
        }
    }

    private fun finishDensityGesture(cancelled: Boolean = false) {
        if (!densityGestureActive) return
        if (!cancelled) applyPendingZoomFrame()
        zoomFrames.reset()
        densityGestureActive = false
        pinching = false
        if (cancelled) listener?.onDensityGestureCancel() else listener?.onDensityGestureEnd()
    }

    private fun scheduleZoomFrame() {
        if (zoomFramePosted) return
        zoomFramePosted = true
        postOnAnimation {
            applyPendingZoomFrame()
        }
    }

    private fun applyPendingZoomFrame() {
        zoomFramePosted = false
        if (listener?.canApplyDensityGesture() == false) {
            zoomFrames.reset()
            return
        }
        val sample = zoomFrames.consumeFrame(SystemClock.uptimeMillis()) ?: return
        model?.zoomBySpanVelocity(sample.velocityPxPerSec, sample.elapsedMs)
        // 密度已就地更新；本 View 自行重绘即可，禁止经 Controller 重绑普通条带/HUD。
        invalidate()
    }

    fun setSlotBitmaps(map: Map<Long, Bitmap>) {
        bitmaps.clear()
        bitmaps.putAll(map)
        invalidate()
    }

    /** 播放中 Idle 单槽写入：避免完整 plan+全表替换造成主线程尖峰。 */
    fun upsertSlotBitmap(bucket: Long, bmp: Bitmap) {
        if (bitmaps[bucket] === bmp) {
            invalidate()
            return
        }
        bitmaps[bucket] = bmp
        invalidate()
    }

    internal fun slotBitmapCountForTest(): Int = bitmaps.size

    internal fun clearProvisionalFrames() {
        provisionalFrames.clear()
        provisionalFallbackEnabled = false
    }

    internal fun clearTimelineBitmaps() {
        bitmaps.clear()
        clearProvisionalFrames()
        invalidate()
    }

    private fun captureProvisionalFrames() {
        val m = model ?: return
        val sourceSlotDurationSec = slotPlanner.slotDurationSec(m)
        val frames = ArrayList<TimelineProvisionalFrame<Bitmap>>(bitmaps.size)
        for ((bucket, bitmap) in bitmaps) {
            if (!bitmap.isRecycled) {
                frames += TimelineProvisionalFrame(
                    centerSec = (bucket.toDouble() + 0.5) * sourceSlotDurationSec,
                    value = bitmap
                )
            }
        }
        provisionalFrames.replace(frames, sourceSlotDurationSec)
        provisionalFallbackEnabled = true
    }

    fun bindModel(m: TimelineCoordinateModel?) {
        model = m
        invalidate()
    }

    internal fun representsPlayhead(current: TimelineCoordinateModel): Boolean {
        val bound = model ?: return false
        return bound.mediaGeneration == current.mediaGeneration && bound.hasPlaybackPosition &&
            (lastPaintedMedia == Long.MIN_VALUE ||
                (lastPaintedMedia == current.mediaGeneration && lastPaintedPosition.isFinite()))
    }

    private fun playheadAtPress(): Double? =
        if (lastPaintedMedia == Long.MIN_VALUE) model?.playheadT
        else lastPaintedPosition.takeIf { it.isFinite() }

    fun formatHud(): String {
        val m = model ?: return ""
        val (v0, v1) = m.visibleRange()
        val visible = (v1 - v0).coerceAtLeast(0.0)
        return "${formatClock(m.playheadT)} / ${formatClock(m.durationSec)} · 可见 ${formatVisible(visible)}"
    }

    override fun onDraw(canvas: Canvas) {
        val resolution = renderMode.resolve()
        val metrics = measurementMetrics
        val trace = measurementTrace
        lastActualRenderer = resolution.actualRenderer
        val frameStart = if (metrics != null) metrics.beginFrame() else TimelineMetrics.NO_FRAME_START
        trace?.begin(TimelineTraceSection.FRAME)
        try {
            if (frameStart != TimelineMetrics.NO_FRAME_START &&
                resolution.actualRenderer == TimelineActualRenderer.RENDERNODE_B_UNAVAILABLE
            ) {
                metrics?.recordModeDrift()
            }
            super.onDraw(canvas)
            if (!resolution.drawContent) return
            val m = model ?: return
            if (width <= 0 || height <= 0) return
            m.viewportWidthPx = width.toFloat()
            contentDrawCount++

            val rulerH = if (miniMode) {
                dp(FilmstripSlotGeometry.MINI_RULER_HEIGHT_DP)
            } else {
                dp(FilmstripSlotGeometry.DETAIL_RULER_HEIGHT_DP)
            }
            val filmTop = rulerH
            val filmBottom = height.toFloat()

            drawRuler(canvas, m, rulerH, compact = miniMode)
            drawFilmstrip(canvas, m, filmTop, filmBottom)
            drawPlayhead(canvas, m, rulerH, filmBottom)
            lastPaintedMedia = m.mediaGeneration
            lastPaintedPosition = if (m.hasPlaybackPosition) m.playheadT else Double.NaN
        } finally {
            trace?.end()
            if (frameStart != TimelineMetrics.NO_FRAME_START) {
                metrics?.endFrame(resolution.actualRenderer, frameStart)
            }
        }
    }

    private fun drawRuler(canvas: Canvas, m: TimelineCoordinateModel, rulerH: Float, compact: Boolean) {
        val (v0, v1) = m.visibleRange()
        val span = (v1 - v0).coerceAtLeast(1e-3)
        val style = rulerStyle(compact)
        val major = niceStep(span / style.majorDivisor)
        val minor = if (style.minorDivisor > 1) major / style.minorDivisor else 0.0
        var t = floor(v0 / major) * major
        var lastLabelX = -9999f
        var lastLabelText = ""
        val minLabelGap = if (compact) dp(96f) else dp(48f)
        val labelBaselineY = if (compact) dp(9f) else dp(13f)
        val majorTickTop = if (compact) dp(11f) else dp(15f)
        val minorTickTop = if (compact) majorTickTop else dp(19f)
        val tickBottom = rulerH - dp(2f)
        val textPaint = if (compact) miniLabelPaint else labelPaint
        while (t <= v1 + major) {
            if (t >= -1e-3 && t <= m.durationSec + 1e-3) {
                val x = m.timeToX(t)
                if (x >= 0f && x <= width) {
                    canvas.drawLine(x, majorTickTop, x, tickBottom, majorTickPaint)
                    if (abs(x - lastLabelX) >= minLabelGap) {
                        val label = formatRulerLabel(t, major)
                        if (label != lastLabelText) {
                            val tw = textPaint.measureText(label)
                            val lx = (x - tw / 2f).coerceIn(dp(2f), width - tw - dp(2f))
                            labelBgRect.set(
                                lx - dp(2f), labelBaselineY + textPaint.ascent() - dp(1f),
                                lx + tw + dp(2f), labelBaselineY + textPaint.descent() + dp(1f)
                            )
                            canvas.drawRoundRect(labelBgRect, dp(2f), dp(2f), labelBgPaint)
                            canvas.drawText(label, lx, labelBaselineY, textPaint)
                            lastLabelX = x
                            lastLabelText = label
                        }
                    }
                }
                if (minor > 0.0) {
                    var mt = t + minor
                    while (mt < t + major - minor * 0.25) {
                        if (mt >= 0.0 && mt <= m.durationSec) {
                            val mx = m.timeToX(mt)
                            if (mx >= 0f && mx <= width) {
                                canvas.drawLine(mx, minorTickTop, mx, tickBottom, minorTickPaint)
                            }
                        }
                        mt += minor
                    }
                }
            }
            t += major
        }
        canvas.drawLine(0f, tickBottom, width.toFloat(), tickBottom, rulerBaselinePaint)
    }

    private fun drawFilmstrip(canvas: Canvas, m: TimelineCoordinateModel, top: Float, bottom: Float) {
        // 绘制始终 visibleOnly；左右 pad 仅 Controller cache 预取使用（见 FilmstripDrawPlan）。
        val slots = slotPlanner.plan(
            m,
            visibleOnly = FilmstripDrawPlan.visibleOnlyForDraw(densityGestureActive)
        )
        val slotW = FilmstripSlotGeometry.slotWidthPx(slotPlanner)
        val targetSlotDurationSec = slotPlanner.slotDurationSec(m)
        val gap = dp(1f)
        val pad = dp(FilmstripSlotGeometry.FILM_VERTICAL_PAD_DP)
        for (slot in slots) {
            val left = FilmstripSlotGeometry.slotLeft(m, slot.tCenter, slotW)
            val right = FilmstripSlotGeometry.slotRight(m, slot.tCenter, slotW)
            if (right < 0f || left > width) continue
            // 迷你/详情共用：槽内容区固定 1:1，禁止拉满整条胶片带（旧迷你 44dp 会扁成长方形）。
            val content = FilmstripSlotGeometry.slotContentRect(
                left = left,
                filmTop = top,
                filmBottom = bottom,
                slotWidthPx = slotW,
                gapPx = gap,
                padPx = pad
            )
            slotRect.set(content.left, content.top, content.right, content.bottom)
            val bmp = bitmapForSlot(slot, targetSlotDurationSec)
            if (bmp != null && !bmp.isRecycled) {
                // 先画槽底，再 fitCenter 贴图（letterbox/pillarbox），禁止 stretch 填满。
                canvas.drawRect(slotRect, slotEmptyPaint)
                val fit = FilmstripBitmapFit.fitCenter(
                    bmp.width,
                    bmp.height,
                    slotRect.left,
                    slotRect.top,
                    slotRect.right,
                    slotRect.bottom
                )
                bmpDstRect.set(fit.left, fit.top, fit.right, fit.bottom)
                canvas.drawBitmap(bmp, null, bmpDstRect, null)
            }
        }
    }

    private fun bitmapForSlot(slot: ThumbSlot, targetSlotDurationSec: Double): Bitmap? {
        if (!densityGestureActive) {
            bitmaps[slot.timeBucketSec]?.let { bitmap ->
                if (!bitmap.isRecycled) return bitmap
            }
        }
        if (!densityGestureActive && !provisionalFallbackEnabled) return null
        return provisionalFrames.nearest(slot.tCenter, targetSlotDurationSec)?.let { bitmap ->
            bitmap.takeUnless { it.isRecycled }
        }
    }

    internal fun bitmapForSlotForTest(bucket: Long, centerSec: Double): Bitmap? {
        val m = model ?: return null
        return bitmapForSlot(
            ThumbSlot(bucket, centerSec),
            slotPlanner.slotDurationSec(m)
        )
    }

    private fun drawPlayhead(canvas: Canvas, m: TimelineCoordinateModel, rulerH: Float, bottom: Float) {
        val cx = width / 2f
        canvas.drawLine(cx, 0f, cx, bottom, playheadPaint)

        if (!miniMode && rulerH > 0f) {
            playheadPath.reset()
            val half = dp(7f)
            playheadPath.moveTo(cx - half, 0f)
            playheadPath.lineTo(cx + half, 0f)
            playheadPath.lineTo(cx, dp(9f))
            playheadPath.close()
            canvas.drawPath(playheadPath, playheadPaint)
        }

        val badge = formatClock(m.playheadT)
        val bw = playheadTextPaint.measureText(badge) + dp(12f)
        // 徽章必须留在标尺带内，禁止压住胶片有效画面。
        val badgeLayout = FilmstripSlotGeometry.playheadBadgeLayout(miniMode)
        val bh = dp(badgeLayout.heightDp)
        val by = dp(badgeLayout.topDp)
        val bx = (cx - bw / 2f).coerceIn(dp(4f), width - bw - dp(4f))
        canvas.drawRoundRect(RectF(bx, by, bx + bw, by + bh), dp(4f), dp(4f), playheadBadgePaint)
        canvas.drawText(badge, bx + bw / 2f, by + bh - dp(5f), playheadTextPaint)
    }

    private fun niceStep(raw: Double): Double {
        val r = raw.coerceAtLeast(0.2)
        val exp = floor(log10(r))
        val base = 10.0.pow(exp)
        val n = r / base
        val nice = when {
            n <= 1.5 -> 1.0
            n <= 3.0 -> 2.0
            n <= 7.0 -> 5.0
            else -> 10.0
        }
        return nice * base
    }

    private fun formatVisible(sec: Double): String {
        return if (sec >= 60) {
            val mm = (sec / 60).toInt()
            val ss = (sec % 60).toInt()
            "%d:%02d".format(mm, ss)
        } else {
            "${ceil(sec).toInt()}s"
        }
    }

    private fun formatRulerLabel(t: Double, majorStep: Double): String {
        if (majorStep < 1.0) {
            return "%.1f".format(t.coerceAtLeast(0.0))
        }
        return formatClock(t)
    }

    private fun formatClock(t: Double): String {
        val s = t.toInt().coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val r = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
    }

    companion object {
        internal fun rulerStyle(compact: Boolean): RulerStyle =
            if (compact) RulerStyle(majorDivisor = 3, minorDivisor = 1)
            else RulerStyle(majorDivisor = 8, minorDivisor = 4)
    }

    private fun abortScrubForPinch() {
        scrubPress = null
        scrubbing = false
    }

    private fun resetPinchSpanTracker() {
        lastPinchSpanPx = Float.NaN
        lastPinchEventTimeMs = 0L
    }

    private fun capturePinchSpanBaseline(event: MotionEvent) {
        if (event.pointerCount < 2) return
        lastPinchSpanPx = TimelinePinchSpanMath.fingerSpanPx(
            event.getX(0),
            event.getY(0),
            event.getX(1),
            event.getY(1),
        )
        lastPinchEventTimeMs = event.eventTime
    }

    /**
     * R0-TL-ZOOM-VELOCITY：自算双指间距速度并写入帧协调器。
     * 不依赖 ScaleGestureDetector.onScale，从而无 spanSlop 起手死区（中线小间距捏合可生效）。
     */
    private fun recordPinchSpanVelocity(event: MotionEvent) {
        if (!allowPinch || event.pointerCount < 2) return
        if (listener?.canApplyDensityGesture() == false) {
            resetPinchSpanTracker()
            return
        }
        if (!densityFramesCaptured) {
            densityFramesCaptured = true
            captureProvisionalFrames()
        }
        val span = TimelinePinchSpanMath.fingerSpanPx(
            event.getX(0),
            event.getY(0),
            event.getX(1),
            event.getY(1),
        )
        val eventTime = event.eventTime
        if (lastPinchSpanPx.isFinite()) {
            val elapsedMs = (eventTime - lastPinchEventTimeMs).coerceAtLeast(1L)
            val velocity = TimelinePinchSpanMath.spanVelocityPxPerSec(
                span - lastPinchSpanPx,
                elapsedMs,
            )
            if (velocity != 0f) {
                zoomFrames.record(velocity, eventTime)
                scheduleZoomFrame()
            }
        }
        lastPinchSpanPx = span
        lastPinchEventTimeMs = eventTime
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        val action = event.actionMasked
        if (action != MotionEvent.ACTION_DOWN && scrubPress?.isCurrent?.invoke() == false) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                parent?.requestDisallowInterceptTouchEvent(false)
                scrubPress = null
                scrubbing = false
            }
            return true
        }
        if (allowPinch) {
            scaleDetector.onTouchEvent(event)
        }
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = event.x
                originDownX = event.x
                scrubPress = listener?.captureScrubStart(playheadAtPress())
                scrubStartAttempted = false
                scrubbing = false
                pinching = false
                densityGestureActive = false
                resetPinchSpanTracker()
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (allowPinch && event.pointerCount >= 2) {
                    abortScrubForPinch()
                    pinching = true
                    zoomFrames.reset()
                    resetPinchSpanTracker()
                    capturePinchSpanBaseline(event)
                    startDensityGesture()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching || densityGestureActive || event.pointerCount > 1 || scaleDetector.isInProgress) {
                    if (event.pointerCount >= 2 && (pinching || densityGestureActive)) {
                        recordPinchSpanVelocity(event)
                    }
                    return true
                }
                val dx = event.x - downX
                if (!scrubStartAttempted && abs(dx) >= tapSlop) {
                    scrubStartAttempted = true
                    scrubbing = scrubPress?.start?.invoke() ?: (listener == null)
                }
                if (scrubbing) {
                    val m = model ?: return true
                    m.panByDx(dx)
                    downX = event.x
                    listener?.onScrubMove(m.playheadT)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount <= 2) {
                    pinching = false
                    resetPinchSpanTracker()
                    downX = event.getX(0)
                    originDownX = downX
                    scrubPress = if (densityGestureActive) null else listener?.captureScrubStart(playheadAtPress())
                    scrubStartAttempted = false
                    scrubbing = false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val wasDensity = densityGestureActive || pinching || scaleDetector.isInProgress
                pinching = false
                resetPinchSpanTracker()
                val m = model
                val totalDx = abs(event.x - originDownX)
                when {
                    wasDensity -> finishDensityGesture()
                    miniMode && !scrubStartAttempted && scrubPress != null && totalDx < tapSlop -> {
                        listener?.onOpenDetailRequested()
                    }
                    scrubbing && m != null -> listener?.onScrubEnd(m.playheadT)
                }
                scrubPress = null
                scrubbing = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                resetPinchSpanTracker()
                finishDensityGesture(cancelled = true)
                if (scrubbing) listener?.onScrubCancel()
                scrubPress = null
                scrubbing = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
