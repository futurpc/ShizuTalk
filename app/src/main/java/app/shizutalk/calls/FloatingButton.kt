package app.shizutalk.calls

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import app.shizutalk.R
import app.shizutalk.data.CallRules
import app.shizutalk.data.Direction
import app.shizutalk.data.Settings
import app.shizutalk.work.CallService
import app.shizutalk.work.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

object FloatingButton {
    private val main = Handler(Looper.getMainLooper())
    private var bubble: RecordBubble? = null
    private var params: WindowManager.LayoutParams? = null
    private var scope: CoroutineScope? = null
    private var settle: Job? = null
    private var springs: List<SpringAnimation> = emptyList()
    private var busyUntil = 0L
    private const val TAP_GAP_MS = 1_500L

    fun allowed(context: Context): Boolean = OverlayAccess.allowed(context)

    fun show(context: Context) {
        val app = context.applicationContext
        main.post { attach(app) }
    }

    fun hide(context: Context) {
        val app = context.applicationContext
        main.post { detach(app) }
    }

    fun showIfInCall(context: Context) {
        val settings = Settings.get(context)
        if (settings.inCall && settings.callDirection != null) show(context)
    }

    @Suppress("DEPRECATION")
    private fun attach(context: Context) {
        val rules = CallRules.get(context)
        if (!rules.floatingButton || bubble != null) return
        if (!allowed(context)) {
            Notifications.floatingBlocked(context)
            return
        }
        val wm = context.getSystemService(WindowManager::class.java)
        val themed = if (Settings.get(context).themeMode.forcesLight) ContextThemeWrapper(context, R.style.Theme_ShizuTalk_ChosenLight) else context
        val view = RecordBubble(themed)
        val size = view.sizePx
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            title = "ShizuTalk"
        }
        val area = area(wm, size)
        lp.x = if (rules.floatingRight) area.right else area.left
        lp.y = (area.top + rules.floatingY * (area.bottom - area.top)).roundToInt().coerceIn(area.top, area.bottom)
        view.setOnClickListener { toggle(context) }
        view.setOnTouchListener(DragListener(context, wm, lp))
        view.onConfigChanged = { snap(context, wm, view, lp, animate = false) }
        if (runCatching { wm.addView(view, lp) }.isFailure) return
        bubble = view
        params = lp
        val settings = Settings.get(context)
        view.setRecording(settings.activeCallId != null, animate = false)
        scope = MainScope().also { s ->
            s.launch { settings.version.collect { view.setRecording(settings.activeCallId != null) } }
        }
    }

    private fun detach(context: Context) {
        val view = bubble ?: return
        scope?.cancel()
        scope = null
        settle = null
        stopSnap()
        view.release()
        runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(view) }
        bubble = null
        params = null
    }

    private fun toggle(context: Context) {
        val settings = Settings.get(context)
        val view = bubble ?: return
        val now = SystemClock.uptimeMillis()
        if (now < busyUntil) return
        busyUntil = now + TAP_GAP_MS
        val recording = settings.activeCallId != null
        if (recording) {
            runCatching { CallService.stopRecording(context) }.onFailure {
                CoroutineScope(Dispatchers.Default).launch { Recorder.stop(context) }
            }
        } else {
            val direction = settings.callDirection ?: Direction.UNKNOWN
            val number = settings.callNumber
            runCatching { CallService.startRecording(context, direction, number) }.onFailure {
                CoroutineScope(Dispatchers.Default).launch { Recorder.start(context, direction, number) }
            }
        }
        view.setRecording(!recording)
        settle?.cancel()
        settle = scope?.launch {
            delay(8_000)
            view.setRecording(Settings.get(context).activeCallId != null)
        }
    }

    private data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun area(wm: WindowManager, size: Int): Area {
        val metrics = wm.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        val bounds = metrics.bounds
        return Area(
            left = 0,
            top = 0,
            right = (bounds.width() - insets.left - insets.right - size).coerceAtLeast(0),
            bottom = (bounds.height() - insets.top - insets.bottom - size).coerceAtLeast(0),
        )
    }

    private fun stopSnap() {
        springs.forEach { it.cancel() }
        springs = emptyList()
    }

    private fun snap(context: Context, wm: WindowManager, view: View, lp: WindowManager.LayoutParams, animate: Boolean, velocityX: Float = 0f) {
        stopSnap()
        if (view.parent == null) return
        val area = area(wm, view.width.takeIf { it > 0 } ?: lp.width)
        val right = lp.x + lp.width / 2 > (area.left + area.right + lp.width) / 2
        val targetX = if (right) area.right else area.left
        val targetY = lp.y.coerceIn(area.top, area.bottom)
        val rules = CallRules.get(context)
        rules.floatingRight = right
        rules.floatingY = if (area.bottom > area.top) (targetY - area.top).toFloat() / (area.bottom - area.top) else 0f
        if (!animate) {
            lp.x = targetX
            lp.y = targetY
            runCatching { wm.updateViewLayout(view, lp) }
            return
        }
        val move = { if (view.parent != null) runCatching { wm.updateViewLayout(view, lp) } }
        springs = listOf(
            spring(lp.x, targetX, velocityX, area.left, area.right) { lp.x = it; move() },
            spring(lp.y, targetY, 0f, area.top, area.bottom) { lp.y = it; move() },
        )
    }

    private fun spring(from: Int, to: Int, velocity: Float, min: Int, max: Int, apply: (Int) -> Unit): SpringAnimation =
        SpringAnimation(FloatValueHolder(from.toFloat())).apply {
            spring = SpringForce(to.toFloat()).setStiffness(SpringForce.STIFFNESS_MEDIUM).setDampingRatio(SpringForce.DAMPING_RATIO_NO_BOUNCY)
            setMinValue(minOf(from, min).toFloat())
            setMaxValue(maxOf(from, max).toFloat())
            setStartVelocity(velocity)
            addUpdateListener { _, value, _ -> apply(value.roundToInt()) }
            start()
        }

    private class DragListener(
        private val context: Context,
        private val wm: WindowManager,
        private val lp: WindowManager.LayoutParams,
    ) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val maxVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()
        private var tracker: VelocityTracker? = null
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            track(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    stopSnap()
                    downX = e.rawX
                    downY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    (v as? RecordBubble)?.press(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && hypot(dx, dy) > slop) {
                        dragging = true
                        (v as? RecordBubble)?.press(false)
                    }
                    if (dragging) {
                        lp.x = startX + dx.roundToInt()
                        lp.y = startY + dy.roundToInt()
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    (v as? RecordBubble)?.press(false)
                    if (dragging) snap(context, wm, v, lp, animate = true, velocityX()) else v.performClick()
                    recycle()
                }
                MotionEvent.ACTION_CANCEL -> {
                    (v as? RecordBubble)?.press(false)
                    if (dragging) snap(context, wm, v, lp, animate = true, velocityX())
                    recycle()
                }
            }
            return true
        }

        private fun track(e: MotionEvent) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
            }
            val screen = MotionEvent.obtain(e)
            screen.setLocation(e.rawX, e.rawY)
            tracker?.addMovement(screen)
            screen.recycle()
        }

        private fun velocityX(): Float {
            val t = tracker ?: return 0f
            t.computeCurrentVelocity(1_000, maxVelocity)
            return t.xVelocity
        }

        private fun recycle() {
            tracker?.recycle()
            tracker = null
        }
    }
}
