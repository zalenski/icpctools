package audiolab;

/**
 * One-pole slew toward a target.
 * {@link #setTarget(double)} is safe to call while {@link #next()} or {@link #skip(int)} runs on the audio thread.
 * Those two methods do not allocate. The value starts at the initial target, so playback does not ramp up from zero.
 * A time constant of zero reaches the new target on the next step.
 */
public final class SmoothedParameter {
    private static final double SNAP = 1.0e-9;

    private final double coefficient;
    private volatile double target;
    private double current;

    /**
     * @param timeConstantSeconds seconds to move most of the way. Zero snaps.
     */
    public SmoothedParameter(double initial, double sampleRate, double timeConstantSeconds) {
        if (!Double.isFinite(initial)) {
            throw new IllegalArgumentException("initial value must be finite");
        }
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (!Double.isFinite(timeConstantSeconds) || timeConstantSeconds < 0.0) {
            throw new IllegalArgumentException("timeConstantSeconds must be >= 0");
        }
        this.target = initial;
        this.current = initial;
        if (timeConstantSeconds == 0.0) {
            this.coefficient = 1.0;
        } else {
            this.coefficient = 1.0 - Math.exp(-1.0 / (timeConstantSeconds * sampleRate));
        }
    }

    public void setTarget(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("value must be finite");
        }
        target = value;
    }

    /**
     * Sets the target and the current value together.
     * {@code current} is written first, then the volatile target, so a later {@link #next()} sees both.
     * Use this before the audio thread is inside {@link #next()} or {@link #skip(int)}.
     */
    public void snap(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("value must be finite");
        }
        current = value;
        target = value;
    }

    public double target() {
        return target;
    }

    /** Audio thread. The smoothed value, which may still be catching the target. */
    public double current() {
        return current;
    }

    /** Audio thread. One sample toward the target. */
    public double next() {
        double goal = target;
        if (current == goal) {
            return current;
        }
        double value = current + (goal - current) * coefficient;
        if (!Double.isFinite(value) || Math.abs(goal - value) <= SNAP) {
            value = goal;
        }
        current = value;
        return value;
    }

    /**
     * Audio thread. Advance {@code samples} steps without walking them one by one.
     * {@code samples == 0} leaves the value unchanged.
     */
    public double skip(int samples) {
        if (samples < 0) {
            throw new IllegalArgumentException("samples must be >= 0");
        }
        double goal = target;
        if (samples == 0 || current == goal) {
            return current;
        }
        double decay = Math.pow(1.0 - coefficient, samples);
        double value = goal + (current - goal) * decay;
        if (!Double.isFinite(value) || Math.abs(goal - value) <= SNAP) {
            value = goal;
        }
        current = value;
        return value;
    }
}
