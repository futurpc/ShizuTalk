package app.shizutalk.transcription;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import app.shizutalk.BuildConfig;

final class AudioStream {
    static final int RATE = 16000;
    private static final String TAG = "ShizuTalkSpeech";

    interface Fault {
        boolean corrupt(int attempt, long packet);
    }

    static volatile Fault fault;

    private AudioStream() {
    }

    private static final class State {
        StreamingResampler resampler;
        float[] mono = new float[8192];
        byte[] copy = new byte[16384];
        long emitted;
        int rate;
        int channels;
    }

    private static final class SinkFailed extends RuntimeException {
        SinkFailed(RuntimeException cause) {
            super(cause);
        }
    }

    static int[] decode(File file, StreamingResampler.Sink sink) throws IOException {
        return decode(file, -1, sink);
    }

    static int[] decode(File file, int channel, StreamingResampler.Sink sink) throws IOException {
        State state = new State();
        for (int attempt = 0; ; attempt++) {
            try {
                pass(file, channel, sink, state, attempt);
                if (state.resampler != null) {
                    try {
                        state.resampler.finish(sink);
                    } catch (RuntimeException e) {
                        throw new SinkFailed(e);
                    }
                }
                return new int[]{state.rate, state.channels};
            } catch (SinkFailed e) {
                throw (RuntimeException) e.getCause();
            } catch (IllegalStateException e) {
                Log.w(TAG, "decoder failed on attempt " + (attempt + 1) + " after " + state.emitted + " frames of " + file.getName() + ": " + describe(e), e);
                if (!Resume.again(attempt)) throw new UnreadableAudio(e);
                SystemClock.sleep(Resume.pauseMs(attempt));
            } catch (IllegalArgumentException e) {
                Log.w(TAG, "could not read " + file.getName() + ": " + describe(e), e);
                throw new UnreadableAudio(e);
            }
        }
    }

    private static String describe(Throwable e) {
        if (e instanceof MediaCodec.CodecException) {
            MediaCodec.CodecException c = (MediaCodec.CodecException) e;
            return "CodecException code=" + c.getErrorCode() + " transient=" + c.isTransient() + " recoverable=" + c.isRecoverable()
                    + " info=" + c.getDiagnosticInfo();
        }
        return e.toString();
    }

    private static MediaCodec decoderFor(String mime) throws IOException {
        try {
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (info.isEncoder() || info.isAlias() || !info.isSoftwareOnly()) continue;
                for (String type : info.getSupportedTypes()) {
                    if (type.equalsIgnoreCase(mime)) return MediaCodec.createByCodecName(info.getName());
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "no software decoder for " + mime + ": " + e);
        }
        return MediaCodec.createDecoderByType(mime);
    }

    private static void pass(File file, int channel, StreamingResampler.Sink sink, State state, int attempt) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            try {
                extractor.setDataSource(file.getAbsolutePath());
            } catch (IOException e) {
                Log.w(TAG, "could not open " + file.getName() + ": " + e);
                throw new UnreadableAudio(e);
            }
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    format = f;
                    break;
                }
            }
            if (track < 0) throw new UnreadableAudio(new IOException("No audio track"));
            extractor.selectTrack(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                    ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
            if (state.resampler == null) {
                state.rate = rate;
                state.channels = channels;
            }

            try {
                codec = decoderFor(mime);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            codec.configure(format, null, null, 0);
            codec.start();

            Fault injected = BuildConfig.DEBUG ? fault : null;
            long packet = 0;
            long seen = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            while (!outputDone) {
                if (!inputDone) {
                    int in = codec.dequeueInputBuffer(10_000);
                    if (in >= 0) {
                        ByteBuffer buf = codec.getInputBuffer(in);
                        int n = buf == null ? -1 : extractor.readSampleData(buf, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            if (injected != null && injected.corrupt(attempt, packet)) {
                                buf.clear();
                                buf.put((byte) 0xFF).put((byte) 0x00);
                                n = 2;
                            }
                            codec.queueInputBuffer(in, 0, n, extractor.getSampleTime(), 0);
                            extractor.advance();
                            packet++;
                        }
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 10_000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING);
                    }
                    if (state.resampler == null) {
                        state.rate = rate;
                        state.channels = channels;
                    }
                } else if (out >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(out);
                    int take = 0;
                    if (ob != null && info.size > 0) {
                        int bytesPerSample = encoding == AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2;
                        int width = Math.max(1, channels);
                        int frames = info.size / (bytesPerSample * width);
                        int skip = Resume.skip(state.emitted, seen, frames);
                        seen += frames;
                        take = frames - skip;
                        if (take > 0) {
                            int bytes = take * bytesPerSample * width;
                            if (state.copy.length < bytes) state.copy = new byte[bytes];
                            ob.limit(info.offset + frames * bytesPerSample * width);
                            ob.position(info.offset + skip * bytesPerSample * width);
                            ob.get(state.copy, 0, bytes);
                            if (state.mono.length < take) state.mono = new float[take];
                            toMono(ByteBuffer.wrap(state.copy, 0, bytes).order(ByteOrder.nativeOrder()), encoding, width, channel, state.mono, take);
                        }
                    }
                    boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(out, false);
                    if (take > 0) {
                        if (state.resampler == null) state.resampler = new StreamingResampler(rate, RATE);
                        try {
                            state.resampler.push(state.mono, take, sink);
                        } catch (RuntimeException e) {
                            throw new SinkFailed(e);
                        }
                        state.emitted += take;
                    }
                    if (end) outputDone = true;
                }
            }
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (IllegalStateException ignored) {
                }
                codec.release();
            }
            extractor.release();
        }
    }

    private static void toMono(ByteBuffer pcm, int encoding, int channels, int channel, float[] out, int frames) {
        boolean one = channel >= 0 && channel < channels && channels > 1;
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
            FloatBuffer fb = pcm.asFloatBuffer();
            for (int i = 0; i < frames; i++) {
                float sum = 0;
                for (int c = 0; c < channels; c++) {
                    float v = fb.get();
                    if (!one || c == channel) sum += v;
                }
                out[i] = one ? sum : sum / channels;
            }
        } else {
            ShortBuffer sb = pcm.asShortBuffer();
            for (int i = 0; i < frames; i++) {
                int sum = 0;
                for (int c = 0; c < channels; c++) {
                    short v = sb.get();
                    if (!one || c == channel) sum += v;
                }
                out[i] = one ? sum / 32768f : sum / (32768f * channels);
            }
        }
    }
}
