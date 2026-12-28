package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import app.shizutalk.search.FieldKind
import app.shizutalk.search.Hit
import app.shizutalk.search.SearchFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClosestCallsTest {
    private fun call(id: String) = CallRecord(id = id, startedAt = 1, audioFile = "$id.ogg")
    private fun hit(id: String) = Hit(id, FieldKind.TRANSCRIPT, "words", emptyList(), 0)

    @Test
    fun keepsTheOrderOfTheAnswer() {
        val found = closestOf(listOf(hit("b"), hit("a")), listOf(call("a"), call("b")), preparing = false)
        assertEquals(listOf("b", "a"), (found as Closest.Calls).list.map { it.first.id })
    }

    @Test
    fun leavesOutCallsThatAreGone() {
        val found = closestOf(listOf(hit("gone"), hit("a")), listOf(call("a")), preparing = false)
        assertEquals(listOf("a"), (found as Closest.Calls).list.map { it.first.id })
    }

    @Test
    fun waitsWhileNothingIsPreparedYet() {
        assertEquals(Closest.Looking, closestOf(emptyList(), listOf(call("a")), preparing = true))
        assertEquals(Closest.Calls(emptyList()), closestOf(emptyList(), listOf(call("a")), preparing = false))
    }

    @Test
    fun anAnswerFitsOnlyItsOwnSearch() {
        val answer = ClosestAnswer("dog", SearchFilters(), listOf(hit("a")))
        assertTrue(answer.answers("dog", SearchFilters()))
        assertFalse(answer.answers("dogs", SearchFilters()))
        assertFalse(answer.answers("dog", SearchFilters(minMs = 60_000)))
    }
}
