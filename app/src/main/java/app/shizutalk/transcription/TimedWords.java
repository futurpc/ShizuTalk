package app.shizutalk.transcription;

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
    private static final double MARGIN = 0.3;
    private static final double LONG = 15;
    private static final double LONGEST = 25;
    private static final String SENTENCE_ENDS = ".?!\u061F\u06D4\u0589\u0964\u104B\u1362\u17D4\u3002\uFF1F\uFF01";

    private TimedWords() {
    }

    static List<SpeechEngine.Piece> pieces(List<Word> words, long samples) {
        List<SpeechEngine.Piece> out = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        double start = 0, end = 0;
        for (Word w : words) {
            String t = w.text.trim();
            if (t.isEmpty()) continue;
            if (text.length() > 0 && !w.join && (w.start - end >= PAUSE || isFull(text, start, end))) {
                add(out, text, start, end, samples);
                text.setLength(0);
            }
            if (text.length() == 0) {
                start = w.start;
                end = w.end;
            } else if (!w.join) {
                text.append(' ');
            }
            text.append(t);
            end = Math.max(end, w.end);
        }
        if (text.length() > 0) add(out, text, start, end, samples);
        return out;
    }

    private static boolean isFull(StringBuilder text, double start, double end) {
        double length = end - start;
        return length >= LONGEST || length >= LONG && SENTENCE_ENDS.indexOf(text.charAt(text.length() - 1)) >= 0;
    }

    private static void add(List<SpeechEngine.Piece> out, StringBuilder text, double start, double end, long samples) {
        long before = out.isEmpty() ? 0 : out.get(out.size() - 1).to;
        long from = Math.min(Math.max(before, Math.round((start - MARGIN) * SpeechEngine.RATE)), Math.max(0, samples - 1));
        long to = Math.min(samples, Math.round((end + MARGIN) * SpeechEngine.RATE));
        out.add(new SpeechEngine.Piece(from, Math.max(from + 1, to), text.toString()));
    }
}
