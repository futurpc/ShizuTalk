package app.shizutalk.data

import app.shizutalk.shell.CaptureModes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallSidesTest {
    private fun call(
        captureMode: Int = CaptureModes.SPLIT,
        channels: Int = 2,
        fellBackAtMs: Long = -1,
        monoSetting: Boolean? = false,
        imported: Boolean = false,
    ) = CallRecord(
        id = "20261210-100000", startedAt = 1L, endedAt = 60_001L, durationMs = 60_000L, audioFile = "a.ogg",
        captureMode = captureMode, channels = channels, fellBackAtMs = fellBackAtMs, monoSetting = monoSetting, imported = imported,
    )

    @Test
    fun anAddedLineHasSidesWhereTheCallWasSplit() {
        assertTrue(CallSides.splitAt(call(), 30_000))
        assertTrue(CallSides.splitAt(call(fellBackAtMs = 20_000), 19_999))
        assertFalse(CallSides.splitAt(call(fellBackAtMs = 20_000), 20_000))
        assertFalse(CallSides.splitAt(call(CaptureModes.MIXED, 1, monoSetting = true), 0))
        assertFalse(CallSides.splitAt(call(fellBackAtMs = 0), 0))
    }

    @Test
    fun aSplitCallNeedsNoNote() {
        assertNull(CallSides.together(call()))
        assertEquals(-1L, CallSides.splitUntilMs(call()))
    }

    @Test
    fun theMonoSettingIsTheReasonWhenItWasOn() {
        assertEquals(CallSides.Together.MonoSetting, CallSides.together(call(CaptureModes.MIXED, 1, monoSetting = true)))
    }

    @Test
    fun aPhoneWithoutSeparateSidesGivesOneSound() {
        assertEquals(CallSides.Together.OneSound, CallSides.together(call(CaptureModes.MIXED, 1, monoSetting = false)))
    }

    @Test
    fun aCallFromBeforeTheSettingWasKeptHasNoSpecificReason() {
        assertEquals(CallSides.Together.Unknown, CallSides.together(call(CaptureModes.MIXED, 1, monoSetting = null)))
    }

    @Test
    fun anImportedFileHasNoSpecificReason() {
        assertEquals(CallSides.Together.Unknown, CallSides.together(call(CaptureModes.MIXED, 1, monoSetting = null, imported = true)))
        assertEquals(CallSides.Together.Unknown, CallSides.together(call(CaptureModes.MIXED, 2, monoSetting = null, imported = true)))
    }

    @Test
    fun aSwitchMidCallKeepsTheSidesUntilThen() {
        val c = call(CaptureModes.MIXED, 2, fellBackAtMs = 83_000)
        assertEquals(CallSides.Together.From(83_000), CallSides.together(c))
        assertEquals(83_000L, CallSides.splitUntilMs(c))
    }

    @Test
    fun aSwitchAtTheVeryStartHasNoSidesToKeep() {
        val c = call(CaptureModes.MIXED, 2, fellBackAtMs = 0)
        assertEquals(CallSides.Together.AtStart, CallSides.together(c))
        assertEquals(-1L, CallSides.splitUntilMs(c))
    }

    @Test
    fun aMonoRecordingNeverHasSidesToKeep() {
        assertEquals(-1L, CallSides.splitUntilMs(call(CaptureModes.MIXED, 1, fellBackAtMs = 5_000)))
    }

    @Test
    fun findsLinesWithoutAName() {
        val named = Transcript("he", "he", listOf(Segment(0, 1, Speaker.ME, "a"), Segment(1, 2, Speaker.THEM, "b")), 0)
        val partly = named.copy(segments = named.segments + Segment(2, 3, Speaker.UNKNOWN, "c"))
        assertFalse(CallSides.hasUnnamedLines(named))
        assertTrue(CallSides.hasUnnamedLines(partly))
        assertFalse(CallSides.hasUnnamedLines(null))
    }
}
