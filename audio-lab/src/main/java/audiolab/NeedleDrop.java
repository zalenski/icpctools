package audiolab;

/**
 * A short, gentle needle drop: a dull thump and a soft low-passed click.
 * {@link #renderLift()} is the same idea for lifting the needle: a few dB under the drop, loud enough to notice.
 * The lead-in groove after a drop is the chain's own surface noise on silence, not a baked-in crackle.
 * Both sounds rise on a raised cosine so the first sample is zero.
 * Rendering allocates. {@link #mix} does not: the audio thread copies from the buffer.
 */
public final class NeedleDrop {
    public static final double THUMP_SECONDS = 0.25;
    public static final double THUMP_HZ = 35.0;
    public static final double CLICK_HZ = 2_500.0;
    public static final double ATTACK_SECONDS = 0.004;
    /** {@code 0} dB is the rendered level. The fader top is {@link #MAX_DB}; the bottom is −∞. */
    public static final double MIN_DB = -24.0;
    public static final double MAX_DB = 12.0;
    /** Lower than the old full-scale 0.8 thump. */
    static final float THUMP_LEVEL = 0.32f;
    /** About a quarter of the old unfiltered 0.55 click. */
    static final float CLICK_LEVEL = 0.55f / 4.0f;
    /** Shorter than the drop, and a few dB quieter. */
    public static final double LIFT_SECONDS = 0.12;
    /** About +5 dB on the old 0.12 thump, still under {@link #THUMP_LEVEL}. */
    static final float LIFT_THUMP_LEVEL = 0.22f;
    /** About +5 dB on the old half-click, still under {@link #CLICK_LEVEL}. */
    static final float LIFT_CLICK_LEVEL = CLICK_LEVEL * 0.9f;
    private static final double CLICK_SECONDS = 0.015;
    private static final double THUMP_DECAY_SECONDS = 0.08;
    private static final double CLICK_DECAY_SECONDS = 0.008;
    private static final double LIFT_CLICK_SECONDS = 0.018;
    private static final double LIFT_THUMP_DECAY_SECONDS = 0.055;
    private static final double LIFT_CLICK_DECAY_SECONDS = 0.009;
    private static final long DROP_NOISE_SEED = 11L;
    private static final long LIFT_NOISE_SEED = 29L;

    private NeedleDrop() {
    }

    public static int frameCount(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        return framesFor(format, THUMP_SECONDS);
    }

    public static float[] render(AudioFormat format) {
        return renderShaped(
                format,
                frameCount(format),
                THUMP_LEVEL,
                CLICK_LEVEL,
                CLICK_SECONDS,
                THUMP_DECAY_SECONDS,
                CLICK_DECAY_SECONDS,
                DROP_NOISE_SEED);
    }

    public static int liftFrameCount(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        return framesFor(format, LIFT_SECONDS);
    }

    /**
     * A click and thump for lifting the needle, a few dB under the drop.
     * The buffer is rendered once and copied on the audio thread.
     */
    public static float[] renderLift(AudioFormat format) {
        return renderShaped(
                format,
                liftFrameCount(format),
                LIFT_THUMP_LEVEL,
                LIFT_CLICK_LEVEL,
                LIFT_CLICK_SECONDS,
                LIFT_THUMP_DECAY_SECONDS,
                LIFT_CLICK_DECAY_SECONDS,
                LIFT_NOISE_SEED);
    }

    private static float[] renderShaped(
            AudioFormat format,
            int frames,
            float thumpLevel,
            float clickLevel,
            double clickSeconds,
            double thumpDecaySeconds,
            double clickDecaySeconds,
            long noiseSeed) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        int channels = format.channels();
        float[] rendered = new float[format.sampleCount(frames)];
        float[] tone = new float[rendered.length];
        int got = new ToneSource(format, THUMP_HZ, thumpLevel, frames).read(tone);
        if (got != frames) {
            throw new IllegalStateException("needle thump");
        }
        int clickFrames = framesFor(format, clickSeconds);
        if (clickFrames > frames) {
            clickFrames = frames;
        }
        float[] click = new float[format.sampleCount(clickFrames)];
        if (clickFrames > 0) {
            int noise = new NoiseSource(format, clickLevel, noiseSeed, clickFrames).read(click);
            lowPass(click, noise, channels, format.sampleRate());
        }
        int attackFrames = framesFor(format, ATTACK_SECONDS);
        if (attackFrames < 1) {
            attackFrames = 1;
        }
        double thumpTau = format.sampleRate() * thumpDecaySeconds;
        double clickTau = format.sampleRate() * clickDecaySeconds;
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float window = attack(frame, attackFrames);
            float thumpGain = window * (float) Math.exp(-frame / thumpTau);
            float clickGain = 0f;
            if (frame < clickFrames) {
                clickGain = window * (float) Math.exp(-frame / clickTau);
            }
            for (int channel = 0; channel < channels; channel++) {
                float sample = tone[index] * thumpGain;
                if (frame < clickFrames) {
                    sample = sample + (click[index] * clickGain);
                }
                rendered[index] = sample;
                index++;
            }
        }
        return rendered;
    }

    /**
     * Linear gain for the needle slider. {@code 0} dB is {@code 1}. −∞ is exactly {@code 0}.
     */
    public static double dbToGain(double db) {
        if (Double.isNaN(db) || db == Double.POSITIVE_INFINITY || db > MAX_DB) {
            throw new IllegalArgumentException("needle dB must be -inf or at most " + MAX_DB);
        }
        return Decibels.toFactor(db);
    }

    /**
     * Copies the needle over the start of {@code block}. The untouched tail stays live audio.
     *
     * @param framePos next needle frame to copy
     * @return the next frame, or {@code -1} when the needle has been consumed
     */
    static int mix(float[] block, int frames, int channels, float[] needle, int framePos) {
        if (block == null || needle == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0 || channels <= 0 || framePos < 0) {
            throw new IllegalArgumentException("frames");
        }
        if ((needle.length % channels) != 0) {
            throw new IllegalArgumentException("needle");
        }
        long samples = (long) frames * (long) channels;
        if (samples > block.length) {
            throw new IllegalArgumentException("frames do not fit in the buffer");
        }
        int needleFrames = needle.length / channels;
        int remaining = needleFrames - framePos;
        if (remaining <= 0) {
            return -1;
        }
        int copy = frames;
        if (copy > remaining) {
            copy = remaining;
        }
        System.arraycopy(needle, framePos * channels, block, 0, copy * channels);
        int next = framePos + copy;
        if (next >= needleFrames) {
            return -1;
        }
        return next;
    }

    private static void lowPass(float[] click, int frames, int channels, int sampleRate) {
        Biquad[] lows = new Biquad[channels];
        for (int channel = 0; channel < channels; channel++) {
            lows[channel] = new Biquad();
            lows[channel].setLowPass(sampleRate, CLICK_HZ, VinylFrequencyResponse.BUTTERWORTH_Q);
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                click[index] = lows[channel].process(click[index]);
                index++;
            }
        }
    }

    private static float attack(int frame, int attackFrames) {
        if (frame >= attackFrames) {
            return 1f;
        }
        double turn = Math.PI * frame / attackFrames;
        return (float) (0.5 * (1.0 - Math.cos(turn)));
    }

    private static int framesFor(AudioFormat format, double seconds) {
        long frames = Math.round(format.sampleRate() * seconds);
        if (frames < 0L || frames > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("needle drop is too long");
        }
        return (int) frames;
    }
}
