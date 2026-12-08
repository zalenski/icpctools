package audiolab;

/**
 * Turns the vinyl chain on or off.
 * {@link #setWanted(boolean)} switches on the next block, with no fade.
 * {@link #fadeWanted(boolean)} is the checkbox: a few milliseconds of crossfade
 * between the chain and the same input delayed by {@code latencyFrames}.
 * The chain runs on every block, so its delay stays warm. The two paths line up,
 * and a switch does not repeat or skip.
 * {@link #process} does not allocate. Both setters are safe while audio runs.
 */
public final class LpEngage implements Processor {
    /** Checkbox crossfade. Short enough that it does not slur the music. */
    public static final double FADE_SECONDS = 0.004;

    private final AudioFormat format;
    private final Processor chain;
    private final int maxFrames;
    private final int latencyFrames;
    private final int fadeFrames;
    private final float[] aligned;
    private final float[] line;
    private volatile boolean wanted;
    private volatile boolean soften;
    private volatile boolean engaged;
    private volatile Runnable onEngaged;
    private boolean applied;
    private int write;
    private int filled;
    private int fadeAt = -1;

    public LpEngage(AudioFormat format, Processor chain, int maxFrames) {
        this(format, chain, maxFrames, 0);
    }

    /**
     * {@code latencyFrames} is the chain's fixed delay, in frames.
     * Zero means the chain does not delay.
     */
    public LpEngage(AudioFormat format, Processor chain, int maxFrames, int latencyFrames) {
        if (format == null || chain == null) {
            throw new IllegalArgumentException("lp");
        }
        if (maxFrames <= 0) {
            throw new IllegalArgumentException("maxFrames");
        }
        if (latencyFrames < 0) {
            throw new IllegalArgumentException("latencyFrames");
        }
        this.format = format;
        this.chain = chain;
        this.maxFrames = maxFrames;
        this.latencyFrames = latencyFrames;
        int fade = (int) Math.round(format.sampleRate() * FADE_SECONDS);
        if (fade < 2) {
            fade = 2;
        }
        this.fadeFrames = fade;
        this.aligned = new float[format.sampleCount(maxFrames)];
        if (latencyFrames == 0) {
            this.line = new float[0];
        } else {
            this.line = new float[format.sampleCount(latencyFrames)];
        }
    }

    public int latencyFrames() {
        return latencyFrames;
    }

    /** {@code true} asks for the vinyl chain on the next block, with no fade. */
    public void setWanted(boolean wanted) {
        soften = false;
        this.wanted = wanted;
    }

    /**
     * Asks for the vinyl chain on the next block and crossfades over {@link #FADE_SECONDS}.
     * The window checkbox uses this. Needle drop and lift use {@link #setWanted(boolean)}.
     */
    public void fadeWanted(boolean wanted) {
        soften = true;
        this.wanted = wanted;
    }

    public boolean wanted() {
        return wanted;
    }

    /** True when the block just processed was the vinyl chain. */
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
        align(buffer, frames);
        chain.process(buffer, frames);
        boolean next = wanted;
        boolean soft = soften;
        if (!soft) {
            fadeAt = -1;
            if (!next) {
                System.arraycopy(aligned, 0, buffer, 0, samples);
            }
            setEngaged(next);
            return;
        }
        if (next == applied && fadeAt < 0) {
            if (!next) {
                System.arraycopy(aligned, 0, buffer, 0, samples);
            }
            return;
        }
        if (fadeAt < 0) {
            fadeAt = 0;
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float wet;
            if (fadeAt < 0) {
                if (next) {
                    wet = 1f;
                } else {
                    wet = 0f;
                }
            } else {
                float phase = fadeAt / (float) (fadeFrames - 1);
                if (phase > 1f) {
                    phase = 1f;
                }
                if (next) {
                    wet = phase;
                } else {
                    wet = 1f - phase;
                }
                fadeAt++;
                if (fadeAt >= fadeFrames) {
                    fadeAt = -1;
                }
            }
            float dry = 1f - wet;
            for (int channel = 0; channel < channels; channel++) {
                buffer[index] = (aligned[index] * dry) + (buffer[index] * wet);
                index++;
            }
        }
        if (fadeAt < 0) {
            setEngaged(next);
        }
    }

    /**
     * Stores this block and writes the copy delayed by {@link #latencyFrames} into {@link #aligned}.
     * The chain then consumes {@code buffer}. Both outputs refer to the same input time.
     */
    private void align(float[] buffer, int frames) {
        int channels = format.channels();
        int samples = frames * channels;
        if (latencyFrames == 0) {
            System.arraycopy(buffer, 0, aligned, 0, samples);
            return;
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            int base = write * channels;
            if (filled == latencyFrames) {
                for (int channel = 0; channel < channels; channel++) {
                    aligned[index + channel] = line[base + channel];
                    line[base + channel] = buffer[index + channel];
                }
            } else {
                for (int channel = 0; channel < channels; channel++) {
                    line[base + channel] = buffer[index + channel];
                    aligned[index + channel] = 0f;
                }
                filled++;
            }
            write++;
            if (write == latencyFrames) {
                write = 0;
            }
            index += channels;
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
