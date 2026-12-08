package audiolab;

/**
 * Tonearm in front of the vinyl chain.
 * The chain runs on every block, needle up or down, so a delay inside it stays aligned.
 * With the needle up, and after a lift has finished, that output is the standby signal.
 * Dropping the needle keeps the same chain. Lifting fades the groove out over
 * {@link #FADE_SECONDS} while a pre-rendered lift click and thump play. When both have
 * finished, {@link #onStandby} runs once. {@link #onLift} runs once when the lift
 * begins, before the chain. The fade and the lift are copied from buffers that already exist.
 * {@link #setDown(boolean)} is safe to call while {@link #process(float[], int)} runs.
 * {@code process} does not allocate.
 */
public final class NeedleGate implements Processor {
    /** How long the groove takes to reach silence after a lift. */
    public static final double FADE_SECONDS = 0.030;

    private final AudioFormat format;
    private final Processor chain;
    private final float[] lift;
    private final int liftFrames;
    private final int fadeFrames;
    private volatile boolean down;
    private volatile int liftsRequested;
    private volatile SmoothedParameter level;
    private volatile Runnable afterLift;
    private volatile Runnable onLift;
    private volatile Runnable onStandby;
    private int liftsSeen;
    private boolean liftArmed;
    private int fadeAt = -1;
    private int liftAt = -1;
    private boolean standby;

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
     * Runs on the audio thread once, when a lift begins, before the chain.
     * The vinyl chain turns off here so the same delay carries that change out
     * while the lift sound is still playing.
     */
    public void onLift(Runnable onLift) {
        if (onLift == null) {
            throw new IllegalArgumentException("onLift");
        }
        this.onLift = onLift;
    }

    /**
     * Runs on the audio thread once, when the gate settles into standby.
     * That is the first block, and again after a lift sound has finished.
     * It runs before the chain, so a switch there is in this block.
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
            liftArmed = false;
            standby = false;
            if (cancel) {
                settled();
            }
            chain.process(buffer, frames);
            return;
        }
        boolean fading = fadeAt >= 0 && fadeAt < fadeFrames;
        boolean lifting = liftAt >= 0 && liftAt < liftFrames;
        if (fading || lifting) {
            if (!liftArmed) {
                liftArmed = true;
                Runnable liftNow = onLift;
                if (liftNow != null) {
                    liftNow.run();
                }
            }
        } else {
            liftArmed = false;
            if (!standby) {
                standby = true;
                Runnable standbyNow = onStandby;
                if (standbyNow != null) {
                    standbyNow.run();
                }
            }
        }
        chain.process(buffer, frames);
        if (!fading && !lifting) {
            return;
        }
        float liftGain = 1f;
        SmoothedParameter gain = level;
        if (gain != null) {
            liftGain = (float) gain.current();
        }
        int index = 0;
        boolean finishedFade = false;
        for (int frame = 0; frame < frames; frame++) {
            boolean stillFading = fadeAt >= 0 && fadeAt < fadeFrames;
            boolean stillLifting = liftAt >= 0 && liftAt < liftFrames;
            if (!stillFading && !stillLifting) {
                index += channels;
                continue;
            }
            float envelope = 0f;
            if (stillFading) {
                envelope = fadeEnvelope(fadeAt);
                fadeAt++;
                if (fadeAt >= fadeFrames) {
                    fadeAt = -1;
                    finishedFade = true;
                }
            }
            for (int channel = 0; channel < channels; channel++) {
                float sample = 0f;
                if (stillFading) {
                    sample = buffer[index] * envelope;
                }
                if (stillLifting) {
                    sample = sample + (lift[(liftAt * channels) + channel] * liftGain);
                }
                buffer[index] = sample;
                index++;
            }
            if (stillLifting) {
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
