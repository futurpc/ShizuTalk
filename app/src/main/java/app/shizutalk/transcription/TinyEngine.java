package app.shizutalk.transcription;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

final class TinyEngine {
    private static final String TAG = "ShizuTalkSpeech";
    private static final int RATE = SpeechEngine.RATE;
    private static final int FRAME = RATE / 100;
    private static final int BEAM = 4;

    private static long models;
    private static String loaded;
    private static int threads;

    private TinyEngine() {
    }

    static synchronized List<SpeechEngine.Piece> transcribe(SpeechModel model, File root, String language, String names, File audio, int channel,
                                                            SpeechEngine.Analysis a, boolean[] leaked, float gain, SpeechEngine.Job job)
            throws IOException {
        int big = TinyAsr.pin();
        long file = 0;
        try {
            ensureLoaded(model, root, big > 0 ? big : Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
            job.onProgress(0.05f);
            file = TinyAsr.fileNew(models, language, BEAM, names.getBytes(StandardCharsets.UTF_8));
            List<TimedWords.Word> words = decode(file, audio, channel, a, leaked, gain, job);
            List<TimedWords.Word> missed = new ArrayList<>();
            try {
                missed = missed(language, audio, channel, a, leaked, words, job);
            } catch (CancellationException e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "second pass failed", e);
            }
            return TimedWords.pieces(MissedSpeech.join(words, missed), a.samples);
        } finally {
            if (file != 0) TinyAsr.fileFree(file);
            TinyAsr.unpin();
        }
    }

    static synchronized void release() {
        if (models != 0) TinyAsr.free(models);
        models = 0;
        loaded = null;
    }

    private static void ensureLoaded(SpeechModel model, File root, int wantThreads) throws IOException {
        if (models != 0 && model.id.equals(loaded) && threads == wantThreads) return;
        release();
        long started = System.nanoTime();
        models = TinyAsr.load(model.path(root, 0), model.path(root, 1), wantThreads);
        loaded = model.id;
        threads = wantThreads;
        Log.i(TAG, model.id + " loaded in " + (System.nanoTime() - started) / 1_000_000 + " ms, threads=" + wantThreads);
    }

    private static List<TimedWords.Word> decode(long file, File audio, int channel, SpeechEngine.Analysis a, boolean[] leaked,
                                                   float gain, SpeechEngine.Job job) throws IOException {
        final List<TimedWords.Word> words = new ArrayList<>();
        final float[] buf = new float[RATE];
        final int[] fill = {0};
        final long[] pos = {0};
        AudioStream.decode(audio, channel, (y, n) -> {
            for (int i = 0; i < n; i++) {
                int frame = (int) (pos[0]++ / FRAME);
                boolean muted = leaked != null && frame < leaked.length && leaked[frame];
                buf[fill[0]++] = muted ? 0f : y[i] * gain;
                if (fill[0] == buf.length) {
                    if (job.isCancelled()) throw new CancellationException();
                    TinyAsr.filePush(file, buf, fill[0]);
                    fill[0] = 0;
                    drain(file, words, job);
                    job.onProgress(0.05f + 0.85f * pos[0] / Math.max(1, a.samples));
                }
            }
        });
        if (fill[0] > 0) TinyAsr.filePush(file, buf, fill[0]);
        TinyAsr.fileFinish(file);
        drain(file, words, job);
        return words;
    }

    private static List<TimedWords.Word> missed(String language, File audio, int channel, SpeechEngine.Analysis a,
                                                boolean[] leaked, List<TimedWords.Word> words, SpeechEngine.Job job) throws IOException {
        List<TimedWords.Word> found = new ArrayList<>();
        List<MissedSpeech.Span> spans = MissedSpeech.find(a.energy, a.frames, leaked, words);
        if (spans.isEmpty()) return found;
        final float[][] clips = new float[spans.size()][];
        final long[] pos = {0};
        final int[] at = {0};
        AudioStream.decode(audio, channel, (y, n) -> {
            if (job.isCancelled()) throw new CancellationException();
            for (int i = 0; i < n && at[0] < clips.length; i++) {
                long sample = pos[0] + i;
                MissedSpeech.Span span = spans.get(at[0]);
                long from = (long) span.from * FRAME;
                if (sample < from) continue;
                if (clips[at[0]] == null) clips[at[0]] = new float[(span.to - span.from) * FRAME];
                int frame = (int) (sample / FRAME);
                boolean muted = leaked != null && frame < leaked.length && leaked[frame];
                clips[at[0]][(int) (sample - from)] = muted ? 0f : y[i];
                if (sample == (long) span.to * FRAME - 1) at[0]++;
            }
            pos[0] += n;
        });
        for (int i = 0; i < clips.length; i++) {
            if (job.isCancelled()) throw new CancellationException();
            if (clips[i] != null) found.addAll(again(language, clips[i], spans.get(i).from / 100.0, job));
            job.onProgress(0.9f + 0.1f * (i + 1) / clips.length);
        }
        Log.i(TAG, "second pass: " + spans.size() + " spans without words, " + found.size() + " words found");
        return found;
    }

    private static List<TimedWords.Word> again(String language, float[] clip, double at, SpeechEngine.Job job) throws IOException {
        float[] sound = MissedSpeech.twice(MissedSpeech.level(clip));
        long file = TinyAsr.fileNew(models, language, BEAM, new byte[0]);
        try {
            TinyAsr.filePush(file, sound, sound.length);
            TinyAsr.fileFinish(file);
            List<TimedWords.Word> heard = new ArrayList<>();
            drain(file, heard, job);
            return MissedSpeech.agreed(heard, clip.length, at);
        } finally {
            TinyAsr.fileFree(file);
        }
    }

    private static void drain(long file, List<TimedWords.Word> out, SpeechEngine.Job job) {
        byte[] json;
        while ((json = TinyAsr.fileNext(file)) != null) {
            if (job.isCancelled()) throw new CancellationException();
            try {
                JSONArray words = new JSONArray(new String(json, StandardCharsets.UTF_8));
                for (int i = 0; i < words.length(); i++) {
                    JSONObject w = words.getJSONObject(i);
                    out.add(new TimedWords.Word(w.getString("text"), w.getDouble("start"), w.getDouble("end"), w.optBoolean("join", false)));
                }
            } catch (JSONException e) {
                Log.w(TAG, "unreadable words");
            }
        }
    }
}
