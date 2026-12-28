package app.shizutalk.ui.onboarding

import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.EaseOutCubic
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import app.shizutalk.ui.CallColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class DemoColors(scheme: ColorScheme, val night: Boolean, calls: CallColors) {
    val primary = scheme.primary.toArgb()
    val onPrimary = scheme.onPrimary.toArgb()
    val primaryContainer = scheme.primaryContainer.toArgb()
    val onPrimaryContainer = scheme.onPrimaryContainer.toArgb()
    val secondaryContainer = scheme.secondaryContainer.toArgb()
    val onSecondaryContainer = scheme.onSecondaryContainer.toArgb()
    val tertiary = scheme.tertiary.toArgb()
    val tertiaryContainer = scheme.tertiaryContainer.toArgb()
    val background = scheme.background.toArgb()
    val surfaceLow = scheme.surfaceContainerLow.toArgb()
    val surfaceHigh = scheme.surfaceContainerHigh.toArgb()
    val surfaceHighest = scheme.surfaceContainerHighest.toArgb()
    val onSurface = scheme.onSurface.toArgb()
    val onSurfaceVariant = scheme.onSurfaceVariant.toArgb()
    val outline = scheme.outline.toArgb()
    val outlineVariant = scheme.outlineVariant.toArgb()
    val incoming = calls.incoming.toArgb()
    val outgoing = calls.outgoing.toArgb()
}

abstract class Demo(protected val context: Context, protected val col: DemoColors, val loop: Long, val hold: Float) {
    protected val dp = context.resources.displayMetrics.density
    protected val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    protected val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    protected val medium: Typeface = Typeface.create(Typeface.DEFAULT, 500, false)
    protected val regular: Typeface = Typeface.DEFAULT
    protected val rect = RectF()
    protected val rect2 = RectF()
    protected val path = Path()
    private val matrix = Matrix()

    protected var rtl = false
    protected var viewW = 0f
    protected var viewH = 0f
    protected var pw = 0f
    protected var bezel = 0f
    protected var sr = 0f
    protected var su = 1f
    protected val phone = RectF()
    protected val screen = RectF()
    private val clip = Path()
    private val cloud = Path().apply {
        addRoundRect(-10.5f, 0f, 10f, 8f, 4f, 4f, Path.Direction.CW)
        addCircle(-5f, 2f, 5f, Path.Direction.CW)
        addCircle(1f, -1.5f, 6.5f, Path.Direction.CW)
        addCircle(6f, 3f, 4.5f, Path.Direction.CW)
    }
    private val star = Path().apply {
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) 10f else 4.4f
            val a = -PI / 2 + i * PI / 5
            val x = (r * cos(a)).toFloat()
            val y = (r * sin(a)).toFloat() + 0.9f
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    private var backdrop: Shader? = null
    private var glow: Shader? = null

    private val backTop = ColorUtils.blendARGB(col.surfaceHigh, col.primary, 0.20f)
    private val backBottom = ColorUtils.blendARGB(col.surfaceHigh, col.primary, 0.06f)
    private val glowColor = ColorUtils.setAlphaComponent(col.primary, if (col.night) 0x48 else 0x38)
    private val phoneBody = if (col.night) 0xFF3A3942.toInt() else 0xFF2C2B33.toInt()

    fun resize(w: Float, h: Float, rtl: Boolean) {
        if (w == viewW && h == viewH && rtl == this.rtl) return
        viewW = w
        viewH = h
        this.rtl = rtl
        if (w <= 0 || h <= 0) return
        backdrop = LinearGradient(0f, 0f, 0f, h, backTop, backBottom, Shader.TileMode.CLAMP)
        glow = RadialGradient(
            w / 2, h * 0.35f, max(w, h) * 0.6f,
            intArrayOf(glowColor, ColorUtils.setAlphaComponent(glowColor, 0x10), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        pw = min(w * 0.64f, h * 0.62f)
        val px = (w - pw) / 2
        val py = min(h * 0.08f, 28 * dp)
        bezel = pw * 0.035f
        sr = pw * 0.11f
        phone.set(px, py, px + pw, h + pw)
        screen.set(px + bezel, py + bezel, px + pw - bezel, h + pw)
        su = screen.width() / 320f
        clip.reset()
        clip.addRoundRect(screen, sr, sr, Path.Direction.CW)
        layoutScene()
    }

    protected abstract fun layoutScene()

    protected abstract fun drawScene(c: Canvas, t: Float)

    fun draw(c: Canvas, t: Float) {
        if (viewW <= 0 || viewH <= 0) return
        fill.color = Color.BLACK
        fill.shader = backdrop
        c.drawRect(0f, 0f, viewW, viewH, fill)
        fill.shader = glow
        c.drawRect(0f, 0f, viewW, viewH, fill)
        fill.shader = null
        drawScene(c, t)
    }

    protected fun drawPhone(c: Canvas) {
        fill.color = phoneBody
        c.drawRoundRect(phone, sr + bezel, sr + bezel, fill)
        stroke.strokeWidth = dp
        stroke.color = 0x33FFFFFF
        c.drawRoundRect(phone, sr + bezel, sr + bezel, stroke)
    }

    protected fun clipScreen(c: Canvas) {
        c.save()
        c.clipPath(clip)
        fill.color = col.background
        c.drawRect(screen, fill)
    }

    protected fun drawStatusBar(c: Canvas, clock: String, color: Int, iconIn: Float = 0f, ring: Float = 0f) {
        val y = sy(14f)
        text.textSize = 11 * su
        text.typeface = medium
        text.color = color
        val clockW = text.measureText(clock)
        val clockX = if (rtl) screen.right - 22 * su - clockW else screen.left + 22 * su
        text.textAlign = Paint.Align.LEFT
        c.drawText(clock, clockX, y + 4 * su, text)
        val bw = 18 * su
        val bh = 9 * su
        val bx = if (rtl) screen.left + 22 * su else screen.right - 22 * su - bw
        rect.set(bx, y - bh / 2, bx + bw, y + bh / 2)
        stroke.strokeWidth = 1.4f * su
        stroke.color = ColorUtils.setAlphaComponent(color, 0xB3)
        c.drawRoundRect(rect, 2.5f * su, 2.5f * su, stroke)
        fill.color = color
        c.drawRoundRect(rect.left + 2 * su, rect.top + 2 * su, rect.left + 2 * su + (bw - 4 * su) * 0.7f, rect.bottom - 2 * su, 1.5f * su, 1.5f * su, fill)
        if (iconIn <= 0f) return
        val icx = if (rtl) clockX - 14 * su else clockX + clockW + 14 * su
        if (ring > 0f && ring < 1f) {
            stroke.color = ColorUtils.setAlphaComponent(col.tertiary, (200 * (1 - ring)).toInt())
            stroke.strokeWidth = 1.5f * su
            c.drawCircle(icx, y, 5 * su * (1 + 2f * ring), stroke)
        }
        fill.color = ColorUtils.setAlphaComponent(col.tertiary, (255 * min(1f, iconIn)).toInt())
        c.drawCircle(icx, y, 4.5f * su * min(iconIn, 1.25f), fill)
    }

    protected fun sx(x: Float): Float = if (rtl) screen.right - x * su else screen.left + x * su

    protected fun sy(y: Float): Float = screen.top + y * su

    protected fun box(r: RectF, x: Float, y: Float, w: Float, h: Float) {
        val a = sx(x)
        val b = if (rtl) a - w * su else a + w * su
        r.set(min(a, b), sy(y), max(a, b), sy(y + h))
    }

    protected fun roundBox(c: Canvas, x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int) {
        box(rect, x, y, w, h)
        fill.color = color
        c.drawRoundRect(rect, radius * su, radius * su, fill)
    }

    protected fun drawStart(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = regular, count: Int = s.length) {
        text.textSize = size * su
        text.typeface = face
        text.color = color
        text.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        c.drawText(s, 0, count, sx(x), sy(y), text)
        text.textAlign = Paint.Align.LEFT
    }

    protected fun drawEnd(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface = regular) {
        text.textSize = size * su
        text.typeface = face
        text.color = color
        text.textAlign = if (rtl) Paint.Align.LEFT else Paint.Align.RIGHT
        c.drawText(s, sx(x), sy(y), text)
        text.textAlign = Paint.Align.LEFT
    }

    protected fun drawCentered(c: Canvas, s: String, cx: Float, y: Float, size: Float, color: Int, face: Typeface = regular) {
        text.textSize = size * su
        text.typeface = face
        text.color = color
        text.textAlign = Paint.Align.CENTER
        c.drawText(s, cx, y, text)
        text.textAlign = Paint.Align.LEFT
    }

    protected fun layoutText(s: String, size: Float, face: Typeface, widthUnits: Float, color: Int): StaticLayout {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * su; typeface = face; this.color = color }
        val align = if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
        return StaticLayout.Builder.obtain(s, 0, s.length, p, (widthUnits * su).toInt().coerceAtLeast(1))
            .setAlignment(align)
            .setLineSpacing(0f, 1.1f)
            .setIncludePad(false)
            .build()
    }

    protected fun drawLayout(c: Canvas, layout: StaticLayout, x: Float, y: Float, widthUnits: Float, alpha: Float = 1f) {
        if (alpha <= 0f) return
        box(rect2, x, y, widthUnits, 1f)
        c.save()
        c.translate(rect2.left, rect2.top)
        layout.paint.alpha = (255 * alpha.coerceIn(0f, 1f)).toInt()
        layout.draw(c)
        layout.paint.alpha = 255
        c.restore()
    }

    protected fun ellipsize(s: String, size: Float, face: Typeface, widthUnits: Float): String {
        text.textSize = size * su
        text.typeface = face
        return TextUtils.ellipsize(s, text, widthUnits * su, TextUtils.TruncateAt.END).toString()
    }

    protected class Label(val text: String, val size: Float)

    private val bounds = Rect()

    protected fun fit(s: String, size: Float, face: Typeface, widthUnits: Float): Label {
        text.textSize = size * su
        text.typeface = face
        val wide = text.measureText(s)
        text.getTextBounds(s, 0, s.length, bounds)
        val room = widthUnits * su
        val tallest = size * su * TALLEST
        var k = 1f
        if (wide > room) k = room / wide
        if (bounds.height() > tallest) k = min(k, tallest / bounds.height())
        k = max(k, SMALLEST)
        val scaled = size * k
        return Label(if (wide * k > room) ellipsize(s, scaled, face, widthUnits) else s, scaled)
    }

    protected fun drawStart(c: Canvas, l: Label, x: Float, y: Float, color: Int, face: Typeface = regular) =
        drawStart(c, l.text, x, y, l.size, color, face)

    protected fun drawEnd(c: Canvas, l: Label, x: Float, y: Float, color: Int, face: Typeface = regular) =
        drawEnd(c, l.text, x, y, l.size, color, face)

    protected fun drawCentered(c: Canvas, l: Label, cx: Float, y: Float, color: Int, face: Typeface = regular) =
        drawCentered(c, l.text, cx, y, l.size, color, face)

    protected fun widthOf(s: String, size: Float, face: Typeface): Float {
        text.textSize = size * su
        text.typeface = face
        return text.measureText(s) / su
    }

    protected fun drawTouch(c: Canvas, x: Float, y: Float, k: Float, radius: Float) {
        if (k <= 0f || k >= 1f) return
        fill.color = ColorUtils.setAlphaComponent(col.primary, (110 * (1 - k)).toInt())
        c.drawCircle(x, y, radius * (0.35f + 0.65f * EaseOutCubic.transform(k)), fill)
        fill.color = ColorUtils.setAlphaComponent(Color.WHITE, (150 * (1 - k)).toInt())
        c.drawCircle(x, y, 7 * su, fill)
    }

    protected fun drawLoopFade(c: Canvas, t: Float, color: Int) {
        val a = max(1 - phase(t, 0f, OPENING.toFloat()), phase(t, loop - 400f, loop.toFloat()))
        if (a > 0f) {
            fill.color = ColorUtils.setAlphaComponent(color, (255 * a).toInt())
            c.drawRect(screen, fill)
        }
    }

    protected fun zoomFor(ew: Float, eh: Float): Float = min(viewW * 0.9f / ew, viewH * 0.8f / eh)

    protected fun camera(c: Canvas, fx: Float, fy: Float, s: Float, k: Float) {
        matrix.reset()
        matrix.postTranslate(-fx, -fy)
        matrix.postScale(s, s)
        matrix.postTranslate(fx + (viewW / 2 - fx) * k, fy + (viewH / 2 - fy) * k)
        c.concat(matrix)
    }

    protected fun drawRadio(c: Canvas, cx: Float, cy: Float, on: Float, enabled: Boolean = true) {
        val color = if (on > 0.5f) col.primary else col.onSurfaceVariant
        stroke.color = if (enabled) color else ColorUtils.setAlphaComponent(color, 0x60)
        stroke.strokeWidth = 2 * su
        c.drawCircle(cx, cy, 9 * su, stroke)
        if (on > 0f) {
            fill.color = col.primary
            c.drawCircle(cx, cy, 5 * su * EaseOutBack.transform(on), fill)
        }
    }

    protected fun drawSparkle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        path.reset()
        val k = r * 0.28f
        path.moveTo(cx, cy - r)
        path.quadTo(cx + k, cy - k, cx + r, cy)
        path.quadTo(cx + k, cy + k, cx, cy + r)
        path.quadTo(cx - k, cy + k, cx - r, cy)
        path.quadTo(cx - k, cy - k, cx, cy - r)
        fill.color = color
        c.drawPath(path, fill)
    }

    protected fun drawArrowBack(c: Canvas, cx: Float, cy: Float, color: Int) {
        val d = if (rtl) -1f else 1f
        stroke.color = color
        stroke.strokeWidth = 2 * su
        c.drawLine(cx - 7 * su * d, cy, cx + 7 * su * d, cy, stroke)
        c.drawLine(cx - 7 * su * d, cy, cx - 1 * su * d, cy - 6 * su, stroke)
        c.drawLine(cx - 7 * su * d, cy, cx - 1 * su * d, cy + 6 * su, stroke)
    }

    protected fun drawCloud(c: Canvas, cx: Float, cy: Float, size: Float, color: Int, check: Float = 0f, checkColor: Int = 0) {
        if (size <= 0f) return
        val k = size * su / 21f
        c.save()
        c.translate(cx, cy)
        c.scale(k, k)
        fill.color = color
        c.drawPath(cloud, fill)
        if (check > 0f) {
            stroke.color = ColorUtils.setAlphaComponent(checkColor, (255 * check.coerceAtMost(1f)).toInt())
            stroke.strokeWidth = 2.2f
            c.drawLine(-4.5f, 2f, -1.5f, 5f, stroke)
            c.drawLine(-1.5f, 5f, 4.5f, -1f, stroke)
        }
        c.restore()
    }

    protected fun drawStar(c: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        val k = size * su / 20f
        c.save()
        c.translate(cx, cy)
        c.scale(k, k)
        fill.color = color
        c.drawPath(star, fill)
        c.restore()
    }

    protected fun drawCallArrow(c: Canvas, cx: Float, cy: Float, incoming: Boolean, size: Float, color: Int) {
        val r = size * su / 2
        val h = r * 1.25f
        stroke.color = color
        stroke.strokeWidth = 1.6f * su
        if (incoming) {
            c.drawLine(cx + r, cy - r, cx - r, cy + r, stroke)
            c.drawLine(cx - r, cy + r, cx - r, cy + r - h, stroke)
            c.drawLine(cx - r, cy + r, cx - r + h, cy + r, stroke)
        } else {
            c.drawLine(cx - r, cy + r, cx + r, cy - r, stroke)
            c.drawLine(cx + r, cy - r, cx + r - h, cy - r, stroke)
            c.drawLine(cx + r, cy - r, cx + r, cy - r + h, stroke)
        }
    }

    protected fun fade(color: Int, alpha: Int): Int = if (alpha >= 255) color else ColorUtils.setAlphaComponent(color, alpha.coerceAtLeast(0))

    companion object {
        const val OPENING = 300L
        private const val SMALLEST = 0.7f
        private const val TALLEST = 1.15f

        fun phase(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

        fun lerp(a: Float, b: Float, k: Float): Float = a + (b - a) * k

        fun typed(s: String, k: Float): Int = (s.length * k.coerceIn(0f, 1f)).toInt()
    }
}
