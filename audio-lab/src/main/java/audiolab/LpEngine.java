package audiolab;

import java.io.PrintStream;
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
    /** Largest coarse alignment, either side, in milliseconds. */
    public static final double MAX_RIGHT_DELAY_MILLIS = 500.0;
    /** Extra range on the fine slider, either side, in milliseconds. */
    public static final double MAX_FINE_DELAY_MILLIS = 3.0;
    /** Fine slider ticks. 300 steps is ±3 ms at 10 µs. */
    public static final int FINE_DELAY_STEPS = 300;

    private final AtomicReference<String> outputName;
    private final AtomicReference<String> rightName = new AtomicReference<>();
    private volatile double rightDelayMillis;
    private final float[] needle;
    private final SmoothedParameter needleGain;
    private final int blockFrames;
    private final double sampleRate;
    /** Null when the stream is mono. One stereo device delays a channel here. */
    private final StereoDelay stereoDelay;
    private volatile boolean realtimeRequested;
    private final AtomicBoolean armNeedle = new AtomicBoolean();
    private final CountDownLatch started = new CountDownLatch(1);
    private volatile boolean running = true;
    private volatile boolean ready;
    private volatile boolean inputSilent;
    private volatile String status = "starting";
    private volatile Throwable failure;
    private final DriftGate driftGate = new DriftGate();
    private long inputFrames;
    private volatile double mainDriftPpm = Double.NaN;
    private volatile double mainFillMillis = Double.NaN;
    private volatile double mainTargetMillis = Double.NaN;
    private volatile long mainUnderruns;
    private volatile double rightDriftPpm = Double.NaN;
    private volatile double rightFillMillis = Double.NaN;
    private volatile double rightTargetMillis = Double.NaN;
    private volatile long rightUnderruns;
    private volatile long inputFullOverflows;
    private volatile long inputGapOverflows;
    private volatile boolean rightClockActive;
    private volatile OutputMeter mainMeter;
    private volatile OutputMeter rightMeter;
    /** Same block the speakers get. Null when WebRTC is off, which is the default. */
    private volatile AudioSink webRtc;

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
        this.sampleRate = format.sampleRate();
        if (format.channels() == 2) {
            this.stereoDelay = new StereoDelay(
                    format.sampleRate(),
                    delayBudget(format.sampleRate()),
                    SplitSpeakerSink.DEFAULT_SMOOTHING_SECONDS);
        } else {
            this.stereoDelay = null;
        }
    }

    /**
     * Asks the audio thread to take the Mach time-constraint policy.
     * The thread applies it once. A later {@code false} does not remove it.
     * Safe to call from the window thread. Default is off.
     */
    public void setRealtime(boolean enabled) {
        realtimeRequested = enabled;
    }

    /**
     * Receives the same block the speakers get, after the chain and any stereo delay.
     * Null leaves playback unchanged. The sink must not block. A failure is detached
     * so the speakers keep going. Set this before {@link #run()}.
     */
    public void setWebRtc(AudioSink sink) {
        webRtc = sink;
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
     * Alignment of the two channels, in milliseconds.
     * Positive delays the left side (slider to the right). Negative delays the right side (slider to the left).
     * Two devices use the per-device delay. One stereo device delays that device's channels the same way.
     * A mono output ignores this.
     * The value may include the fine slider, so the limit is {@link #MAX_RIGHT_DELAY_MILLIS}
     * plus {@link #MAX_FINE_DELAY_MILLIS}.
     */
    public void setRightDelayMillis(double millis) {
        if (!Double.isFinite(millis) || millis < -maxTotalDelayMillis() || millis > maxTotalDelayMillis()) {
            throw new IllegalArgumentException("delay");
        }
        rightDelayMillis = millis;
    }

    /** Coarse slider plus fine slider. The sum may pass ±{@link #MAX_RIGHT_DELAY_MILLIS}. */
    public static double combinedRightDelayMillis(double coarseMillis, double fineMillis) {
        if (!Double.isFinite(coarseMillis) || coarseMillis < -MAX_RIGHT_DELAY_MILLIS || coarseMillis > MAX_RIGHT_DELAY_MILLIS) {
            throw new IllegalArgumentException("coarse");
        }
        if (!Double.isFinite(fineMillis) || fineMillis < -MAX_FINE_DELAY_MILLIS || fineMillis > MAX_FINE_DELAY_MILLIS) {
            throw new IllegalArgumentException("fine");
        }
        return coarseMillis + fineMillis;
    }

    /** One fine-slider step, in milliseconds. Ten microseconds. */
    public static double fineStepMillis() {
        return MAX_FINE_DELAY_MILLIS / FINE_DELAY_STEPS;
    }

    /** Milliseconds for a fine-slider tick. Zero is the centre. */
    public static double fineMillis(int steps) {
        if (steps < -FINE_DELAY_STEPS || steps > FINE_DELAY_STEPS) {
            throw new IllegalArgumentException("steps");
        }
        return steps * 10.0 / 1000.0;
    }

    static double maxTotalDelayMillis() {
        return MAX_RIGHT_DELAY_MILLIS + MAX_FINE_DELAY_MILLIS;
    }

    public String output() {
        return outputName.get();
    }

    public String rightOutput() {
        return rightName.get();
    }

    /** Output clock minus the capture clock, in parts per million. NaN while the window fills. */
    public double mainDriftPpm() {
        return mainDriftPpm;
    }

    /** Smoothed playback-buffer level for the main output, in milliseconds. */
    public double mainFillMillis() {
        return mainFillMillis;
    }

    /** Fill the drift correction is steering toward, in milliseconds. NaN before the line opens. */
    public double mainTargetMillis() {
        return mainTargetMillis;
    }

    /** Underruns counted on the main output since it was opened. */
    public long mainUnderruns() {
        return mainUnderruns;
    }

    /** Same as {@link #mainDriftPpm()} for the right-channel device. NaN when that device is off. */
    public double rightDriftPpm() {
        return rightDriftPpm;
    }

    /** Smoothed playback-buffer level for the right-channel device, in milliseconds. */
    public double rightFillMillis() {
        return rightFillMillis;
    }

    /** Fill target for the right-channel device, in milliseconds. NaN when that device is off. */
    public double rightTargetMillis() {
        return rightTargetMillis;
    }

    /** Underruns counted on the right-channel device since it was opened. */
    public long rightUnderruns() {
        return rightUnderruns;
    }

    /** Capture-full spells since the input opened. The position did not jump. */
    public long inputFullOverflows() {
        return inputFullOverflows;
    }

    /** Capture-gap spells since the input opened. The position jumped. */
    public long inputGapOverflows() {
        return inputGapOverflows;
    }

    /**
     * Prints underrun lines stored since the last call.
     * The window calls this off the audio thread.
     */
    public void drainUnderruns(PrintStream out) {
        OutputMeter main = mainMeter;
        OutputMeter right = rightMeter;
        if (main != null) {
            main.drainUnderruns(out);
        }
        if (right != null) {
            right.drainUnderruns(out);
        }
    }

    /**
     * Prints capture-full and capture-gap lines stored since the last call.
     * The window calls this off the audio thread.
     */
    public void drainOverflows(PrintStream out) {
        if (source instanceof CaptureClock) {
            ((CaptureClock) source).drainOverflows(out);
        }
    }

    /** True while a second device is open and being measured. */
    public boolean rightClockActive() {
        return rightClockActive;
    }

    /**
     * When true, each output is resampled so its buffer stays near half full.
     * When false, the ratio slews back to 1. Starts on.
     */
    public void setDriftCorrection(boolean enabled) {
        driftGate.setEnabled(enabled);
    }

    public boolean driftCorrection() {
        return driftGate.enabled();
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
            remember(sink);
        } catch (RuntimeException ex) {
            failure = ex;
            status = message(ex);
            started.countDown();
            finishWebRtc();
            return;
        }
        if (sink == null) {
            failure = new IllegalStateException("output did not open");
            status = failure.getMessage();
            started.countDown();
            finishWebRtc();
            return;
        }
        ready = true;
        status = "output: " + current;
        started.countDown();
        AudioFormat format = source.format();
        float[] block = new float[format.sampleCount(blockFrames)];
        int needleAt = -1;
        boolean realtimeTried = false;
        try {
            while (running) {
                if (realtimeRequested && !realtimeTried) {
                    realtimeTried = true;
                    MachRealtime.enable(blockFrames, sampleRate, System.err);
                }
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
                        remember(sink);
                        current = want;
                        currentRight = wantRight;
                        status = outputStatus(current, currentRight);
                        mainDriftPpm = Double.NaN;
                        mainFillMillis = Double.NaN;
                        mainTargetMillis = Double.NaN;
                        mainUnderruns = 0L;
                        rightDriftPpm = Double.NaN;
                        rightFillMillis = Double.NaN;
                        rightTargetMillis = Double.NaN;
                        rightUnderruns = 0L;
                        rightClockActive = false;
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
                publishOverflows();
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
                needleGain.skip(frames);
                chain.process(block, frames);
                // After the chain: the delay and the LP filters must not bury the drop.
                if (needleAt >= 0) {
                    int channels = format.channels();
                    int start = needleAt;
                    needleAt = NeedleDrop.mix(block, frames, channels, needle, start);
                    int copied = copiedFrames(start, needleAt, frames, needle.length / channels);
                    if (copied > 0) {
                        float needleLevel = (float) needleGain.target();
                        int count = copied * channels;
                        for (int i = 0; i < count; i++) {
                            block[i] = block[i] * needleLevel;
                        }
                    }
                }
                long captured = capturedFrames(frames);
                long now = System.nanoTime();
                noteInput(sink, captured, now);
                if (stereoDelay != null && !(sink instanceof SplitOutput) && sink.format().channels() == 2) {
                    stereoDelay.apply(block, frames, rightDelayMillis);
                }
                sink.write(block, frames);
                copyToWebRtc(block, frames);
                publishClocks(sink);
            }
        } catch (RuntimeException ex) {
            if (running) {
                failure = ex;
                status = message(ex);
            }
        } finally {
            closeQuietly(sink);
            closeQuietly(source);
            finishWebRtc();
        }
    }

    private void copyToWebRtc(float[] block, int frames) {
        AudioSink phone = webRtc;
        if (phone == null) {
            return;
        }
        try {
            phone.write(block, frames);
        } catch (RuntimeException ex) {
            webRtc = null;
            System.err.println("webrtc tap stopped: " + message(ex));
        }
    }

    private void finishWebRtc() {
        closeQuietly(webRtc);
        webRtc = null;
    }

    /**
     * Positive {@code millis} delays the left side. Negative delays the right side.
     * That matches the slider: dragging left moves the image left by holding the right speaker back.
     * The sink slews to the new offset, so the audio thread may call this every block.
     */
    static void applyRightDelay(SplitSpeakerSink sink, double millis) {
        if (sink == null) {
            throw new IllegalArgumentException("sink");
        }
        if (!Double.isFinite(millis) || millis < -maxTotalDelayMillis() || millis > maxTotalDelayMillis()) {
            throw new IllegalArgumentException("delay");
        }
        SpeakerOffset.assign(sink, millis);
    }

    private void publishOverflows() {
        if (source instanceof CaptureClock) {
            CaptureClock clock = (CaptureClock) source;
            inputFullOverflows = clock.fullOverflows();
            inputGapOverflows = clock.gapOverflows();
        }
    }

    private long capturedFrames(int frames) {
        if (source instanceof CaptureClock) {
            return ((CaptureClock) source).framesRead();
        }
        inputFrames += frames;
        return inputFrames;
    }

    private static void noteInput(AudioSink sink, long captured, long nanos) {
        if (sink instanceof SplitOutput) {
            ((SplitOutput) sink).noteInput(captured, nanos);
            return;
        }
        if (sink instanceof OutputMeter) {
            ((OutputMeter) sink).noteInput(captured, nanos);
        }
    }

    private void publishClocks(AudioSink sink) {
        if (sink instanceof SplitOutput) {
            SplitOutput split = (SplitOutput) sink;
            mainDriftPpm = split.leftDriftPpm();
            mainFillMillis = split.leftFillMillis();
            mainTargetMillis = split.leftTargetMillis();
            mainUnderruns = split.leftUnderruns();
            if (split.rightMeasured()) {
                rightDriftPpm = split.rightDriftPpm();
                rightFillMillis = split.rightFillMillis();
                rightTargetMillis = split.rightTargetMillis();
                rightUnderruns = split.rightUnderruns();
                rightClockActive = true;
            } else {
                rightDriftPpm = Double.NaN;
                rightFillMillis = Double.NaN;
                rightTargetMillis = Double.NaN;
                rightUnderruns = 0L;
                rightClockActive = false;
            }
            return;
        }
        if (sink instanceof OutputMeter) {
            OutputMeter meter = (OutputMeter) sink;
            mainDriftPpm = meter.driftPpm();
            mainFillMillis = meter.fillMillis();
            mainTargetMillis = meter.targetMillis();
            mainUnderruns = meter.underruns();
        }
        rightDriftPpm = Double.NaN;
        rightFillMillis = Double.NaN;
        rightTargetMillis = Double.NaN;
        rightUnderruns = 0L;
        rightClockActive = false;
    }

    private void remember(AudioSink sink) {
        if (sink instanceof SplitOutput) {
            SplitOutput split = (SplitOutput) sink;
            mainMeter = asMeter(split.left);
            rightMeter = asMeter(split.right);
            return;
        }
        mainMeter = asMeter(sink);
        rightMeter = null;
    }

    private static OutputMeter asMeter(AudioSink sink) {
        if (sink instanceof OutputMeter) {
            return (OutputMeter) sink;
        }
        return null;
    }

    private AudioSink measure(AudioSink sink, String name) {
        if (sink instanceof PlaybackClock) {
            return new OutputMeter(sink, (PlaybackClock) sink, blockFrames, driftGate, name);
        }
        return sink;
    }

    private AudioSink openOutput(String leftName, String rightName) {
        if (rightName == null || rightName.isEmpty()) {
            return measure(sinks.open(leftName), leftName);
        }
        if (ListenDemo.isBlackHole(rightName)) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        AudioSink left = measure(sinks.open(leftName), leftName);
        AudioSink right;
        try {
            right = measure(sinks.open(rightName), rightName);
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
        double samples = sampleRate * maxTotalDelayMillis() / 1000.0;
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

        private void noteInput(long captured, long nanos) {
            if (left instanceof OutputMeter) {
                ((OutputMeter) left).noteInput(captured, nanos);
            }
            if (right instanceof OutputMeter) {
                ((OutputMeter) right).noteInput(captured, nanos);
            }
        }

        private double leftDriftPpm() {
            if (left instanceof OutputMeter) {
                return ((OutputMeter) left).driftPpm();
            }
            return Double.NaN;
        }

        private double leftFillMillis() {
            if (left instanceof OutputMeter) {
                return ((OutputMeter) left).fillMillis();
            }
            return Double.NaN;
        }

        private double leftTargetMillis() {
            if (left instanceof OutputMeter) {
                return ((OutputMeter) left).targetMillis();
            }
            return Double.NaN;
        }

        private long leftUnderruns() {
            if (left instanceof OutputMeter) {
                return ((OutputMeter) left).underruns();
            }
            return 0L;
        }

        private boolean rightMeasured() {
            return right instanceof OutputMeter;
        }

        private double rightDriftPpm() {
            if (right instanceof OutputMeter) {
                return ((OutputMeter) right).driftPpm();
            }
            return Double.NaN;
        }

        private double rightFillMillis() {
            if (right instanceof OutputMeter) {
                return ((OutputMeter) right).fillMillis();
            }
            return Double.NaN;
        }

        private double rightTargetMillis() {
            if (right instanceof OutputMeter) {
                return ((OutputMeter) right).targetMillis();
            }
            return Double.NaN;
        }

        private long rightUnderruns() {
            if (right instanceof OutputMeter) {
                return ((OutputMeter) right).underruns();
            }
            return 0L;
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
