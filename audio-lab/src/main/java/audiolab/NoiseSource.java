package audiolab;

/**
 * Deterministic white noise. Each interleaved sample is independent and lies in
 * {@code [-amplitude, amplitude]}. The same seed produces the same sequence.
 * {@code read} does not allocate: the generator state is a single {@code long}.
 */
public final class NoiseSource implements AudioSource {
    // 48-bit LCG, same multiplier as java.util.Random. State stays in a field.
    private static final long LCG_MULTIPLIER = 0x5DEECE66DL;
    private static final long LCG_ADDEND = 0xBL;
    private static final long LCG_MASK = (1L << 48) - 1L;

    private final AudioFormat format;
    private final float amplitude;
    private long state;
    private long framesLeft;

    public NoiseSource(AudioFormat format, float amplitude, long seed) {
        this(format, amplitude, seed, Long.MAX_VALUE);
    }

    /**
     * @param frameCount number of frames to produce before {@code read} returns {@code -1}.
     *     The constructor that omits this argument uses {@link Long#MAX_VALUE}, which does not end in practice.
     */
    public NoiseSource(AudioFormat format, float amplitude, long seed, long frameCount) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (!Float.isFinite(amplitude) || amplitude < 0.0f) {
            throw new IllegalArgumentException("amplitude must be finite and >= 0");
        }
        if (frameCount < 0L) {
            throw new IllegalArgumentException("frameCount must be >= 0");
        }
        this.format = format;
        this.amplitude = amplitude;
        this.state = (seed ^ LCG_MULTIPLIER) & LCG_MASK;
        this.framesLeft = frameCount;
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    @Override
    public int read(float[] buffer) {
        int channels = format.channels();
        int capacity = format.framesIn(buffer);
        if (framesLeft == 0L) {
            return -1;
        }
        int frames = capacity;
        if (framesLeft < frames) {
            frames = (int) framesLeft;
        }
        int samples = frames * channels;
        long nextState = state;
        float level = amplitude;
        for (int i = 0; i < samples; i++) {
            nextState = (nextState * LCG_MULTIPLIER + LCG_ADDEND) & LCG_MASK;
            int bits = (int) (nextState >>> 24);
            float unit = (bits * (1.0f / 8388608.0f)) - 1.0f;
            buffer[i] = unit * level;
        }
        state = nextState;
        framesLeft -= frames;
        return frames;
    }
}
