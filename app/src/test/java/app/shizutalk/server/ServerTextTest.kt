package app.shizutalk.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerTextTest {
    private fun file(i: Int, size: Int = 10) = ServerFile("f$i", "$i.txt", "x".repeat(size), 1)

    @Test
    fun theAddressIsReducedToItsHttpsHost() {
        assertEquals("https://calls.example.com", ServerText.address(" calls.example.com/ "))
        assertEquals("https://calls.example.com", ServerText.address("https://Calls.example.com/import/calls"))
        assertEquals("https://calls.example.com:8443", ServerText.address("https://calls.example.com:8443"))
    }

    @Test
    fun anythingButHttpsIsRefused() {
        for (bad in listOf("", "http://calls.example.com", "localhost", "ftp://calls.example.com", "https://me:secret@calls.example.com", "not an address")) {
            assertNull(bad, ServerText.address(bad))
        }
    }

    @Test
    fun aKeyIsTrimmedAndMustLookLikeOne() {
        val key = "aB3_-".repeat(9)
        assertEquals(key, ServerText.key(" $key\n"))
        assertNull(ServerText.key("short"))
        assertNull(ServerText.key("$key $key"))
    }

    @Test
    fun manyCallsAreSentInSmallParts() {
        val parts = ServerText.batches((1..95).map { file(it) })
        assertEquals(listOf(40, 40, 15), parts.map { it.size })
        assertEquals((1..95).map { "f$it" }, parts.flatten().map { it.id })
    }

    @Test
    fun aLongCallGoesAloneAndNothingIsLost() {
        assertEquals(listOf(1, 1, 1), ServerText.batches(listOf(file(1), file(2, ServerText.MOST_TEXT), file(3))).map { it.size })
        assertTrue(ServerText.batches(emptyList()).isEmpty())
    }

    @Test
    fun onlyTemporaryProblemsAreTriedAgain() {
        assertTrue(ServerText.retry(503) && ServerText.retry(429))
        assertFalse(ServerText.retry(401) || ServerText.retry(400) || ServerText.retry(302))
    }
}
