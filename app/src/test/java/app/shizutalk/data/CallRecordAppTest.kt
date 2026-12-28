package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRecordAppTest {
    private val json = CallStore.json

    private val stored17 = """
        {"id":"20261208-091500","startedAt":1796721300000,"endedAt":1796721600000,"durationMs":300000,
        "direction":"INCOMING","audioFile":"20261208-091500.ogg","codec":"opus","captureMode":1,"channels":2,
        "transcript":"DONE","summary":"Talked.","summaryState":"DONE","summaryAt":1796721700000,
        "drive":{"audioId":"a1","audioBytes":1234,"metaId":"m1","metaMd5":"md5"}}
    """.trimIndent()

    private fun <T> titled(block: () -> T): T {
        val unknown = CallRecord.unknownTitle
        val app = CallRecord.appCallTitle
        val names = CallRecord.appNames
        CallRecord.unknownTitle = "Unknown number"
        CallRecord.appCallTitle = "%1\$s call"
        return try {
            block()
        } finally {
            CallRecord.unknownTitle = unknown
            CallRecord.appCallTitle = app
            CallRecord.appNames = names
        }
    }

    @Test
    fun aCallSavedBeforeTheAppTagReadsWithoutOne() {
        val call = json.decodeFromString(CallRecord.serializer(), stored17)
        assertNull(call.appPackage)
        assertNull(call.appName)
        assertFalse(call.titledByApp)
        assertEquals("a1", call.drive?.audioId)
        assertFalse(json.encodeToString(CallRecord.serializer(), call).contains("appPackage"))
        titled { assertEquals("Unknown number", call.title) }
    }

    @Test
    fun theAppTagRoundTrips() {
        val call = json.decodeFromString(CallRecord.serializer(), stored17).copy(appPackage = "com.whatsapp")
        val text = json.encodeToString(CallRecord.serializer(), call)
        assertTrue(text.contains("\"appPackage\":\"com.whatsapp\""))
        assertEquals(call, json.decodeFromString(CallRecord.serializer(), text))
    }

    @Test
    fun aCallWithNoNumberOrContactIsTitledByItsApp() = titled {
        val call = CallRecord(id = "x", startedAt = 0, audioFile = "x.ogg", appPackage = "com.whatsapp")
        assertEquals("WhatsApp", call.appName)
        assertEquals("WhatsApp call", call.title)
        assertTrue(call.titledByApp)
        CallRecord.appNames = { if (it == "com.whatsapp") "WhatsApp Messenger" else it }
        assertEquals("WhatsApp Messenger call", call.title)
    }

    @Test
    fun aNameOrNumberStillWinsTheTitle() = titled {
        val named = CallRecord(id = "x", startedAt = 0, audioFile = "x.ogg", name = "Dana", number = "+15550100", appPackage = "com.whatsapp")
        assertEquals("Dana", named.title)
        assertFalse(named.titledByApp)
        val numbered = named.copy(name = null)
        assertEquals("+15550100", numbered.title)
        assertFalse(numbered.titledByApp)
        assertEquals("Courier", named.copy(customName = "Courier").title)
    }

    @Test
    fun withoutAnAppTheUnknownTitleStays() = titled {
        val call = CallRecord(id = "x", startedAt = 0, audioFile = "x.ogg", appPackage = " ")
        assertNull(call.appName)
        assertEquals("Unknown number", call.title)
        assertFalse(call.titledByApp)
    }
}
