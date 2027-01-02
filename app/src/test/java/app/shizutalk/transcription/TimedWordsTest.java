package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import app.shizutalk.data.WordTime;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class TimedWordsTest {
    private static final int RATE = SpeechEngine.RATE;

    private static TimedWords.Word word(String text, double start, double end) {
        return new TimedWords.Word(text, start, end, false);
    }

    @Test
    public void aPauseStartsANewPiece() {
        List<SpeechEngine.Piece> out = TimedWords.pieces(Arrays.asList(
                word("Hi", 1.0, 1.2), word("Dana.", 1.3, 1.6), word("Yes,", 4.0, 4.3), word("sure.", 4.4, 4.9)), 10 * RATE);
        assertEquals(2, out.size());
        assertEquals("Hi Dana.", out.get(0).text);
        assertEquals("Yes, sure.", out.get(1).text);
        assertEquals(Math.round(0.7 * RATE), out.get(0).from);
        assertEquals(Math.round(1.9 * RATE), out.get(0).to);
        assertEquals(Math.round(3.7 * RATE), out.get(1).from);
        assertEquals(Arrays.asList(new WordTime(0, 2, 1000, 1200), new WordTime(3, 8, 1300, 1600)), out.get(0).words);
        assertEquals(Arrays.asList(new WordTime(0, 4, 4000, 4300), new WordTime(5, 10, 4400, 4900)), out.get(1).words);
    }

    @Test
    public void piecesNeverOverlapOrLeaveTheRecording() {
        List<SpeechEngine.Piece> out = TimedWords.pieces(Arrays.asList(
                word("a", 0.1, 0.4), word("b", 1.1, 1.3), word("c", 2.0, 2.1)), (long) (2.2 * RATE));
        assertEquals(3, out.size());
        long last = 0;
        for (SpeechEngine.Piece p : out) {
            assertTrue(p.from >= last);
            assertTrue(p.to > p.from);
            last = p.to;
        }
        assertEquals(0, out.get(0).from);
        assertEquals((long) (2.2 * RATE), last);
    }

    @Test
    public void aLongSpeechIsCutAtASentenceEnd() {
        TimedWords.Word[] talk = new TimedWords.Word[120];
        for (int i = 0; i < talk.length; i++) talk[i] = word(i % 10 == 9 ? "end." : "w", i * 0.5, i * 0.5 + 0.4);
        List<SpeechEngine.Piece> out = TimedWords.pieces(Arrays.asList(talk), 60 * RATE);
        assertEquals(3, out.size());
        for (SpeechEngine.Piece p : out) assertTrue(p.text.endsWith("end."));

        for (int i = 0; i < talk.length; i++) talk[i] = word("w", i * 0.5, i * 0.5 + 0.4);
        for (SpeechEngine.Piece p : TimedWords.pieces(Arrays.asList(talk), 60 * RATE)) assertTrue(p.to - p.from <= 26 * RATE);
    }

    @Test
    public void joinedWordsAreWrittenWithoutASpace() {
        List<SpeechEngine.Piece> out = TimedWords.pieces(Arrays.asList(
                word("今日", 0.5, 0.9), new TimedWords.Word("は", 1.9, 2.0, true), word(" ", 2.0, 2.1)), 5 * RATE);
        assertEquals(1, out.size());
        assertEquals("今日は", out.get(0).text);
        assertEquals(Arrays.asList(new WordTime(0, 2, 500, 900), new WordTime(2, 3, 1900, 2000)), out.get(0).words);
        assertTrue(TimedWords.pieces(Collections.emptyList(), RATE).isEmpty());
    }

    private static List<TimedWords.Word> line(double from, int words) {
        TimedWords.Word[] out = new TimedWords.Word[words];
        for (int i = 0; i < words; i++) out[i] = word("w" + i, from + i * 0.4, from + i * 0.4 + 0.3);
        return Arrays.asList(out);
    }

    @Test
    public void aLineIsSplitWhereTheOtherSideStartsTalkingInsideIt() {
        List<SpeechEngine.Piece> out = TimedWords.pieces(line(1.0, 15), 10 * RATE, Collections.singletonList(3.5));
        assertEquals(2, out.size());
        assertTrue(out.get(0).text.endsWith("w6"));
        assertTrue(out.get(1).text.startsWith("w7"));
        assertTrue(out.get(1).from >= Math.round((3.5 - 0.3) * RATE));
    }

    @Test
    public void aShortOverlapAtEitherEndKeepsTheLineWhole() {
        assertEquals(1, TimedWords.pieces(line(1.0, 15), 10 * RATE, Collections.singletonList(6.1)).size());
        assertEquals(1, TimedWords.pieces(line(1.0, 15), 10 * RATE, Collections.singletonList(1.5)).size());
        assertEquals(1, TimedWords.pieces(line(1.0, 15), 10 * RATE, Collections.singletonList(0.5)).size());
    }

    @Test
    public void theOtherSidesLinesStartAfterEachPause() {
        List<TimedWords.Word> words = Arrays.asList(
                word("Hi", 1.0, 1.2), word("Dana.", 1.3, 1.6), word("Yes,", 4.0, 4.3), word("sure.", 4.4, 4.9));
        assertEquals(Arrays.asList(1.0, 4.0), TimedWords.starts(words));
    }

    @Test
    public void aWordJoinedToTheOneBeforeIsNeverSplitOff() {
        List<TimedWords.Word> words = new java.util.ArrayList<>(line(1.0, 15));
        words.set(7, new TimedWords.Word("x", 3.8, 4.1, true));
        List<SpeechEngine.Piece> out = TimedWords.pieces(words, 10 * RATE, Collections.singletonList(3.5));
        assertEquals(2, out.size());
        assertTrue(out.get(0).text.endsWith("w6x"));
        assertTrue(out.get(1).text.startsWith("w8"));
    }
}
