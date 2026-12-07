package audiolab;

/**
 * A short needle drop built from the tone, noise, and surface-noise blocks.
 * The buffer is a thump plus a crackle burst, faded out so the chain's own surface noise
 * can take over. Rendering allocates. {@link #mix} does not: the audio thread copies from the buffer.
 */
public final class NeedleDrop {
    public static final double THUMP_SECONDS = 0.09;
    public static final double BURST_SECONDS = 0.45;
    public static final double THUMP_HZ = 55.0;
    private static final double CLICK_SECONDS = 0.008;

    private NeedleDrop() {
    }

    public static int frameCount(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        long frames = Math.round(format.sampleRate() * (THUMP_SECONDS + BURST_SECONDS));
        if (frames <= 0L || frames > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("needle drop is too long");
        }
        return (int) frames;
    }

    public static float[] render(AudioFormat format) {
        int frames = frameCount(format);
        int channels = format.channels();
        float[] rendered = new float[format.sampleCount(frames)];
        int thumpFrames = framesFor(format, THUMP_SECONDS);
        if (thumpFrames > frames) {
            thumpFrames = frames;
        }
        if (thumpFrames > 0) {
            float[] tone = new float[format.sampleCount(thumpFrames)];
            int got = new ToneSource(format, THUMP_HZ, 0.8f, thumpFrames).read(tone);
            if (got > 0) {
                System.arraycopy(tone, 0, rendered, 0, got * channels);
                decay(rendered, got, channels, format.sampleRate(), 0.025);
            }
        }
        int clickFrames = framesFor(format, CLICK_SECONDS);
        if (clickFrames > frames) {
            clickFrames = frames;
        }
        if (clickFrames > 0) {
            float[] click = new float[format.sampleCount(clickFrames)];
            int got = new NoiseSource(format, 0.55f, 11L, clickFrames).read(click);
            for (int i = 0; i < got * channels; i++) {
                rendered[i] = rendered[i] + click[i];
            }
        }
        VinylSurfaceNoise surface = new VinylSurfaceNoise(format, 3L, 0.04, 0.85, 70.0, false, 0.0);
        surface.process(rendered, frames);
        decay(rendered, frames, channels, format.sampleRate(), 0.12);
        return rendered;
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

    private static int framesFor(AudioFormat format, double seconds) {
        long frames = Math.round(format.sampleRate() * seconds);
        if (frames < 0L || frames > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("needle drop is too long");
        }
        return (int) frames;
    }

    private static void decay(float[] buffer, int frames, int channels, int sampleRate, double seconds) {
        double tau = sampleRate * seconds;
        if (tau < 1.0) {
            tau = 1.0;
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float gain = (float) Math.exp(-frame / tau);
            for (int channel = 0; channel < channels; channel++) {
                buffer[index] = buffer[index] * gain;
                index++;
            }
        }
    }
}
