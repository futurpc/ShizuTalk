package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class MissedSpeechTest {
    private static float[] speech(int frames, int[]... spans) {
        float[] e = new float[frames];
        Arrays.fill(e, 1e-7f);
        for (int[] s : spans) Arrays.fill(e, s[0], s[1], 1e-2f);
        return e;
    }

    private static TimedWords.Word word(String text, double start, double end) {
        return new TimedWords.Word(text, start, end, false);
    }

    private static List<TimedWords.Word> heard(String... words) {
        List<TimedWords.Word> out = new ArrayList<>();
        for (int i = 0; i < words.length; i++) out.add(word(words[i], 0.4 + i * 0.5, 0.7 + i * 0.5));
        return out;
    }

    @Test
    public void findsSpeechThatGotNoWords() {
        float[] e = speech(1000, new int[]{100, 300}, new int[]{500, 540});
        List<MissedSpeech.Span> out = MissedSpeech.find(e, 1000, null, Collections.singletonList(word("long", 1, 3)));
        assertEquals(1, out.size());
        assertTrue(out.get(0).from <= 500 && out.get(0).to >= 540);
    }

    @Test
    public void aShortWordWithATinyTimeCountsAsHeard() {
        float[] e = speech(1000, new int[]{500, 550});
        assertTrue(MissedSpeech.find(e, 1000, null, Collections.singletonList(word("yes", 5.3, 5.34))).isEmpty());
    }

    @Test
    public void theOtherSidesVoiceAndClicksAreLeftAlone() {
        float[] e = speech(1000, new int[]{200, 260}, new int[]{500, 508});
        boolean[] leaked = new boolean[1000];
        Arrays.fill(leaked, 190, 270, true);
        assertTrue(MissedSpeech.find(e, 1000, leaked, Collections.emptyList()).isEmpty());
    }

    @Test
    public void silenceHasNothingToFind() {
        assertTrue(MissedSpeech.find(new float[1000], 1000, null, Collections.emptyList()).isEmpty());
        assertTrue(MissedSpeech.find(new float[0], 0, null, Collections.emptyList()).isEmpty());
    }

    @Test
    public void wordsCountOnlyWhenBothTimesAgree() {
        assertEquals(1, MissedSpeech.agreed(heard("Yes,", "yes."), 8000, 5).size());
        assertEquals(2, MissedSpeech.agreed(heard("No", "problem,", "no", "problem."), 8000, 5).size());
        assertTrue(MissedSpeech.agreed(heard("Yes,", "guess."), 8000, 5).isEmpty());
        assertTrue(MissedSpeech.agreed(heard("Yes"), 8000, 5).isEmpty());
        assertTrue(MissedSpeech.agreed(heard(".", "."), 8000, 5).isEmpty());
        assertTrue(MissedSpeech.agreed(heard(), 8000, 5).isEmpty());
    }

    @Test
    public void foundWordsStayInsideTheirPlaceInTheCall() {
        for (TimedWords.Word w : MissedSpeech.agreed(heard("no", "problem", "no", "problem"), 8000, 5)) {
            assertTrue(w.start >= 5 && w.end <= 5.5 && w.start <= w.end);
        }
    }

    @Test
    public void aWordHeardTwiceIsWrittenOnce() {
        List<TimedWords.Word> all = MissedSpeech.join(Collections.singletonList(word("Okay,", 4.0, 4.04)),
                Arrays.asList(word("okay", 4.1, 4.4), word("so", 4.6, 4.8)));
        assertEquals(2, all.size());
        assertEquals("so", all.get(1).text);
    }

    @Test
    public void textWithoutSpacesCanBeCutDifferentlyTheSecondTime() {
        assertEquals(1, MissedSpeech.agreed(heard("はい", "は", "い"), 8000, 5).size());
        assertTrue(MissedSpeech.agreed(heard("はいは", "い"), 8000, 5).isEmpty());
    }

    @Test
    public void aNoisyLongCallIsLimited() {
        float[] e = new float[720_000];
        for (int f = 0; f < e.length; f++) e[f] = f % 700 < 590 ? 1e-2f : 1e-7f;
        int total = 0;
        for (MissedSpeech.Span s : MissedSpeech.find(e, e.length, null, Collections.emptyList())) total += s.to - s.from;
        assertTrue(total > 0 && total < MissedSpeech.MOST_FRAMES + 700);
    }

    @Test
    public void foundWordsJoinTheOthersInOrder() {
        List<TimedWords.Word> all = MissedSpeech.join(Arrays.asList(word("a", 1, 2), word("c", 6, 7)), Collections.singletonList(word("b", 4, 5)));
        assertEquals("b", all.get(1).text);
    }
}
