package app.shizutalk.calls

import app.shizutalk.calls.CallerName.Notice
import org.junit.Assert.assertEquals
import org.junit.Test

class CallerNameTest {
    private val nobody: (String) -> Boolean = { false }

    @Test fun readsTheCallNotification() {
        val dump = """
            NotificationRecord(
                            android.title=String (Dana Levi)
                            android.text=String (Ongoing voice call)
                            android.template=String (android.app.Notification${'$'}CallStyle)
                            android.callType=Integer (2)
            NotificationRecord(
                            android.title=SpannableString (WhatsApp)
        """.trimIndent()
        val notices = CallerName.parse(dump)
        assertEquals(listOf(Notice("Dana Levi", "Ongoing voice call", 2), Notice("WhatsApp", null)), notices)
        assertEquals("Dana Levi", CallerName.pick(notices, "WhatsApp", nobody))
    }

    @Test fun contactsWinOverStatusTexts() {
        val notice = Notice("Ongoing call", "Mom")
        assertEquals("Mom", CallerName.pick(listOf(notice), "Meet") { it == "Mom" })
        assertEquals(null, CallerName.pick(listOf(notice), "Meet", nobody))
        assertEquals("Call Center", CallerName.pick(listOf(Notice("Call Center", null)), "Meet") { it == "Call Center" })
    }

    @Test fun theOngoingCallComesBeforeAnIncomingOne() {
        val notices = listOf(Notice("Noa", "Incoming voice call", 1), Notice("Dana", "Ongoing voice call", 2))
        assertEquals("Dana", CallerName.pick(notices, "WhatsApp", nobody))
        assertEquals("Dana", CallerName.pick(notices, "WhatsApp") { true })
    }

    @Test fun statusTitlesAreNotNames() {
        for (title in listOf("WhatsApp", "whatsapp", "Incoming voice call", "Calling…", "שיחה נכנסת", "Входящий звонок", "Eingehender Anruf", "Chiamata in corso", "语音通话", "WhatsApp araması", null)) {
            assertEquals(title, null, CallerName.pick(listOf(Notice(title, null, 1)), "WhatsApp", nobody))
        }
        for (title in listOf("Callum", "Звонарёв Иван", "+972 50-555-0101", "דנה כהן", "Dana, Noa")) {
            assertEquals(title, CallerName.pick(listOf(Notice(title, null)), "WhatsApp", nobody))
        }
    }

    @Test fun directionMarksAndLongTextsAreDropped() {
        assertEquals("דנה", CallerName.parse("NotificationRecord(\n android.title=String (\u200Fדנה\u200E)").single().title)
        assertEquals(null, CallerName.parse("NotificationRecord(\n android.title=String (${"a".repeat(81)})").single().title)
        assertEquals(emptyList<Notice>(), CallerName.parse("android.title=String (Dana)"))
    }
}
