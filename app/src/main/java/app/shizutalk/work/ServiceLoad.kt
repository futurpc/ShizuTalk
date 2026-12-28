package app.shizutalk.work

import java.util.concurrent.atomic.AtomicInteger

class ServiceLoad {
    private val starting = AtomicInteger(0)
    private val work = AtomicInteger(0)

    fun startBegins() {
        starting.incrementAndGet()
    }

    fun startEnds() {
        starting.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    fun workBegins() {
        work.incrementAndGet()
    }

    fun workEnds() {
        work.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    val pending: Int get() = work.get()

    fun recording(activeCallId: String?): Boolean = starting.get() > 0 || activeCallId != null

    fun idle(activeCallId: String?): Boolean = !recording(activeCallId) && work.get() == 0
}
