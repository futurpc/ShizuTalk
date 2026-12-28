package app.shizutalk.transcription;

final class HighBand {
    private static final double B0 = 0.2376439943851075;
    private static final double B1 = -0.475287988770215;
    private static final double B2 = 0.2376439943851075;
    private static final double A1 = 0.23039625268721667;
    private static final double A2 = 0.1809722302276467;
    private static final int STAGES = 4;

    private final double[] state = new double[4 * STAGES];
    private double total;
    private double high;

    void push(float v) {
        double h = v;
        for (int k = 0; k < state.length; k += 4) {
            double y = B0 * h + B1 * state[k] + B2 * state[k + 1] - A1 * state[k + 2] - A2 * state[k + 3];
            state[k + 1] = state[k];
            state[k] = h;
            state[k + 3] = state[k + 2];
            state[k + 2] = y;
            h = y;
        }
        total += (double) v * v;
        high += h * h;
    }

    double db() {
        return 10 * Math.log10(Math.max(high, 1e-12) / Math.max(total, 1e-12));
    }
}
