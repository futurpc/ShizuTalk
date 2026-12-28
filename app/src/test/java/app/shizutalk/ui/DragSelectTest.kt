package app.shizutalk.ui

import app.shizutalk.data.CallRecord
import org.junit.Assert.assertEquals
import org.junit.Test

class DragSelectTest {
    private val order = listOf("a", "b", "c", "d", "e")

    private fun call(id: String, pinned: Boolean = false, recording: Boolean = false) =
        CallRecord(id = id, startedAt = 1L, endedAt = if (recording) 0L else 2L, audioFile = "$id.ogg", pinned = pinned)

    @Test fun spanRunsBetweenTheTwoRowsEitherWay() {
        assertEquals(listOf("b", "c", "d"), DragSelect.span(order, "b", "d"))
        assertEquals(listOf("b", "c", "d"), DragSelect.span(order, "d", "b"))
        assertEquals(listOf("c"), DragSelect.span(order, "c", "c"))
    }

    @Test fun spanIsEmptyWhenARowIsGone() {
        assertEquals(emptyList<String>(), DragSelect.span(order, "a", "x"))
        assertEquals(emptyList<String>(), DragSelect.span(order, "x", "a"))
    }

    @Test fun draggingDownAddsEveryRowPassed() {
        assertEquals(listOf("b"), DragSelect.select(emptyList(), order, "b", "b", adding = true))
        assertEquals(listOf("b", "c", "d"), DragSelect.select(emptyList(), order, "b", "d", adding = true))
    }

    @Test fun draggingUpAddsTheRowsAbove() {
        assertEquals(listOf("b", "c", "d"), DragSelect.select(emptyList(), order, "d", "b", adding = true))
    }

    @Test fun draggingBackDropsOnlyWhatThisDragAdded() {
        val base = listOf("e", "c")
        assertEquals(listOf("e", "c", "a", "b", "d"), DragSelect.select(base, order, "a", "d", adding = true))
        assertEquals(listOf("e", "c", "a", "b"), DragSelect.select(base, order, "a", "c", adding = true))
        assertEquals(listOf("e", "c", "a"), DragSelect.select(base, order, "a", "a", adding = true))
    }

    @Test fun startingOnASelectedRowUnselectsTheRowsPassed() {
        val base = listOf("a", "b", "c", "e")
        assertEquals(listOf("a", "c", "e"), DragSelect.select(base, order, "b", "b", adding = false))
        assertEquals(listOf("a", "e"), DragSelect.select(base, order, "b", "d", adding = false))
        assertEquals(listOf("c", "e"), DragSelect.select(base, order, "b", "a", adding = false))
    }

    @Test fun orderPutsPinnedFirstAndSkipsCallsStillRecording() {
        val calls = listOf(call("a"), call("b", pinned = true), call("live", recording = true), call("c"), call("d", pinned = true))
        assertEquals(listOf("b", "d", "a", "c"), DragSelect.order(calls, null))
    }

    @Test fun orderKeepsListOrderUnderThePinnedFilter() {
        val calls = listOf(call("b", pinned = true), call("d", pinned = true))
        assertEquals(listOf("b", "d"), DragSelect.order(calls, BuiltInFilter.PINNED.key))
    }

    @Test fun edgeSpeedIsZeroAwayFromTheEdges() {
        assertEquals(0f, DragSelect.edgeSpeed(500f, 300f, 0f, 1000f, 100f), 0f)
        assertEquals(0f, DragSelect.edgeSpeed(100f, 300f, 0f, 1000f, 100f), 0f)
        assertEquals(0f, DragSelect.edgeSpeed(900f, 300f, 0f, 1000f, 100f), 0f)
    }

    @Test fun edgeSpeedGrowsTowardTheEdgeAndCaps() {
        assertEquals(-0.5f, DragSelect.edgeSpeed(50f, 500f, 0f, 1000f, 100f), 0.001f)
        assertEquals(-1f, DragSelect.edgeSpeed(0f, 500f, 0f, 1000f, 100f), 0.001f)
        assertEquals(-1f, DragSelect.edgeSpeed(-300f, 500f, 0f, 1000f, 100f), 0.001f)
        assertEquals(0.5f, DragSelect.edgeSpeed(950f, 500f, 0f, 1000f, 100f), 0.001f)
        assertEquals(1f, DragSelect.edgeSpeed(1400f, 500f, 0f, 1000f, 100f), 0.001f)
    }

    @Test fun edgeSpeedOnlyScrollsTheWayTheFingerMoved() {
        assertEquals(0f, DragSelect.edgeSpeed(60f, 40f, 0f, 1000f, 100f), 0f)
        assertEquals(-0.6f, DragSelect.edgeSpeed(40f, 60f, 0f, 1000f, 100f), 0.001f)
        assertEquals(0f, DragSelect.edgeSpeed(940f, 960f, 0f, 1000f, 100f), 0f)
        assertEquals(0.6f, DragSelect.edgeSpeed(960f, 940f, 0f, 1000f, 100f), 0.001f)
    }

    @Test fun edgeSpeedRespectsThePaddedTop() {
        assertEquals(-0.5f, DragSelect.edgeSpeed(250f, 500f, 200f, 1000f, 100f), 0.001f)
        assertEquals(0f, DragSelect.edgeSpeed(0f, 500f, 0f, 1000f, 0f), 0f)
    }
}
