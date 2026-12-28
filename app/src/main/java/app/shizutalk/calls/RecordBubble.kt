package app.shizutalk.calls

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import app.shizutalk.R
import app.shizutalk.data.Settings

class RecordBubble(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val body = 56 * dp
    val sizePx = (80 * dp).toInt()
    var onConfigChanged: (() -> Unit)? = null

    private val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val wallpaper = Settings.get(context).dynamicColor
    private fun pick(brandLight: Long, brandDark: Long, dynLight: Int, dynDark: Int): Int =
        if (wallpaper) context.getColor(if (night) dynDark else dynLight) else (if (night) brandDark else brandLight).toInt()
    private val idleBg = pick(0xFFB0EBFF, 0xFF004E5C, android.R.color.system_accent1_100, android.R.color.system_accent1_700)
    private val idleDot = pick(0xFFA33B1E, 0xFFFFB5A0, android.R.color.system_accent3_600, android.R.color.system_accent3_200)
    private val recBg = pick(0xFFA33B1E, 0xFFFFB5A0, android.R.color.system_accent3_600, android.R.color.system_accent3_200)
    private val recFg = pick(0xFFFFFFFF, 0xFF5F1600, android.R.color.system_accent3_0, android.R.color.system_accent3_800)
    private val outline = if (night) 0x33FFFFFF else 0x14000000

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var recording = false
    private var morph = 0f
    private var pulse = 0f
    private var pressed = 0f
    private var released = false

    private val morphHolder = FloatValueHolder(0f)
    private val morphAnim = fraction(morphHolder, SpringForce.STIFFNESS_LOW) { morph = it }
    private val pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1_600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
    }
    private val pressHolder = FloatValueHolder(0f)
    private val pressAnim = fraction(pressHolder, SpringForce.STIFFNESS_MEDIUM) { pressed = it }

    private fun fraction(holder: FloatValueHolder, stiffness: Float, apply: (Float) -> Unit): SpringAnimation =
        SpringAnimation(holder).apply {
            spring = SpringForce().setStiffness(stiffness).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
            setMinValue(0f)
            setMaxValue(1f)
            setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE)
            addUpdateListener { _, value, _ -> apply(value); invalidateOutline(); invalidate() }
        }

    init {
        elevation = 6 * dp
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, o: Outline) {
                val inset = (width - body * scale()) / 2
                o.setRoundRect(inset.toInt(), inset.toInt(), (width - inset).toInt(), (height - inset).toInt(), radius() * scale())
            }
        }
        isHapticFeedbackEnabled = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        describe()
    }

    private fun radius() = (18 + 10 * morph) * dp

    private fun scale() = 1f - 0.08f * pressed

    fun setRecording(on: Boolean, animate: Boolean = true) {
        val target = if (on) 1f else 0f
        if (on == recording && morph == target && !morphAnim.isRunning) return
        if (on == recording && animate) return
        val changed = on != recording
        recording = on
        if (animate) {
            morphAnim.animateToFinalPosition(target)
            if (changed) performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            morphAnim.cancel()
            morphHolder.value = target
            morph = target
            invalidateOutline()
            invalidate()
        }
        if (on) {
            if (!pulseAnim.isStarted) pulseAnim.start()
        } else {
            pulseAnim.cancel()
            pulse = 0f
        }
        describe()
    }

    fun press(down: Boolean) {
        if (released) return
        pressAnim.animateToFinalPosition(if (down) 1f else 0f)
    }

    fun release() {
        released = true
        morphAnim.cancel()
        pulseAnim.cancel()
        pressAnim.cancel()
    }

    private fun describe() {
        contentDescription = context.getString(if (recording) R.string.floating_stop else R.string.floating_record)
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        post { onConfigChanged?.invoke() }
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val s = scale()
        val half = body / 2 * s
        if (recording && morph > 0.5f) {
            val r = half + 10 * dp * pulse
            ring.strokeWidth = 3 * dp * (1 - pulse) + 1 * dp
            ring.color = ColorUtils.setAlphaComponent(recBg, (150 * (1 - pulse) * morph).toInt())
            rect.set(cx - r, cy - r, cx + r, cy + r)
            val rr = radius() * s + 10 * dp * pulse
            c.drawRoundRect(rect, rr, rr, ring)
        }
        rect.set(cx - half, cy - half, cx + half, cy + half)
        fill.color = ColorUtils.blendARGB(idleBg, recBg, morph)
        c.drawRoundRect(rect, radius() * s, radius() * s, fill)
        ring.strokeWidth = 1 * dp
        ring.color = outline
        c.drawRoundRect(rect, radius() * s, radius() * s, ring)
        if (morph < 1f) {
            fill.color = ColorUtils.setAlphaComponent(idleDot, (255 * (1 - morph)).toInt())
            c.drawCircle(cx, cy, 10 * dp * s * (1 - 0.3f * morph), fill)
        }
        if (morph > 0f) {
            val h = 9 * dp * s * (0.6f + 0.4f * morph)
            fill.color = ColorUtils.setAlphaComponent(recFg, (255 * morph).toInt())
            rect.set(cx - h, cy - h, cx + h, cy + h)
            c.drawRoundRect(rect, 3 * dp, 3 * dp, fill)
        }
    }
}
