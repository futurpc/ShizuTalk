package app.shizutalk.summary

import com.google.mlkit.genai.common.GenAiException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NanoLimitException(cause: Throwable, val code: Int?, val retryAfterMs: Long?) : Exception(cause.message, cause) {
    val background: Boolean get() = code == NanoLimits.BACKGROUND
}

object NanoLimits {
    const val BUSY = 9
    const val QUOTA = 27
    const val BACKGROUND = 30
    const val GAP_MS = 3_000L
    val STEPS_MS = longArrayOf(60_000L, 300_000L, 900_000L)

    private val limitWords = listOf("quota", "background usage", "background use", "too many requests", "rate limit", "is busy")

    fun isLimit(code: Int?, message: String?): Boolean {
        if (code == BUSY || code == QUOTA || code == BACKGROUND) return true
        val text = message?.lowercase() ?: return false
        return limitWords.any { it in text }
    }

    fun limitOf(t: Throwable): NanoLimitException? {
        var c: Throwable? = t
        var depth = 0
        while (c != null && depth < 8) {
            if (c is NanoLimitException) return c
            if (c is GenAiException && isLimit(c.errorCode, c.message)) {
                return NanoLimitException(c, c.errorCode, runCatching { c.retryDelay?.toMillis() }.getOrNull())
            }
            c = c.cause
            depth++
        }
        return null
    }

    class Backoff(private val steps: LongArray) {
        var strikes = 0
            private set
        var until = 0L
            private set

        fun hit(now: Long, hintMs: Long? = null): Long {
            strikes++
            val step = steps[minOf(strikes, steps.size) - 1]
            val wait = maxOf(step, hintMs ?: 0L).coerceAtMost(steps.last())
            until = now + wait
            return wait
        }

        fun reset() {
            strikes = 0
            until = 0L
        }

        fun waiting(now: Long) = until > now
    }

    private val backoff = Backoff(STEPS_MS)
    private val _until = MutableStateFlow(0L)
    val until: StateFlow<Long> = _until.asStateFlow()
    @Volatile private var lastEnd = 0L

    @Synchronized
    fun hit(limit: NanoLimitException, now: Long = System.currentTimeMillis()): Long {
        val wait = backoff.hit(now, limit.retryAfterMs)
        _until.value = backoff.until
        return wait
    }

    @Synchronized
    fun ok() {
        if (backoff.strikes == 0 && _until.value == 0L) return
        backoff.reset()
        _until.value = 0L
    }

    fun waiting(now: Long = System.currentTimeMillis()) = _until.value > now

    fun nextDelay(lastEndMs: Long, now: Long, gapMs: Long = GAP_MS): Long = (lastEndMs + gapMs - now).coerceAtLeast(0L)

    suspend fun <T> paced(block: suspend () -> T): T {
        val wait = nextDelay(lastEnd, System.currentTimeMillis())
        if (wait > 0) delay(wait)
        try {
            return block()
        } finally {
            lastEnd = System.currentTimeMillis()
        }
    }
}
