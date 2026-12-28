package app.shizutalk.wireless

import app.shizutalk.wireless.Handover.Offer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoverTest {
    @Test fun tokensAreLongRandomAndPlainHex() {
        val token = Handover.newToken()
        assertEquals(48, token.length)
        assertTrue(Handover.isToken(token))
        assertNotEquals(token, Handover.newToken())
        for (bad in listOf(null, "", "abc", token.dropLast(1) + "'", token + "0", token.uppercase().replace('0', 'G'))) assertFalse(Handover.isToken(bad))
    }

    @Test fun onlyAnIssuedTokenIsKnown() {
        val token = Handover.newToken()
        assertTrue(Handover.known(listOf(Handover.newToken(), token), token))
        assertFalse(Handover.known(listOf(token), Handover.newToken()))
        assertFalse(Handover.known(emptyList(), token))
        assertFalse(Handover.known(listOf(""), ""))
        assertFalse(Handover.known(listOf(token), null))
    }

    @Test fun onlyTheLastTwoTokensAreKept() {
        assertEquals(listOf("c", "b"), Handover.remember(listOf("b", "a"), "c"))
        assertEquals(listOf("a"), Handover.remember(emptyList(), "a"))
    }

    @Test fun aServiceThatRecordsIsNeverReplaced() {
        assertFalse(Handover.takes(Offer(1, recording = true), Offer(2, recording = false), installed = 2))
        assertFalse(Handover.takes(Offer(1, recording = true), Offer(2, recording = true), installed = 2))
        assertTrue(Handover.takes(Offer(2, recording = false), Offer(1, recording = true), installed = 2))
    }

    @Test fun theServiceOfTheInstalledVersionReplacesAnOlderOne() {
        assertTrue(Handover.takes(null, Offer(1, false), installed = 2))
        assertTrue(Handover.takes(Offer(1, false), Offer(2, false), installed = 2))
        assertFalse(Handover.takes(Offer(2, false), Offer(1, false), installed = 2))
        assertFalse(Handover.takes(Offer(2, false), Offer(2, false), installed = 2))
    }

    @Test fun theCommandCarriesNoTokenAndQuotesThePath() {
        val command = Handover.command(10123, "/data/app/it's/base.apk", "a.b.Main")
        assertEquals(
            "read -r token; SHIZUTALK_TOKEN=\"\$token\" SHIZUTALK_UID=10123 CLASSPATH='/data/app/it'\\''s/base.apk' " +
                "setsid sh -c 'app_process /system/bin --nice-name=shizutalk_access a.b.Main </dev/null >/dev/null 2>&1 & echo started'; echo done",
            command,
        )
    }
}
