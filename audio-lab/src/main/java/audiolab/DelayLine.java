package audiolab;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed delay, allocated once.
 * {@link #DEFAULT_SECONDS} is long enough that a track change noticed on the
 * next now-playing poll can be silenced before those samples reach the speakers.
 * {@link #EVENT_SECONDS} is the shorter line used when now-playing events are
 * already running at startup.
 * Until the line is full, the block is silence. {@link #flush()} drops what is
 * buffered. {@link #silenceNewest(int)} zeroes only the newest frames, so older
 * audio still plays out. The audio thread applies both on the next
 * {@link #process(float[], int)}, which does not allocate.
 */
public final class DelayLine implements Processor {
    /**
     * 0.2 s. A now-playing round trip fits inside it, so the new track can be
     * cleared before it reaches the speakers.
     */
    public static final double DEFAULT_SECONDS = 0.2;

    /**
     * 0.05 s. Enough for a now-playing event to reach the audio thread, and
     * short enough that a listener does not hear it as a delay.
     * Polling keeps {@link #DEFAULT_SECONDS}.
     */
    public static final double EVENT_SECONDS = 0.05;

    private final AudioFormat format;
    private final double seconds;
    private final int delayFrames;
    private final float[] line;
    private static final int NO_SILENCE = -1;

    private final AtomicInteger flush = new AtomicInteger();
    private final AtomicInteger silenceNewest = new AtomicInteger(NO_SILENCE);
    private volatile boolean bypassed;
    private int writeFrame;
    private int filled;
    private int appliedFlush;

    public DelayLine(AudioFormat format) {
        this(format, DEFAULT_SECONDS);
    }

    public DelayLine(AudioFormat format, double seconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (!Double.isFinite(seconds) || seconds <= 0.0) {
            throw new IllegalArgumentException("seconds");
        }
        long frames = Math.round(format.sampleRate() * seconds);
        if (frames < 1L || frames > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("seconds");
        }
        long samples = frames * (long) format.channels();
        if (samples > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("seconds");
        }
        this.format = format;
        this.seconds = seconds;
        this.delayFrames = (int) frames;
        this.line = new float[(int) samples];
    }

    /**
     * {@link #EVENT_SECONDS} when events are active, otherwise {@link #DEFAULT_SECONDS}.
     * The window calls this once, before the chain is built.
     */
    public static double secondsFor(boolean eventsActive) {
        if (eventsActive) {
            return EVENT_SECONDS;
        }
        return DEFAULT_SECONDS;
    }

    public int delayFrames() {
        return delayFrames;
    }

    public double seconds() {
        return seconds;
    }

    /**
     * Drops the buffered audio. Safe to call while {@link #process(float[], int)} runs.
     */
    public void flush() {
        flush.incrementAndGet();
    }

    /**
     * When true, the block passes through and the stored audio stays put.
     * A pending flush or silence still applies. Safe to call while {@link #process(float[], int)} runs.
     */
    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public boolean bypassed() {
        return bypassed;
    }

    /**
     * Zeroes the newest {@code frames} that are buffered and have not played yet.
     * Older frames stay. A count past the buffered audio clears the whole line.
     * Safe to call while {@link #process(float[], int)} runs. The audio thread applies it.
     */
    public void silenceNewest(int frames) {
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        silenceNewest.set(frames);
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
        int requested = flush.get();
        if (requested != appliedFlush) {
            for (int i = 0; i < line.length; i++) {
                line[i] = 0f;
            }
            writeFrame = 0;
            filled = 0;
            appliedFlush = requested;
        }
        int newest = silenceNewest.getAndSet(NO_SILENCE);
        if (newest != NO_SILENCE) {
            zeroNewest(newest);
        }
        if (frames == 0 || bypassed) {
            return;
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            int base = writeFrame * channels;
            if (filled == delayFrames) {
                for (int channel = 0; channel < channels; channel++) {
                    float delayed = line[base + channel];
                    line[base + channel] = buffer[index + channel];
                    buffer[index + channel] = delayed;
                }
            } else {
                for (int channel = 0; channel < channels; channel++) {
                    line[base + channel] = buffer[index + channel];
                    buffer[index + channel] = 0f;
                }
                filled++;
            }
            writeFrame++;
            if (writeFrame == delayFrames) {
                writeFrame = 0;
            }
            index += channels;
        }
    }

    /**
     * The newest buffered frame sits just behind {@code writeFrame}.
     * Walking backward from there stays inside audio that has not played.
     */
    private void zeroNewest(int frames) {
        int count = frames;
        if (count > filled) {
            count = filled;
        }
        int channels = format.channels();
        for (int i = 0; i < count; i++) {
            int frame = writeFrame - 1 - i;
            if (frame < 0) {
                frame += delayFrames;
            }
            int base = frame * channels;
            for (int channel = 0; channel < channels; channel++) {
                line[base + channel] = 0f;
            }
        }
    }
}
