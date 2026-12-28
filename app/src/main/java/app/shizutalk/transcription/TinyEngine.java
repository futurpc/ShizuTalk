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
            return decode(file, audio, channel, a, leaked, gain, job);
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

    private static List<SpeechEngine.Piece> decode(long file, File audio, int channel, SpeechEngine.Analysis a, boolean[] leaked,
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
                    job.onProgress(0.05f + 0.95f * pos[0] / Math.max(1, a.samples));
                }
            }
        });
        if (fill[0] > 0) TinyAsr.filePush(file, buf, fill[0]);
        TinyAsr.fileFinish(file);
        drain(file, words, job);
        return TimedWords.pieces(words, a.samples);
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
