package app.shizutalk.data

import kotlin.math.abs

enum class SwipeAction(val key: String) {
    DELETE("delete"),
    PIN("pin"),
    BACKUP("backup"),
    SHARE("share"),
    OFF("off");

    companion object {
        val RIGHT = PIN
        val LEFT = DELETE

        fun of(key: String?, fallback: SwipeAction): SwipeAction = entries.firstOrNull { it.key == key } ?: fallback
    }
}

object Swipes {
    const val ARM = 0.4f
    const val FLICK_FROM = 0.25f
    const val FLICK_DP_PER_S = 1500f
    const val STEPS = 6

    fun side(offset: Float, right: SwipeAction, left: SwipeAction): SwipeAction? = when {
        offset > 0f -> right
        offset < 0f -> left
        else -> null
    }?.takeIf { it != SwipeAction.OFF }

    fun usable(action: SwipeAction, inProgress: Boolean, hasAudio: Boolean, backupOn: Boolean): Boolean = when {
        inProgress || action == SwipeAction.OFF -> false
        action == SwipeAction.SHARE -> hasAudio
        action == SwipeAction.BACKUP -> backupOn
        else -> true
    }

    fun step(offset: Float, width: Float): Int =
        if (width <= 0f) 0 else (abs(offset) / (width * ARM) * STEPS).toInt().coerceIn(0, STEPS)

    fun armed(offset: Float, width: Float): Boolean = width > 0f && abs(offset) >= width * ARM

    fun commits(offset: Float, width: Float, velocity: Float, flick: Float): Boolean {
        if (offset == 0f || width <= 0f) return false
        if (armed(offset, width)) return true
        val sameWay = (velocity > 0f) == (offset > 0f)
        return sameWay && abs(velocity) >= flick && abs(offset) >= width * FLICK_FROM
    }

    fun released(offset: Float, width: Float, velocity: Float, flick: Float, right: SwipeAction, left: SwipeAction, cancelled: Boolean): SwipeAction? =
        if (cancelled) null else side(offset, right, left)?.takeIf { commits(offset, width, velocity, flick) }

    fun flies(action: SwipeAction): Boolean = action == SwipeAction.DELETE
}
