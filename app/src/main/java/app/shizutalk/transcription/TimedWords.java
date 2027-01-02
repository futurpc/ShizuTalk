package app.shizutalk.transcription;

import app.shizutalk.data.WordTime;

import java.util.ArrayList;
import java.util.List;

final class TimedWords {
    static final class Word {
        final String text;
        final double start;
        final double end;
        final boolean join;

        Word(String text, double start, double end, boolean join) {
            this.text = text;
            this.start = start;
            this.end = end;
            this.join = join;
        }
    }

    static final double PAUSE = 0.7;
    static final double SIDE = 1.0;
    private static final double MARGIN = 0.3;
    private static final double LONG = 15;
    private static final double LONGEST = 25;
    private static final String SENTENCE_ENDS = ".?!\u061F\u06D4\u0589\u0964\u104B\u1362\u17D4\u3002\uFF1F\uFF01";

    private TimedWords() {
    }

    static List<SpeechEngine.Piece> pieces(List<Word> words, long samples) {
        return pieces(words, samples, new ArrayList<>());
    }

    static List<Double> starts(List<Word> words) {
        List<Double> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        double start = 0, end = 0;
        for (Word w : words) {
            String t = w.text.trim();
            if (t.isEmpty()) continue;
            if (text.length() > 0 && !w.join && (w.start - end >= PAUSE || isFull(text, start, end))) text.setLength(0);
            if (text.length() == 0) {
                start = w.start;
                out.add(start);
            }
            text.append(t);
            end = Math.max(end, w.end);
        }
        return out;
    }

    static List<SpeechEngine.Piece> pieces(List<Word> words, long samples, List<Double> otherStarts) {
        List<SpeechEngine.Piece> out = new ArrayList<>();
        double[] runEnd = runEnds(words);
        StringBuilder text = new StringBuilder();
        List<WordTime> spoken = new ArrayList<>();
        double start = 0, end = 0, lastStart = 0;
        for (int i = 0; i < words.size(); i++) {
            Word w = words.get(i);
            String t = w.text.trim();
            if (t.isEmpty()) continue;
            if (text.length() > 0 && !w.join
                    && (w.start - end >= PAUSE || isFull(text, start, end) || interrupted(otherStarts, start, lastStart, w.start, runEnd[i]))) {
                add(out, text, spoken, start, end, samples);
                text.setLength(0);
                spoken.clear();
            }
            if (!w.join) lastStart = w.start;
            if (text.length() == 0) {
                start = w.start;
                end = w.end;
            } else if (!w.join) {
                text.append(' ');
            }
            spoken.add(new WordTime(text.length(), text.length() + t.length(), Math.round(w.start * 1000), Math.round(w.end * 1000)));
            text.append(t);
            end = Math.max(end, w.end);
        }
        if (text.length() > 0) add(out, text, spoken, start, end, samples);
        return out;
    }

    private static boolean interrupted(List<Double> otherStarts, double start, double previous, double next, double runEnd) {
        if (next - start < SIDE || runEnd - next < SIDE) return false;
        for (double b : otherStarts) if (b > previous && b <= next && b - start >= SIDE) return true;
        return false;
    }

    private static double[] runEnds(List<Word> words) {
        double[] out = new double[words.size()];
        for (int i = words.size() - 1; i >= 0; i--) {
            Word w = words.get(i);
            out[i] = w.end;
            if (i + 1 < words.size() && words.get(i + 1).start - w.end < PAUSE) out[i] = Math.max(w.end, out[i + 1]);
        }
        return out;
    }

    private static boolean isFull(StringBuilder text, double start, double end) {
        double length = end - start;
        return length >= LONGEST || length >= LONG && SENTENCE_ENDS.indexOf(text.charAt(text.length() - 1)) >= 0;
    }

    private static void add(List<SpeechEngine.Piece> out, StringBuilder text, List<WordTime> spoken, double start, double end, long samples) {
        long before = out.isEmpty() ? 0 : out.get(out.size() - 1).to;
        long from = Math.min(Math.max(before, Math.round((start - MARGIN) * SpeechEngine.RATE)), Math.max(0, samples - 1));
        long to = Math.min(samples, Math.round((end + MARGIN) * SpeechEngine.RATE));
        out.add(new SpeechEngine.Piece(from, Math.max(from + 1, to), text.toString(), new ArrayList<>(spoken)));
    }
}
