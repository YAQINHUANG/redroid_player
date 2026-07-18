package `is`.xyz.mpv.player

/** 手势等分三分区（V1-UI-2 决策：1/3，非原型 25/50/25） */
object GestureZone {
    enum class Zone { LEFT, CENTER, RIGHT }

    fun resolve(x: Float, width: Float): Zone {
        val w = width.coerceAtLeast(1f)
        val third = w / 3f
        return when {
            x < third -> Zone.LEFT
            x < third * 2f -> Zone.CENTER
            else -> Zone.RIGHT
        }
    }
}
