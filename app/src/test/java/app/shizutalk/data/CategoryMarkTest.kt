package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategoryMarkTest {
    @Test
    fun everyMarkComesBackTheSame() {
        for (mark in listOf(CategoryMark(), CategoryMark("work"), CategoryMark("work", "red"), CategoryMark(emoji = "\uD83D\uDC36"))) {
            assertEquals(mark, CategoryMark.of(mark.text))
        }
    }

    @Test
    fun nothingChosenIsNotSaved() {
        assertNull(CategoryMark().text)
        assertNull(CategoryMark(color = "red").text)
        assertEquals(CategoryMark(), CategoryMark.of("  "))
    }
}
