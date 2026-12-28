package app.shizutalk.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class ChipSwapTest {
    private val places = mapOf(
        "a" to Rect(0f, 0f, 100f, 32f),
        "b" to Rect(108f, 0f, 308f, 32f),
        "c" to Rect(0f, 40f, 60f, 72f),
    )

    @Test fun nothingUnderTheChipMovesNothing() {
        assertEquals(ChipSwap.Step(null, null), ChipSwap.next(places, "a", Offset(104f, 16f), null))
    }

    @Test fun itsOwnPlaceDoesNotCount() {
        assertEquals(ChipSwap.Step(null, null), ChipSwap.next(places, "a", Offset(50f, 16f), null))
    }

    @Test fun swapsWithAChipInTheSameRow() {
        assertEquals(ChipSwap.Step("b", "b"), ChipSwap.next(places, "a", Offset(120f, 16f), null))
    }

    @Test fun swapsWithAChipInAnotherRow() {
        assertEquals(ChipSwap.Step("c", "c"), ChipSwap.next(places, "b", Offset(30f, 50f), null))
    }

    @Test fun aWideChipIsNotSwappedBackWhileStillUnderTheFinger() {
        assertEquals(ChipSwap.Step(null, "b"), ChipSwap.next(places, "a", Offset(140f, 16f), "b"))
    }

    @Test fun leavingAChipAllowsSwappingWithItAgain() {
        val left = ChipSwap.next(places, "a", Offset(104f, 16f), "b")
        assertEquals("b", ChipSwap.next(places, "a", Offset(120f, 16f), left.passed).target)
    }
}
