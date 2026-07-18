package `is`.xyz.mpv.browser

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

// 可点击面包屑：分段显示路径，每段可点击跳层
class BreadcrumbView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : HorizontalScrollView(context, attrs, defStyleAttr) {

    private val container = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    var onSegmentClick: ((Int) -> Unit)? = null
    private var segments: List<String> = emptyList()

    init {
        isFillViewport = true
        addView(container)
    }

    // 设置分段：segs[0]=根名，segs[i]=第 i 级目录名
    fun setSegments(segs: List<String>) {
        segments = segs
        container.removeAllViews()
        segs.forEachIndexed { index, name ->
            if (index > 0) {
                val sep = TextView(context).apply {
                    text = " / "
                    setTextColor(ContextCompat.getColor(context, android.R.color.darker_gray))
                }
                container.addView(sep)
            }
            val tv = TextView(context).apply {
                text = name
                setPadding(dp(8), 0, dp(8), 0)
                if (index == segs.lastIndex) {
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(ContextCompat.getColor(context, android.R.color.white))
                } else {
                    setTextColor(ContextCompat.getColor(context, android.R.color.holo_blue_light))
                    setOnClickListener { onSegmentClick?.invoke(index) }
                }
            }
            container.addView(tv)
        }
        // 滚动到最右侧
        post { fullScroll(View.FOCUS_RIGHT) }
    }

    private fun dp(v: Int): Int {
        val scale = resources.displayMetrics.density
        return (v * scale + 0.5f).toInt()
    }
}
