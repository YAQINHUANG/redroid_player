package `is`.xyz.mpv.player

import kotlin.math.abs

/** V3.5 八档调速预设 */
object SpeedPresets {
    val ALL: DoubleArray = doubleArrayOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0)

    fun nearestIndex(speed: Double): Int {
        var best = 0
        var bestDist = Double.MAX_VALUE
        for (i in ALL.indices) {
            val d = abs(ALL[i] - speed)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    fun formatLabel(speed: Double): String {
        val v = ALL[nearestIndex(speed)]
        return String.format("%.1f×", v)
    }

    fun nextAfter(speed: Double): Double {
        val i = nearestIndex(speed)
        return ALL[(i + 1) % ALL.size]
    }
}
