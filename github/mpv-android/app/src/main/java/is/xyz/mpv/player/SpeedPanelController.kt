package `is`.xyz.mpv.player

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import `is`.xyz.mpv.R

/** 八档调速面板（屏⑭） */
class SpeedPanelController(
    private val context: Context,
    private val onSpeedSelected: (Double) -> Unit
) {
    private var popup: PopupWindow? = null

    fun show(anchor: View, currentSpeed: Double) {
        dismiss()
        val root = LayoutInflater.from(context).inflate(R.layout.panel_speed, null)
        val grid = root.findViewById<GridLayout>(R.id.speedGrid)
        val selected = SpeedPresets.nearestIndex(currentSpeed)
        val selectedBg = ContextCompat.getColor(context, R.color.player_decode_selected)
        val unselectedBg = ContextCompat.getColor(context, R.color.player_decode_unselected)
        SpeedPresets.ALL.forEachIndexed { index, speed ->
            val tv = TextView(context).apply {
                text = SpeedPresets.formatLabel(speed)
                gravity = Gravity.CENTER
                setPadding(24, 28, 24, 28)
                setTextColor(Color.WHITE)
                textSize = 15f
                setBackgroundColor(if (index == selected) selectedBg else unselectedBg)
                setOnClickListener {
                    onSpeedSelected(speed)
                    dismiss()
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(6, 6, 6, 6)
            }
            grid.addView(tv, lp)
        }
        root.findViewById<View>(R.id.speedPanelClose).setOnClickListener { dismiss() }
        popup = PopupWindow(
            root,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).also {
            it.isOutsideTouchable = true
            it.elevation = 16f
            it.showAtLocation(anchor, Gravity.BOTTOM, 0, 0)
        }
    }

    fun dismiss() {
        popup?.dismiss()
        popup = null
    }
}
