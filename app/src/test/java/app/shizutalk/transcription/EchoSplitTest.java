package app.shizutalk.transcription;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Random;

import org.junit.Test;

public class EchoSplitTest {
    private static final float QUIET = 1e-9f;

    private static float[] talk(int frames, int from, int to, float level, long seed) {
        float[] e = new float[frames];
        Arrays.fill(e, QUIET);
        Random r = new Random(seed);
        int f = from;
        while (f < to) {
            int on = 8 + r.nextInt(25);
            float l = level * (0.3f + 0.7f * r.nextFloat());
            for (int k = f; k < Math.min(to, f + on); k++) e[k] = l;
            f += on + 4 + r.nextInt(30);
        }
        return e;
    }

    private static float[] echo(float[] source, int delay, float gain) {
        float[] e = new float[source.length];
        Arrays.fill(e, QUIET);
        for (int f = 0; f < e.length; f++) {
            double best = 0;
            for (int age = 0; age <= 15; age++) {
                int j = f - delay - age;
                if (j >= 0) best = Math.max(best, source[j] * Math.pow(0.6, age));
            }
            e[f] = (float) Math.max(QUIET, gain * best);
        }
        return e;
    }

    private static float[] sum(float[] a, float[] b) {
        float[] out = new float[a.length];
        for (int f = 0; f < a.length; f++) out[f] = a[f] + b[f];
        return out;
    }

    private static int marked(boolean[] mask, float[] energy, int from, int to, float above) {
        int n = 0;
        for (int f = from; f < to; f++) if (mask[f] && energy[f] > above) n++;
        return n;
    }

    private static int loud(float[] energy, int from, int to, float above) {
        int n = 0;
        for (int f = from; f < to; f++) if (energy[f] > above) n++;
        return n;
    }

    @Test
    public void findsTheirVoiceEchoingIntoMine() {
        int n = 1200;
        float[] them = talk(n, 0, 600, 0.1f, 1);
        float[] mine = sum(echo(them, 15, 0.05f), talk(n, 650, 1200, 0.02f, 2));
        Crosstalk.Echo e = Crosstalk.echo(mine, n, them, n);
        assertNotNull(e);
        assertTrue(e.intoMine);
        assertEquals(15, e.lag, 2);
    }

    @Test
    public void masksALoudEchoAndKeepsBothVoices() {
        int n = 1200;
        float[] them = talk(n, 0, 600, 0.1f, 3);
        float[] myVoice = talk(n, 650, 1200, 0.004f, 4);
        float[] mine = sum(echo(them, 20, 0.04f), myVoice);
        boolean[][] s = Crosstalk.split(mine, n, them, n);
        int echoFrames = loud(mine, 0, 640, 1e-4f);
        assertTrue(marked(s[0], mine, 0, 640, 1e-4f) > echoFrames * 0.9);
        assertTrue(marked(s[0], myVoice, 650, 1200, 1e-4f) < loud(myVoice, 650, 1200, 1e-4f) * 0.05);
        assertEquals(0, marked(s[1], them, 0, n, 1e-4f));
    }

    @Test
    public void theOldRuleDroppedTheirWordsWhenTheEchoWasLoud() {
        int n = 1200;
        float[] them = talk(n, 0, 600, 0.1f, 3);
        float[] mine = sum(echo(them, 20, 0.04f), talk(n, 650, 1200, 0.004f, 4));
        boolean[] old = Crosstalk.leaked(them, n, mine, n);
        boolean[][] s = Crosstalk.split(mine, n, them, n);
        assertTrue(marked(old, them, 0, n, 1e-4f) > 0);
        assertEquals(0, marked(s[1], them, 0, n, 1e-4f));
    }

    @Test
    public void echoThatArrivesSlightlyEarlyIsStillTheirs() {
        int n = 1200;
        float[] them = talk(n, 0, 600, 0.1f, 5);
        float[] mine = sum(echo(them, 0, 0.03f), talk(n, 650, 1200, 0.01f, 6));
        float[] early = Arrays.copyOfRange(mine, 6, n + 6);
        for (int f = n - 6; f < n; f++) early[f] = QUIET;
        Crosstalk.Echo e = Crosstalk.echo(early, n, them, n);
        assertNotNull(e);
        assertTrue(e.intoMine);
    }

    @Test
    public void myVoiceComingBackEarlyInTheirsDoesNotMuteMe() {
        int n = 1200;
        float[] mine = talk(n, 0, 600, 0.1f, 11);
        float[] theirVoice = talk(n, 650, 1200, 0.02f, 12);
        float[] them = sum(echo(mine, 6, 0.004f), theirVoice);
        Crosstalk.Echo e = Crosstalk.echo(mine, n, them, n);
        assertNotNull(e);
        assertFalse(e.intoMine);
        boolean[][] s = Crosstalk.split(mine, n, them, n);
        assertEquals(0, marked(s[0], mine, 0, n, 1e-4f));
        assertTrue(marked(s[1], theirVoice, 650, 1200, 1e-4f) < loud(theirVoice, 650, 1200, 1e-4f) * 0.05);
    }

    @Test
    public void findsMyVoiceComingBackLateInTheirs() {
        int n = 1200;
        float[] mine = talk(n, 0, 600, 0.1f, 7);
        float[] theirVoice = talk(n, 650, 1200, 0.02f, 8);
        float[] them = sum(echo(mine, 40, 0.03f), theirVoice);
        Crosstalk.Echo e = Crosstalk.echo(mine, n, them, n);
        assertNotNull(e);
        assertFalse(e.intoMine);
        boolean[][] s = Crosstalk.split(mine, n, them, n);
        assertTrue(marked(s[1], them, 0, 640, 1e-4f) > loud(them, 0, 640, 1e-4f) * 0.9);
        assertEquals(0, marked(s[0], mine, 0, n, 1e-4f));
    }

    @Test
    public void unrelatedVoicesHaveNoEcho() {
        int n = 1200;
        float[] mine = talk(n, 0, 1200, 0.05f, 9);
        float[] them = talk(n, 0, 1200, 0.05f, 10);
        assertNull(Crosstalk.echo(mine, n, them, n));
    }

    @Test
    public void leakBothWaysAtOnceStillMarksBothSides() {
        float[] me = new float[400], them = new float[400];
        Arrays.fill(me, QUIET);
        Arrays.fill(them, QUIET);
        for (int f = 0; f < 100; f++) me[f] = 0.1f;
        for (int f = 150; f < 300; f++) them[f] = 0.1f;
        for (int f = 155; f < 305; f++) me[f] = 0.1f * 0.063f;
        for (int f = 5; f < 105; f++) them[f] = 0.1f * 0.063f;
        boolean[][] s = Crosstalk.split(me, 400, them, 400);
        assertEquals(0, marked(s[0], me, 0, 100, 0));
        assertTrue(marked(s[0], me, 160, 300, 0) > 130);
        assertEquals(0, marked(s[1], them, 150, 300, 0));
        assertTrue(marked(s[1], them, 10, 100, 0) > 85);
    }
}
