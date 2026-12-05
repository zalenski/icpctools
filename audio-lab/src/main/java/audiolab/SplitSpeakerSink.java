package audiolab;

/**
 * Sends the left channel of a stereo block to one sink and the right channel to another.
 * Each side is either one mono channel or a stereo pair that repeats that channel.
 * Each side has its own delay, for a fixed latency offset between speakers.
 * The delay lines and the output blocks are allocated in the constructor.
 * {@link #write(float[], int)} does not allocate.
 * {@link #setDelaySamples(Side, int)} and {@link #setDelayMillis(Side, double)} slew
 * toward the new delay, so a change while audio is running does not jump the sample.
 * An integer delay that is already settled reads the stored sample unchanged.
 */
public final class SplitSpeakerSink implements AudioSink {
    public enum Side {
        LEFT,
        RIGHT
    }

    public enum ChannelMode {
        /** One channel, the selected side. */
        MONO,
        /** Two channels, both copies of the selected side. */
        DUPLICATE
    }

    /** Largest delay line, in samples. About twenty seconds at 48 kHz. */
    public static final int MAX_DELAY_SAMPLES = 1_000_000;
    /** Same slew the vinyl processors use for a live control. */
    public static final double DEFAULT_SMOOTHING_SECONDS = 0.02;

    private final AudioFormat format;
    private final int sampleRate;
    private final int maxFrames;
    private final int maxDelay;
    private final Output left;
    private final Output right;

    public SplitSpeakerSink(
            AudioFormat format,
            AudioSink left,
            AudioSink right,
            ChannelMode leftMode,
            ChannelMode rightMode,
            int leftDelaySamples,
            int rightDelaySamples,
            int maxDelaySamples,
            int maxFrames,
            double smoothingSeconds) {
        if (format == null || left == null || right == null) {
            throw new IllegalArgumentException("format and sinks are required");
        }
        if (format.channels() != 2) {
            throw new IllegalArgumentException("split input must be stereo");
        }
        if (leftMode == null || rightMode == null) {
            throw new IllegalArgumentException("channel mode is required");
        }
        if (maxFrames <= 0) {
            throw new IllegalArgumentException("maxFrames must be positive");
        }
        if (maxDelaySamples < 0 || maxDelaySamples > MAX_DELAY_SAMPLES) {
            throw new IllegalArgumentException("maxDelaySamples must be in [0, " + MAX_DELAY_SAMPLES + "]");
        }
        if (!Double.isFinite(smoothingSeconds) || smoothingSeconds < 0.0) {
            throw new IllegalArgumentException("smoothingSeconds must be >= 0");
        }
        checkDelay(leftDelaySamples, maxDelaySamples, "left");
        checkDelay(rightDelaySamples, maxDelaySamples, "right");
        requireChild(left, format.sampleRate(), leftMode);
        requireChild(right, format.sampleRate(), rightMode);
        this.format = format;
        this.sampleRate = format.sampleRate();
        this.maxFrames = maxFrames;
        this.maxDelay = maxDelaySamples;
        this.left = new Output(left, leftMode, leftDelaySamples, maxDelaySamples, maxFrames, sampleRate, smoothingSeconds);
        this.right = new Output(right, rightMode, rightDelaySamples, maxDelaySamples, maxFrames, sampleRate, smoothingSeconds);
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    public int maxDelaySamples() {
        return maxDelay;
    }

    /** Audio thread or control thread. The new delay is reached by slewing, not by a jump. */
    public void setDelaySamples(Side side, int samples) {
        if (side == null) {
            throw new IllegalArgumentException("side");
        }
        checkDelay(samples, maxDelay, side.name());
        output(side).delay.setTarget(samples);
    }

    /**
     * Delay in milliseconds at this sink's sample rate.
     * {@code samples = millis * sampleRate / 1000}. An exact number of samples stays exact.
     */
    public void setDelayMillis(Side side, double millis) {
        if (side == null) {
            throw new IllegalArgumentException("side");
        }
        if (!Double.isFinite(millis) || millis < 0.0) {
            throw new IllegalArgumentException("millis must be >= 0");
        }
        double samples = millis * sampleRate / 1000.0;
        if (samples > maxDelay) {
            throw new IllegalArgumentException("delay is longer than the buffer");
        }
        output(side).delay.setTarget(samples);
    }

    @Override
    public void write(float[] buffer, int frames) {
        if (buffer == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0 || frames > maxFrames) {
            throw new IllegalArgumentException("frames");
        }
        int samples = frames * 2;
        if (buffer.length < samples) {
            throw new IllegalArgumentException("buffer is shorter than the block");
        }
        if (frames == 0) {
            return;
        }
        for (int frame = 0; frame < frames; frame++) {
            int at = frame * 2;
            left.push(buffer[at], frame);
            right.push(buffer[at + 1], frame);
        }
        left.sink.write(left.scratch, frames);
        right.sink.write(right.scratch, frames);
    }

    private Output output(Side side) {
        if (side == Side.LEFT) {
            return left;
        }
        return right;
    }

    private static void checkDelay(int samples, int maxDelaySamples, String name) {
        if (samples < 0 || samples > maxDelaySamples) {
            throw new IllegalArgumentException(name + " delay must be in [0, " + maxDelaySamples + "]");
        }
    }

    private static void requireChild(AudioSink sink, int sampleRate, ChannelMode mode) {
        AudioFormat child = sink.format();
        if (child.sampleRate() != sampleRate) {
            throw new IllegalArgumentException("output sample rate must match the input");
        }
        int expected = 1;
        if (mode == ChannelMode.DUPLICATE) {
            expected = 2;
        }
        if (child.channels() != expected) {
            throw new IllegalArgumentException("output channel count does not match the mode");
        }
    }

    private static int wrap(int index, int length) {
        int wrapped = index % length;
        if (wrapped < 0) {
            wrapped += length;
        }
        return wrapped;
    }

    private static final class Output {
        private final AudioSink sink;
        private final int channels;
        private final float[] line;
        private final float[] scratch;
        private final SmoothedParameter delay;
        private final int maxDelay;
        private int writePos;

        private Output(
                AudioSink sink,
                ChannelMode mode,
                int delaySamples,
                int maxDelaySamples,
                int maxFrames,
                int sampleRate,
                double smoothingSeconds) {
            this.sink = sink;
            int channelCount = 1;
            if (mode == ChannelMode.DUPLICATE) {
                channelCount = 2;
            }
            this.channels = channelCount;
            this.line = new float[maxDelaySamples + 1];
            this.scratch = new float[maxFrames * this.channels];
            this.delay = new SmoothedParameter(delaySamples, sampleRate, smoothingSeconds);
            this.maxDelay = maxDelaySamples;
        }

        private void push(float sample, int frame) {
            line[writePos] = sample;
            double samples = delay.next();
            if (samples < 0.0) {
                samples = 0.0;
            }
            if (samples > maxDelay) {
                samples = maxDelay;
            }
            float delayed = read(samples);
            int at = frame * channels;
            scratch[at] = delayed;
            if (channels == 2) {
                scratch[at + 1] = delayed;
            }
            writePos++;
            if (writePos == line.length) {
                writePos = 0;
            }
        }

        private float read(double delaySamples) {
            double readPos = writePos - delaySamples;
            double floored = Math.floor(readPos);
            double fraction = readPos - floored;
            int i0 = wrap((int) floored, line.length);
            if (fraction == 0.0) {
                return line[i0];
            }
            int i1 = i0 + 1;
            if (i1 == line.length) {
                i1 = 0;
            }
            return (float) (line[i0] * (1.0 - fraction) + line[i1] * fraction);
        }
    }
}
