package audiolab;

/**
 * Extra listening time chosen on the Play time slider.
 * While {@link #holding()} is true, a side end and an album change are left alone.
 * At zero the usual rules apply again. This clock does not reset the side timer.
 */
public final class PlayTime {
    /** The slider's upper end. */
    public static final int MAX_HOURS = 7;
    public static final int MAX_MINUTES = MAX_HOURS * 60;
    /** How often the slider is drawn back down toward zero. */
    public static final int REFRESH_MILLIS = 3_000;
    private static final long MINUTE_NANOS = 60L * 1_000_000_000L;

    private final NanoClock clock;
    private long durationNanos;
    private long startedNanos = -1L;

    public PlayTime(NanoClock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("clock");
        }
        this.clock = clock;
    }

    /**
     * Starts a countdown of {@code minutes}, measured from now.
     * Zero clears it, which is the usual LP behaviour.
     */
    public synchronized void setMinutes(int minutes) {
        if (minutes < 0 || minutes > MAX_MINUTES) {
            throw new IllegalArgumentException("minutes");
        }
        if (minutes == 0) {
            durationNanos = 0L;
            startedNanos = -1L;
            return;
        }
        durationNanos = minutes * MINUTE_NANOS;
        startedNanos = clock.nanoTime();
    }

    /**
     * True while the countdown set by the slider has not reached zero.
     */
    public synchronized boolean holding() {
        return remainingNanos() > 0L;
    }

    /**
     * Whole minutes still to go, rounded up, so the slider stays put until a minute ends.
     */
    public synchronized int remainingMinutes() {
        long nanos = remainingNanos();
        if (nanos <= 0L) {
            return 0;
        }
        long minutes = (nanos + MINUTE_NANOS - 1L) / MINUTE_NANOS;
        if (minutes > MAX_MINUTES) {
            return MAX_MINUTES;
        }
        return (int) minutes;
    }

    /**
     * Remaining time as {@code h:mm}.
     */
    public static String text(int minutes) {
        int shown = minutes;
        if (shown < 0) {
            shown = 0;
        }
        int hours = shown / 60;
        int rest = shown % 60;
        if (rest < 10) {
            return hours + ":0" + rest;
        }
        return hours + ":" + rest;
    }

    private long remainingNanos() {
        if (startedNanos < 0L || durationNanos <= 0L) {
            return 0L;
        }
        long elapsed = clock.nanoTime() - startedNanos;
        if (elapsed < 0L) {
            elapsed = 0L;
        }
        long left = durationNanos - elapsed;
        if (left < 0L) {
            return 0L;
        }
        return left;
    }
}
