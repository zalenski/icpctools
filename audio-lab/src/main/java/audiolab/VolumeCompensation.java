package audiolab;

/**
 * Undoes the system output volume in front of the effects, then puts that volume back
 * at the end of the chain. Saturation and the other effects see the original level.
 * Hiss, crackle, and the music then follow the volume keys together.
 * Below {@link #MIN_VOLUME} the block is silence and nothing is boosted.
 * {@link #setVolume(double)} is safe to call while {@link #process(float[], int)} runs.
 * The gain slews one value per block. {@code process} does not allocate.
 */
public final class VolumeCompensation implements Processor {
    /** Levels below this are silence. 1/v is not applied. */
    public static final double MIN_VOLUME = 0.01;
    public static final double DEFAULT_SMOOTHING_SECONDS = 0.05;

    private final AudioFormat format;
    private final Processor chain;
    private final SmoothedParameter volume;

    public VolumeCompensation(AudioFormat format, Processor chain) {
        this(format, chain, 1.0, DEFAULT_SMOOTHING_SECONDS);
    }

    public VolumeCompensation(AudioFormat format, Processor chain, double initialVolume) {
        this(format, chain, initialVolume, DEFAULT_SMOOTHING_SECONDS);
    }

    public VolumeCompensation(AudioFormat format, Processor chain, double initialVolume, double smoothingSeconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (chain == null) {
            throw new IllegalArgumentException("chain");
        }
        checkVolume(initialVolume);
        this.format = format;
        this.chain = chain;
        this.volume = new SmoothedParameter(initialVolume, format.sampleRate(), smoothingSeconds);
    }

    public void setVolume(double volume) {
        checkVolume(volume);
        this.volume.setTarget(volume);
    }

    /**
     * Sets the level with no slew. For the first reading, before the needle is down.
     */
    public void snapVolume(double volume) {
        checkVolume(volume);
        this.volume.snap(volume);
    }

    public double volume() {
        return volume.target();
    }

    /**
     * Gain applied to the last block on the audio thread.
     * The meter reads this after {@link #process(float[], int)} so it matches that block.
     */
    public double appliedGain() {
        return volume.current();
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
        if (frames == 0) {
            return;
        }
        double level = volume.skip(frames);
        int count = (int) samples;
        if (level < MIN_VOLUME) {
            for (int i = 0; i < count; i++) {
                buffer[i] = 0f;
            }
            return;
        }
        double pre = 1.0 / level;
        for (int i = 0; i < count; i++) {
            buffer[i] = (float) (buffer[i] * pre);
        }
        chain.process(buffer, frames);
        for (int i = 0; i < count; i++) {
            buffer[i] = (float) (buffer[i] * level);
        }
    }

    private static void checkVolume(double volume) {
        if (!Double.isFinite(volume) || volume < 0.0 || volume > 1.0) {
            throw new IllegalArgumentException("volume");
        }
    }
}
