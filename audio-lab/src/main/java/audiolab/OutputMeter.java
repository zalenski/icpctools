package audiolab;

/**
 * Measures one playback device against frames read from the capture line.
 * The sink underneath is unchanged. {@link #write} does not allocate.
 */
final class OutputMeter implements AudioSink, AutoCloseable {
    private final AudioSink sink;
    private final PlaybackClock clock;
    private final double sampleRate;
    private final ClockDrift drift;
    private final BufferFill fill;
    private long pendingInput;
    private long pendingNanos;
    private long lastNanos;
    private boolean noted;
    private boolean haveLast;

    OutputMeter(AudioSink sink, PlaybackClock clock) {
        if (sink == null || clock == null) {
            throw new IllegalArgumentException("sink");
        }
        AudioFormat format = sink.format();
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.sink = sink;
        this.clock = clock;
        this.sampleRate = format.sampleRate();
        this.drift = new ClockDrift(sampleRate);
        this.fill = new BufferFill();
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

    @Override
    public AudioFormat format() {
        return sink.format();
    }

    @Override
    public void write(float[] buffer, int frames) {
        sink.write(buffer, frames);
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
