package audiolab;

/**
 * Counts two capture problems just before a read.
 * A line buffer at or above {@link #FULL_PERCENT}, with no position gap, is a capture full:
 * Java Sound may have dropped samples without moving the frame position.
 * A capture position that jumps more than {@link #GAP_FRAMES} past the frames already read
 * is a capture gap, and the jump is the frames lost.
 * A read that is both is a gap.
 * Each kind is its own spell. Further loss in a gap updates that gap's line.
 * A full spell lasts until the buffer is under {@link #RECOVER_PERCENT}.
 * A gap spell lasts until the position settles.
 * The first reading only sets the position baseline, except a buffer that is already full.
 * {@link #observe} does not allocate.
 */
public final class CaptureOverflow {
    /** At or above this percent of the line buffer, the next captured frame is likely dropped. */
    public static final int FULL_PERCENT = 95;
    /** At or above this percent, a capture-full spell is still the same one. */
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
    private boolean fullHot;
    private boolean gapHot;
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

    public long fullCount() {
        return log.fullCount();
    }

    public long gapCount() {
        return log.gapCount();
    }

    /**
     * Drops the position baseline and any open spell.
     * Counts already stored stay. The next {@link #observe} is a first reading.
     */
    public void reset() {
        primed = false;
        fullHot = false;
        gapHot = false;
        accounted = 0L;
    }

    /**
     * Audio thread, just before reading the line.
     * {@code framesRead} includes frames already pulled into the caller's accumulator.
     *
     * @return frames lost when this call starts a capture gap, otherwise 0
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
                fullHot = true;
                log.noteFull(epochMillis, fillMillis(queuedFrames));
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
        if (gap) {
            long started = 0L;
            if (gapHot) {
                log.addLost(newly);
            } else {
                gapHot = true;
                log.noteGap(epochMillis, newly, fillMillis(queuedFrames));
                started = newly;
            }
            if (!nearFull && !crowded) {
                fullHot = false;
            }
            return started;
        }
        gapHot = false;
        if (nearFull) {
            if (!fullHot) {
                fullHot = true;
                log.noteFull(epochMillis, fillMillis(queuedFrames));
            }
            return 0L;
        }
        if (!crowded) {
            fullHot = false;
        }
        return 0L;
    }

    private double fillMillis(int queuedFrames) {
        return queuedFrames * 1000.0 / sampleRate;
    }
}
