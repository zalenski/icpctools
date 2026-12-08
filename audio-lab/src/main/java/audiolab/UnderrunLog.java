package audiolab;

import java.io.PrintStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Underrun notes for one output.
 * {@link #note} is the audio thread: it stores a timestamp and a fill, and does not allocate.
 * {@link #drain} prints those lines. A full ring drops the line and still counts the underrun.
 */
public final class UnderrunLog {
    public static final int CAPACITY = 32;

    private final String output;
    private final long[] whenMillis = new long[CAPACITY];
    private final double[] fillMillis = new double[CAPACITY];
    private int stored;
    private int dropped;
    private long count;

    public UnderrunLog(String output) {
        if (output == null || output.isEmpty()) {
            throw new IllegalArgumentException("output");
        }
        this.output = output;
    }

    public String output() {
        return output;
    }

    /** Audio thread. */
    public synchronized void note(long epochMillis, double fillMillis) {
        count++;
        if (stored == CAPACITY) {
            dropped++;
            return;
        }
        whenMillis[stored] = epochMillis;
        this.fillMillis[stored] = fillMillis;
        stored++;
    }

    public synchronized long count() {
        return count;
    }

    public synchronized int dropped() {
        return dropped;
    }

    /**
     * Prints one line per stored underrun, then forgets them.
     * The count stays. Called off the audio thread.
     */
    public int drain(PrintStream out) {
        if (out == null) {
            throw new IllegalArgumentException("out");
        }
        long[] stamps;
        double[] levels;
        int n;
        synchronized (this) {
            n = stored;
            stamps = new long[n];
            levels = new double[n];
            for (int i = 0; i < n; i++) {
                stamps[i] = whenMillis[i];
                levels[i] = fillMillis[i];
            }
            stored = 0;
        }
        for (int i = 0; i < n; i++) {
            out.println(line(output, stamps[i], levels[i]));
        }
        return n;
    }

    static String line(String output, long epochMillis, double fillMillis) {
        String fill = "—";
        if (Double.isFinite(fillMillis)) {
            fill = String.format(Locale.US, "%.1f", Double.valueOf(fillMillis));
        }
        return DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(epochMillis))
                + " underrun " + output + " fill " + fill + " ms";
    }
}
