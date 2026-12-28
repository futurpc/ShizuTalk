package app.shizutalk.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Ease
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class GlowState(start: Float) {
    val sweep = Animatable(start)
    val ambient = Animatable(start)
    val drift = Animatable(start)
}

@Composable
fun rememberGlowState(key: Any?): GlowState {
    val scope = rememberCoroutineScope()
    val state = remember(key) { GlowState(if (scope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f) 1f else 0f) }
    LaunchedEffect(state) {
        launch { state.ambient.animateTo(1f, tween(1_800, delayMillis = 150)) }
        state.sweep.animateTo(1f, tween(2_800, delayMillis = 220, easing = Ease))
        state.drift.animateTo(1f, tween(6_000, easing = FastOutSlowInEasing))
    }
    return state
}

@Composable
fun AmbientGlow(state: GlowState, color: Color, dark: Boolean, modifier: Modifier = Modifier) {
    val painter = rememberGlowPainter(color, dark)
    Canvas(modifier) {
        val a = state.ambient.value
        val d = state.drift.value
        drawIntoCanvas { painter.ambient(it.nativeCanvas, size.width, size.height, a, d) }
    }
}

@Composable
fun EdgeLight(state: GlowState, color: Color, dark: Boolean, modifier: Modifier = Modifier) {
    val painter = rememberGlowPainter(color, dark)
    val view = LocalView.current
    val corner = remember(view) { view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f }
    Canvas(modifier) {
        val s = state.sweep.value
        if (s <= 0f || s >= 1f) return@Canvas
        drawIntoCanvas { painter.edge(it.nativeCanvas, size.width, size.height, corner, s) }
    }
}

@Composable
private fun rememberGlowPainter(color: Color, dark: Boolean): GlowPainter {
    val density = LocalDensity.current.density
    return remember(color, dark, density) { GlowPainter(color.toArgb(), dark, density) }
}

class GlowPainter(private val color: Int, private val dark: Boolean, private val dp: Float) {
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowMatrix = Matrix()
    private var glowShader: Shader? = null
    private var glowSize = 0f
    private val layers = floatArrayOf(44f, 28f, 16f, 8f, 3.5f)
    private val layerAlpha = floatArrayOf(0.09f, 0.15f, 0.26f, 0.5f, 1f)
    private val layerColors = IntArray(5) { i ->
        if (i == 4) {
            if (dark) ColorUtils.blendARGB(color, 0xFFFFFFFF.toInt(), 0.75f) else ColorUtils.blendARGB(color, 0xFF000000.toInt(), 0.1f)
        } else {
            color
        }
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val headPos = FloatArray(2)
    private val path = Path()
    private val piece = Path()
    private val measure = PathMeasure()
    private val oval = RectF()
    private var pathW = 0f
    private var pathH = 0f
    private var length = 0f
    private var fadeLength = 1f
    private val fadeShaders = arrayOfNulls<Shader>(5)

    fun ambient(c: Canvas, w: Float, h: Float, amount: Float, drift: Float) {
        if (amount <= 0f || w <= 0f) return
        val r = max(w, h) * 0.75f
        if (glowShader == null || glowSize != r) {
            val a = if (dark) 0.46f else 0.28f
            glowShader = RadialGradient(
                0f, 0f, r,
                intArrayOf(ColorUtils.setAlphaComponent(color, (255 * a).toInt()), ColorUtils.setAlphaComponent(color, (255 * a * 0.35f).toInt()), 0),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
            )
            glowSize = r
        }
        glowMatrix.setTranslate(w * (0.22f + 0.5f * drift), -h * 0.06f)
        glowShader!!.setLocalMatrix(glowMatrix)
        glowPaint.shader = glowShader
        glowPaint.alpha = (255 * amount.coerceIn(0f, 1f)).toInt()
        c.drawRect(0f, 0f, w, h, glowPaint)
    }

    fun edge(c: Canvas, w: Float, h: Float, cornerPx: Float, sweep: Float) {
        if (w != pathW || h != pathH) build(w, h, cornerPx)
        val tail = length * 0.5f
        val head = sweep * (length + tail)
        val fade = 1f - ((sweep - 0.75f) / 0.25f).coerceIn(0f, 1f)
        val steps = 56
        for (layer in layers.indices) {
            stroke.strokeWidth = layers[layer] * dp
            stroke.color = layerColors[layer]
            stroke.shader = fadeShaders[layer]
            for (i in 0 until steps) {
                val from = max(0f, head - tail + tail * i / steps)
                val to = min(length, head - tail + tail * (i + 1) / steps)
                if (to <= from) continue
                val k = (i + 1f) / steps
                val ramp = if (layer == layers.lastIndex) sqrt(k) else k
                piece.rewind()
                measure.getSegment(from, to, piece, true)
                stroke.alpha = (255 * layerAlpha[layer] * ramp * fade).toInt()
                c.drawPath(piece, stroke)
            }
        }
        if (head in 0f..length && measure.getPosTan(head, headPos, null)) {
            val env = envelope(head)
            for (layer in layers.indices) {
                dot.color = layerColors[layer]
                dot.alpha = (255 * layerAlpha[layer] * fade * env).toInt()
                c.drawCircle(headPos[0], headPos[1], layers[layer] * dp / 2, dot)
            }
        }
    }

    private fun build(w: Float, h: Float, cornerPx: Float) {
        pathW = w
        pathH = h
        val inset = 1.5f * dp
        val r = max(cornerPx, 28 * dp) - inset
        val bottom = h * 0.68f
        path.rewind()
        path.moveTo(inset, bottom)
        path.lineTo(inset, inset + r)
        oval.set(inset, inset, inset + 2 * r, inset + 2 * r)
        path.arcTo(oval, 180f, 90f)
        path.lineTo(w - inset - r, inset)
        oval.set(w - inset - 2 * r, inset, w - inset, inset + 2 * r)
        path.arcTo(oval, 270f, 90f)
        path.lineTo(w - inset, bottom)
        measure.setPath(path, false)
        length = measure.length
        fadeLength = min(length * 0.24f, bottom - inset - r)
        val stops = FloatArray(9) { it / 8f }
        for (i in layers.indices) {
            val colors = IntArray(stops.size) { ColorUtils.setAlphaComponent(layerColors[i], (255 * smooth(stops[it])).toInt()) }
            fadeShaders[i] = LinearGradient(0f, bottom, 0f, bottom - fadeLength, colors, stops, Shader.TileMode.CLAMP)
        }
    }

    private fun envelope(x: Float): Float = smooth(x / fadeLength) * smooth((length - x) / fadeLength)

    private fun smooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }
}
