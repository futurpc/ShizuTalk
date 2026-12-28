package app.shizutalk.wireless

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WirelessRulesTest {
    private fun address(vararg parts: Int) = InetAddress.getByAddress(ByteArray(parts.size) { parts[it].toByte() })

    @Test fun codesAreSixDigitsInAnyScript() {
        assertEquals("123456", AdbPairing.Code.clean("123456"))
        assertEquals("123456", AdbPairing.Code.clean(" 123 456 "))
        assertEquals("123456", AdbPairing.Code.clean("١٢٣٤٥٦"))
        for (bad in listOf(null, "", "12345", "1234567", "abcdef")) assertEquals(null, AdbPairing.Code.clean(bad))
    }

    @Test fun onlyThisPhoneIsConnectedTo() {
        val own = listOf(address(127, 0, 0, 1), address(192, 168, 1, 20))
        assertTrue(AdbPorts.isThisPhone(listOf(address(192, 168, 1, 20)), own))
        assertFalse(AdbPorts.isThisPhone(listOf(address(192, 168, 1, 21)), own))
        assertFalse(AdbPorts.isThisPhone(emptyList(), own))
    }

    @Test fun aNetworkIsRecognizedAgain() {
        val home = HomeNetwork.mark(listOf("192.168.1.1"), "192.168.1.1", "lan")
        assertEquals(home, HomeNetwork.mark(listOf("192.168.1.1", "192.168.1.1"), "192.168.1.1", "lan"))
        assertNotEquals(home, HomeNetwork.mark(listOf("192.168.0.1"), "192.168.0.1", "lan"))
        assertNotEquals(home, HomeNetwork.mark(listOf("192.168.1.1"), "192.168.1.1", null))
        assertFalse(home.contains("192"))
    }

    @Test fun aServiceThatKeepsStoppingIsNotStartedInALoop() {
        assertTrue(QuietStart.mayRepeat(0, 1_000_000))
        assertFalse(QuietStart.mayRepeat(1_000_000, 1_060_000))
        assertTrue(QuietStart.mayRepeat(1_000_000, 1_600_000))
        assertTrue(QuietStart.mayRepeat(2_000_000, 1_000_000))
    }
}
