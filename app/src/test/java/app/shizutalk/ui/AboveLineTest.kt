package app.shizutalk.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class AboveLineTest {
    private val window = IntSize(1000, 2000)
    private val menu = IntSize(800, 200)

    private fun place(line: IntRect) = AboveLine(gap = 10, top = 100).calculatePosition(line, window, LayoutDirection.Ltr, menu)

    @Test fun sitsAboveTheLine() = assertEquals(IntOffset(100, 790), place(IntRect(200, 1000, 800, 1100)))

    @Test fun staysInsideTheScreen() {
        assertEquals(0, place(IntRect(0, 1000, 300, 1100)).x)
        assertEquals(200, place(IntRect(700, 1000, 1000, 1100)).x)
    }

    @Test fun goesBelowWhenThereIsNoRoomAbove() = assertEquals(IntOffset(100, 410), place(IntRect(200, 150, 800, 400)))

    @Test fun staysOnScreenForALineTallerThanTheScreen() = assertEquals(IntOffset(100, 100), place(IntRect(200, -500, 800, 2500)))

    @Test fun staysBelowTheTopBarForALineMostlyUnderIt() = assertEquals(IntOffset(100, 100), place(IntRect(200, -100, 800, 60)))
}
