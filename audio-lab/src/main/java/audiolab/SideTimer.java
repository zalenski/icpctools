package audiolab;

/**
 * Play time since the needle drop.
 * The window runs it only while LP is on and the player is going, so standby, an
 * unchecked LP box, and a pause do not use up the side.
 * {@link #setRunning(boolean)} and {@link #setSideSeconds(double)} are
 * safe to call from another thread.
 */
public final class SideTimer {
    /** About one side of a 12-inch LP. */
    public static final double LP_SIDE_SECONDS = 20.0 * 60.0;
    /** About one side of a 7-inch single. */
    public static final double SINGLE_SIDE_SECONDS = 4.5 * 60.0;

    private final NanoClock clock;
    private double sideSeconds;
    private long accumulatedNanos;
    private long runningSince = -1L;

    public SideTimer(NanoClock clock) {
        this(clock, LP_SIDE_SECONDS);
    }

    public SideTimer(NanoClock clock, double sideSeconds) {
        if (clock == null) {
            throw new IllegalArgumentException("clock");
        }
        this.clock = clock;
        setSideSeconds(sideSeconds);
    }

    public synchronized void setSideSeconds(double sideSeconds) {
        if (!Double.isFinite(sideSeconds) || sideSeconds <= 0.0) {
            throw new IllegalArgumentException("sideSeconds");
        }
        this.sideSeconds = sideSeconds;
    }

    public synchronized double sideSeconds() {
        return sideSeconds;
    }

    /**
     * Starts a new side at zero and stopped. The next {@link #setRunning(boolean)}
     * {@code true} is when play time begins.
     */
    public synchronized void reset() {
        accumulatedNanos = 0L;
        runningSince = -1L;
    }

    public synchronized void setRunning(boolean running) {
        long now = clock.nanoTime();
        if (running) {
            if (runningSince < 0L) {
                runningSince = now;
            }
            return;
        }
        if (runningSince >= 0L) {
            long delta = now - runningSince;
            if (delta > 0L) {
                accumulatedNanos += delta;
            }
            runningSince = -1L;
        }
    }

    public synchronized double elapsedSeconds() {
        long total = accumulatedNanos;
        if (runningSince >= 0L) {
            long delta = clock.nanoTime() - runningSince;
            if (delta > 0L) {
                total += delta;
            }
        }
        return total / 1_000_000_000.0;
    }

    public synchronized boolean expired() {
        return elapsedSeconds() >= sideSeconds;
    }
}
