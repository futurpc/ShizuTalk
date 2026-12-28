package app.shizutalk.search

import app.shizutalk.data.CallRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallSearchAppTest {
    private fun doc(call: CallRecord) = CallDoc.of(call, null, null)

    @Test
    fun theAppNameIsSearchable() {
        val call = CallRecord(id = "a", startedAt = 0, audioFile = "a.ogg", name = "Dana", number = "+15550100", appPackage = "com.whatsapp")
        val hits = CallSearch.search(listOf(doc(call)), "whatsapp")
        assertEquals(1, hits.size)
        assertEquals(FieldKind.APP, hits.single().kind)
        assertEquals("WhatsApp", hits.single().text)
        assertTrue(CallSearch.search(listOf(doc(call.copy(appPackage = null))), "whatsapp").isEmpty())
    }

    @Test
    fun theAppNameCombinesWithOtherWords() {
        val call = CallRecord(id = "a", startedAt = 0, audioFile = "a.ogg", name = "Dana", appPackage = "com.google.android.apps.tachyon")
        assertEquals(1, CallSearch.search(listOf(doc(call)), "dana meet").size)
    }
}
