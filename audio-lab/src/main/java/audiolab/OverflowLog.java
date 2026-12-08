package audiolab;

import java.io.PrintStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Capture-full and capture-gap notes.
 * {@link #noteFull}, {@link #noteGap}, and {@link #addLost} are the audio thread:
 * they store numbers and do not allocate.
 * {@link #drain} prints those lines. A full ring drops the line and still counts the event.
 * Extra frames lost in the same gap are added to the gap line that is still stored.
 */
public final class OverflowLog {
    public static final int CAPACITY = 32;
    static final int KIND_FULL = 0;
    static final int KIND_GAP = 1;

    private final long[] whenMillis = new long[CAPACITY];
    private final long[] lostFrames = new long[CAPACITY];
    private final double[] fillMillis = new double[CAPACITY];
    private final byte[] kinds = new byte[CAPACITY];
    private int stored;
    private int dropped;
    private int fullSpell = -1;
    private int gapSpell = -1;
    private long fullCount;
    private long gapCount;

    /** Audio thread. Starts one capture-full spell. The position did not jump. */
    public synchronized void noteFull(long epochMillis, double fillMillis) {
        note(KIND_FULL, epochMillis, 0L, fillMillis);
    }

    /** Audio thread. Starts one capture-gap spell. */
    public synchronized void noteGap(long epochMillis, long framesLost, double fillMillis) {
        note(KIND_GAP, epochMillis, framesLost, fillMillis);
    }

    private void note(int kind, long epochMillis, long framesLost, double fillMillis) {
        if (kind == KIND_GAP) {
            gapCount++;
        } else {
            fullCount++;
        }
        if (stored == CAPACITY) {
            dropped++;
            if (kind == KIND_GAP) {
                gapSpell = -1;
            } else {
                fullSpell = -1;
            }
            return;
        }
        long lost = framesLost;
        if (lost < 0L) {
            lost = 0L;
        }
        whenMillis[stored] = epochMillis;
        lostFrames[stored] = lost;
        this.fillMillis[stored] = fillMillis;
        kinds[stored] = (byte) kind;
        if (kind == KIND_GAP) {
            gapSpell = stored;
        } else {
            fullSpell = stored;
        }
        stored++;
    }

    /**
     * Audio thread. Adds frames to the capture gap that {@link #noteGap} just started,
     * if that line is still stored.
     */
    public synchronized void addLost(long frames) {
        if (frames <= 0L || gapSpell < 0) {
            return;
        }
        lostFrames[gapSpell] += frames;
    }

    public synchronized long fullCount() {
        return fullCount;
    }

    public synchronized long gapCount() {
        return gapCount;
    }

    public synchronized int dropped() {
        return dropped;
    }

    /**
     * Prints one line per stored event, then forgets them.
     * The counts stay. Called off the audio thread.
     */
    public int drain(PrintStream out) {
        if (out == null) {
            throw new IllegalArgumentException("out");
        }
        long[] stamps;
        long[] lost;
        double[] levels;
        byte[] noted;
        int n;
        synchronized (this) {
            n = stored;
            stamps = new long[n];
            lost = new long[n];
            levels = new double[n];
            noted = new byte[n];
            for (int i = 0; i < n; i++) {
                stamps[i] = whenMillis[i];
                lost[i] = lostFrames[i];
                levels[i] = fillMillis[i];
                noted[i] = kinds[i];
            }
            stored = 0;
            fullSpell = -1;
            gapSpell = -1;
        }
        for (int i = 0; i < n; i++) {
            out.println(line(stamps[i], noted[i], lost[i], levels[i]));
        }
        return n;
    }

    static String line(long epochMillis, int kind, long framesLost, double fillMillis) {
        String fill = "—";
        if (Double.isFinite(fillMillis)) {
            fill = String.format(Locale.US, "%.1f", Double.valueOf(fillMillis));
        }
        String when = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(epochMillis));
        if (kind == KIND_GAP) {
            return when + " capture gap lost " + framesLost + " frames fill " + fill + " ms";
        }
        return when + " capture full fill " + fill + " ms";
    }
}
