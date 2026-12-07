package audiolab;

/**
 * How much audio is still waiting in an output line, in milliseconds.
 * Fill is frames written minus {@code getLongFramePosition()}, divided by the sample rate.
 * {@link #observe} smooths that reading and does not allocate.
 */
public final class BufferFill {
    /** Smooths the bursty frame position without hiding a real drift of the level. */
    public static final double DEFAULT_SMOOTH_SECONDS = 0.4;

    private final double smoothSeconds;
    private double raw = Double.NaN;
    private double smoothed = Double.NaN;

    public BufferFill() {
        this(DEFAULT_SMOOTH_SECONDS);
    }

    public BufferFill(double smoothSeconds) {
        if (!Double.isFinite(smoothSeconds) || smoothSeconds < 0.0) {
            throw new IllegalArgumentException("smoothSeconds must be >= 0");
        }
        this.smoothSeconds = smoothSeconds;
    }

    /**
     * Milliseconds still queued. A negative value means the device has run ahead of the writes.
     */
    public static double millis(long written, long played, double sampleRate) {
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        return (written - played) * 1000.0 / sampleRate;
    }

    /**
     * Audio thread. {@code dtSeconds} is the time since the previous observation.
     * Zero, or the first call, snaps to the raw level.
     */
    public void observe(long written, long played, double sampleRate, double dtSeconds) {
        if (!Double.isFinite(dtSeconds) || dtSeconds < 0.0) {
            throw new IllegalArgumentException("dtSeconds must be >= 0");
        }
        double next = millis(written, played, sampleRate);
        raw = next;
        if (Double.isNaN(smoothed) || smoothSeconds == 0.0 || dtSeconds == 0.0) {
            smoothed = next;
            return;
        }
        double alpha = 1.0 - Math.exp(-dtSeconds / smoothSeconds);
        smoothed = smoothed + alpha * (next - smoothed);
    }

    /** Smoothed level. NaN until the first observation. */
    public double millis() {
        return smoothed;
    }

    /** Most recent unsmoothed level. NaN until the first observation. */
    public double rawMillis() {
        return raw;
    }
}
