package audiolab;

/**
 * Fades the vinyl chain in and out.
 * The mix uses the same 20 ms slew as the vinyl filters. At {@link #OFF_LEVEL} the chain is
 * skipped, which is when the effects have actually stopped. {@link #process} does not allocate.
 * {@link #setWanted(boolean)} is safe to call while audio runs.
 */
public final class LpEngage implements Processor {
    /** Below this, and with LP unwanted, the chain is out of the signal. */
    public static final double OFF_LEVEL = 0.001;

    private final AudioFormat format;
    private final Processor chain;
    private final int maxFrames;
    private final float[] dry;
    private final SmoothedParameter mix;
    private volatile boolean wanted;
    private volatile boolean engaged;
    private volatile Runnable onEngaged;
    private boolean applied;

    public LpEngage(AudioFormat format, Processor chain, int maxFrames) {
        if (format == null || chain == null) {
            throw new IllegalArgumentException("lp");
        }
        if (maxFrames <= 0) {
            throw new IllegalArgumentException("maxFrames");
        }
        this.format = format;
        this.chain = chain;
        this.maxFrames = maxFrames;
        this.dry = new float[format.sampleCount(maxFrames)];
        this.mix = new SmoothedParameter(0.0, format.sampleRate(), VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    /** {@code true} asks for the vinyl chain. The mix slews there. */
    public void setWanted(boolean wanted) {
        this.wanted = wanted;
    }

    public boolean wanted() {
        return wanted;
    }

    /** True while the chain is still in the signal, including the fade out. */
    public boolean engaged() {
        return engaged;
    }

    /**
     * Runs on the audio thread when {@link #engaged()} changes.
     * The window uses it to move the LP checkbox.
     */
    public void onEngaged(Runnable onEngaged) {
        this.onEngaged = onEngaged;
    }

    @Override
    public void process(float[] buffer, int frames) {
        if (buffer == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0 || frames > maxFrames) {
            throw new IllegalArgumentException("frames");
        }
        int channels = format.channels();
        int samples = frames * channels;
        if (samples > buffer.length) {
            throw new IllegalArgumentException("frames do not fit in the buffer");
        }
        if (frames == 0) {
            return;
        }
        mix.setTarget(wanted ? 1.0 : 0.0);
        double amount = mix.skip(frames);
        if (!wanted && amount <= OFF_LEVEL) {
            setEngaged(false);
            return;
        }
        setEngaged(true);
        if (amount >= 1.0) {
            chain.process(buffer, frames);
            return;
        }
        System.arraycopy(buffer, 0, dry, 0, samples);
        chain.process(buffer, frames);
        double dryGain = 1.0 - amount;
        for (int i = 0; i < samples; i++) {
            buffer[i] = (float) ((dry[i] * dryGain) + (buffer[i] * amount));
        }
    }

    private void setEngaged(boolean next) {
        if (applied == next) {
            return;
        }
        applied = next;
        engaged = next;
        Runnable listener = onEngaged;
        if (listener != null) {
            listener.run();
        }
    }
}
