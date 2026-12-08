package audiolab;

/**
 * Steers a resampling ratio so one output buffer stays near a target fill.
 * The command is proportional to the fill error, plus a slow integral, then clamped to
 * ±{@link DriftResampler#MAX_PPM} and slewed. The slew is what keeps a correction from clicking.
 * {@link #nextPpm} does not allocate.
 */
public final class FillController {
    /** Parts per million commanded for each millisecond the buffer is below the target. */
    public static final double DEFAULT_KP = 200.0;
    /** Parts per million per millisecond of error, accumulated per second. */
    public static final double DEFAULT_KI = 40.0;
    /** Largest change of the applied ratio, in parts per million per second. */
    public static final double DEFAULT_SLEW_PPM_PER_SECOND = 200.0;

    private final double sampleRate;
    private volatile double targetMillis;
    private final double kp;
    private final double ki;
    private final double slewPerSecond;
    private volatile boolean enabled = true;
    private double ppm;
    private double integral;

    public FillController(double sampleRate, double targetMillis) {
        this(sampleRate, targetMillis, DEFAULT_KP, DEFAULT_KI, DEFAULT_SLEW_PPM_PER_SECOND);
    }

    public FillController(double sampleRate, double targetMillis, double kp, double ki, double slewPerSecond) {
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (!Double.isFinite(targetMillis) || targetMillis < 0.0) {
            throw new IllegalArgumentException("targetMillis must be >= 0");
        }
        if (!Double.isFinite(kp) || kp < 0.0 || !Double.isFinite(ki) || ki < 0.0) {
            throw new IllegalArgumentException("gains");
        }
        if (!Double.isFinite(slewPerSecond) || slewPerSecond < 0.0) {
            throw new IllegalArgumentException("slew");
        }
        this.sampleRate = sampleRate;
        this.targetMillis = targetMillis;
        this.kp = kp;
        this.ki = ki;
        this.slewPerSecond = slewPerSecond;
    }

    public double targetMillis() {
        return targetMillis;
    }

    /**
     * Audio thread. Moves the fill target up by {@code stepMillis}, and not past {@code maxMillis}.
     * Does not allocate.
     */
    public void raiseTarget(double stepMillis, double maxMillis) {
        if (!Double.isFinite(stepMillis) || stepMillis < 0.0) {
            throw new IllegalArgumentException("stepMillis");
        }
        if (!Double.isFinite(maxMillis) || maxMillis < 0.0) {
            throw new IllegalArgumentException("maxMillis");
        }
        double next = targetMillis + stepMillis;
        if (next > maxMillis) {
            next = maxMillis;
        }
        targetMillis = next;
    }

    /** When false, the applied ratio slews back to 0 ppm. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    /** Applied ratio, in parts per million. Positive writes more frames than it reads. */
    public double ppm() {
        return ppm;
    }

    /**
     * Audio thread. {@code fillMillis} is the smoothed buffer level.
     * {@code frames} is the input block length, which sets how far the ratio may move.
     */
    public double nextPpm(double fillMillis, int frames) {
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        double dt = frames / sampleRate;
        double target = 0.0;
        if (enabled && Double.isFinite(fillMillis)) {
            double error = targetMillis - fillMillis;
            integral += error * dt;
            double raw = kp * error + ki * integral;
            double clamped = raw;
            if (clamped > DriftResampler.MAX_PPM) {
                clamped = DriftResampler.MAX_PPM;
            }
            if (clamped < -DriftResampler.MAX_PPM) {
                clamped = -DriftResampler.MAX_PPM;
            }
            if (clamped != raw && ((error > 0.0 && raw > 0.0) || (error < 0.0 && raw < 0.0))) {
                integral -= error * dt;
            }
            target = clamped;
        } else {
            integral = 0.0;
        }
        double maxStep = slewPerSecond * dt;
        double delta = target - ppm;
        if (delta > maxStep) {
            delta = maxStep;
        }
        if (delta < -maxStep) {
            delta = -maxStep;
        }
        ppm += delta;
        if (ppm > DriftResampler.MAX_PPM) {
            ppm = DriftResampler.MAX_PPM;
        }
        if (ppm < -DriftResampler.MAX_PPM) {
            ppm = -DriftResampler.MAX_PPM;
        }
        return ppm;
    }
}
