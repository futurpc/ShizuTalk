package app.shizutalk.widget

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WidgetCallsTest {
    private fun call(id: String, startedAt: Long, endedAt: Long = startedAt + 1, error: String? = null, deletedAt: Long? = null) =
        CallRecord(id = id, startedAt = startedAt, endedAt = endedAt, error = error, deletedAt = deletedAt, name = "Name $id", audioFile = "$id.ogg")

    private fun row(call: CallRecord) = WidgetCall(call.id, call.title, Direction.INCOMING, "", canPlay = true)

    @Test
    fun newestCallsComeFirst() {
        val calls = listOf(call("old", 10), call("new", 30), call("middle", 20))
        assertEquals(listOf("new", "middle", "old"), WidgetCalls.recent(calls).map { it.id })
    }

    @Test
    fun callsInTheBinAndCallsStillRecordingAreLeftOut() {
        val calls = listOf(call("kept", 10), call("binned", 20, deletedAt = 25), call("recording", 30, endedAt = 0))
        assertEquals(listOf("kept"), WidgetCalls.recent(calls).map { it.id })
    }

    @Test
    fun aCallThatFailedToRecordIsListed() {
        assertEquals(listOf("failed"), WidgetCalls.recent(listOf(call("failed", 10, endedAt = 0, error = "no audio"))).map { it.id })
    }

    @Test
    fun onlyTheLimitIsListed() {
        val calls = (1L..50L).map { call("c$it", it) }
        assertEquals(WidgetCalls.LIMIT, WidgetCalls.recent(calls).size)
        assertEquals("c50", WidgetCalls.recent(calls).first().id)
    }

    @Test
    fun theAppLockHidesEveryCallAndReadsNone() {
        val content = WidgetCalls.content(listOf(call("a", 10)), locked = true) { error("read while locked") }
        assertEquals(WidgetContent.Locked, content)
    }

    @Test
    fun theAppLockAlsoHidesThatThereAreNoCalls() {
        assertEquals(WidgetContent.Locked, WidgetCalls.content(emptyList(), locked = true, row = ::row))
    }

    @Test
    fun noCallsShowsTheEmptyText() {
        assertEquals(WidgetContent.Empty, WidgetCalls.content(listOf(call("binned", 20, deletedAt = 25)), locked = false, row = ::row))
    }

    @Test
    fun unlockedShowsTheCalls() {
        val content = WidgetCalls.content(listOf(call("a", 10)), locked = false, row = ::row) as WidgetContent.Calls
        assertEquals(listOf("Name a"), content.calls.map { it.title })
    }

    @Test
    fun playIsOfferedOnlyWithAudioOnThePhone() {
        val call = call("a", 10)
        assertTrue(WidgetCalls.canPlay(call) { 100 })
        assertFalse(WidgetCalls.canPlay(call) { 0 })
        assertTrue(WidgetCalls.canPlay(call.copy(audioUri = "content://folder/a.ogg")) { 0 })
        assertFalse(WidgetCalls.canPlay(call.copy(audioUri = "content://folder/a.ogg", audioDeleted = true)) { 100 })
    }

    @Test
    fun theDayChangesAtLocalMidnight() {
        val zone = ZoneId.of("Asia/Jerusalem")
        val evening = Instant.parse("2026-06-10T20:59:00Z").toEpochMilli()
        assertEquals(Instant.parse("2026-06-10T21:00:00Z").toEpochMilli(), WidgetClock.nextDay(evening, zone))
        assertEquals(Instant.parse("2026-06-11T21:00:00Z").toEpochMilli(), WidgetClock.nextDay(evening + 60_000, zone))
    }
}
