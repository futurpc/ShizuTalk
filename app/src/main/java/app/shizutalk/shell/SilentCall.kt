package app.shizutalk.shell

class SilentCall(
    private val quietAfterMs: Long = PHONE_CALL_QUIET_MS,
    private val backAfterMs: Long = 100,
    private val trustAfterMs: Long = 3_000,
    private val checkEveryMs: Long = 500,
) {
    var usePlayback = false
        private set
    private var internet = false
    private var quietMs = 0L
    private var loudMs = 0L
    private var trustedMs = 0L
    private var sinceCheck = checkEveryMs

    fun next(linePeak: Int, frameMs: Long, internetCall: () -> Boolean): Boolean {
        sinceCheck += frameMs
        if (sinceCheck >= checkEveryMs) {
            sinceCheck = 0
            val now = internetCall()
            if (now != internet) {
                internet = now
                trustedMs = 0
            }
        }
        if (linePeak > SILENCE) {
            quietMs = 0
            loudMs += frameMs
            if (internet) trustedMs += frameMs
        } else {
            quietMs += frameMs
            loudMs = maxOf(0, loudMs - frameMs)
        }
        if (usePlayback) {
            if (loudMs >= backAfterMs) usePlayback = false
        } else if (internet && quietMs >= quietAfterMs && trustedMs < trustAfterMs) {
            usePlayback = true
            loudMs = 0
        }
        return usePlayback
    }

    companion object {
        const val SILENCE = 2
        const val APP_CALL_QUIET_MS = 600L
        const val PHONE_CALL_QUIET_MS = 1_500L
    }
}

class MicTries(private val nextAfterMs: Long = 3_000, private val last: Int) {
    var step = 0
        private set
    private var heard = false
    private var silentMs = 0L

    fun next(peak: Int, frameMs: Long): Boolean {
        if (peak > SilentCall.SILENCE) heard = true
        if (heard || step >= last) return false
        silentMs += frameMs
        if (silentMs < nextAfterMs) return false
        silentMs = 0
        step++
        return true
    }
}

class SampleQueue(capacity: Int, private val prime: Int) {
    private val data = ShortArray(capacity)
    private var from = 0
    private var primed = false
    var size = 0
        private set

    fun add(x: ShortArray, count: Int) {
        for (i in 0 until count) {
            if (size == data.size) {
                from = (from + 1) % data.size
                size--
            }
            data[(from + size) % data.size] = x[i]
            size++
        }
    }

    fun take(out: ShortArray): Boolean {
        if (!primed && size >= prime) primed = true
        if (!primed || size < out.size) {
            primed = false
            out.fill(0)
            return false
        }
        for (i in out.indices) out[i] = data[(from + i) % data.size]
        from = (from + out.size) % data.size
        size -= out.size
        return true
    }
}
