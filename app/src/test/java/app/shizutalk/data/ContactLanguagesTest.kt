package app.shizutalk.data

import app.shizutalk.drive.MemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactLanguagesTest {
    private val store = MemoryPrefs()
    private val contacts = ContactLanguages(store) { a, b -> a.takeLast(7) == b.takeLast(7) }

    @Test
    fun aContactKeepsItsLanguageHoweverTheNumberIsWritten() {
        contacts.set("+15550100", "Dana", "ru")
        assertEquals("ru", contacts.of("5550100"))
        assertNull(contacts.of("+15550199"))
    }

    @Test
    fun callsWithoutANumberHaveNoContactLanguage() {
        contacts.set("+15550100", null, "ru")
        assertNull(contacts.of(null))
        assertNull(contacts.of(" "))
    }

    @Test
    fun aNewChoiceReplacesTheOldOne() {
        contacts.set("+15550100", "Dana", "ru")
        contacts.set("5550100", "Dana", "he")
        assertEquals(listOf(ContactLanguage("5550100", "Dana", "he")), contacts.entries)
    }

    @Test
    fun removingAContactGoesBackToTheMainLanguage() {
        contacts.set("+15550100", "Dana", "ru")
        contacts.set("+15550101", null, "he")
        contacts.remove("+15550100")
        assertNull(contacts.of("+15550100"))
        assertEquals("he", contacts.of("+15550101"))
    }

    @Test
    fun choicesAreReadBackAfterARestartAndDamagedOnesAreIgnored() {
        contacts.set("+15550100", "Dana", "ru")
        assertEquals("ru", ContactLanguages(store) { a, b -> a == b }.of("+15550100"))
        store.values["contacts"] = "not json"
        assertTrue(contacts.entries.isEmpty())
    }
}
