package app.shizutalk.ui

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class TouchingRectsTest {
    @Test fun partsOfAWordSideBySideBecomeOne() {
        assertEquals(listOf(Rect(0f, 0f, 30f, 10f)), touching(listOf(Rect(20f, 0f, 30f, 10f), Rect(0f, 0f, 20f, 10f))))
        assertEquals(emptyList<Rect>(), touching(emptyList()))
    }

    @Test fun partsWithAnotherWordBetweenThemStayApart() {
        val parts = listOf(Rect(0f, 0f, 10f, 10f), Rect(40f, 0f, 60f, 10f))
        assertEquals(parts, touching(parts.reversed()))
    }

    @Test fun rowsStayApart() {
        val rows = listOf(Rect(50f, 0f, 90f, 10f), Rect(0f, 10f, 90f, 20f), Rect(0f, 20f, 15f, 30f))
        assertEquals(rows, touching(rows))
    }
}
