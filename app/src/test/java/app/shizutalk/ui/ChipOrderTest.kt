package app.shizutalk.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ChipOrderTest {
    private val builtIn = listOf(":incoming", ":outgoing", ":pinned")

    @Test fun withoutAStoredOrderTheDefaultOrderStays() {
        assertEquals(builtIn + listOf("fa", "fb"), ChipOrder.merge(emptyList(), builtIn + listOf("fa", "fb")))
    }

    @Test fun keepsTheStoredOrder() {
        val stored = listOf("fb", ":pinned", ":incoming", "fa", ":outgoing")
        assertEquals(stored, ChipOrder.merge(stored, builtIn + listOf("fa", "fb")))
    }

    @Test fun newCategoriesGoAtTheEnd() {
        val stored = listOf("fb", ":pinned", ":incoming", "fa", ":outgoing")
        assertEquals(stored + "fc", ChipOrder.merge(stored, builtIn + listOf("fa", "fb", "fc")))
    }

    @Test fun deletedCategoriesDropOut() {
        val stored = listOf("fb", ":pinned", ":incoming", "fa", ":outgoing")
        assertEquals(listOf(":pinned", ":incoming", "fa", ":outgoing"), ChipOrder.merge(stored, builtIn + "fa"))
    }

    @Test fun unknownAndRepeatedKeysAreIgnored() {
        val stored = listOf(":later", "fa", "fa", "", ":incoming")
        assertEquals(listOf("fa", ":incoming", ":outgoing", ":pinned"), ChipOrder.merge(stored, builtIn + "fa"))
    }

    @Test fun movesOneStepEarlierOrLater() {
        val order = builtIn + "fa"
        assertEquals(listOf(":incoming", ":outgoing", "fa", ":pinned"), ChipOrder.move(order, "fa", -1))
        assertEquals(listOf(":outgoing", ":incoming", ":pinned", "fa"), ChipOrder.move(order, ":incoming", 1))
    }

    @Test fun movesToAnIndexLikeADrag() {
        val order = builtIn + "fa"
        assertEquals(listOf("fa", ":incoming", ":outgoing", ":pinned"), ChipOrder.moveTo(order, "fa", 0))
        assertEquals(listOf(":outgoing", ":pinned", ":incoming", "fa"), ChipOrder.moveTo(order, ":incoming", 2))
        assertEquals(listOf(":incoming", ":pinned", ":outgoing", "fa"), ChipOrder.moveTo(order, ":pinned", 1))
    }

    @Test fun moveToStaysInsideTheRowAndIgnoresUnknownKeys() {
        val order = builtIn + "fa"
        assertEquals(listOf(":outgoing", ":pinned", "fa", ":incoming"), ChipOrder.moveTo(order, ":incoming", 99))
        assertEquals(listOf("fa", ":incoming", ":outgoing", ":pinned"), ChipOrder.moveTo(order, "fa", -3))
        assertEquals(order, ChipOrder.moveTo(order, ":outgoing", 1))
        assertEquals(order, ChipOrder.moveTo(order, "gone", 0))
    }

    @Test fun cannotMovePastEitherEnd() {
        val order = builtIn + "fa"
        assertEquals(order, ChipOrder.move(order, ":incoming", -1))
        assertEquals(order, ChipOrder.move(order, "fa", 1))
        assertEquals(order, ChipOrder.move(order, "gone", 1))
    }
}
