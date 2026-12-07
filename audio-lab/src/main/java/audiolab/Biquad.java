package audiolab;

/**
 * One channel of a biquad, transposed direct form II.
 * Coefficients follow the Audio EQ Cookbook with a0 divided out:
 * {@code y = b0*x + z1}, {@code z1 = b1*x - a1*y + z2}, {@code z2 = b2*x - a2*y}.
 * Use this from the audio thread. {@link #process(float)} does not allocate.
 * State smaller than 1e-15 is flushed so a silent input cannot sit in the subnormal range.
 */
public final class Biquad {
    private static final double FLUSH = 1.0e-15;
    private static final double TWO_PI = Math.PI * 2.0;

    private double b0 = 1.0;
    private double b1;
    private double b2;
    private double a1;
    private double a2;
    private double z1;
    private double z2;

    public void setLowPass(double sampleRate, double frequencyHz, double q) {
        double w0 = radians(sampleRate, frequencyHz, q);
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2.0 * q);
        double oneMinusCos = 1.0 - cos;
        assign(oneMinusCos * 0.5, oneMinusCos, oneMinusCos * 0.5, 1.0 + alpha, -2.0 * cos, 1.0 - alpha);
    }

    /**
     * Peaking cut or boost. {@code gainDb} is the level at {@code frequencyHz}; a negative value is a notch.
     * State is kept, so deepening the cut while audio runs does not clear the filter.
     */
    public void setPeak(double sampleRate, double frequencyHz, double q, double gainDb) {
        if (!Double.isFinite(gainDb)) {
            throw new IllegalArgumentException("gainDb");
        }
        double w0 = radians(sampleRate, frequencyHz, q);
        double cos = Math.cos(w0);
        double a = Math.pow(10.0, gainDb / 40.0);
        double alpha = Math.sin(w0) / (2.0 * q);
        assign(1.0 + (alpha * a), -2.0 * cos, 1.0 - (alpha * a), 1.0 + (alpha / a), -2.0 * cos, 1.0 - (alpha / a));
    }

    public void setHighPass(double sampleRate, double frequencyHz, double q) {
        double w0 = radians(sampleRate, frequencyHz, q);
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2.0 * q);
        double onePlusCos = 1.0 + cos;
        assign(onePlusCos * 0.5, -onePlusCos, onePlusCos * 0.5, 1.0 + alpha, -2.0 * cos, 1.0 - alpha);
    }

    /**
     * Coefficients with a0 already divided out. State is kept, so a live update does not clear the filter.
     */
    public void setCoefficients(double b0, double b1, double b2, double a1, double a2) {
        if (!Double.isFinite(b0) || !Double.isFinite(b1) || !Double.isFinite(b2) || !Double.isFinite(a1) || !Double.isFinite(a2)) {
            throw new IllegalArgumentException("coefficients must be finite");
        }
        this.b0 = b0;
        this.b1 = b1;
        this.b2 = b2;
        this.a1 = a1;
        this.a2 = a2;
    }

    public void reset() {
        z1 = 0.0;
        z2 = 0.0;
    }

    public float process(float input) {
        double x = input;
        double y = (b0 * x) + z1;
        z1 = (b1 * x) - (a1 * y) + z2;
        z2 = (b2 * x) - (a2 * y);
        if (z1 > -FLUSH && z1 < FLUSH) {
            z1 = 0.0;
        }
        if (z2 > -FLUSH && z2 < FLUSH) {
            z2 = 0.0;
        }
        if (y > -FLUSH && y < FLUSH) {
            return 0.0f;
        }
        return (float) y;
    }

    private static double radians(double sampleRate, double frequencyHz, double q) {
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (!Double.isFinite(frequencyHz) || frequencyHz <= 0.0 || frequencyHz >= sampleRate * 0.5) {
            throw new IllegalArgumentException("frequencyHz must be in (0, Nyquist)");
        }
        if (!Double.isFinite(q) || q <= 0.0) {
            throw new IllegalArgumentException("q must be positive");
        }
        return TWO_PI * frequencyHz / sampleRate;
    }

    private void assign(double b0, double b1, double b2, double a0, double a1, double a2) {
        double inv = 1.0 / a0;
        this.b0 = b0 * inv;
        this.b1 = b1 * inv;
        this.b2 = b2 * inv;
        this.a1 = a1 * inv;
        this.a2 = a2 * inv;
    }
}
