package audiolab;

/**
 * One playback device: measures its clock, and resamples so its buffer stays near half full.
 * The resampler is always in the path. Turning correction off slews the ratio back to 1,
 * which at an integer phase copies samples unchanged after a few frames of lookahead.
 * The manual inter-speaker delay stays outside this class. {@link #write} does not allocate.
 */
final class OutputMeter implements AudioSink, AutoCloseable {
    private final AudioSink sink;
    private final PlaybackClock clock;
    private final DriftGate gate;
    private final double sampleRate;
    private final ClockDrift drift;
    private final BufferFill fill;
    private final FillController controller;
    private final UnderrunWatch underruns;
    private final DriftResampler resampler;
    private final float[] scratch;
    private final int scratchFrames;
    private long pendingInput;
    private long pendingNanos;
    private long lastNanos;
    private boolean noted;
    private boolean haveLast;

    OutputMeter(AudioSink sink, PlaybackClock clock, int maxFrames, DriftGate gate, String name) {
        if (sink == null || clock == null || gate == null) {
            throw new IllegalArgumentException("sink");
        }
        if (maxFrames <= 0) {
            throw new IllegalArgumentException("maxFrames");
        }
        AudioFormat format = sink.format();
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        int buffer = clock.bufferFrames();
        if (buffer <= 0) {
            throw new IllegalArgumentException("bufferFrames");
        }
        this.sink = sink;
        this.clock = clock;
        this.gate = gate;
        this.sampleRate = format.sampleRate();
        this.drift = new ClockDrift(sampleRate);
        this.fill = new BufferFill();
        int targetFrames = buffer / 2;
        if (targetFrames < 1) {
            targetFrames = 1;
        }
        double targetMillis = targetFrames * 1000.0 / sampleRate;
        this.controller = new FillController(sampleRate, targetMillis);
        double maxMillis = (buffer - maxFrames) * 1000.0 / sampleRate;
        if (maxMillis < targetMillis) {
            maxMillis = targetMillis;
        }
        this.underruns = new UnderrunWatch(controller, new UnderrunLog(name), maxMillis);
        this.resampler = new DriftResampler(format, maxFrames);
        this.scratchFrames = maxFrames + 8;
        this.scratch = new float[format.sampleCount(scratchFrames)];
        try {
            float[] silence = new float[format.sampleCount(targetFrames)];
            sink.write(silence, targetFrames);
        } catch (RuntimeException ex) {
            close();
            throw ex;
        }
        observe();
    }

    /**
     * Audio thread, before {@link #write}. {@code inputFrames} is the capture read count
     * and {@code nanos} is {@code System.nanoTime()}.
     */
    void noteInput(long inputFrames, long nanos) {
        pendingInput = inputFrames;
        pendingNanos = nanos;
        noted = true;
    }

    double driftPpm() {
        return drift.ppm();
    }

    double fillMillis() {
        return fill.millis();
    }

    double targetMillis() {
        return controller.targetMillis();
    }

    long underruns() {
        return underruns.count();
    }

    /** Off the audio thread. Prints underruns noted since the last drain. */
    int drainUnderruns(java.io.PrintStream out) {
        return underruns.log().drain(out);
    }

    @Override
    public AudioFormat format() {
        return sink.format();
    }

    @Override
    public void write(float[] buffer, int frames) {
        controller.setEnabled(gate.enabled());
        resampler.setPpm(controller.nextPpm(fill.millis(), frames));
        int produced = resampler.process(buffer, frames, scratch, scratchFrames);
        if (produced > 0) {
            sink.write(scratch, produced);
        }
        observe();
    }

    private void observe() {
        long nanos = pendingNanos;
        if (!noted) {
            nanos = System.nanoTime();
        }
        double dt = 0.0;
        if (haveLast && nanos >= lastNanos) {
            dt = (nanos - lastNanos) / 1_000_000_000.0;
        }
        haveLast = true;
        lastNanos = nanos;
        long written = clock.framesWritten();
        long played = clock.framesPlayed();
        fill.observe(written, played, sampleRate, dt);
        if (noted) {
            drift.observe(pendingInput, played, nanos);
        }
        underruns.observe(fill.rawMillis(), clock.starved(), System.currentTimeMillis());
    }

    @Override
    public void close() {
        if (sink instanceof AutoCloseable) {
            try {
                ((AutoCloseable) sink).close();
            } catch (Exception ex) {
                throw new IllegalStateException("sink did not close", ex);
            }
        }
    }
}
