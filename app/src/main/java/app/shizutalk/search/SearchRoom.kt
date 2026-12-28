package app.shizutalk.search

object SearchRoom {
    private const val ROOMY_PHONE = 7_000_000_000L
    private const val BESIDE_A_CALL = 1_000_000_000L
    private const val BESIDE_WORK = 500_000_000L

    data class Memory(val total: Long, val free: Long, val lowAt: Long, val low: Boolean)

    fun refusal(call: Boolean, work: Boolean, summariesHere: Boolean, memory: Memory): Refusal? {
        val room = memory.free - memory.lowAt
        val needed = if (call || summariesHere) BESIDE_A_CALL else BESIDE_WORK
        return when {
            (call || work) && (memory.total < ROOMY_PHONE || room < needed) -> Refusal.BUSY
            memory.low -> Refusal.MEMORY
            else -> null
        }
    }
}
