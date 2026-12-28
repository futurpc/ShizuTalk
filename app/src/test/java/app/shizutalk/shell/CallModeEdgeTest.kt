package app.shizutalk.shell

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallModeEdgeTest {
    @Test
    fun onlyChangesAreReported() {
        val edge = CallModeEdge()
        assertNull(edge.next(AudioManager.MODE_NORMAL))
        assertNull(edge.next(AudioManager.MODE_RINGTONE))
        assertEquals(true, edge.next(AudioManager.MODE_IN_COMMUNICATION))
        assertNull(edge.next(AudioManager.MODE_IN_COMMUNICATION))
        assertEquals(false, edge.next(AudioManager.MODE_IN_CALL))
        assertEquals(true, edge.next(AudioManager.MODE_IN_COMMUNICATION))
        assertEquals(false, edge.next(AudioManager.MODE_NORMAL))
    }

    @Test
    fun aChangeThatWasNotDeliveredIsReportedAgain() {
        val edge = CallModeEdge()
        assertEquals(true, edge.next(AudioManager.MODE_IN_COMMUNICATION))
        edge.undo()
        assertEquals(true, edge.next(AudioManager.MODE_IN_COMMUNICATION))
        assertEquals(false, edge.next(AudioManager.MODE_NORMAL))
        edge.undo()
        assertEquals(false, edge.next(AudioManager.MODE_NORMAL))
    }

    @Test
    fun theAppIsToldThroughItsOwnReceiver() {
        val command = CallModeWatch.command(10, true)
        assertTrue(command.contains("--user 10 "))
        assertTrue(command.endsWith("--ez on true"))
        assertTrue(command.contains("/app.shizutalk.calls.AppCallReceiver "))
    }
}
