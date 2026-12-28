package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class SpeechPiecesTest {
    private static final int FRAME = 160;

    private static SpeechEngine.Analysis analysis(int... runs) {
        SpeechEngine.Analysis a = new SpeechEngine.Analysis();
        int frames = 0;
        for (int i = 1; i < runs.length; i += 2) frames += runs[i];
        a.energy = new float[frames];
        int f = 0;
        for (int i = 0; i < runs.length; i += 2) {
            for (int k = 0; k < runs[i + 1]; k++) a.energy[f++] = runs[i] == 1 ? 0.1f : 1e-9f;
        }
        a.frames = frames;
        a.samples = (long) frames * FRAME;
        a.peak = 0.5f;
        return a;
    }

    @Test
    public void trimsTheOtherSidesLongSilenceAway() {
        List<long[]> pieces = SpeechEngine.pieces(analysis(1, 200, 0, 3000, 1, 300));
        assertEquals(2, pieces.size());

        assertTrue(pieces.get(0)[1] - pieces.get(0)[0] <= (200 + 30) * FRAME);
        assertTrue(pieces.get(1)[0] >= (200 + 3000 - 30) * FRAME);
        assertEquals((long) (200 + 3000 + 300) * FRAME, pieces.get(1)[1]);
    }

    @Test
    public void silentChannelHasNoPieces() {
        assertEquals(0, SpeechEngine.pieces(analysis(0, 500)).size());
    }

    @Test
    public void longSpeechIsCutUnder25Seconds() {
        List<long[]> pieces = SpeechEngine.pieces(analysis(1, 6000));
        assertTrue(pieces.size() >= 3);
        for (long[] p : pieces) assertTrue(p[1] - p[0] <= 25L * 16000);
    }

    @Test
    public void qwenPiecesStayUnderFifteenSeconds() {
        assertEquals(15 * 16000, SpeechEngine.QWEN3_MAX_PIECE_SAMPLES);
        SpeechEngine.Analysis a = analysis(1, 6000);
        for (int k = 1500; k < 6000; k += 700) a.energy[k] = 0.02f;
        List<long[]> pieces = SpeechEngine.pieces(a, SpeechEngine.QWEN3_MIN_PIECE_SAMPLES, SpeechEngine.QWEN3_MAX_PIECE_SAMPLES);
        assertTrue(pieces.size() >= 4);
        for (long[] p : pieces) assertTrue(p[1] - p[0] <= 15 * 16000);
        assertEquals(0, pieces.get(0)[0]);
        assertEquals(a.samples, pieces.get(pieces.size() - 1)[1]);
    }

    @Test
    public void streamingTailReachesPastTheHebrewModelsDecodeWindow() {
        int hebrewChunkFrames = 141;
        assertTrue(SpeechEngine.STREAMING_TAIL_SAMPLES > hebrewChunkFrames * FRAME);
    }
}
