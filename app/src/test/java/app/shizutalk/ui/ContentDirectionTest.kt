package app.shizutalk.ui

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentDirectionTest {
    private fun of(text: String) = directionOf(sequenceOf(text))

    @Test
    fun hebrewIsRightToLeft() {
        assertEquals(LayoutDirection.Rtl, of("אבי מהשליחויות"))
        assertEquals(LayoutDirection.Rtl, of("חבילה ביום שני ב-10"))
    }

    @Test
    fun englishIsLeftToRight() {
        assertEquals(LayoutDirection.Ltr, of("Yael confirmed the appointment"))
    }

    @Test
    fun mostlyHebrewWithAnEnglishWordIsRightToLeft() {
        assertEquals(LayoutDirection.Rtl, of("פגישה עם Dana מחר בבוקר"))
    }

    @Test
    fun numbersAndSymbolsKeepTheLayoutDirection() {
        assertNull(of("+972531234567"))
        assertNull(of(""))
        assertNull(of("12:30 - 13:00"))
    }

    @Test
    fun isRtlContentMatches() {
        assertTrue(isRtlContent(sequenceOf("שלום")))
        assertFalse(isRtlContent(sequenceOf("hello")))
        assertFalse(isRtlContent(sequenceOf("0501234567")))
    }
}
