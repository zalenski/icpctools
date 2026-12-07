package audiolab;

/**
 * Repairs short runs of full-scale samples, the flat tops a CD master clips off.
 * A run is at least {@link #MIN_RUN} samples at or above {@link #CLIP_LEVEL}, same sign.
 * The replacements are a cubic through the two samples on each side.
 * While enabled, the whole signal is lowered by {@link #PRE_GAIN_DB} so a rebuilt peak
 * still fits. That gain is applied on the way in.
 * Latency is {@link #LOOKAHEAD} samples (a quarter of a millisecond at 48 kHz).
 * Two extra samples stay behind as the left-hand neighbours of the cubic, so the first
 * {@code LOOKAHEAD + 2} outputs after enabling are silence. A run longer than the
 * lookahead is left as a flat top at the lowered level.
 * Bypass is the raw block: no delay and no gain change.
 * {@link #setBypassed(boolean)} is safe to call while {@link #process(float[], int)} runs.
 * {@code process} does not allocate. This processor belongs first, on the raw input,
 * after the volume compensation has restored the original level.
 */
public final class Declipper implements Processor {
    public static final float CLIP_LEVEL = 0.99f;
    public static final int MIN_RUN = 3;
    /** Samples of lookahead. 12 samples is 0.25 ms at 48 kHz. */
    public static final int LOOKAHEAD = 12;
    public static final double PRE_GAIN_DB = -3.0;

    private static final int HISTORY = 2;

    private final AudioFormat format;
    private final float preGain;
    private final float threshold;
    private final int length;
    private final int outputIndex;
    private final float[][] delay;
    private final float[][] replaced;
    private final boolean[][] marked;
    private final int[] filled;
    private volatile boolean bypassed = true;
    private boolean primed;

    public Declipper(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.format = format;
        this.preGain = (float) Math.pow(10.0, PRE_GAIN_DB / 20.0);
        this.threshold = CLIP_LEVEL * preGain;
        this.outputIndex = HISTORY;
        this.length = HISTORY + 1 + LOOKAHEAD;
        int channels = format.channels();
        this.delay = new float[channels][length];
        this.replaced = new float[channels][length];
        this.marked = new boolean[channels][length];
        this.filled = new int[channels];
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public boolean bypassed() {
        return bypassed;
    }

    @Override
    public void process(float[] buffer, int frames) {
        if (buffer == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        int channels = format.channels();
        long samples = (long) frames * (long) channels;
        if (samples > buffer.length) {
            throw new IllegalArgumentException("frames do not fit in the buffer");
        }
        if (frames == 0 || bypassed) {
            primed = false;
            return;
        }
        if (!primed) {
            clear();
            primed = true;
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                buffer[index] = push(channel, buffer[index] * preGain);
                index++;
            }
        }
    }

    private float push(int channel, float scaled) {
        float[] line = delay[channel];
        float[] fix = replaced[channel];
        boolean[] mark = marked[channel];
        if (filled[channel] < length) {
            line[filled[channel]] = scaled;
            filled[channel]++;
            if (filled[channel] < length) {
                return 0f;
            }
        } else {
            for (int i = 0; i < length - 1; i++) {
                line[i] = line[i + 1];
                fix[i] = fix[i + 1];
                mark[i] = mark[i + 1];
            }
            line[length - 1] = scaled;
            mark[length - 1] = false;
        }
        repair(line, fix, mark);
        if (mark[outputIndex]) {
            return fix[outputIndex];
        }
        return line[outputIndex];
    }

    private void repair(float[] line, float[] fix, boolean[] mark) {
        int i = 0;
        while (i < length) {
            if (!clipped(line[i])) {
                i++;
                continue;
            }
            int start = i;
            boolean positive = line[i] > 0f;
            while (i < length && clipped(line[i]) && (line[i] > 0f) == positive) {
                i++;
            }
            int end = i - 1;
            int run = end - start + 1;
            if (run < MIN_RUN || start < HISTORY || end + HISTORY >= length) {
                continue;
            }
            int left0 = start - 2;
            int left1 = start - 1;
            int right0 = end + 1;
            int right1 = end + 2;
            for (int at = start; at <= end; at++) {
                if (!mark[at]) {
                    fix[at] = cubic(line[left0], line[left1], line[right0], line[right1], at, left0, left1, right0, right1);
                    mark[at] = true;
                }
            }
        }
    }

    private boolean clipped(float sample) {
        float abs = sample;
        if (abs < 0f) {
            abs = -abs;
        }
        return abs >= threshold;
    }

    private static float cubic(float y0, float y1, float y2, float y3, int at, int x0, int x1, int x2, int x3) {
        double value = 0.0;
        value += y0 * weight(at, x0, x1, x2, x3);
        value += y1 * weight(at, x1, x0, x2, x3);
        value += y2 * weight(at, x2, x0, x1, x3);
        value += y3 * weight(at, x3, x0, x1, x2);
        return (float) value;
    }

    private static double weight(int at, int point, int a, int b, int c) {
        return ((double) (at - a) / (double) (point - a))
                * ((double) (at - b) / (double) (point - b))
                * ((double) (at - c) / (double) (point - c));
    }

    private void clear() {
        for (int channel = 0; channel < filled.length; channel++) {
            filled[channel] = 0;
            for (int i = 0; i < length; i++) {
                delay[channel][i] = 0f;
                replaced[channel][i] = 0f;
                marked[channel][i] = false;
            }
        }
    }
}
