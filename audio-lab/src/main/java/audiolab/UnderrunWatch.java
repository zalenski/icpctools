package audiolab;

/**
 * Counts an underrun when a playback buffer is empty, then raises that output's fill target.
 * Empty means the raw fill is at or under {@link #NEAR_ZERO_MILLIS}, or the line reports itself starved.
 * One dry spell counts once. The next count waits until the fill has recovered.
 * {@link #observe} does not allocate.
 */
public final class UnderrunWatch {
    /** At or under this, the buffer counts as empty. */
    public static final double NEAR_ZERO_MILLIS = 1.0;
    /** Above this, and not starved, the output can underrun again. */
    public static final double RECOVER_MILLIS = 5.0;
    /** How far one underrun moves the fill target. */
    public static final double STEP_MILLIS = 10.0;

    private final FillController controller;
    private final UnderrunLog log;
    private final double maxMillis;
    private boolean dry;

    public UnderrunWatch(FillController controller, UnderrunLog log, double maxMillis) {
        if (controller == null || log == null) {
            throw new IllegalArgumentException("underrun");
        }
        if (!Double.isFinite(maxMillis) || maxMillis < 0.0) {
            throw new IllegalArgumentException("maxMillis");
        }
        this.controller = controller;
        this.log = log;
        this.maxMillis = maxMillis;
    }

    public UnderrunLog log() {
        return log;
    }

    public long count() {
        return log.count();
    }

    /**
     * Audio thread.
     * {@code epochMillis} is the wall time of this block. {@code rawFillMillis} is the unsmoothed level.
     *
     * @return true when this call counted a new underrun
     */
    public boolean observe(double rawFillMillis, boolean starved, long epochMillis) {
        boolean empty = starved;
        if (Double.isFinite(rawFillMillis) && rawFillMillis <= NEAR_ZERO_MILLIS) {
            empty = true;
        }
        if (!empty) {
            if (!starved && Double.isFinite(rawFillMillis) && rawFillMillis >= RECOVER_MILLIS) {
                dry = false;
            }
            return false;
        }
        if (dry) {
            return false;
        }
        dry = true;
        log.note(epochMillis, rawFillMillis);
        controller.raiseTarget(STEP_MILLIS, maxMillis);
        return true;
    }
}
