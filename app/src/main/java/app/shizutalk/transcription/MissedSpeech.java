package app.shizutalk.transcription;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class MissedSpeech {
    static final class Span {
        final int from;
        final int to;

        Span(int from, int to) {
            this.from = from;
            this.to = to;
        }
    }

    static final int RATE = SpeechEngine.RATE;
    static final int MOST_SPANS = 400;
    static final int MOST_FRAMES = 18_000;
    private static final float PEAK = 0.7f;
    private static final float MOST_GAIN = 100f;
    private static final double FLOOR_PERCENTILE = 0.1;
    private static final double LOUD_PERCENTILE = 0.95;
    private static final double ABOVE_FLOOR_DB = 12;
    private static final double BELOW_LOUD_DB = 26;
    private static final double SILENCE = 1e-9;
    private static final int SHORTEST = 16;
    private static final int LONGEST = 600;
    private static final int JOIN = 30;
    private static final int EDGE = 8;
    private static final int AROUND = 25;
    private static final double SAME_WORD = 0.5;
    private static final int LEAD = RATE * 2 / 5;
    private static final int TAIL = RATE * 3 / 5;

    private MissedSpeech() {
    }

    static List<Span> find(float[] energy, int frames, boolean[] leaked, List<TimedWords.Word> words) {
        List<Span> out = new ArrayList<>();
        double threshold = threshold(energy, frames, leaked);
        if (threshold <= 0) return out;
        boolean[] said = new boolean[frames];
        for (TimedWords.Word w : words) {
            int from = Math.max(0, (int) (w.start * 100) - AROUND);
            int to = Math.min(frames, (int) Math.ceil(w.end * 100) + AROUND);
            if (from < to) Arrays.fill(said, from, to, true);
        }
        int f = 0, total = 0;
        while (f < frames && out.size() < MOST_SPANS && total < MOST_FRAMES) {
            if (!voiced(energy, leaked, f, threshold)) {
                f++;
                continue;
            }
            int start = f, last = f, loud = 0, covered = 0;
            while (f < frames && f - last <= JOIN) {
                if (voiced(energy, leaked, f, threshold)) {
                    last = f;
                    loud++;
                    if (said[f]) covered++;
                }
                f++;
            }
            if (loud >= SHORTEST && last - start < LONGEST && covered * 3 < loud) {
                Span span = new Span(Math.max(0, start - EDGE), Math.min(frames, last + 1 + EDGE));
                total += span.to - span.from;
                out.add(span);
            }
        }
        return out;
    }

    private static boolean voiced(float[] energy, boolean[] leaked, int f, double threshold) {
        return energy[f] >= threshold && (leaked == null || f >= leaked.length || !leaked[f]);
    }

    private static double threshold(float[] energy, int frames, boolean[] leaked) {
        double[] heard = new double[frames];
        int n = 0;
        for (int f = 0; f < frames; f++) {
            if (energy[f] > SILENCE && (leaked == null || f >= leaked.length || !leaked[f])) heard[n++] = energy[f];
        }
        if (n == 0) return 0;
        Arrays.sort(heard, 0, n);
        double floor = heard[(int) ((n - 1) * FLOOR_PERCENTILE)];
        double loud = heard[(int) ((n - 1) * LOUD_PERCENTILE)];
        return Math.max(floor * Math.pow(10, ABOVE_FLOOR_DB / 10), loud * Math.pow(10, -BELOW_LOUD_DB / 10));
    }

    static float[] level(float[] clip) {
        float peak = 0;
        for (float v : clip) peak = Math.max(peak, Math.abs(v));
        float gain = peak > 0 ? Math.min(PEAK / peak, MOST_GAIN) : 1f;
        for (int i = 0; i < clip.length; i++) clip[i] *= gain;
        return clip;
    }

    static float[] twice(float[] clip) {
        float[] out = new float[LEAD + clip.length + LEAD + clip.length + TAIL];
        System.arraycopy(clip, 0, out, LEAD, clip.length);
        System.arraycopy(clip, 0, out, LEAD + clip.length + LEAD, clip.length);
        return out;
    }

    static List<TimedWords.Word> agreed(List<TimedWords.Word> heard, int length, double at) {
        String all = plain(heard);
        String said = all.substring(0, all.length() / 2);
        if (said.isEmpty() || !all.equals(said + said)) return new ArrayList<>();
        int half = 1;
        while (half < heard.size() && plain(heard.subList(0, half)).length() < said.length()) half++;
        List<TimedWords.Word> first = heard.subList(0, half);
        if (!plain(first).equals(said)) return new ArrayList<>();
        List<TimedWords.Word> out = new ArrayList<>();
        double end = at + (double) length / RATE;
        for (TimedWords.Word w : first) {
            double start = clamp(at + w.start - (double) LEAD / RATE, at, end);
            out.add(new TimedWords.Word(w.text, start, clamp(at + w.end - (double) LEAD / RATE, start, end), w.join));
        }
        return out;
    }

    private static double clamp(double v, double low, double high) {
        return Math.max(low, Math.min(high, v));
    }

    private static String plain(List<TimedWords.Word> words) {
        StringBuilder out = new StringBuilder();
        for (TimedWords.Word w : words) {
            w.text.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).forEach(out::appendCodePoint);
        }
        return out.toString();
    }

    private static boolean heard(List<TimedWords.Word> words, TimedWords.Word found) {
        String said = plain(Collections.singletonList(found));
        for (TimedWords.Word w : words) {
            double apart = Math.max(w.start, found.start) - Math.min(w.end, found.end);
            if (apart < -0.05 || apart < SAME_WORD && said.equals(plain(Collections.singletonList(w)))) return true;
        }
        return false;
    }

    static List<TimedWords.Word> join(List<TimedWords.Word> words, List<TimedWords.Word> found) {
        List<TimedWords.Word> out = new ArrayList<>(words);
        for (TimedWords.Word w : found) if (!heard(words, w)) out.add(w);
        out.sort((a, b) -> Double.compare(a.start, b.start));
        return out;
    }
}
