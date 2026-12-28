package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpressiveTest {
    @Test fun segmentsFollowPositionInGroup() {
        assertEquals(Segment.SINGLE, segmentOf(0, 1))
        assertEquals(listOf(Segment.FIRST, Segment.LAST), (0 until 2).map { segmentOf(it, 2) })
        assertEquals(listOf(Segment.FIRST, Segment.MIDDLE, Segment.MIDDLE, Segment.LAST), (0 until 4).map { segmentOf(it, 4) })
    }

    @Test fun callsGroupByConsecutiveDay() {
        val calls = listOf("a" to "Today", "b" to "Today", "c" to "Yesterday", "d" to "Today").map { (id, day) ->
            CallRecord(id = id, startedAt = 0, audioFile = "$id.ogg", name = day)
        }
        val groups = CallsView.byDay(calls) { it.name.orEmpty() }
        assertEquals(listOf("Today", "Yesterday", "Today"), groups.map { it.first })
        assertEquals(listOf(listOf("a", "b"), listOf("c"), listOf("d")), groups.map { g -> g.second.map { it.id } })
    }

    @Test fun noCallsMeansNoGroups() {
        assertEquals(0, CallsView.byDay(emptyList()) { "x" }.size)
    }
}
