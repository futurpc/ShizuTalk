package app.shizutalk.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellCommandsTest {
    @Test fun onlyRealPackageNamesReachTheShell() {
        assertTrue("pkg=com.whatsapp " in CallNotice.command("com.whatsapp").orEmpty())
        for (bad in listOf(null, "", "com.a;reboot", "com.a b", "\$(id).x", "single", "com.a'", "com.a\nid")) {
            assertEquals(bad, null, CallNotice.command(bad))
            assertFalse(CallNotice.isPackage(bad))
        }
    }

    @Test fun rightsAreOnlyGivenToThisApp() {
        assertTrue(Regex("appops set --user 0 app\\.shizutalk\\.futurpc(\\.debug)? SYSTEM_ALERT_WINDOW allow").matches(OwnRights.floatingButton(0)))
        assertTrue(Regex("pm grant --user 10 app\\.shizutalk\\.futurpc(\\.debug)? android\\.permission\\.WRITE_SECURE_SETTINGS").matches(OwnRights.secureSettings(10)))
    }

    @Test fun outputAndFailuresAreHandled() {
        assertEquals("a\n", ShellCommands.run("echo a"))
        assertEquals("b\n", ShellCommands.run("read -r x; echo \$x", input = "b\n"))
        assertEquals(null, ShellCommands.run("exit 3"))
        assertEquals(4000, ShellCommands.run("head -c 5000 /dev/zero | tr '\\0' x")?.length)
    }
}
