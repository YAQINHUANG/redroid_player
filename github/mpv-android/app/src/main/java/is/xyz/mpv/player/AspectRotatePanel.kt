package `is`.xyz.mpv.player

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import `is`.xyz.mpv.R

/** 比例/旋转面板（屏⑱）；AUTO/ORIGINAL 选中态本地维护 */
class AspectRotatePanel(
    private val context: Context,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onMode(mode: AspectOptions.Mode)
        fun onRotate(degrees: Int)
        fun onMirror(enable: Boolean)
        fun currentVf(): String?
        fun currentRotate(): Int
    }

    private var popup: PopupWindow? = null
    private var selectedMode: AspectOptions.Mode = AspectOptions.Mode.AUTO

    fun show(anchor: View, rememberedMode: AspectOptions.Mode = selectedMode) {
        dismiss()
        selectedMode = rememberedMode
        val root = LayoutInflater.from(context).inflate(R.layout.panel_aspect_rotate, null)
        val grid = root.findViewById<GridLayout>(R.id.aspectModeGrid)
        val labels = listOf(
            AspectOptions.Mode.AUTO to context.getString(R.string.aspect_mode_auto),
            AspectOptions.Mode.RATIO_16_9 to "16:9",
            AspectOptions.Mode.RATIO_4_3 to "4:3",
            AspectOptions.Mode.ORIGINAL to context.getString(R.string.aspect_mode_original),
            AspectOptions.Mode.FILL to context.getString(R.string.aspect_mode_fill),
            AspectOptions.Mode.RATIO_9_16 to "9:16"
        )
        val selectedBg = ContextCompat.getColor(context, R.color.player_decode_selected)
        val unselectedBg = ContextCompat.getColor(context, R.color.player_decode_unselected)
        labels.forEach { (mode, label) ->
            val tv = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setPadding(12, 20, 12, 20)
                setTextColor(Color.WHITE)
                setBackgroundColor(if (mode == selectedMode) selectedBg else unselectedBg)
                setOnClickListener {
                    selectedMode = mode
                    callbacks.onMode(mode)
                    dismiss()
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(4, 4, 4, 4)
            }
            grid.addView(tv, lp)
        }

        val rotRow = root.findViewById<LinearLayout>(R.id.aspectRotateRow)
        val curRot = callbacks.currentRotate()
        AspectOptions.ROTATIONS.forEach { deg ->
            val tv = TextView(context).apply {
                text = "${deg}°"
                gravity = Gravity.CENTER
                setPadding(16, 20, 16, 20)
                setTextColor(Color.WHITE)
                setBackgroundColor(if (deg == curRot) selectedBg else unselectedBg)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(4, 4, 4, 4)
                }
                setOnClickListener {
                    callbacks.onRotate(deg)
                    dismiss()
                }
            }
            rotRow.addView(tv)
        }

        val mirror = root.findViewById<SwitchCompat>(R.id.aspectMirrorSwitch)
        val vf = callbacks.currentVf().orEmpty()
        mirror.isChecked = vf.split(',').any { it.trim() == AspectOptions.MIRROR_FILTER || it.trim().startsWith("hflip") }
        mirror.setOnCheckedChangeListener { _, checked ->
            callbacks.onMirror(checked)
        }

        root.findViewById<View>(R.id.aspectPanelClose).setOnClickListener { dismiss() }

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
