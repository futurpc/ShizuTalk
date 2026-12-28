package app.shizutalk.transcription;

final class StreamingResampler {
    interface Sink {
        void accept(float[] y, int n);
    }

    private static final int HALF_TAPS = 16;

    private final boolean passthrough;
    private final int up;
    private final int down;
    private final int half;
    private final int taps;
    private final float[][] table;

    private float[] buf = new float[16384];
    private int bufLen;
    private long bufStart;
    private long inTotal;
    private long outIndex;
    private final float[] out = new float[4096];

    StreamingResampler(int inRate, int outRate) {
        passthrough = inRate == outRate;
        int g = gcd(inRate, outRate);
        up = outRate / g;
        down = inRate / g;
        double ratio = (double) inRate / outRate;
        double cutoff = Math.min(1.0, 1.0 / ratio) * 0.95;
        half = (int) Math.ceil(HALF_TAPS * Math.max(1.0, ratio));
        taps = 2 * half;
        if (passthrough) {
            table = null;
            return;
        }

        table = new float[up][taps];
        for (int p = 0; p < up; p++) {
            double frac = p / (double) up;
            double sum = 0;
            for (int j = 0; j < taps; j++) {
                double d = frac + half - 1 - j;
                double x0 = d * cutoff;
                double sinc = x0 == 0 ? 1.0 : Math.sin(Math.PI * x0) / (Math.PI * x0);
                double w = 0.5 + 0.5 * Math.cos(Math.PI * d / (half + 1));
                double h = sinc * w;
                table[p][j] = (float) h;
                sum += h;
            }
            for (int j = 0; j < taps; j++) table[p][j] /= (float) sum;
        }
    }

    void push(float[] x, int n, Sink sink) {
        if (n <= 0) return;
        if (passthrough) {
            sink.accept(x, n);
            return;
        }
        if (bufLen + n > buf.length) {
            buf = java.util.Arrays.copyOf(buf, Math.max(buf.length * 2, bufLen + n));
        }
        System.arraycopy(x, 0, buf, bufLen, n);
        bufLen += n;
        inTotal += n;
        drain(sink, false);
    }

    void finish(Sink sink) {
        if (!passthrough) drain(sink, true);
    }

    private void drain(Sink sink, boolean finished) {
        long outLimit = finished ? inTotal * up / down : Long.MAX_VALUE;
        int m = 0;
        while (outIndex < outLimit) {
            long pos = outIndex * down;
            long c = pos / up;
            if (!finished && c + half >= inTotal) break;
            float[] h = table[(int) (pos % up)];
            long k0 = c - half + 1;
            float acc = 0;
            if (k0 >= bufStart && k0 + taps <= inTotal) {
                int base = (int) (k0 - bufStart);
                for (int j = 0; j < taps; j++) acc += buf[base + j] * h[j];
            } else {
                for (int j = 0; j < taps; j++) {
                    long k = k0 + j;
                    if (k >= bufStart && k < inTotal) acc += buf[(int) (k - bufStart)] * h[j];
                }
            }
            out[m++] = acc;
            outIndex++;
            if (m == out.length) {
                sink.accept(out, m);
                m = 0;
            }
        }
        if (m > 0) sink.accept(out, m);

        long keepFrom = outIndex * down / up - half + 1;
        if (keepFrom > bufStart) {
            int drop = (int) Math.min(keepFrom - bufStart, bufLen);
            System.arraycopy(buf, drop, buf, 0, bufLen - drop);
            bufLen -= drop;
            bufStart += drop;
        }
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }
}
