package audiolab;

/**
 * Counts a capture overflow when the input line is about to drop samples.
 * Just before a read, a line buffer at or above {@link #FULL_PERCENT}, or a capture
 * position that jumps more than {@link #GAP_FRAMES} past the frames already read,
 * starts one spell. Further loss in that spell updates the same count.
 * The next spell waits until the buffer is under {@link #RECOVER_PERCENT} and the gap has settled.
 * The first reading only sets the position baseline, except a buffer that is already full.
 * The frames-lost estimate is that position gap. A full buffer with no gap estimates zero.
 * {@link #observe} does not allocate.
 */
public final class CaptureOverflow {
    /** At or above this percent of the line buffer, the next captured frame is likely dropped. */
    public static final int FULL_PERCENT = 95;
    /** At or above this percent, a spell is still the same overflow. */
    public static final int RECOVER_PERCENT = 50;
    /**
     * The capture position may lead the readable bytes by this many frames without counting a loss.
     * A larger jump is frames the device captured that are neither queued nor read.
     */
    public static final int GAP_FRAMES = 64;

    private final OverflowLog log;
    private final double sampleRate;
    private final int frameBytes;
    private boolean primed;
    private boolean hot;
    private long accounted;

    public CaptureOverflow(OverflowLog log, double sampleRate, int frameBytes) {
        if (log == null) {
            throw new IllegalArgumentException("log");
        }
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate");
        }
        if (frameBytes <= 0) {
            throw new IllegalArgumentException("frameBytes");
        }
        this.log = log;
        this.sampleRate = sampleRate;
        this.frameBytes = frameBytes;
    }

    public OverflowLog log() {
        return log;
    }

    public long count() {
        return log.count();
    }

    /**
     * Audio thread, just before reading the line.
     * {@code framesRead} includes frames already pulled into the caller's accumulator.
     *
     * @return frames lost when this call starts a spell, otherwise 0
     */
    public long observe(
            int availableBytes,
            int bufferBytes,
            long framePosition,
            long framesRead,
            long epochMillis) {
        int available = availableBytes;
        if (available < 0) {
            available = 0;
        }
        int buffer = bufferBytes;
        if (buffer < 0) {
            buffer = 0;
        }
        long position = framePosition;
        if (position < 0L) {
            position = 0L;
        }
        long read = framesRead;
        if (read < 0L) {
            read = 0L;
        }
        int queuedFrames = 0;
        if (frameBytes > 0) {
            queuedFrames = available / frameBytes;
        }
        long unexplained = position - read - queuedFrames;
        if (unexplained < 0L) {
            unexplained = 0L;
        }
        boolean nearFull = false;
        if (buffer > 0) {
            nearFull = (long) available * 100L >= (long) buffer * (long) FULL_PERCENT;
        }
        if (!primed) {
            primed = true;
            accounted = unexplained;
            if (nearFull) {
                hot = true;
                log.note(epochMillis, 0L, fillMillis(queuedFrames));
            }
            return 0L;
        }
        long newly = unexplained - accounted;
        if (newly < 0L) {
            newly = 0L;
        }
        boolean gap = newly > (long) GAP_FRAMES;
        boolean crowded = false;
        if (buffer > 0) {
            crowded = (long) available * 100L >= (long) buffer * (long) RECOVER_PERCENT;
        }
        accounted = unexplained;
        if (!nearFull && !gap) {
            if (!crowded) {
                hot = false;
            }
            return 0L;
        }
        long lost = 0L;
        if (gap) {
            lost = newly;
        }
        if (hot) {
            if (lost > 0L) {
                log.addLost(lost);
            }
            return 0L;
        }
        hot = true;
        log.note(epochMillis, lost, fillMillis(queuedFrames));
        return lost;
    }

    private double fillMillis(int queuedFrames) {
        return queuedFrames * 1000.0 / sampleRate;
    }
}
