package app.shizutalk.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchRoomTest {
    private val gb = 1_000_000_000L
    private fun memory(total: Long, freeMb: Long, low: Boolean = false) = SearchRoom.Memory(total, freeMb * 1_000_000, 200_000_000, low)
    private fun ask(memory: SearchRoom.Memory, call: Boolean = false, work: Boolean = false, summariesHere: Boolean = false) =
        SearchRoom.refusal(call, work, summariesHere, memory)

    @Test
    fun anIdlePhoneOnlyNeedsMemory() {
        assertNull(ask(memory(4 * gb, 900)))
        assertEquals(Refusal.MEMORY, ask(memory(12 * gb, 100, low = true)))
    }

    @Test
    fun workOutsideTheAppLeavesRoomToSearch() {
        assertNull(ask(memory(12 * gb, 800), work = true))
        assertEquals(Refusal.BUSY, ask(memory(12 * gb, 600), work = true))
        assertEquals(Refusal.BUSY, ask(memory(12 * gb, 800), work = true, summariesHere = true))
    }

    @Test
    fun aCallKeepsMoreRoom() {
        assertEquals(Refusal.BUSY, ask(memory(12 * gb, 800), call = true))
        assertNull(ask(memory(12 * gb, 1300), call = true))
    }

    @Test
    fun aSmallPhoneDoesOneThingAtATime() {
        assertEquals(Refusal.BUSY, ask(memory(4 * gb, 2500), work = true))
        assertEquals(Refusal.BUSY, ask(memory(4 * gb, 2500), call = true))
    }
}
