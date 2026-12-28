package app.shizutalk.access

import app.shizutalk.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AccessTextTest {
    @Test fun theBuiltInWayNeverTalksAboutShizuku() {
        val shizuku = AccessStatus.entries.filter { it != AccessStatus.NOT_PAIRED }.flatMap {
            listOf(AccessText.note(AccessWay.SHIZUKU, it), AccessText.status(AccessWay.SHIZUKU, it), AccessText.summary(AccessWay.SHIZUKU, it))
        }.toSet()
        for (status in listOf(AccessStatus.NOT_PAIRED, AccessStatus.NOT_RUNNING, AccessStatus.READY)) {
            for (text in listOf(AccessText.note(AccessWay.BUILT_IN, status), AccessText.status(AccessWay.BUILT_IN, status), AccessText.summary(AccessWay.BUILT_IN, status))) {
                assertEquals(false, text in shizuku)
            }
        }
        assertNotEquals(AccessText.noAudio(AccessWay.SHIZUKU), AccessText.noAudio(AccessWay.BUILT_IN))
        assertNotEquals(AccessText.denied(AccessWay.SHIZUKU), AccessText.denied(AccessWay.BUILT_IN))
    }

    @Test fun aRunningServiceThatFailsIsItsOwnProblem() {
        assertEquals(R.string.capture_error_shizuku, AccessText.problem(AccessWay.SHIZUKU, AccessStatus.READY))
        assertEquals(R.string.capture_error_built_in, AccessText.problem(AccessWay.BUILT_IN, null))
        assertEquals(R.string.shizuku_note_not_running, AccessText.problem(AccessWay.SHIZUKU, AccessStatus.NOT_RUNNING))
    }
}
