package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaidWordsTest {
    private fun said(text: String, word: String) = SaidWords(text).has(word)

    @Test
    fun wholeWordsAndTheirPluralsMatch() {
        assertTrue(said("I sent you the Invoice.", "invoice"))
        assertTrue(said("two invoices came", "invoice"))
        assertFalse(said("we went to the party", "art"))
        assertFalse(said("take care", "car"))
        assertFalse(said("a cardiologist", "card"))
        assertFalse(said("order 88315", "8831"))
    }

    @Test
    fun hebrewPrefixesAreIgnored() {
        assertTrue(said("הלכתי לרופא היום", "רופא"))
        assertTrue(said("ושהרופאים אמרו", "רופא"))
        assertTrue(said("שלחתי את החשבונית", "חשבונית"))
        assertFalse(said("יש לי כלב", "לב"))
        assertFalse(said("יש לי כאב לב", "כלב"))
    }

    @Test
    fun aPhraseHasToBeSaidInOrder() {
        assertTrue(said("your credit card\nis here", "credit card"))
        assertFalse(said("a card on credit", "credit card"))
        assertFalse(said("", "credit card"))
        assertFalse(said("hello", " , "))
    }

    @Test
    fun languagesWithoutSpacesMatchInsideTheText() {
        assertTrue(said("明日の会議は三時からです", "会議"))
        assertFalse(said("明日は休みです", "会議"))
    }

    @Test
    fun wordsAreSplitByCommas() {
        assertEquals(listOf("invoice", "credit card", "רופא"), SaidWords.parse("invoice, credit card,, רופא , Invoice"))
        assertEquals(listOf("会議", "請求書"), SaidWords.parse("会議、請求書"))
        assertEquals(emptyList<String>(), SaidWords.parse(" , . "))
    }

    @Test
    fun hindiWordsKeepTheirVowelSigns() {
        assertTrue(said("मुझे बिल भेज दो", "बिल"))
        assertFalse(said("मुझे बोल दो", "बिल"))
        assertFalse(said("की बात", "का"))
    }

    @Test
    fun theArabicArticleIsIgnored() {
        assertTrue(said("أرسلت لك الفاتورة أمس", "فاتورة"))
        assertTrue(said("تحدثنا عن فاتورة", "فاتورة"))
        assertTrue(said("وبالفاتورة", "فاتورة"))
        assertFalse(said("السلام عليكم", "فاتورة"))
    }

    @Test
    fun accentsAndQuotesDoNotMatter() {
        assertTrue(said("la reunión de mañana", "reunion"))
        assertTrue(said("הדו״ח מוכן", "דוח"))
        assertTrue(said("don't worry", "dont"))
    }

    @Test
    fun wordsThatOnlyLookAlikeDoNotMatch() {
        assertFalse(said("אני מדבר איתך, תן לי מספר", "ספר"))
        assertFalse(said("אני מדבר איתך", "דבר"))
        assertTrue(said("קראתי את הספר", "ספר"))
        assertTrue(said("הגעתי מהבנק", "הבנק"))
        assertTrue(said("יצאתי מהמשרד", "משרד"))
        for ((text, word) in listOf("cardio" to "card", "planet" to "plan", "market" to "mark", "pillow" to "pill", "johnny" to "john")) assertFalse(text, said(text, word))
        assertTrue(said("die Rechnungen", "rechnung"))
        assertFalse(said("がんじがらめ", "かんじ"))
        assertTrue(said("ＡＢＣ会議です", "abc会議"))
    }
}
