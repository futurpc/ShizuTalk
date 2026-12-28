package app.shizutalk.transcription;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;

final class SpeechEngine {
    interface Job {
        void onProgress(float fraction);

        boolean isCancelled();
    }

    static final class Piece {
        final long from;
        final long to;
        final String text;

        Piece(long from, long to, String text) {
            this.from = from;
            this.to = to;
            this.text = text;
        }
    }

    static final int RATE = AudioStream.RATE;
    private static final int FRAME = RATE / 100;
    private static final int MIN_PAUSE_FRAMES = 70;
    private static final int MIN_PIECE_FRAMES = 100;
    private static final int MIN_PIECE_SAMPLES = 15 * RATE;
    private static final int MAX_PIECE_SAMPLES = 25 * RATE;
    static final int QWEN3_MIN_PIECE_SAMPLES = 9 * RATE;
    static final int QWEN3_MAX_PIECE_SAMPLES = 15 * RATE;
    private static final int MARGIN_FRAMES = 30;
    static final int STREAMING_TAIL_SAMPLES = (int) (1.6 * RATE);
    private static final float SILENT_PEAK = 1e-3f;
    private static final double SILENCE_FLOOR = 1e-7;
    private static final int QWEN3_MAX_TOTAL_LEN = 512;
    private static final int QWEN3_MAX_NEW_TOKENS = 256;

    private final File root;
    private final int threads;
    private SpeechModel loaded;
    private String loadedDir;
    private boolean beam;
    private String language;
    private String hotwords = "";
    private OnlineRecognizer online;
    private OfflineRecognizer offline;

    SpeechEngine(File modelsRoot) {
        this.root = modelsRoot;
        this.threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    }

    List<Piece> transcribe(File audio, int channel, SpeechPack pack, Job job) throws IOException {
        return transcribe(audio, channel, pack, "", job, analyse(audio, channel, job), null);
    }

    List<Piece> transcribe(File audio, int channel, SpeechPack pack, String hotwords, Job job, Analysis a, boolean[] leaked)
            throws IOException {
        if (isSilent(a)) return Collections.emptyList();
        float gain = levelGain(a.peak);
        SpeechModel model = pack.active(root);
        if (model.engine == SpeechModel.Engine.TINYASR) {
            releaseSherpa();
            return TinyEngine.transcribe(model, root, pack.langs.get(0), hotwords, audio, channel, a, leaked, gain, job);
        }
        TinyEngine.release();
        ensureLoaded(pack, model, hotwords);
        job.onProgress(0.05f);
        boolean qwen3 = model.engine == SpeechModel.Engine.QWEN3_ASR;
        List<long[]> pieces = pieces(leaked == null ? a : without(a, leaked),
                qwen3 ? QWEN3_MIN_PIECE_SAMPLES : MIN_PIECE_SAMPLES, qwen3 ? QWEN3_MAX_PIECE_SAMPLES : MAX_PIECE_SAMPLES);
        if (pieces.isEmpty()) return Collections.emptyList();
        return decodePieces(audio, channel, a, pieces, gain, leaked, job);
    }

    static boolean isSilent(Analysis a) {
        return a.samples < RATE / 4 || a.peak <= SILENT_PEAK;
    }

    static Analysis without(Analysis a, boolean[] leaked) {
        Analysis b = new Analysis();
        b.energy = Arrays.copyOf(a.energy, a.frames);
        b.frames = a.frames;
        b.samples = a.samples;
        b.peak = a.peak;
        for (int f = 0; f < b.frames && f < leaked.length; f++) if (leaked[f]) b.energy[f] = 0;
        return b;
    }

    static final class Analysis {
        float[] energy = new float[4096];
        int frames;
        long samples;
        float peak;
        int inputRate;
        int inputChannels;
        final HighBand band = new HighBand();
    }

    static Analysis analyse(File audio, int channel, Job job) throws IOException {
        Analysis a = new Analysis();
        final double[] acc = {0};
        final int[] inFrame = {0};
        int[] format = AudioStream.decode(audio, channel, (y, n) -> {
            if (job.isCancelled()) throw new CancellationException();
            for (int i = 0; i < n; i++) {
                float v = y[i];
                float abs = Math.abs(v);
                if (abs > a.peak) a.peak = abs;
                acc[0] += v * v;
                a.band.push(v);
                if (++inFrame[0] == FRAME) {
                    if (a.frames == a.energy.length) a.energy = Arrays.copyOf(a.energy, a.frames * 2);
                    a.energy[a.frames++] = (float) (acc[0] / FRAME);
                    acc[0] = 0;
                    inFrame[0] = 0;
                }
            }
            a.samples += n;
        });
        a.inputRate = format[0];
        a.inputChannels = format[1];
        return a;
    }

    private static float levelGain(float peak) {
        float gain = Math.min(0.89f / peak, 100f);
        return gain <= 1.05f ? 1f : gain;
    }

    private List<Piece> decodePieces(File audio, int channel, Analysis a, List<long[]> pieces, float gain, boolean[] leaked, Job job)
            throws IOException {
        List<Piece> out = new ArrayList<>();
        long longest = 0;
        for (long[] p : pieces) longest = Math.max(longest, p[1] - p[0]);
        final float[] buf = new float[(int) longest];
        final int[] index = {0};
        final long[] pos = {0};
        final int[] fill = {0};
        AudioStream.decode(audio, channel, (y, n) -> {
            int i = 0;
            while (i < n && index[0] < pieces.size()) {
                if (job.isCancelled()) throw new CancellationException();
                long[] p = pieces.get(index[0]);
                if (pos[0] < p[0]) {
                    int skip = (int) Math.min(n - i, p[0] - pos[0]);
                    i += skip;
                    pos[0] += skip;
                    continue;
                }
                int take = (int) Math.min(n - i, p[1] - pos[0]);
                for (int k = 0; k < take; k++) {
                    int frame = (int) ((pos[0] + k) / FRAME);
                    boolean muted = leaked != null && frame < leaked.length && leaked[frame];
                    buf[fill[0] + k] = muted ? 0f : y[i + k] * gain;
                }
                fill[0] += take;
                pos[0] += take;
                i += take;
                if (pos[0] >= p[1]) {
                    String t = recognize(buf, fill[0]);
                    if (!t.isEmpty()) out.add(new Piece(p[0], p[1], t));
                    job.onProgress(0.05f + 0.95f * pos[0] / Math.max(1, a.samples));
                    index[0]++;
                    fill[0] = 0;
                }
            }
        });

        if (index[0] < pieces.size() && fill[0] > 0) {
            long[] p = pieces.get(index[0]);
            String t = recognize(buf, fill[0]);
            if (!t.isEmpty()) out.add(new Piece(p[0], p[0] + fill[0], t));
        }
        return out;
    }

    private String recognize(float[] pcm, int n) {
        if (n < RATE / 10) return "";
        float[] samples = Arrays.copyOf(pcm, n);
        if (online != null) {
            OnlineStream s = online.createStream(beam ? hotwords : "");
            try {
                s.acceptWaveform(samples, RATE);
                s.acceptWaveform(new float[STREAMING_TAIL_SAMPLES], RATE);
                s.inputFinished();
                while (online.isReady(s)) online.decode(s);
                return online.getResult(s).getText().trim();
            } finally {
                s.release();
            }
        }
        OfflineStream s = offline.createStream();
        try {
            if (language != null) s.setOption("language", language);
            s.acceptWaveform(samples, RATE);
            offline.decode(s);
            return offline.getResult(s).getText().trim();
        } finally {
            s.release();
        }
    }

    static List<long[]> pieces(Analysis a) {
        return pieces(a, MIN_PIECE_SAMPLES, MAX_PIECE_SAMPLES);
    }

    static List<long[]> pieces(Analysis a, int minPieceSamples, int maxPieceSamples) {
        List<long[]> out = new ArrayList<>();
        int frames = a.frames;
        if (frames == 0) {
            out.add(new long[]{0, a.samples});
            return out;
        }
        float max = 0;
        for (int f = 0; f < frames; f++) max = Math.max(max, a.energy[f]);

        double threshold = Math.max(max * Math.pow(10, -35 / 10.0), SILENCE_FLOOR);

        List<Integer> cuts = new ArrayList<>();
        cuts.add(0);
        int f = 0;
        while (f < frames) {
            boolean quiet = a.energy[f] < threshold;
            int end = f;
            while (end < frames && (a.energy[end] < threshold) == quiet) end++;
            if (quiet && end - f >= MIN_PAUSE_FRAMES && f > 0 && end < frames) cuts.add((f + end) / 2);
            f = end;
        }
        cuts.add(frames);

        List<int[]> ranges = new ArrayList<>();
        for (int i = 0; i + 1 < cuts.size(); i++) {
            int from = cuts.get(i), to = cuts.get(i + 1);
            if (!ranges.isEmpty() && to - from < MIN_PIECE_FRAMES) ranges.get(ranges.size() - 1)[1] = to;
            else ranges.add(new int[]{from, to});
        }
        List<int[]> split = new ArrayList<>();
        for (int[] r : ranges) {
            int from = r[0], to = r[1];
            int start = from;
            while ((long) (to - start) * FRAME > maxPieceSamples) {
                int win = 30;
                int lo = start + minPieceSamples / FRAME;
                int hi = start + maxPieceSamples / FRAME - win;
                int best = hi;
                double bestE = Double.MAX_VALUE;
                for (int c = lo; c <= hi; c++) {
                    double e = 0;
                    for (int k = c; k < c + win; k++) e += a.energy[k];
                    if (e < bestE) {
                        bestE = e;
                        best = c;
                    }
                }
                int cut = best + win / 2;
                split.add(new int[]{start, cut});
                start = cut;
            }
            split.add(new int[]{start, to});
        }
        for (int[] r : split) {
            int from = r[0], to = r[1];
            while (from < to && a.energy[from] < threshold) from++;
            while (to > from && a.energy[to - 1] < threshold) to--;
            if (from >= to) continue;
            from = Math.max(r[0], from - MARGIN_FRAMES);
            to = Math.min(r[1], to + MARGIN_FRAMES);
            long end = to == frames ? a.samples : (long) to * FRAME;
            out.add(new long[]{(long) from * FRAME, end});
        }
        return out;
    }

    private void ensureLoaded(SpeechPack pack, SpeechModel m, String hotwords) {
        String dir = m.filesDir(root).getAbsolutePath();
        File vocab = new File(dir, "bpe.vocab");
        boolean wantBeam = m.engine == SpeechModel.Engine.STREAMING_ZIPFORMER && !hotwords.isEmpty() && vocab.isFile();
        language = pack.asrLanguage;
        this.hotwords = wantBeam ? hotwords : "";
        if (m == loaded && dir.equals(loadedDir) && wantBeam == beam) return;
        releaseSherpa();
        if (m.engine == SpeechModel.Engine.STREAMING_ZIPFORMER) {
            OnlineModelConfig mc = new OnlineModelConfig();
            mc.getTransducer().setEncoder(m.path(root, 0));
            mc.getTransducer().setDecoder(m.path(root, 1));
            mc.getTransducer().setJoiner(m.path(root, 2));
            mc.setTokens(m.path(root, 3));
            mc.setModelType("zipformer2");
            mc.setNumThreads(threads);
            OnlineRecognizerConfig c = new OnlineRecognizerConfig();
            c.setModelConfig(mc);
            c.setEnableEndpoint(false);
            if (wantBeam) {
                mc.setModelingUnit("bpe");
                mc.setBpeVocab(vocab.getAbsolutePath());
                c.setDecodingMethod("modified_beam_search");
                c.setMaxActivePaths(4);
                c.setHotwordsScore(1.5f);
            }
            online = new OnlineRecognizer(null, c);
        } else if (m.engine == SpeechModel.Engine.QWEN3_ASR) {
            OfflineModelConfig mc = new OfflineModelConfig();
            mc.setNumThreads(threads);
            OfflineQwen3AsrModelConfig q = mc.getQwen3Asr();
            q.setConvFrontend(m.path(root, 0));
            q.setEncoder(m.path(root, 1));
            q.setDecoder(m.path(root, 2));
            q.setTokenizer(new File(dir, "tokenizer").getAbsolutePath());
            q.setMaxTotalLen(QWEN3_MAX_TOTAL_LEN);
            q.setMaxNewTokens(QWEN3_MAX_NEW_TOKENS);
            OfflineRecognizerConfig c = new OfflineRecognizerConfig();
            c.setModelConfig(mc);
            offline = new OfflineRecognizer(null, c);
        } else {
            OfflineModelConfig mc = new OfflineModelConfig();
            mc.setNumThreads(threads);
            mc.getTransducer().setEncoder(m.path(root, 0));
            mc.getTransducer().setDecoder(m.path(root, 1));
            mc.getTransducer().setJoiner(m.path(root, 2));
            mc.setTokens(m.path(root, 3));
            mc.setModelType("nemo_transducer");
            OfflineRecognizerConfig c = new OfflineRecognizerConfig();
            c.setModelConfig(mc);
            offline = new OfflineRecognizer(null, c);
        }
        loaded = m;
        loadedDir = dir;
        beam = wantBeam;
    }

    void release() {
        releaseSherpa();
        TinyEngine.release();
    }

    private void releaseSherpa() {
        if (online != null) online.release();
        if (offline != null) offline.release();
        online = null;
        offline = null;
        loaded = null;
        loadedDir = null;
        beam = false;
    }
}
