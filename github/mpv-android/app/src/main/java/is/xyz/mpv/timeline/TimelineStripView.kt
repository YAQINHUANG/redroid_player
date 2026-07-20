package `is`.xyz.mpv.timeline

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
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

    interface Listener {
        fun onScrubStart()
        fun onScrubMove(t: Double)
        fun onScrubEnd(t: Double)
        fun onScrubCancel()
        fun onOpenDetailRequested()
        fun onDensityGestureStart()
        fun onDensityGestureEnd()
        fun onDensityChanged()
    }

    var listener: Listener? = null
    var model: TimelineCoordinateModel? = null
    var allowPinch: Boolean = false
    /** 迷你条：短点击开详视图；横滑进 Scrub */
    var miniMode: Boolean = true

    private var bitmaps: Map<Long, Bitmap> = emptyMap()

    private val dens = resources.displayMetrics.density
    private fun dp(v: Float) = v * dens

    /** 与 Controller 同宽：DEFAULT_SLOT_WIDTH_DP → px，规划与绘制共用。 */
    private val slotPlanner = ThumbnailSlotPlanner(
        slotWidthPx = dp(FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP)
    )

    private val bmpDstRect = RectF()

    // 深色玻璃胶片色板（原型 --glass / --bad）；视频 Surface 仍为黑底。
    private val rulerBgPaint = Paint().apply { color = Color.parseColor("#C81C1C1A") }
    private val rulerBaselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#66FFFFFF")
        strokeWidth = dp(1f)
        style = Paint.Style.STROKE
    }
    private val trackBgPaint = Paint().apply { color = Color.parseColor("#4D000000") }
    private val slotEmptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#662C2C2A")
        style = Paint.Style.FILL
    }
    private val slotGapPaint = Paint().apply { color = Color.parseColor("#99000000") }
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
    private var scrubbing = false
    private var pinching = false
    /** 已通知控制器进入密度手势；用于 POINTER_DOWN/UP 与 ScaleDetector 去重。 */
    private var densityGestureActive = false
    private val zoomFrames = TimelineZoomFrameCoordinator()
    private var zoomFramePosted = false
    private val tapSlop = dp(12f)
    private val playheadPath = Path()
    private val slotRect = RectF()

    internal val densityGestureActiveForTest: Boolean
        get() = densityGestureActive

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                if (!allowPinch) return false
                abortScrubForPinch()
                pinching = true
                zoomFrames.reset()
                startDensityGesture()
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (!allowPinch || !pinching) return false
                val deltaSpan = detector.currentSpan - detector.previousSpan
                zoomFrames.record(deltaSpan)
                scheduleZoomFrame()
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                pinching = false
            }
        }
    )

    private fun startDensityGesture() {
        if (densityGestureActive) return
        densityGestureActive = true
        listener?.onDensityGestureStart()
    }

    private fun finishDensityGesture() {
        if (!densityGestureActive) return
        applyPendingZoomFrame()
        zoomFrames.reset()
        densityGestureActive = false
        pinching = false
        listener?.onDensityGestureEnd()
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
        val deltaSpanPx = zoomFrames.consumeFrame() ?: return
        model?.zoomByDeltaSpan(deltaSpanPx)
        // 密度已就地更新；本 View 自行重绘即可，避免再经控制器二次 invalidate。
        invalidate()
    }

    fun setSlotBitmaps(map: Map<Long, Bitmap>) {
        bitmaps = map
        invalidate()
    }

    /** 播放中 Idle 单槽写入：避免完整 plan+全表替换造成主线程尖峰。 */
    fun upsertSlotBitmap(bucket: Long, bmp: Bitmap) {
        if (bitmaps[bucket] === bmp) {
            invalidate()
            return
        }
        val next = HashMap<Long, Bitmap>(bitmaps.size + 1)
        next.putAll(bitmaps)
        next[bucket] = bmp
        bitmaps = next
        invalidate()
    }

    internal fun slotBitmapCountForTest(): Int = bitmaps.size

    fun bindModel(m: TimelineCoordinateModel?) {
        model = m
        invalidate()
    }

    fun formatHud(): String {
        val m = model ?: return ""
        val (v0, v1) = m.visibleRange()
        val visible = (v1 - v0).coerceAtLeast(0.0)
        return "${formatClock(m.playheadT)} / ${formatClock(m.durationSec)} · 可见 ${formatVisible(visible)}"
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val m = model ?: return
        if (width <= 0 || height <= 0) return
        m.viewportWidthPx = width.toFloat()

        val rulerH = if (miniMode) {
            dp(FilmstripSlotGeometry.MINI_RULER_HEIGHT_DP)
        } else {
            dp(FilmstripSlotGeometry.DETAIL_RULER_HEIGHT_DP)
        }
        val filmTop = rulerH
        val filmBottom = height.toFloat()

        canvas.drawRect(0f, 0f, width.toFloat(), rulerH, rulerBgPaint)
        drawRuler(canvas, m, rulerH, compact = miniMode)
        canvas.drawRect(0f, filmTop, width.toFloat(), filmBottom, trackBgPaint)
        drawFilmstrip(canvas, m, filmTop, filmBottom)
        drawPlayhead(canvas, m, rulerH, filmBottom)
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
            val bmp = bitmaps[slot.timeBucketSec]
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
            } else {
                canvas.drawRect(slotRect, slotEmptyPaint)
            }
            canvas.drawRect(content.right, content.top, right, content.bottom, slotGapPaint)
        }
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
        if (!scrubbing) return
        scrubbing = false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (allowPinch) {
            scaleDetector.onTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = event.x
                originDownX = event.x
                scrubbing = false
                pinching = false
                densityGestureActive = false
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (allowPinch && event.pointerCount >= 2) {
                    abortScrubForPinch()
                    pinching = true
                    startDensityGesture()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching || densityGestureActive || event.pointerCount > 1 || scaleDetector.isInProgress) {
                    return true
                }
                val dx = event.x - downX
                if (!scrubbing && abs(dx) >= tapSlop) {
                    scrubbing = true
                    listener?.onScrubStart()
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
                    downX = event.getX(0)
                    originDownX = downX
                    scrubbing = false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val wasDensity = densityGestureActive || pinching || scaleDetector.isInProgress
                pinching = false
                val m = model
                val totalDx = abs(event.x - originDownX)
                when {
                    wasDensity -> finishDensityGesture()
                    miniMode && !scrubbing && totalDx < tapSlop -> {
                        listener?.onOpenDetailRequested()
                    }
                    scrubbing && m != null -> listener?.onScrubEnd(m.playheadT)
                }
                scrubbing = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                finishDensityGesture()
                if (scrubbing) listener?.onScrubCancel()
                scrubbing = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
