package audiolab;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fixed delay, allocated once.
 * The default is {@link #DEFAULT_SECONDS}, long enough that a side change detected
 * from now-playing can be silenced before those samples reach the speakers.
 * Until the line is full, the block is silence. {@link #flush()} drops what is
 * buffered. The audio thread applies that on the next {@link #process(float[], int)},
 * which does not allocate.
 */
public final class DelayLine implements Processor {
    /**
     * 0.2 s. With {@link SideProgram#PAUSE_LEAD_SECONDS}, this covers a 176 ms
     * {@code nowplaying-cli} round trip plus one 50 ms poll.
     */
    public static final double DEFAULT_SECONDS = 0.2;

    private final AudioFormat format;
    private final int delayFrames;
    private final float[] line;
    private final AtomicInteger flush = new AtomicInteger();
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
        this.delayFrames = (int) frames;
        this.line = new float[(int) samples];
    }

    public int delayFrames() {
        return delayFrames;
    }

    /**
     * Drops the buffered audio. Safe to call while {@link #process(float[], int)} runs.
     */
    public void flush() {
        flush.incrementAndGet();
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
        if (frames == 0) {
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
}
