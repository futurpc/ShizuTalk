package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class StreamingResamplerTest {
    private static float[] run(int inRate, float[] x, int chunk) {
        StreamingResampler r = new StreamingResampler(inRate, AudioStream.RATE);
        List<Float> out = new ArrayList<>();
        StreamingResampler.Sink sink = (y, n) -> {
            for (int i = 0; i < n; i++) out.add(y[i]);
        };
        for (int i = 0; i < x.length; i += chunk) {
            int n = Math.min(chunk, x.length - i);
            float[] part = new float[n];
            System.arraycopy(x, i, part, 0, n);
            r.push(part, n, sink);
        }
        r.finish(sink);
        float[] y = new float[out.size()];
        for (int i = 0; i < y.length; i++) y[i] = out.get(i);
        return y;
    }

    private static float[] sine(int rate, double hz, double seconds) {
        float[] x = new float[(int) (rate * seconds)];
        for (int i = 0; i < x.length; i++) x[i] = (float) (0.5 * Math.sin(2 * Math.PI * hz * i / rate));
        return x;
    }

    private static double rmsError(float[] y, double hz) {
        double err = 0;
        int from = 400, to = y.length - 400;
        for (int i = from; i < to; i++) {
            double want = 0.5 * Math.sin(2 * Math.PI * hz * i / AudioStream.RATE);
            err += (y[i] - want) * (y[i] - want);
        }
        return Math.sqrt(err / (to - from));
    }

    private static double rms(float[] y) {
        double sum = 0;
        for (int i = 400; i < y.length - 400; i++) sum += y[i] * y[i];
        return Math.sqrt(sum / (y.length - 800));
    }

    @Test
    public void narrowbandCallAudioIsUpsampledWithoutDelay() {
        float[] y = run(8000, sine(8000, 1000, 2), 333);
        assertEquals(32000, y.length);
        assertTrue(rmsError(y, 1000) < 1e-3);
    }

    @Test
    public void recordedCallsAreDownsampledWithoutDelay() {
        for (int rate : new int[]{48000, 44100, 24000}) {
            float[] y = run(rate, sine(rate, 1000, 2), 1021);
            assertEquals(32000, y.length, 1);
            assertTrue(rate + " Hz", rmsError(y, 1000) < 2e-3);
        }
    }

    @Test
    public void wideTonesAboveTheNewNyquistAreRemoved() {
        float[] y = run(48000, sine(48000, 12000, 1), 4096);
        assertTrue(rms(y) < 0.01);
    }

    @Test
    public void sixteenKilohertzPassesThrough() {
        float[] x = sine(16000, 440, 1);
        float[] y = run(16000, x, 500);
        assertEquals(x.length, y.length);
        for (int i = 0; i < x.length; i++) assertEquals(x[i], y[i], 0f);
    }
}
