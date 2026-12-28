package app.shizutalk.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.Locale

class AppLanguageTest {
    private val tags = AppLanguage.languages.map { it.tag }
    private fun at(tag: String) = tags.indexOf(tag)
    private fun locale(tag: String): Locale = Locale.forLanguageTag(tag)

    @Test fun noOverrideIsSystemDefault() {
        assertEquals(-1, AppLanguage.indexOf(null))
        assertEquals(-1, AppLanguage.indexOf(Locale.ROOT))
    }

    @Test fun everyShippedTagFindsItself() {
        tags.forEachIndexed { i, tag -> assertEquals(tag, i, AppLanguage.indexOf(locale(tag))) }
    }

    @Test fun hebrewMatchesUnderBothCodes() {
        assertEquals(at("he"), AppLanguage.indexOf(locale("he")))
        assertEquals(at("he"), AppLanguage.indexOf(locale("iw")))
        assertEquals(at("he"), AppLanguage.indexOf(locale("iw-IL")))
        assertEquals(0, AppLanguage.indexOf(locale("he-IL"), listOf("iw")))
    }

    @Test fun indonesianMatchesUnderBothCodes() {
        assertEquals(at("id"), AppLanguage.indexOf(locale("id")))
        assertEquals(at("id"), AppLanguage.indexOf(locale("in")))
        assertEquals(at("id"), AppLanguage.indexOf(locale("in-ID")))
        assertEquals(0, AppLanguage.indexOf(locale("id-ID"), listOf("in")))
    }

    @Test fun regionAndExtensionsAreIgnored() {
        assertEquals(at("pt"), AppLanguage.indexOf(locale("pt-BR")))
        assertEquals(at("pt"), AppLanguage.indexOf(locale("pt-PT")))
        assertEquals(at("en"), AppLanguage.indexOf(locale("en-GB")))
        assertEquals(at("en"), AppLanguage.indexOf(locale("en-US-u-mu-celsius")))
        assertEquals(at("ar"), AppLanguage.indexOf(locale("ar-EG")))
    }

    @Test fun unshippedLanguageIsNotMatched() {
        assertEquals(-1, AppLanguage.indexOf(locale("zh-CN")))
        assertEquals(-1, AppLanguage.indexOf(locale("ko")))
    }

    @Test fun pickKeepsTheDeviceRegionForTheSameLanguage() {
        assertEquals("en-GB", AppLanguage.tagFor("en", listOf(locale("en-GB"), locale("he-IL"))))
        assertEquals("he-IL", AppLanguage.tagFor("he", listOf(locale("en-US"), locale("iw-IL"))))
        assertEquals("id-ID", AppLanguage.tagFor("id", listOf(locale("in-ID"))))
        assertEquals("pt-BR", AppLanguage.tagFor("pt", listOf(locale("pt-BR"))))
    }

    @Test fun pickWithoutThatLanguageOnTheDeviceUsesThePlainTag() {
        assertEquals("ja", AppLanguage.tagFor("ja", listOf(locale("en-US"))))
        assertEquals("he", AppLanguage.tagFor("he", emptyList()))
    }

    @Test fun deviceLanguageResolvesToTheFirstShippedOne() {
        val have = setOf("en", "he", "de")
        assertEquals("he", AppLanguage.key(AppLanguage.resolve(listOf(locale("zh-CN"), locale("iw-IL")), have)))
        assertEquals(Locale.ENGLISH, AppLanguage.resolve(listOf(locale("zh-CN")), have))
        assertEquals(Locale.ENGLISH, AppLanguage.resolve(emptyList(), have))
    }

    @Test fun pickerListsEveryShippedTranslationOnce() {
        val keys = tags.map { AppLanguage.key(locale(it)) }
        assertEquals(keys.size, keys.toSet().size)
        val folders = File("src/main/res").listFiles().orEmpty()
            .filter { it.name.startsWith("values-") && File(it, "strings.xml").isFile }
            .map { AppLanguage.key(locale(it.name.removePrefix("values-").replace("-r", "-"))) }
        assertEquals((folders + "en").toSet(), keys.toSet())
    }
}
