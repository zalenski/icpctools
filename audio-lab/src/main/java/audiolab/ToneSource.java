package audiolab;

/**
 * Sine generator. Every channel of a frame receives the same sample (a centered mono tone).
 * Frequency is in hertz and must be below the sample rate. Amplitude is linear:
 * 1 is full scale, and larger values are kept so a later stage can saturate them.
 * {@code read} does not allocate.
 */
public final class ToneSource implements AudioSource {
    private static final double TWO_PI = Math.PI * 2.0;

    private final AudioFormat format;
    private final double phaseIncrement;
    private final float amplitude;
    private double phase;
    private long framesLeft;

    public ToneSource(AudioFormat format, double frequencyHz, float amplitude) {
        this(format, frequencyHz, amplitude, Long.MAX_VALUE);
    }

    /**
     * @param frameCount number of frames to produce before {@code read} returns {@code -1}.
     *     The constructor that omits this argument uses {@link Long#MAX_VALUE}, which does not end in practice.
     */
    public ToneSource(AudioFormat format, double frequencyHz, float amplitude, long frameCount) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (!Double.isFinite(frequencyHz) || frequencyHz < 0.0 || frequencyHz >= format.sampleRate()) {
            throw new IllegalArgumentException("frequencyHz must be finite and in [0, sampleRate)");
        }
        if (!Float.isFinite(amplitude) || amplitude < 0.0f) {
            throw new IllegalArgumentException("amplitude must be finite and >= 0");
        }
        if (frameCount < 0L) {
            throw new IllegalArgumentException("frameCount must be >= 0");
        }
        this.format = format;
        this.amplitude = amplitude;
        this.phaseIncrement = TWO_PI * frequencyHz / format.sampleRate();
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
        double nextPhase = phase;
        double increment = phaseIncrement;
        float level = amplitude;
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float sample = (float) (level * Math.sin(nextPhase));
            nextPhase += increment;
            while (nextPhase >= TWO_PI) {
                nextPhase -= TWO_PI;
            }
            for (int channel = 0; channel < channels; channel++) {
                buffer[index] = sample;
                index++;
            }
        }
        phase = nextPhase;
        framesLeft -= frames;
        return frames;
    }
}
