package audiolab;

/**
 * How fast one output clock runs relative to the capture clock, in parts per million.
 * The input axis is frames read from the capture line. The output axis is
 * {@code SourceDataLine.getLongFramePosition()}. {@code System.nanoTime} is the sanity axis:
 * a counter that does not move with the wall clock is rejected, because the frame position
 * updates in bursts and sometimes jumps.
 * <p>
 * A linear regression over several seconds is the smoother. Positive ppm means the output
 * clock is faster than the input clock. {@link #observe} does not allocate.
 */
public final class ClockDrift {
    public static final double DEFAULT_WINDOW_SECONDS = 8.0;
    /** Shortest gap between points that enter the regression. */
    public static final long MIN_SPACING_NANOS = 50_000_000L;
    /** A backward step larger than this, in frames, restarts the window. */
    static final long BACKSTEP_FRAMES = 8_192L;

    private final double sampleRate;
    private final long windowNanos;
    private final long minSpanNanos;
    private final long[] input;
    private final long[] output;
    private final long[] times;
    private final int capacity;
    private int head;
    private int size;
    private boolean haveLast;
    private long lastInput;
    private long lastOutput;
    private long lastNanos;
    private volatile double ppm = Double.NaN;
    private volatile double inputWallPpm = Double.NaN;
    private volatile double outputWallPpm = Double.NaN;

    public ClockDrift(double sampleRate) {
        this(sampleRate, DEFAULT_WINDOW_SECONDS);
    }

    public ClockDrift(double sampleRate, double windowSeconds) {
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (!Double.isFinite(windowSeconds) || windowSeconds < 1.0) {
            throw new IllegalArgumentException("windowSeconds must be >= 1");
        }
        this.sampleRate = sampleRate;
        this.windowNanos = (long) (windowSeconds * 1_000_000_000.0);
        long half = windowNanos / 2L;
        if (half < 1_000_000_000L) {
            half = 1_000_000_000L;
        }
        this.minSpanNanos = half;
        int samples = (int) (windowSeconds / 0.05) + 8;
        if (samples < 16) {
            samples = 16;
        }
        if (samples > 4_096) {
            throw new IllegalArgumentException("windowSeconds");
        }
        this.capacity = samples;
        this.input = new long[samples];
        this.output = new long[samples];
        this.times = new long[samples];
    }

    /**
     * Audio thread. {@code inputFrames} is the capture read count, {@code outputFrames} is
     * {@code getLongFramePosition()}, and {@code nanos} is {@code System.nanoTime()}.
     */
    public void observe(long inputFrames, long outputFrames, long nanos) {
        if (nanos < 0L) {
            throw new IllegalArgumentException("nanos");
        }
        if (!haveLast) {
            restart(inputFrames, outputFrames, nanos);
            return;
        }
        if (nanos < lastNanos) {
            return;
        }
        if (nanos - lastNanos < MIN_SPACING_NANOS) {
            return;
        }
        long dIn = inputFrames - lastInput;
        long dOut = outputFrames - lastOutput;
        long dNs = nanos - lastNanos;
        if (dIn < 0L || dOut < -BACKSTEP_FRAMES) {
            restart(inputFrames, outputFrames, nanos);
            return;
        }
        if (dOut < 0L) {
            return;
        }
        double expected = sampleRate * dNs / 1_000_000_000.0;
        if (dIn > expected * 4.0 + sampleRate || dOut > expected * 4.0 + sampleRate) {
            restart(inputFrames, outputFrames, nanos);
            return;
        }
        store(inputFrames, outputFrames, nanos);
        lastInput = inputFrames;
        lastOutput = outputFrames;
        lastNanos = nanos;
        recompute();
    }

    /**
     * Output clock relative to the capture clock. Positive means the output runs faster.
     * NaN until the window is long enough, or when a counter fails the wall-clock check.
     */
    public double ppm() {
        return ppm;
    }

    /** Capture clock relative to {@code System.nanoTime}. NaN until a slope exists. */
    public double inputWallPpm() {
        return inputWallPpm;
    }

    /** Output clock relative to {@code System.nanoTime}. NaN until a slope exists. */
    public double outputWallPpm() {
        return outputWallPpm;
    }

    private void restart(long inputFrames, long outputFrames, long nanos) {
        head = 0;
        size = 0;
        store(inputFrames, outputFrames, nanos);
        haveLast = true;
        lastInput = inputFrames;
        lastOutput = outputFrames;
        lastNanos = nanos;
        ppm = Double.NaN;
        inputWallPpm = Double.NaN;
        outputWallPpm = Double.NaN;
    }

    private void store(long inputFrames, long outputFrames, long nanos) {
        input[head] = inputFrames;
        output[head] = outputFrames;
        times[head] = nanos;
        head++;
        if (head == capacity) {
            head = 0;
        }
        if (size < capacity) {
            size++;
        }
    }

    private void recompute() {
        if (size < 4) {
            ppm = Double.NaN;
            return;
        }
        int newest = head - 1;
        if (newest < 0) {
            newest = capacity - 1;
        }
        long newestTime = times[newest];
        int index = head - size;
        if (index < 0) {
            index += capacity;
        }
        int n = size;
        while (n > 0 && newestTime - times[index] > windowNanos) {
            index++;
            if (index == capacity) {
                index = 0;
            }
            n--;
        }
        if (n < 4) {
            ppm = Double.NaN;
            return;
        }
        long span = newestTime - times[index];
        if (span < minSpanNanos) {
            ppm = Double.NaN;
            return;
        }
        long x0 = input[index];
        long y0 = output[index];
        long t0 = times[index];
        double sumX = 0.0;
        double sumY = 0.0;
        double sumT = 0.0;
        int cursor = index;
        for (int i = 0; i < n; i++) {
            sumX += input[cursor] - x0;
            sumY += output[cursor] - y0;
            sumT += (times[cursor] - t0) / 1_000_000_000.0;
            cursor++;
            if (cursor == capacity) {
                cursor = 0;
            }
        }
        double meanX = sumX / n;
        double meanY = sumY / n;
        double meanT = sumT / n;
        double varX = 0.0;
        double varT = 0.0;
        double covXY = 0.0;
        double covTX = 0.0;
        double covTY = 0.0;
        cursor = index;
        for (int i = 0; i < n; i++) {
            double x = (input[cursor] - x0) - meanX;
            double y = (output[cursor] - y0) - meanY;
            double t = ((times[cursor] - t0) / 1_000_000_000.0) - meanT;
            varX += x * x;
            varT += t * t;
            covXY += x * y;
            covTX += t * x;
            covTY += t * y;
            cursor++;
            if (cursor == capacity) {
                cursor = 0;
            }
        }
        if (varT < 1.0e-6) {
            ppm = Double.NaN;
            return;
        }
        double inputPerSec = covTX / varT;
        double outputPerSec = covTY / varT;
        inputWallPpm = (inputPerSec / sampleRate - 1.0) * 1_000_000.0;
        outputWallPpm = (outputPerSec / sampleRate - 1.0) * 1_000_000.0;
        if (varX < 1.0
                || inputPerSec < sampleRate * 0.5 || inputPerSec > sampleRate * 1.5
                || outputPerSec < sampleRate * 0.5 || outputPerSec > sampleRate * 1.5) {
            ppm = Double.NaN;
            return;
        }
        double slope = covXY / varX;
        ppm = (slope - 1.0) * 1_000_000.0;
    }
}
