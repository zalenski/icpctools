package audiolab;

import java.io.PrintStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Capture-overflow notes.
 * {@link #note} and {@link #addLost} are the audio thread: they store numbers and do not allocate.
 * {@link #drain} prints those lines. A full ring drops the line and still counts the overflow.
 * Extra frames lost in the same spell are added to the line that is still stored.
 */
public final class OverflowLog {
    public static final int CAPACITY = 32;

    private final long[] whenMillis = new long[CAPACITY];
    private final long[] lostFrames = new long[CAPACITY];
    private final double[] fillMillis = new double[CAPACITY];
    private int stored;
    private int dropped;
    private int spell = -1;
    private long count;

    /** Audio thread. Starts one overflow. */
    public synchronized void note(long epochMillis, long framesLost, double fillMillis) {
        count++;
        if (stored == CAPACITY) {
            dropped++;
            spell = -1;
            return;
        }
        long lost = framesLost;
        if (lost < 0L) {
            lost = 0L;
        }
        whenMillis[stored] = epochMillis;
        lostFrames[stored] = lost;
        this.fillMillis[stored] = fillMillis;
        spell = stored;
        stored++;
    }

    /** Audio thread. Adds frames to the overflow that {@link #note} just started, if it is still stored. */
    public synchronized void addLost(long frames) {
        if (frames <= 0L || spell < 0) {
            return;
        }
        lostFrames[spell] += frames;
    }

    public synchronized long count() {
        return count;
    }

    public synchronized int dropped() {
        return dropped;
    }

    /**
     * Prints one line per stored overflow, then forgets them.
     * The count stays. Called off the audio thread.
     */
    public int drain(PrintStream out) {
        if (out == null) {
            throw new IllegalArgumentException("out");
        }
        long[] stamps;
        long[] lost;
        double[] levels;
        int n;
        synchronized (this) {
            n = stored;
            stamps = new long[n];
            lost = new long[n];
            levels = new double[n];
            for (int i = 0; i < n; i++) {
                stamps[i] = whenMillis[i];
                lost[i] = lostFrames[i];
                levels[i] = fillMillis[i];
            }
            stored = 0;
            spell = -1;
        }
        for (int i = 0; i < n; i++) {
            out.println(line(stamps[i], lost[i], levels[i]));
        }
        return n;
    }

    static String line(long epochMillis, long framesLost, double fillMillis) {
        String fill = "—";
        if (Double.isFinite(fillMillis)) {
            fill = String.format(Locale.US, "%.1f", Double.valueOf(fillMillis));
        }
        return DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(epochMillis))
                + " overflow input lost " + framesLost + " frames fill " + fill + " ms";
    }
}
