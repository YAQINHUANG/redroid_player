package `is`.xyz.mpv.player

data class MpvAspectProps(val aspectOverride: String, val panscan: Double)

object AspectOptions {
    enum class Mode {
        AUTO, RATIO_16_9, RATIO_4_3, ORIGINAL, FILL, RATIO_9_16;

        fun toMpvProps(): MpvAspectProps = when (this) {
            AUTO, ORIGINAL -> MpvAspectProps("-1", 0.0)
            RATIO_16_9 -> MpvAspectProps("16:9", 0.0)
            RATIO_4_3 -> MpvAspectProps("4:3", 0.0)
            RATIO_9_16 -> MpvAspectProps("9:16", 0.0)
            FILL -> MpvAspectProps("-1", 1.0)
        }
    }

    val ROTATIONS = intArrayOf(0, 90, 180, 270)
    const val MIRROR_FILTER = "hflip"

    /** 增删 hflip，保留其余 vf token（含 gradfun 等） */
    fun toggleMirror(currentVf: String?, enable: Boolean): String {
        val parts = currentVf?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toMutableList()
            ?: mutableListOf()
        parts.removeAll { it == MIRROR_FILTER || it.startsWith("hflip") }
        if (enable) parts.add(MIRROR_FILTER)
        return parts.joinToString(",")
    }
}
