package app.shizutalk.transcription

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HotwordsTest {
    private val letters = Hotwords.letters(File("src/main/assets/speech/he-zipformer.bpe.vocab"))
    private fun words(name: String) = Hotwords.words(name, letters, Character.UnicodeScript.HEBREW)

    @Test
    fun hebrewNameWordsBecomeHotwords() {
        assertEquals("יוסי/כהן", words("יוסי כהן"))
        assertEquals("דני/עבודה", words("דני (עבודה)"))
        assertEquals("מיכל", words("  מיכל  מיכל "))
    }

    @Test
    fun wordsTheModelCannotSpellAreSkipped() {
        assertEquals("", words("Yossi Cohen"))
        assertEquals("כהן", words("ג׳ורג׳ כהן"))
        assertEquals("", words("א"))
        assertEquals("", words("יוֹסִי"))
        assertEquals("", words("📞 0501234567"))
        assertEquals("דני", words("Danny דני"))
    }

    @Test
    fun atMostFourWords() {
        assertEquals("אבי/בני/גדי/דני", words("אבי בני גדי דני חיים"))
    }

    @Test
    fun vocabCoversTheHebrewAlphabet() {
        for (c in 'א'..'ת') assertTrue("missing $c", c.code in letters)
    }
}
