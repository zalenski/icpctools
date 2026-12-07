package audiolab;

/**
 * Fractional resampler for a clock that is only a few hundred parts per million off.
 * The kernel is a 32-tap Kaiser-windowed sinc, tabulated at 512 phases, and the phase
 * is blended so the delay is finer than one table step. At 0 ppm the phase is an integer,
 * the kernel is an impulse, and each sample is copied unchanged after {@link #LATENCY_FRAMES}
 * of lookahead. {@link #process} does not allocate.
 * <p>
 * This is not a sample-rate converter. {@link #setPpm} clamps to ±{@link #MAX_PPM}.
 */
public final class DriftResampler {
    public static final int TAPS = 32;
    public static final int PHASES = 512;
    public static final int LATENCY_FRAMES = TAPS / 2;
    /** Largest correction, in parts per million. Half a semitone is far outside this. */
    public static final double MAX_PPM = 500.0;
    private static final double KAISER_BETA = 8.5;

    private static final float[][] TABLE = coefficients();

    private final AudioFormat format;
    private final int channels;
    private final int maxFrames;
    private final int ringFrames;
    private final int mask;
    private final float[] ring;
    private long written;
    private double readPos;
    private double step = 1.0;

    public DriftResampler(AudioFormat format, int maxFrames) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (maxFrames <= 0) {
            throw new IllegalArgumentException("maxFrames");
        }
        this.format = format;
        this.channels = format.channels();
        this.maxFrames = maxFrames;
        this.ringFrames = ringFrames(maxFrames);
        this.mask = ringFrames - 1;
        this.ring = new float[ringFrames * channels];
    }

    public AudioFormat format() {
        return format;
    }

    /**
     * Output frames per input frame, as parts per million above 1.
     * A non-finite value is rejected. Anything past ±{@link #MAX_PPM} is clamped.
     */
    public void setPpm(double ppm) {
        if (!Double.isFinite(ppm)) {
            throw new IllegalArgumentException("ppm");
        }
        if (ppm > MAX_PPM) {
            ppm = MAX_PPM;
        }
        if (ppm < -MAX_PPM) {
            ppm = -MAX_PPM;
        }
        double ratio = 1.0 + ppm / 1_000_000.0;
        step = 1.0 / ratio;
    }

    public double ppm() {
        double ratio = 1.0 / step;
        return (ratio - 1.0) * 1_000_000.0;
    }

    /**
     * Pulls {@code frames} in and writes as many output frames as the current ratio allows.
     * {@code outCapacity} is the frame capacity of {@code out}. Returns the number written.
     */
    public int process(float[] in, int frames, float[] out, int outCapacity) {
        if (in == null || out == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0 || frames > maxFrames) {
            throw new IllegalArgumentException("frames");
        }
        if (outCapacity < 0 || out.length < outCapacity * channels) {
            throw new IllegalArgumentException("outCapacity");
        }
        if (frames > 0 && in.length < frames * channels) {
            throw new IllegalArgumentException("buffer is shorter than the block");
        }
        if (frames == 0) {
            return 0;
        }
        long oldest = 0L;
        if (written > 0L) {
            oldest = (long) Math.floor(readPos) - (LATENCY_FRAMES - 1);
            if (oldest < 0L) {
                oldest = 0L;
            }
        }
        if (written + frames - oldest > ringFrames) {
            throw new IllegalStateException("resampler overrun");
        }
        for (int frame = 0; frame < frames; frame++) {
            int slot = (int) ((written + frame) & mask);
            int at = slot * channels;
            int from = frame * channels;
            for (int channel = 0; channel < channels; channel++) {
                ring[at + channel] = in[from + channel];
            }
        }
        written += frames;
        int produced = 0;
        int center = LATENCY_FRAMES - 1;
        while (produced < outCapacity) {
            long base = (long) Math.floor(readPos) - center;
            long newest = base + TAPS - 1;
            if (newest >= written) {
                break;
            }
            double frac = readPos - Math.floor(readPos);
            double scaled = frac * PHASES;
            int phase = (int) scaled;
            if (phase < 0) {
                phase = 0;
            }
            if (phase >= PHASES) {
                phase = PHASES - 1;
            }
            double blend = scaled - phase;
            if (blend < 0.0) {
                blend = 0.0;
            }
            if (blend > 1.0) {
                blend = 1.0;
            }
            int outAt = produced * channels;
            for (int channel = 0; channel < channels; channel++) {
                double sum = 0.0;
                for (int tap = 0; tap < TAPS; tap++) {
                    double coeff = TABLE[phase][tap] * (1.0 - blend) + TABLE[phase + 1][tap] * blend;
                    sum += coeff * sample(base + tap, channel);
                }
                out[outAt + channel] = (float) sum;
            }
            readPos += step;
            produced++;
        }
        return produced;
    }

    private float sample(long frame, int channel) {
        if (frame < 0L || frame >= written) {
            return 0f;
        }
        int slot = (int) (frame & mask);
        return ring[slot * channels + channel];
    }

    private static int ringFrames(int maxFrames) {
        int need = maxFrames + TAPS + 8;
        int size = 1;
        while (size < need) {
            size <<= 1;
            if (size <= 0) {
                throw new IllegalArgumentException("maxFrames");
            }
        }
        return size;
    }

    private static float[][] coefficients() {
        int center = LATENCY_FRAMES - 1;
        double beta = KAISER_BETA;
        double b0 = bessel0(beta);
        double span = TAPS / 2.0;
        float[][] table = new float[PHASES + 1][TAPS];
        double[] raw = new double[TAPS];
        for (int phase = 0; phase <= PHASES; phase++) {
            double frac = phase / (double) PHASES;
            double sum = 0.0;
            for (int tap = 0; tap < TAPS; tap++) {
                double x = tap - center - frac;
                double window = 0.0;
                double radius = x / span;
                if (radius > -1.0 && radius < 1.0) {
                    window = bessel0(beta * Math.sqrt(1.0 - radius * radius)) / b0;
                }
                double sinc = 1.0;
                if (Math.abs(x) >= 1.0e-12) {
                    double pix = Math.PI * x;
                    sinc = Math.sin(pix) / pix;
                }
                raw[tap] = sinc * window;
                sum += raw[tap];
            }
            if (sum == 0.0) {
                sum = 1.0;
            }
            for (int tap = 0; tap < TAPS; tap++) {
                table[phase][tap] = (float) (raw[tap] / sum);
            }
        }
        return table;
    }

    private static double bessel0(double x) {
        double sum = 1.0;
        double term = 1.0;
        double half = x * 0.5;
        for (int k = 1; k < 40; k++) {
            term *= half / k;
            term *= half / k;
            sum += term;
            if (term < 1.0e-16 * sum) {
                break;
            }
        }
        return sum;
    }
}
