package audiolab;

/**
 * Tonearm in front of the vinyl chain.
 * With the needle up, and after a lift has finished, the block passes through {@code chain}
 * so standby can be a clean signal. Dropping the needle lets that chain run as the groove.
 * Lifting it fades that groove out over {@link #FADE_SECONDS}, while a pre-rendered lift
 * click and thump play. When both have finished, {@link #onStandby} runs once and the next
 * audio eases in over {@link #RESUME_SECONDS}. The fade and the lift are copied from buffers that already exist.
 * {@link #setDown(boolean)} is safe to call while {@link #process(float[], int)} runs.
 * {@code process} does not allocate.
 */
public final class NeedleGate implements Processor {
    /** How long the groove takes to reach silence after a lift. */
    public static final double FADE_SECONDS = 0.030;
    /** How long standby audio takes to rise after a lift. Startup does not use this. */
    public static final double RESUME_SECONDS = 0.020;

    private final AudioFormat format;
    private final Processor chain;
    private final float[] lift;
    private final int liftFrames;
    private final int fadeFrames;
    private final int resumeFrames;
    private volatile boolean down;
    private volatile int liftsRequested;
    private volatile SmoothedParameter level;
    private volatile Runnable afterLift;
    private volatile Runnable onStandby;
    private int liftsSeen;
    private int fadeAt = -1;
    private int liftAt = -1;
    private int resumeAt = -1;
    private boolean standby;
    private boolean played;

    public NeedleGate(AudioFormat format, Processor chain) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (chain == null) {
            throw new IllegalArgumentException("chain");
        }
        this.format = format;
        this.chain = chain;
        this.lift = NeedleDrop.renderLift(format);
        this.liftFrames = lift.length / format.channels();
        int fade = (int) Math.round(format.sampleRate() * FADE_SECONDS);
        if (fade < 2) {
            fade = 2;
        }
        this.fadeFrames = fade;
        int resume = (int) Math.round(format.sampleRate() * RESUME_SECONDS);
        if (resume < 2) {
            resume = 2;
        }
        this.resumeFrames = resume;
    }

    /**
     * The engine's needle level. Drop and lift share it, including the Needle slider.
     * Call this before the audio thread is inside {@link #process(float[], int)}.
     */
    public void follow(SmoothedParameter level) {
        if (level == null) {
            throw new IllegalArgumentException("level");
        }
        this.level = level;
    }

    /**
     * Runs on the audio thread when the groove fade finishes, or when a drop cancels it.
     * Used to flush the delay once the lifted audio has played out.
     */
    public void afterLift(Runnable afterLift) {
        if (afterLift == null) {
            throw new IllegalArgumentException("afterLift");
        }
        this.afterLift = afterLift;
    }

    /**
     * Runs on the audio thread once, when the gate settles into standby.
     * That is the first block, and again after a lift sound has finished.
     */
    public void onStandby(Runnable onStandby) {
        if (onStandby == null) {
            throw new IllegalArgumentException("onStandby");
        }
        this.onStandby = onStandby;
    }

    public void setDown(boolean down) {
        if (this.down && !down) {
            liftsRequested++;
        }
        this.down = down;
    }

    public boolean down() {
        return down;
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
        boolean needleDown = down;
        int requested = liftsRequested;
        if (requested != liftsSeen) {
            liftsSeen = requested;
            if (!needleDown) {
                fadeAt = 0;
                liftAt = 0;
            }
        }
        if (needleDown) {
            boolean cancel = fadeAt >= 0 || liftAt >= 0;
            fadeAt = -1;
            liftAt = -1;
            resumeAt = -1;
            standby = false;
            played = true;
            if (cancel) {
                settled();
            }
            chain.process(buffer, frames);
            return;
        }
        boolean fading = fadeAt >= 0 && fadeAt < fadeFrames;
        boolean lifting = liftAt >= 0 && liftAt < liftFrames;
        if (!fading && !lifting) {
            if (!standby) {
                standby = true;
                if (played) {
                    resumeAt = 0;
                    played = false;
                }
                Runnable standbyNow = onStandby;
                if (standbyNow != null) {
                    standbyNow.run();
                }
            }
            chain.process(buffer, frames);
            if (resumeAt >= 0) {
                fadeIn(buffer, frames);
            }
            return;
        }
        if (fading) {
            chain.process(buffer, frames);
        }
        float liftGain = 1f;
        SmoothedParameter gain = level;
        if (gain != null) {
            liftGain = (float) gain.current();
        }
        int index = 0;
        boolean finishedFade = false;
        for (int frame = 0; frame < frames; frame++) {
            float envelope = 0f;
            if (fadeAt >= 0 && fadeAt < fadeFrames) {
                envelope = fadeEnvelope(fadeAt);
                fadeAt++;
                if (fadeAt >= fadeFrames) {
                    fadeAt = -1;
                    finishedFade = true;
                }
            }
            boolean addLift = liftAt >= 0 && liftAt < liftFrames;
            for (int channel = 0; channel < channels; channel++) {
                float sample = 0f;
                if (fading) {
                    sample = buffer[index] * envelope;
                }
                if (addLift) {
                    sample = sample + (lift[(liftAt * channels) + channel] * liftGain);
                }
                buffer[index] = sample;
                index++;
            }
            if (addLift) {
                liftAt++;
                if (liftAt >= liftFrames) {
                    liftAt = -1;
                }
            }
        }
        if (finishedFade) {
            settled();
        }
    }

    private void fadeIn(float[] buffer, int frames) {
        int channels = format.channels();
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float envelope = 1f;
            if (resumeAt >= 0 && resumeAt < resumeFrames) {
                envelope = resumeEnvelope(resumeAt);
                resumeAt++;
                if (resumeAt >= resumeFrames) {
                    resumeAt = -1;
                }
            }
            for (int channel = 0; channel < channels; channel++) {
                buffer[index] = buffer[index] * envelope;
                index++;
            }
        }
    }

    /** Raised cosine from 0 at frame 0 to 1 at the last resume frame. */
    private float resumeEnvelope(int frame) {
        double turn = Math.PI * frame / resumeFrames;
        return (float) (0.5 * (1.0 - Math.cos(turn)));
    }

    private void settled() {
        Runnable done = afterLift;
        if (done != null) {
            done.run();
        }
    }

    /**
     * Raised cosine from 1 at frame 0 to 0 at the last fade frame.
     */
    private float fadeEnvelope(int frame) {
        double turn = Math.PI * frame / (fadeFrames - 1);
        return (float) (0.5 * (1.0 + Math.cos(turn)));
    }
}
