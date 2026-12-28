package app.shizutalk.calls

import kotlinx.coroutines.delay

object FileSettle {
    const val QUIET_MS = 1_500L
    const val MAX_MS = 15_000L
    const val STEP_MS = 250L

    suspend fun await(
        size: () -> Long,
        now: () -> Long = System::currentTimeMillis,
        wait: suspend (Long) -> Unit = { delay(it) },
    ): Boolean {
        val start = now()
        var last = size()
        var since = start
        while (now() - start < MAX_MS) {
            wait(STEP_MS)
            val current = size()
            if (current != last) {
                last = current
                since = now()
            } else if (now() - since >= QUIET_MS) {
                return true
            }
        }
        return false
    }
}
