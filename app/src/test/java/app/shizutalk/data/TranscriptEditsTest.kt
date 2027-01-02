package app.shizutalk.data

import app.shizutalk.summary.SummaryPrompt
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptEditsTest {
    private val t = Transcript(
        "pack", "en",
        listOf(
            Segment(0, 2000, Speaker.THEM, "Can you come on Tuesday?"),
            Segment(2500, 4000, Speaker.ME, "Yes, at ten."),
            Segment(4500, 6000, Speaker.THEM, "Great, see you."),
        ),
        createdAt = 1,
    )

    @Test fun replaceKeepsTimesAndMarksEdited() {
        val e = TranscriptEdits.replace(t, 0, "  Can you come on Friday? ", Speaker.THEM, 50)
        assertEquals("Can you come on Friday?", e.segments[0].text)
        assertEquals(0L, e.segments[0].startMs)
        assertEquals(2000L, e.segments[0].endMs)
        assertTrue(e.edited)
        assertEquals(50L, e.editedAt)
        assertEquals(t.segments.drop(1), e.segments.drop(1))
    }

    @Test fun switchesSpeaker() {
        val e = TranscriptEdits.replace(t, 2, "Great, see you.", Speaker.ME, 50)
        assertEquals(Speaker.ME, e.segments[2].speaker)
        assertTrue(e.edited)
    }

    @Test fun anEditKeepsTheTimesOfTheWordsThatStayed() {
        val words = WordTimes.encode(listOf(WordTime(0, 4, 2_800, 3_000), WordTime(5, 7, 3_000, 3_200), WordTime(8, 12, 3_200, 3_600)))
        val timed = t.copy(segments = t.segments.mapIndexed { i, s -> if (i == 1) s.copy(words = words) else s })
        val e = TranscriptEdits.replace(timed, 1, "Yes, at two.", Speaker.ME, 50).segments[1]
        assertEquals(listOf(2_800L, 3_000L, 3_200L), WordTimes.of(e).map { it.startMs })
        assertEquals(words, TranscriptEdits.replace(timed, 1, "Yes, at ten.", Speaker.THEM, 50).segments[1].words)
        assertEquals(null, TranscriptEdits.replace(timed, 1, "I will call you later", Speaker.ME, 50).segments[1].words)
        assertEquals(null, TranscriptEdits.insertAfter(timed, 1, "Or eleven.", Speaker.ME, 50).segments[2].words)
    }

    @Test fun unchangedIsNotAnEdit() {
        assertSame(t, TranscriptEdits.replace(t, 1, "Yes, at ten.", Speaker.ME, 50))
    }

    @Test fun blankDeletesTheLine() {
        val e = TranscriptEdits.replace(t, 1, "   ", Speaker.ME, 50)
        assertEquals(2, e.segments.size)
        assertTrue(e.edited)
    }

    @Test fun deleteRemovesOnlyThatLine() {
        val e = TranscriptEdits.delete(t, 1, 50)
        assertEquals(listOf(t.segments[0], t.segments[2]), e.segments)
        assertSame(t, TranscriptEdits.delete(t, 7, 50))
    }

    @Test fun addedLineGoesRightBelowWithATimeBetweenTheTwoLines() {
        val e = TranscriptEdits.insertAfter(t, 0, "  Which time? ", Speaker.ME, 70)
        assertEquals(4, e.segments.size)
        assertEquals(t.segments[0], e.segments[0])
        assertEquals(Segment(2000, 2500, Speaker.ME, "Which time?"), e.segments[1])
        assertEquals(t.segments.drop(1), e.segments.drop(2))
        assertTrue(e.edited)
        assertEquals(70L, e.editedAt)
        val starts = e.segments.map { it.startMs }
        assertEquals(starts.sorted(), starts)
        assertEquals(starts.distinct(), starts)
    }

    @Test fun addedLineStartsBeforeTheNextOneWhenTheLinesOverlap() {
        val overlap = t.copy(segments = listOf(Segment(0, 5000, Speaker.THEM, "Long one"), Segment(3000, 6000, Speaker.ME, "Crosstalk")))
        val slot = TranscriptEdits.slotAfter(overlap.segments, 0)
        assertEquals(2999L to 3000L, slot)
        val tight = listOf(Segment(1000, 1000, Speaker.THEM, "a"), Segment(1001, 2000, Speaker.ME, "b"))
        assertEquals(1000L to 1001L, TranscriptEdits.slotAfter(tight, 0))
    }

    @Test fun aLineAddedAtTheEndLastsAsLongAsItTakesToSayAndNotUntilTheCallEnds() {
        val e = TranscriptEdits.insertAfter(t, 2, "Bye.", Speaker.ME, 70, durationMs = 900_000)
        assertEquals(Segment(6000, 7500, Speaker.ME, "Bye."), e.segments.last())
        assertEquals(Segment(6000, 6900, Speaker.ME, "Bye."), TranscriptEdits.insertAfter(t, 2, "Bye.", Speaker.ME, 70, durationMs = 6900).segments.last())
        val said = "I will send you the address tonight and call you back tomorrow."
        assertEquals(6000 + said.length * 90L, TranscriptEdits.insertAt(t, 6000, said, Speaker.ME, 70, durationMs = 900_000).segments.last().endMs)
        val two = TranscriptEdits.insertAfter(e, 3, "Bye bye.", Speaker.THEM, 80, durationMs = 900_000)
        assertEquals(Segment(7500, 9000, Speaker.THEM, "Bye bye."), two.segments.last())
        assertEquals(6000L to 6001L, TranscriptEdits.slotAfter(t.segments, 2))
    }

    @Test fun everyAddedLineLastsSoTrimAndClipsKeepIt() {
        val lines = listOf(Segment(500, 500, Speaker.ME, "a"), Segment(500, 900, Speaker.THEM, "b"))
        for (i in lines.indices) {
            val (start, end) = TranscriptEdits.slotAfter(lines, i)
            assertTrue(end > start)
        }
        val e = TranscriptEdits.insertAfter(t, 0, "Which time?", Speaker.ME, 70)
        assertTrue(Cuts.keepSegments(e.segments, 0, 3000).any { it.text == "Which time?" })
        assertTrue(Cuts.removeSegments(e.segments, 4000, 6000).any { it.text == "Which time?" })
    }

    @Test fun blankOrMissingLinesAddNothing() {
        assertSame(t, TranscriptEdits.insertAfter(t, 1, "   ", Speaker.ME, 70))
        assertSame(t, TranscriptEdits.insertAfter(t, 3, "Hi", Speaker.ME, 70))
        assertSame(t, TranscriptEdits.insertAfter(t, -1, "Hi", Speaker.ME, 70))
    }

    @Test fun anAddedLineDefaultsToTheOtherSpeaker() {
        assertEquals(Speaker.THEM, TranscriptEdits.nextSpeaker(Speaker.ME))
        assertEquals(Speaker.ME, TranscriptEdits.nextSpeaker(Speaker.THEM))
        assertEquals(Speaker.UNKNOWN, TranscriptEdits.nextSpeaker(Speaker.UNKNOWN))
    }

    @Test fun undoBringsBackTheDeletedLineOnlyIfNothingChangedSince() {
        val deleted = TranscriptEdits.delete(t, 1, 50)
        assertSame(t, TranscriptEdits.undo(deleted, t, deleted))
        assertSame(t, TranscriptEdits.undo(deleted.copy(), t, deleted))
        val later = TranscriptEdits.replace(deleted, 0, "Friday?", Speaker.THEM, 60)
        assertEquals(null, TranscriptEdits.undo(later, t, deleted))
        assertEquals(null, TranscriptEdits.undo(null, t, deleted))
    }

    @Test fun undoTakesBackAnAddedLineOnlyIfNothingChangedSince() {
        val added = TranscriptEdits.insertAt(t, 3000, "Which room?", Speaker.THEM, 70, durationMs = 9000)
        assertSame(t, TranscriptEdits.undo(added, t, added))
        val later = TranscriptEdits.replace(added, 0, "Friday?", Speaker.THEM, 80)
        assertEquals(null, TranscriptEdits.undo(later, t, added))
    }

    @Test fun aLineAddedAtThePlayerPositionGoesInTimeOrder() {
        val e = TranscriptEdits.insertAt(t, 3000, "  Which room? ", Speaker.THEM, 70, durationMs = 9000)
        assertEquals(4, e.segments.size)
        assertEquals(Segment(3000, 4500, Speaker.THEM, "Which room?"), e.segments[2])
        assertEquals(t.segments.take(2), e.segments.take(2))
        assertEquals(t.segments.drop(2), e.segments.drop(3))
        assertTrue(e.edited)
        assertEquals(70L, e.editedAt)
        val starts = e.segments.map { it.startMs }
        assertEquals(starts.sorted(), starts)
    }

    @Test fun aLineAddedInAGapEndsWhereTheNextOneStarts() {
        assertEquals(TranscriptEdits.Slot(1, 2200, 2500), TranscriptEdits.slotAt(t.segments, 2200, 9000))
        assertEquals(TranscriptEdits.Slot(2, 4200, 4500), TranscriptEdits.slotAt(t.segments, 4200, 9000))
    }

    @Test fun aLineAddedWhereALineStartsGoesAfterIt() {
        assertEquals(TranscriptEdits.Slot(2, 2500, 4500), TranscriptEdits.slotAt(t.segments, 2500, 9000))
        val e = TranscriptEdits.insertAt(t, 2500, "Or eleven.", Speaker.ME, 70, durationMs = 9000)
        assertEquals("Yes, at ten.", e.segments[1].text)
        assertEquals("Or eleven.", e.segments[2].text)
    }

    @Test fun aLineAddedBeforeTheFirstOrAfterTheLastKeepsTheCallBounds() {
        val late = t.copy(segments = t.segments.map { it.copy(startMs = it.startMs + 1000, endMs = it.endMs + 1000) })
        assertEquals(TranscriptEdits.Slot(0, 0, 1000), TranscriptEdits.slotAt(late.segments, 0, 9000))
        assertEquals(TranscriptEdits.Slot(0, 0, 1000), TranscriptEdits.slotAt(late.segments, -50, 9000))
        assertEquals(TranscriptEdits.Slot(3, 7000, 9000), TranscriptEdits.slotAt(t.segments, 7000, 9000))
        assertEquals(TranscriptEdits.Slot(3, 8999, 9000), TranscriptEdits.slotAt(t.segments, 9000, 9000))
        assertEquals(TranscriptEdits.Slot(3, 7000, 7001), TranscriptEdits.slotAt(t.segments, 7000))
    }

    @Test fun aLineCanBeAddedToATranscriptWithNoLines() {
        val empty = t.copy(segments = emptyList(), silent = true)
        val e = TranscriptEdits.insertAt(empty, 12_000, "Hello?", Speaker.THEM, 70, durationMs = 30_000)
        assertEquals(listOf(Segment(12_000, 13_500, Speaker.THEM, "Hello?")), e.segments)
        assertTrue(e.edited)
        assertEquals(TranscriptEdits.Slot(0, 0, 30_000), TranscriptEdits.slotAt(emptyList(), 0, 30_000))
    }

    @Test fun anAddedLineAtThePlayerPositionLastsSoTrimKeepsIt() {
        for (at in listOf(0L, 2000L, 2500L, 5999L, 8999L, 9000L, 20_000L)) {
            val slot = TranscriptEdits.slotAt(t.segments, at, 9000)
            assertTrue(slot.endMs > slot.startMs)
            assertTrue(slot.startMs in 0 until 9000)
        }
        val e = TranscriptEdits.insertAt(t, 3000, "Which room?", Speaker.THEM, 70, durationMs = 9000)
        assertTrue(Cuts.keepSegments(e.segments, 2800, 4000).any { it.text == "Which room?" })
    }

    @Test fun blankTextAddsNothingAtThePlayerPosition() {
        assertSame(t, TranscriptEdits.insertAt(t, 3000, "  ", Speaker.ME, 70, durationMs = 9000))
    }

    @Test fun aLineAddedAtThePlayerPositionDefaultsToTheOtherSpeaker() {
        assertEquals(Speaker.THEM, TranscriptEdits.speakerAt(t.segments, 2, split = true))
        assertEquals(Speaker.ME, TranscriptEdits.speakerAt(t.segments, 1, split = true))
        assertEquals(Speaker.ME, TranscriptEdits.speakerAt(t.segments, 0, split = true))
        assertEquals(Speaker.THEM, TranscriptEdits.speakerAt(emptyList(), 0, split = true))
        assertEquals(Speaker.UNKNOWN, TranscriptEdits.speakerAt(emptyList(), 0, split = false))
        val mono = t.segments.map { it.copy(speaker = Speaker.UNKNOWN) }
        assertEquals(Speaker.UNKNOWN, TranscriptEdits.speakerAt(mono, 1, split = false))
        assertEquals(Speaker.THEM, TranscriptEdits.speakerAt(mono, 1, split = true))
    }

    @Test fun addedAndDeletedLinesReachTheSummarySearchAndTextFile() {
        val e = TranscriptEdits.delete(TranscriptEdits.insertAfter(t, 1, "Bring the form.", Speaker.ME, 70), 0, 80)
        assertEquals("Me: Yes, at ten.\nMe: Bring the form.\nDana: Great, see you.", SummaryPrompt.transcriptText(e.segments, "Dana"))
        assertTrue(TranscriptEdits.summaryOutdated(e, "s", 75))
        assertEquals("Yes, at ten. Bring the form. Great, see you.", e.text)
    }

    @Test fun summaryOutdatedOnlyAfterALaterEdit() {
        val e = TranscriptEdits.replace(t, 0, "Friday?", Speaker.THEM, 200)
        assertFalse(TranscriptEdits.summaryOutdated(t, "s", 100))
        assertTrue(TranscriptEdits.summaryOutdated(e, "s", 100))
        assertTrue(TranscriptEdits.summaryOutdated(e, "s", 0))
        assertFalse(TranscriptEdits.summaryOutdated(e, "s", 300))
        assertFalse(TranscriptEdits.summaryOutdated(e, null, 0))
    }

    @Test fun summaryIsOutdatedOnceTheCallIsTranscribedInAnotherLanguage() {
        val call = CallRecord(id = "a", startedAt = 1, endedAt = 2, audioFile = "a.ogg", transcript = JobState.RUNNING, summary = "s", summaryAt = 100, askedLanguage = "he")
        val other = t.copy(packId = "he", language = "he", createdAt = 300)
        val done = TranscriptEdits.transcribed(call, t, other)
        assertEquals(JobState.DONE, done.transcript)
        assertEquals(null, done.askedLanguage)
        assertTrue(TranscriptEdits.summaryOutdated(other, done.summary, done.summaryAt))
        assertFalse(TranscriptEdits.summaryOutdated(other, "new", 200))
        assertEquals(100, TranscriptEdits.transcribed(call, t, t.copy(createdAt = 300)).summaryAt)
        assertEquals(100, TranscriptEdits.transcribed(call, null, other).summaryAt)
        assertEquals(0, TranscriptEdits.transcribed(call.copy(summary = null, summaryAt = 0), t, other).summaryAt)
    }

    @Test fun aTranscriptWithLinesIsNeverReplacedByAnEmptyOne() {
        val empty = Transcript("he", "he", emptyList(), createdAt = 300)
        val edited = TranscriptEdits.replace(t, 0, "Friday?", Speaker.THEM, 200)
        assertTrue(TranscriptEdits.keeps(t, empty))
        assertTrue(TranscriptEdits.keeps(edited, empty))
        assertTrue(TranscriptEdits.keeps(t, empty.copy(packId = "pack", language = "en")))
        assertFalse(TranscriptEdits.keeps(null, empty))
        assertFalse(TranscriptEdits.keeps(empty, empty.copy(createdAt = 400)))
        assertFalse(TranscriptEdits.keeps(t, t.copy(createdAt = 300)))
        assertFalse(TranscriptEdits.keeps(empty, t))
    }

    @Test fun aKeptTranscriptLeavesTheCallAsItWasAndSaysWhy() {
        val before = CallRecord(id = "a", startedAt = 1, endedAt = 2, audioFile = "a.ogg", transcript = JobState.DONE, summary = "s", summaryState = JobState.DONE, summaryAt = 100, headline = "h")
        val running = before.copy(transcript = JobState.RUNNING, askedLanguage = "he")
        assertEquals(before.copy(transcriptError = "why"), TranscriptEdits.kept(running, "why"))
        assertEquals(before.copy(transcriptError = "why"), TranscriptEdits.kept(running.copy(summaryState = JobState.QUEUED), "why"))
        val none = running.copy(summary = null, summaryAt = 0, summaryState = JobState.QUEUED)
        assertEquals(JobState.NONE, TranscriptEdits.kept(none, "why").summaryState)
    }

    @Test fun summaryPromptUsesTheEditedText() {
        val e = TranscriptEdits.replace(TranscriptEdits.delete(t, 2, 9), 0, "Can you come on Friday?", Speaker.THEM, 10)
        val text = SummaryPrompt.transcriptText(e.segments, "Dana")
        assertEquals("Dana: Can you come on Friday?\nMe: Yes, at ten.", text)
    }

    @Test fun oldFilesStillLoad() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        val old = """{"packId":"p","language":"en","segments":[{"startMs":0,"endMs":1,"speaker":"ME","text":"hi"}],"createdAt":5}"""
        val decoded = json.decodeFromString<Transcript>(old)
        assertFalse(decoded.edited)
        assertEquals(0L, decoded.editedAt)
        assertFalse(json.encodeToString(Transcript.serializer(), decoded).contains("edited"))
    }
}
