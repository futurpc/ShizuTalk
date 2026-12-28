package app.shizutalk.calls

import app.shizutalk.calls.CallStateMachine.Action
import app.shizutalk.data.Direction
import org.junit.Assert.assertEquals
import org.junit.Test

class CallStateMachineTest {
    private fun run(vararg states: String): List<Action> {
        var last = "IDLE"
        return states.map { s ->
            val a = CallStateMachine.next(last, s)
            last = CallStateMachine.remember(last, s)
            a
        }
    }

    @Test fun answeredIncomingCallStartsAndStops() {
        assertEquals(
            listOf(Action.None, Action.Start(Direction.INCOMING), Action.Stop),
            run("RINGING", "OFFHOOK", "IDLE"),
        )
    }

    @Test fun outgoingCallStartsAndStops() {
        assertEquals(listOf(Action.Start(Direction.OUTGOING), Action.Stop), run("OFFHOOK", "IDLE"))
    }

    @Test fun missedCallRecordsNothing() {
        assertEquals(listOf(Action.None, Action.None), run("RINGING", "IDLE"))
    }

    @Test fun repeatedBroadcastsAreIgnored() {
        assertEquals(
            listOf(Action.None, Action.None, Action.Start(Direction.INCOMING), Action.None, Action.Stop, Action.None),
            run("RINGING", "RINGING", "OFFHOOK", "OFFHOOK", "IDLE", "IDLE"),
        )
    }

    @Test fun callWaitingDoesNotRestartTheRecording() {
        assertEquals(
            listOf(Action.Start(Direction.OUTGOING), Action.None, Action.None, Action.Stop),
            run("OFFHOOK", "RINGING", "OFFHOOK", "IDLE"),
        )
    }
}

class CallLogMatchTest {
    private val start = 1_000_000_000L

    @Test fun matchesTheCallThatWasRinging() {
        org.junit.Assert.assertTrue(CallLogLookup.matches(start - 20_000, 80, start))
    }

    @Test fun ignoresAnEarlierCallThatHadEnded() {
        org.junit.Assert.assertFalse(CallLogLookup.matches(start - 120_000, 30, start))
    }
}
