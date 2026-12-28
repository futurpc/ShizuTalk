package app.shizutalk.player

import app.shizutalk.calls.Pcm
import java.io.File
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object SideLevels {
    const val MAX_BOOST_DB = 12f
    private const val FRAME_MS = 50
    private const val MIN_DIFF_DB = 1.5f
    private const val MIN_ACTIVE_FRAMES = 40

    fun gains(balanceDb: Float?): Pair<Float, Float> {
        if (balanceDb == null || balanceDb.isNaN() || abs(balanceDb) < MIN_DIFF_DB) return 1f to 1f
        val g = 10f.pow(min(abs(balanceDb), MAX_BOOST_DB) / 20f)
        return if (balanceDb > 0) 1f to g else g to 1f
    }

    fun balance(left: FloatArray, right: FloatArray): Float? {
        val l = speechLevel(left) ?: return null
        val r = speechLevel(right) ?: return null
        return l - r
    }

    fun speechLevel(db: FloatArray): Float? {
        if (db.isEmpty()) return null
        val sorted = db.sortedArray()
        val floor = sorted[(sorted.size * 0.2f).toInt().coerceAtMost(sorted.size - 1)]
        val gate = max(floor + 9f, -55f)
        val active = sorted.filter { it > gate }
        if (active.size < MIN_ACTIVE_FRAMES) return null
        val power = active.sumOf { 10.0.pow(it / 10.0) } / active.size
        return (10 * log10(power)).toFloat()
    }

    fun measure(file: File, maxMs: Long = 10 * 60_000L): Float? {
        val left = ArrayList<Float>()
        val right = ArrayList<Float>()
        var frame = 0
        var stereo = false
        var n = 0
        var sumL = 0.0
        var sumR = 0.0
        val ok = Pcm.decode(file, 0, maxMs, onFormat = { rate, channels ->
            stereo = channels == 2
            frame = rate * FRAME_MS / 1000
        }) { pcm, frames ->
            if (!stereo) return@decode false
            for (i in 0 until frames) {
                val l = pcm[2 * i] / 32768.0
                val r = pcm[2 * i + 1] / 32768.0
                sumL += l * l
                sumR += r * r
                if (++n == frame) {
                    left += toDb(sumL / n)
                    right += toDb(sumR / n)
                    n = 0
                    sumL = 0.0
                    sumR = 0.0
                }
            }
            true
        }
        if (!ok) return null
        return balance(left.toFloatArray(), right.toFloatArray())
    }

    private fun toDb(meanSquare: Double): Float = if (meanSquare <= 1e-10) -100f else (10 * log10(meanSquare)).toFloat()
}
