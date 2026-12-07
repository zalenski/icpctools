package audiolab;

/**
 * One VU needle, as a damped second-order movement.
 * A step reaches 99% of the new deflection in {@link #RISE_SECONDS} and overshoots by about 1.2%,
 * inside the IEC 60268-17 window of 1% to 1.5%. The window thread calls {@link #step(double, double)}.
 * The audio thread does not.
 */
public final class VuNeedle {
    /** 0 VU, for a sine at this RMS. */
    public static final double REFERENCE_DBFS = -18.0;
    /** Time for a step to reach 99% of its new deflection. */
    public static final double RISE_SECONDS = 0.300;
    /**
     * Damping ratio. Chosen so the overshoot is about 1.2%.
     */
    public static final double DAMPING = 0.815263750253;
    /**
     * Natural frequency in radians per second, so {@link #RISE_SECONDS} lands on 99%.
     */
    public static final double NATURAL_RADIANS = 13.597198260488;

    private static final double WD = NATURAL_RADIANS * Math.sqrt(1.0 - DAMPING * DAMPING);
    private static final double DECAY = DAMPING * NATURAL_RADIANS;

    private double position;
    private double velocity;

    public double position() {
        return position;
    }

    /**
     * Advance the movement toward {@code target} over {@code seconds}.
     * {@code target} is a linear deflection, where {@code 1} is the 0 VU mark.
     * The step is the exact solution for a constant target, so a 60 fps tick stays on the spec.
     */
    public void step(double target, double seconds) {
        if (!Double.isFinite(target)) {
            throw new IllegalArgumentException("target");
        }
        if (!Double.isFinite(seconds) || seconds < 0.0) {
            throw new IllegalArgumentException("seconds");
        }
        if (seconds == 0.0) {
            return;
        }
        double error = position - target;
        double pace = velocity;
        double decay = Math.exp(-DECAY * seconds);
        double cosine = Math.cos(WD * seconds);
        double sine = Math.sin(WD * seconds);
        double swing = (pace + DECAY * error) / WD;
        double nextError = decay * (error * cosine + swing * sine);
        double nextPace = decay * ((-DECAY * error + swing * WD) * cosine + (-DECAY * swing - error * WD) * sine);
        position = nextError + target;
        velocity = nextPace;
    }
}
