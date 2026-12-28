package app.shizutalk.work

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceLoadTest {
    @Test fun aFinishedConversionDoesNotEndAnotherCallsRecording() {
        val load = ServiceLoad()
        load.workBegins()
        load.startBegins()
        load.startEnds()
        val active = "call-b"
        load.workEnds()
        assertTrue(load.recording(active))
        assertFalse(load.idle(active))
    }

    @Test fun aStartingCallKeepsTheServiceBeforeItsIdIsSaved() {
        val load = ServiceLoad()
        load.startBegins()
        assertTrue(load.recording(null))
        assertFalse(load.idle(null))
        load.startEnds()
        assertTrue(load.idle(null))
    }

    @Test fun pendingWorkKeepsTheServiceAfterRecordingEnds() {
        val load = ServiceLoad()
        load.workBegins()
        assertFalse(load.recording(null))
        assertFalse(load.idle(null))
        load.workEnds()
        assertTrue(load.idle(null))
    }

    @Test fun countsNeverGoNegative() {
        val load = ServiceLoad()
        load.workEnds()
        load.startEnds()
        load.workBegins()
        assertFalse(load.idle(null))
    }
}
