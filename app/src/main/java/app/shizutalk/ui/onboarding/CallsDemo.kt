package app.shizutalk.ui.onboarding

import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.EaseOutBack
import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import androidx.core.graphics.ColorUtils
import app.shizutalk.R
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

abstract class CallsDemo(context: Context, col: DemoColors, loop: Long, hold: Float) : Demo(context, col, loop, hold) {
    protected class Call(val who: String, val line: String, val time: String, val incoming: Boolean, val summary: Boolean = false, val pinned: Boolean = false) {
        val initial = if (who.first().isLetter()) who.take(1) else "#"
    }

    private val appName = context.getString(R.string.app_name)
    private val chips = Array(CHIPS.size) { context.getString(CHIPS[it]) }
    private val chipsShown = Array(CHIPS.size) { Label("", 0f) }
    private val chipX = FloatArray(CHIPS.size)
    private val chipW = FloatArray(CHIPS.size)
    private val today = context.getString(R.string.day_today)
    private var todayShown = Label("", 0f)
    protected val rowFirst = FloatArray(8)
    protected val rowMid = FloatArray(8)
    protected val rowLast = FloatArray(8)
    protected val rowMixed = FloatArray(8)
    private val rowPath = Path()

    protected fun layoutCalls() {
        var x = 16f
        for (i in chips.indices) {
            chipsShown[i] = fit(chips[i], 12.5f, medium, 110f)
            chipX[i] = x
            chipW[i] = 27f + widthOf(chipsShown[i].text, chipsShown[i].size, medium) + 12f
            x += chipW[i] + 6f
        }
        todayShown = fit(today, 12f, medium, 270f)
        for (i in 0 until 8) {
            rowFirst[i] = (if (i < 4) 20f else 4f) * su
            rowMid[i] = 4f * su
            rowLast[i] = (if (i < 4) 4f else 20f) * su
        }
    }

    protected fun fitWho(s: String): Label = fit(s, 14f, medium, 150f)

    protected fun fitLine(s: String): Label = fit(s, 11f, regular, 140f)

    protected fun mixRadii(a: FloatArray, b: FloatArray, k: Float): FloatArray {
        for (i in 0 until 8) rowMixed[i] = lerp(a[i], b[i], k)
        return rowMixed
    }

    protected fun drawCallsTop(c: Canvas, alpha: Int) {
        drawStart(c, appName, 20f, 92f, 28f, fade(col.onSurface, alpha), medium)
        for (i in chips.indices) chip(c, i, alpha)
    }

    protected fun drawDay(c: Canvas, y: Float, alpha: Int) = drawStart(c, todayShown, 24f, y, fade(col.primary, alpha), medium)

    private fun chip(c: Canvas, i: Int, alpha: Int) {
        val x = chipX[i]
        box(rect, x, CHIP_Y, chipW[i], 28f)
        val selected = i == 0
        if (selected) {
            fill.color = fade(col.secondaryContainer, alpha)
            c.drawRoundRect(rect, 7 * su, 7 * su, fill)
        } else {
            stroke.color = fade(col.outlineVariant, alpha)
            stroke.strokeWidth = su
            c.drawRoundRect(rect, 7 * su, 7 * su, stroke)
        }
        val ix = sx(x + 14f)
        val iy = sy(CHIP_Y + 14f)
        when (i) {
            0 -> {
                stroke.color = fade(col.onSecondaryContainer, alpha)
                stroke.strokeWidth = 1.8f * su
                c.drawLine(ix - 5 * su, iy, ix - 1.5f * su, iy + 3.5f * su, stroke)
                c.drawLine(ix - 1.5f * su, iy + 3.5f * su, ix + 5 * su, iy - 3.5f * su, stroke)
            }
            1 -> drawCallArrow(c, ix, iy, true, 9f, fade(col.incoming, alpha))
            2 -> drawCallArrow(c, ix, iy, false, 9f, fade(col.outgoing, alpha))
            else -> drawStar(c, ix, iy, 14f, fade(col.tertiary, alpha))
        }
        drawStart(c, chipsShown[i], x + 27f, CHIP_Y + 18.5f, fade(if (selected) col.onSecondaryContainer else col.onSurface, alpha), medium)
    }

    protected fun drawCallRow(
        c: Canvas, y: Float, call: Call, who: Label, line: Label, radii: FloatArray, alpha: Int,
        lineColor: Int = col.onSurfaceVariant, drive: Float = 0f, only: Float = 0f,
    ) {
        box(rect, 16f, y, 288f, ROW_H)
        fill.color = fade(col.surfaceLow, alpha)
        rowPath.rewind()
        rowPath.addRoundRect(rect, radii, Path.Direction.CW)
        c.drawPath(rowPath, fill)
        fill.color = fade(col.primaryContainer, alpha)
        c.drawCircle(sx(42f), sy(y + 30f), 18 * su, fill)
        drawCentered(c, call.initial, sx(42f), sy(y + 35f), 14f, fade(col.onPrimaryContainer, alpha), medium)
        drawStart(c, who, 70f, y + 26f, fade(col.onSurface, alpha), medium)
        drawCallArrow(c, sx(75f), sy(y + 41f), call.incoming, 8f, fade(if (call.incoming) col.incoming else col.outgoing, alpha))
        drawStart(c, line, 85f, y + 45f, fade(lineColor, alpha), if (lineColor == col.onSurfaceVariant) regular else medium)
        drawEnd(c, call.time, 292f, y + 26f, 11f, fade(col.onSurfaceVariant, alpha))
        var end = 292f
        val my = sy(y + MARK_Y)
        if (drive > 0f) {
            val size = 15f * EaseOutBack.transform(drive) * (1 + 0.35f * sin(PI.toFloat() * only))
            val color = fade(ColorUtils.blendARGB(col.onSurfaceVariant, col.primary, only), alpha)
            drawCloud(c, sx(end - 7.5f), my, size, color, 1 - only, col.surfaceLow)
            end -= 17f * EaseInOutCubic.transform(min(1f, drive * 1.5f))
        }
        if (call.summary) {
            drawSparkle(c, sx(end - 7f), my, 6.5f * su, fade(col.primary, alpha))
            end -= 17f
        }
        if (call.pinned) drawStar(c, sx(end - 7f), my, 14f, fade(col.tertiary, alpha))
    }

    companion object {
        const val ROW_H = 60f
        const val ROW_STEP = 63f
        const val ROWS_TOP = 172f
        const val DAY_Y = 162f
        const val MARK_Y = 42f
        private const val CHIP_Y = 108f
        private val CHIPS = intArrayOf(R.string.category_all, R.string.filter_incoming, R.string.filter_outgoing, R.string.filter_pinned)
    }
}
