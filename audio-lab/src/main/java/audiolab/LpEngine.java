package audiolab;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Reads the loopback, runs the chain, and writes to a playback device.
 * The device name and the needle-drop arm are changed from the UI thread.
 * This thread is the only one that opens or closes the sink.
 */
public final class LpEngine implements Runnable {
    /**
     * Opens a playback sink. Called on the audio thread, including when the device changes.
     */
    public interface SinkFactory {
        AudioSink open(String deviceName);
    }

    private final AudioSource source;
    private final Processor chain;
    private final SinkFactory sinks;
    /** Largest right-channel alignment, in either direction. */
    public static final double MAX_RIGHT_DELAY_MILLIS = 300.0;

    private final AtomicReference<String> outputName;
    private final AtomicReference<String> rightName = new AtomicReference<>();
    private volatile double rightDelayMillis;
    private final float[] needle;
    private final SmoothedParameter needleGain;
    private final int blockFrames;
    private final AtomicBoolean armNeedle = new AtomicBoolean();
    private final CountDownLatch started = new CountDownLatch(1);
    private volatile boolean running = true;
    private volatile boolean ready;
    private volatile boolean inputSilent;
    private volatile String status = "starting";
    private volatile Throwable failure;

    public LpEngine(
            AudioSource source,
            Processor chain,
            SinkFactory sinks,
            String outputName,
            float[] needle,
            int blockFrames) {
        if (source == null || chain == null || sinks == null) {
            throw new IllegalArgumentException("engine");
        }
        if (needle == null) {
            throw new IllegalArgumentException("needle");
        }
        if (blockFrames <= 0) {
            throw new IllegalArgumentException("blockFrames");
        }
        if (outputName == null || outputName.isEmpty() || ListenDemo.isBlackHole(outputName)) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        AudioFormat format = source.format();
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if ((needle.length % format.channels()) != 0) {
            throw new IllegalArgumentException("needle");
        }
        this.source = source;
        this.chain = chain;
        this.sinks = sinks;
        this.outputName = new AtomicReference<>(outputName);
        this.needle = needle;
        this.needleGain = new SmoothedParameter(1.0, format.sampleRate(), VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
        this.blockFrames = blockFrames;
    }

    /**
     * Level of the rendered needle drop and lift. {@code 0} dB is the default.
     * Safe to call from the window thread. The gate reads the same smoothed value.
     */
    public void setNeedleDb(double db) {
        needleGain.setTarget(NeedleDrop.dbToGain(db));
    }

    /** Shared with the needle gate so the slider scales the lift as well as the drop. */
    SmoothedParameter needleLevel() {
        return needleGain;
    }

    public void armNeedle() {
        armNeedle.set(true);
    }

    /**
     * When set, captured audio is replaced with silence before the chain runs.
     * Effects such as surface noise still process that silence. Safe from the window thread.
     */
    public void setInputSilent(boolean silent) {
        inputSilent = silent;
    }

    public void setOutput(String name) {
        if (name == null || name.isEmpty() || ListenDemo.isBlackHole(name)) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        outputName.set(name);
    }

    /**
     * Second playback device for the right channel.
     * Null or blank keeps both channels on {@link #output()}.
     * The audio thread opens the new lines, as {@link #setOutput(String)} does.
     */
    public void setRightOutput(String name) {
        if (name == null || name.isEmpty()) {
            rightName.set(null);
            return;
        }
        if (ListenDemo.isBlackHole(name)) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        rightName.set(name);
    }

    /**
     * Alignment between the two playback devices, in milliseconds.
     * Positive delays the right side. Negative delays the left side instead.
     */
    public void setRightDelayMillis(double millis) {
        if (!Double.isFinite(millis) || millis < -MAX_RIGHT_DELAY_MILLIS || millis > MAX_RIGHT_DELAY_MILLIS) {
            throw new IllegalArgumentException("delay");
        }
        rightDelayMillis = millis;
    }

    public String output() {
        return outputName.get();
    }

    public String rightOutput() {
        return rightName.get();
    }

    public String status() {
        return status;
    }

    public Throwable failure() {
        return failure;
    }

    public boolean ready() {
        return ready;
    }

    public boolean awaitReady(long millis) throws InterruptedException {
        if (millis < 0L) {
            throw new IllegalArgumentException("millis");
        }
        started.await(millis, TimeUnit.MILLISECONDS);
        return ready;
    }

    /**
     * Stops the loop. Closes the source so a blocking read returns.
     */
    public void requestStop() {
        running = false;
        closeQuietly(source);
    }

    @Override
    public void run() {
        String current = outputName.get();
        String currentRight = null;
        AudioSink sink;
        try {
            sink = openOutput(current, currentRight);
        } catch (RuntimeException ex) {
            failure = ex;
            status = message(ex);
            started.countDown();
            return;
        }
        if (sink == null) {
            failure = new IllegalStateException("output did not open");
            status = failure.getMessage();
            started.countDown();
            return;
        }
        ready = true;
        status = "output: " + current;
        started.countDown();
        AudioFormat format = source.format();
        float[] block = new float[format.sampleCount(blockFrames)];
        int needleAt = -1;
        try {
            while (running) {
                String want = outputName.get();
                String wantRight = rightName.get();
                if (wantRight != null && wantRight.isEmpty()) {
                    wantRight = null;
                }
                if (!want.equals(current) || !sameDevice(wantRight, currentRight)) {
                    AudioSink next = null;
                    try {
                        next = openOutput(want, wantRight);
                    } catch (RuntimeException ex) {
                        status = message(ex);
                        outputName.compareAndSet(want, current);
                        rightName.compareAndSet(wantRight, currentRight);
                    }
                    if (next != null) {
                        closeQuietly(sink);
                        sink = next;
                        current = want;
                        currentRight = wantRight;
                        status = outputStatus(current, currentRight);
                    }
                }
                if (sink instanceof SplitOutput) {
                    ((SplitOutput) sink).apply(rightDelayMillis);
                }
                if (armNeedle.compareAndSet(true, false)) {
                    needleAt = 0;
                }
                int frames;
                try {
                    frames = source.read(block);
                } catch (RuntimeException ex) {
                    if (!running) {
                        return;
                    }
                    throw ex;
                }
                if (!running) {
                    return;
                }
                if (frames < 0) {
                    status = "input ended";
                    return;
                }
                if (frames == 0) {
                    continue;
                }
                if (inputSilent) {
                    int count = frames * format.channels();
                    for (int i = 0; i < count; i++) {
                        block[i] = 0f;
                    }
                }
                float needleLevel = (float) needleGain.skip(frames);
                if (needleAt >= 0) {
                    int channels = format.channels();
                    int start = needleAt;
                    needleAt = NeedleDrop.mix(block, frames, channels, needle, start);
                    int copied = copiedFrames(start, needleAt, frames, needle.length / channels);
                    if (copied > 0) {
                        int count = copied * channels;
                        for (int i = 0; i < count; i++) {
                            block[i] = block[i] * needleLevel;
                        }
                    }
                }
                chain.process(block, frames);
                sink.write(block, frames);
            }
        } catch (RuntimeException ex) {
            if (running) {
                failure = ex;
                status = message(ex);
            }
        } finally {
            closeQuietly(sink);
            closeQuietly(source);
        }
    }

    /**
     * Positive {@code millis} delays the right side. Negative delays the left side.
     * The sink slews to the new offset, so the audio thread may call this every block.
     */
    static void applyRightDelay(SplitSpeakerSink sink, double millis) {
        if (sink == null) {
            throw new IllegalArgumentException("sink");
        }
        if (!Double.isFinite(millis) || millis < -MAX_RIGHT_DELAY_MILLIS || millis > MAX_RIGHT_DELAY_MILLIS) {
            throw new IllegalArgumentException("delay");
        }
        if (millis >= 0.0) {
            sink.setDelayMillis(SplitSpeakerSink.Side.LEFT, 0.0);
            sink.setDelayMillis(SplitSpeakerSink.Side.RIGHT, millis);
        } else {
            sink.setDelayMillis(SplitSpeakerSink.Side.LEFT, -millis);
            sink.setDelayMillis(SplitSpeakerSink.Side.RIGHT, 0.0);
        }
    }

    private AudioSink openOutput(String leftName, String rightName) {
        if (rightName == null || rightName.isEmpty()) {
            return sinks.open(leftName);
        }
        if (ListenDemo.isBlackHole(rightName)) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        AudioSink left = sinks.open(leftName);
        AudioSink right;
        try {
            right = sinks.open(rightName);
        } catch (RuntimeException ex) {
            closeQuietly(left);
            throw ex;
        }
        AudioFormat format = source.format();
        int budget = delayBudget(format.sampleRate());
        try {
            SplitSpeakerSink split = new SplitSpeakerSink(
                    format,
                    left,
                    right,
                    SplitSpeakerSink.ChannelMode.DUPLICATE,
                    SplitSpeakerSink.ChannelMode.DUPLICATE,
                    0,
                    0,
                    budget,
                    blockFrames,
                    SplitSpeakerSink.DEFAULT_SMOOTHING_SECONDS);
            return new SplitOutput(split, left, right);
        } catch (RuntimeException ex) {
            closeQuietly(left);
            closeQuietly(right);
            throw ex;
        }
    }

    static int delayBudget(int sampleRate) {
        double samples = sampleRate * MAX_RIGHT_DELAY_MILLIS / 1000.0;
        int budget = (int) Math.ceil(samples) + 1;
        if (budget < 1 || budget > SplitSpeakerSink.MAX_DELAY_SAMPLES) {
            throw new IllegalArgumentException("delay");
        }
        return budget;
    }

    private static boolean sameDevice(String left, String right) {
        if (left == null || left.isEmpty()) {
            return right == null || right.isEmpty();
        }
        return left.equals(right);
    }

    private static String outputStatus(String left, String right) {
        if (right == null || right.isEmpty()) {
            return "output: " + left;
        }
        return "output: " + left + " / " + right;
    }

    private static int copiedFrames(int start, int next, int blockFrames, int needleFrames) {
        int copied;
        if (next < 0) {
            copied = needleFrames - start;
        } else {
            copied = next - start;
        }
        if (copied > blockFrames) {
            copied = blockFrames;
        }
        if (copied < 0) {
            copied = 0;
        }
        return copied;
    }

    private static String message(Throwable ex) {
        if (ex.getMessage() == null || ex.getMessage().isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        return ex.getMessage();
    }

    private static final class SplitOutput implements AudioSink, AutoCloseable {
        private final SplitSpeakerSink split;
        private final AudioSink left;
        private final AudioSink right;

        private SplitOutput(SplitSpeakerSink split, AudioSink left, AudioSink right) {
            this.split = split;
            this.left = left;
            this.right = right;
        }

        private void apply(double millis) {
            applyRightDelay(split, millis);
        }

        @Override
        public AudioFormat format() {
            return split.format();
        }

        @Override
        public void write(float[] buffer, int frames) {
            split.write(buffer, frames);
        }

        @Override
        public void close() {
            closeQuietly(left);
            closeQuietly(right);
        }
    }

    private static void closeQuietly(Object resource) {
        if (resource instanceof AutoCloseable) {
            try {
                ((AutoCloseable) resource).close();
            } catch (Exception ex) {
                // Switching outputs, or the source was already closed to unblock a read.
            }
        }
    }
}
