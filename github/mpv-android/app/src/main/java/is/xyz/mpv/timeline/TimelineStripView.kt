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
 * - 迷你：胶片条 + 中线
 * - 单指 Scrub；详视双指只改密度，绝不进入 Scrub / 不拉遮罩
 */
class TimelineStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onScrubStart()
        fun onScrubMove(t: Double)
        fun onScrubEnd(t: Double)
        fun onScrubCancel()
        fun onOpenDetailRequested()
        fun onDensityChanged()
    }

    var listener: Listener? = null
    var model: TimelineCoordinateModel? = null
    var allowPinch: Boolean = false
    /** 迷你条：短点击开详视图；横滑进 Scrub */
    var miniMode: Boolean = true

    private var bitmaps: Map<Long, Bitmap> = emptyMap()
    private val slotPlanner = ThumbnailSlotPlanner()

    private val dens = resources.displayMetrics.density
    private fun dp(v: Float) = v * dens

    private val rulerBgPaint = Paint().apply { color = Color.parseColor("#FF1A1A1A") }
    private val trackBgPaint = Paint().apply { color = Color.parseColor("#FF0D0D0D") }
    private val slotEmptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF3A3A3A")
        style = Paint.Style.FILL
    }
    private val slotGapPaint = Paint().apply { color = Color.parseColor("#FF000000") }
    private val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B3FFFFFF")
        strokeWidth = dp(1f)
    }
    private val minorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#66FFFFFF")
        strokeWidth = dp(1f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCFFFFFF")
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFF3B30")
        strokeWidth = dp(2f)
        style = Paint.Style.FILL_AND_STROKE
    }
    private val playheadBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6FF3B30")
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
    private val tapSlop = dp(12f)
    private val playheadPath = Path()

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                if (!allowPinch) return false
                abortScrubForPinch()
                pinching = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (!allowPinch || !pinching) return false
                model?.zoomBy(detector.scaleFactor)
                listener?.onDensityChanged()
                invalidate()
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                pinching = false
            }
        }
    )

    fun setSlotBitmaps(map: Map<Long, Bitmap>) {
        bitmaps = map
        invalidate()
    }

    fun bindModel(m: TimelineCoordinateModel?) {
        model = m
        invalidate()
    }

    /** 供顶栏 HUD：当前时间 / 总长 · 可见窗口 */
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

        val rulerH = if (miniMode) dp(16f) else dp(28f)
        val filmTop = rulerH
        val filmBottom = height.toFloat()

        if (miniMode) {
            canvas.drawRect(0f, 0f, width.toFloat(), filmBottom, rulerBgPaint)
        } else {
            canvas.drawRect(0f, 0f, width.toFloat(), rulerH, rulerBgPaint)
            canvas.drawRect(0f, filmTop, width.toFloat(), filmBottom, trackBgPaint)
        }
        drawRuler(canvas, m, rulerH)
        drawFilmstrip(canvas, m, filmTop, filmBottom)
        drawPlayhead(canvas, m, rulerH, filmBottom)
    }

    /** 标尺在胶片上方（CapCut/Premiere 惯例），刻度向下短戳，标签在尺内。 */
    private fun drawRuler(canvas: Canvas, m: TimelineCoordinateModel, rulerH: Float) {
        val (v0, v1) = m.visibleRange()
        val span = (v1 - v0).coerceAtLeast(1e-3)
        val major = niceStep(span / 8.0)
        val minor = major / 4.0
        var t = floor(v0 / major) * major
        var lastLabelX = -9999f
        var lastLabelText = ""
        val minLabelGap = if (miniMode) dp(40f) else dp(48f)
        val tickH = if (miniMode) dp(3f) else dp(10f)
        val minorTickH = if (miniMode) dp(2f) else dp(5f)
        val labelY = if (miniMode) dp(11f) else dp(14f)
        val tickBottom = rulerH - dp(1f)
        if (miniMode) {
            val topLineY = dp(1f)
            canvas.drawLine(0f, topLineY, width.toFloat(), topLineY, minorTickPaint)
        }
        while (t <= v1 + major) {
            if (t >= -1e-3 && t <= m.durationSec + 1e-3) {
                val x = m.timeToX(t)
                if (x >= 0f && x <= width) {
                    canvas.drawLine(x, tickBottom - tickH, x, tickBottom, majorTickPaint)
                    if (abs(x - lastLabelX) >= minLabelGap) {
                        val label = formatRulerLabel(t, major)
                        if (label != lastLabelText) {
                            val tw = labelPaint.measureText(label)
                            val lx = (x - tw / 2f).coerceIn(dp(2f), width - tw - dp(2f))
                            canvas.drawText(label, lx, labelY, labelPaint)
                            lastLabelX = x
                            lastLabelText = label
                        }
                    }
                }
                if (!miniMode) {
                    var mt = t + minor
                    while (mt < t + major - minor * 0.25) {
                        if (mt >= 0.0 && mt <= m.durationSec) {
                            val mx = m.timeToX(mt)
                            if (mx >= 0f && mx <= width) {
                                canvas.drawLine(mx, tickBottom - minorTickH, mx, tickBottom, minorTickPaint)
                            }
                        }
                        mt += minor
                    }
                }
            }
            t += major
        }
        canvas.drawLine(0f, tickBottom, width.toFloat(), tickBottom, majorTickPaint)
    }

    /** 胶片条：缩略图首尾相接（剪辑条视觉），无帧处用深灰块。 */
    private fun drawFilmstrip(canvas: Canvas, m: TimelineCoordinateModel, top: Float, bottom: Float) {
        val slots = slotPlanner.plan(m)
        val slotW = dp(72f)
        val gap = dp(1f)
        val pad = dp(2f)
        for (slot in slots) {
            val left = m.timeToX(slot.tCenter) - slotW / 2f
            val right = left + slotW
            if (right < 0f || left > width) continue
            val rect = RectF(left, top + pad, right - gap, bottom - pad)
            val bmp = bitmaps[slot.timeBucketSec]
            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, rect, null)
            } else {
                canvas.drawRect(rect, slotEmptyPaint)
            }
            // 细缝强化「胶片格」感
            canvas.drawRect(right - gap, top + pad, right, bottom - pad, slotGapPaint)
        }
    }

    /** 固定中线播放头：顶部三角 + 贯穿竖线 + 时间胶囊（剪辑软件常见形态）。 */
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
        val bh = dp(18f)
        val by = if (miniMode) dp(4f) else rulerH + dp(4f)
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
            // 亚秒：显示一位小数，避免整秒重复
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

    private fun abortScrubForPinch() {
        if (!scrubbing) return
        scrubbing = false
        listener?.onScrubCancel()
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
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // 第二指：进入捏合，取消可能已开始的 Scrub（避免全黑遮罩盖住顶栏按钮）
                if (allowPinch && event.pointerCount >= 2) {
                    abortScrubForPinch()
                    pinching = true
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pinching || event.pointerCount > 1 || scaleDetector.isInProgress) {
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
                    // 还剩一只手指：结束捏合，不把剩余位移当 Scrub
                    pinching = false
                    downX = event.getX(0)
                    originDownX = downX
                    scrubbing = false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val wasPinching = pinching || scaleDetector.isInProgress
                pinching = false
                val m = model
                val totalDx = abs(event.x - originDownX)
                when {
                    wasPinching -> { /* 捏合松手：不提交 Scrub */ }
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
                pinching = false
                if (scrubbing) listener?.onScrubCancel()
                scrubbing = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
