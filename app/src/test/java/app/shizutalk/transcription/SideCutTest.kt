package app.shizutalk.transcription

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SideCutTest {
    @Test
    fun turnsMillisecondsIntoTenMillisecondFrames() {
        assertEquals(830, SideCut.frames(8_300))
        assertEquals(0, SideCut.frames(5))
    }

    @Test
    fun eachSideKeepsItsLeakMaskBeforeTheSwitchAndIsMutedAfterIt() {
        val leaked = booleanArrayOf(false, true, false)
        assertArrayEquals(booleanArrayOf(false, true, false, true, true), SideCut.mutedFrom(leaked, 3, 5))
    }

    @Test
    fun theSharedSoundIsMutedBeforeTheSwitch() {
        assertArrayEquals(booleanArrayOf(true, true, false, false), SideCut.mutedBefore(2, 4))
    }

    @Test
    fun aSwitchAfterTheEndMutesNothingExtra() {
        assertArrayEquals(booleanArrayOf(false, false), SideCut.mutedFrom(booleanArrayOf(false, false), 10, 2))
        assertArrayEquals(booleanArrayOf(true, true), SideCut.mutedBefore(10, 2))
    }
}
