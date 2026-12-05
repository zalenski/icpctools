package audiolab;

/**
 * Vinyl frequency response: a high-pass for rumble and a low-pass for a gentle high-frequency roll-off.
 * Both are second-order Butterworth biquads, so the passband is flat and there is no resonant peak.
 * {@link #setLowCutHz(double)}, {@link #setHighCutHz(double)}, and {@link #setBypassed(boolean)} are safe to call
 * while {@link #process(float[], int)} is running. Cutoffs slew to the new target. Bypass takes effect on the
 * next block, copies that block through unchanged, and does not update filter state.
 * {@code process} does not allocate.
 */
public final class VinylFrequencyResponse implements Processor {
    public static final double DEFAULT_LOW_CUT_HZ = 30.0;
    public static final double DEFAULT_HIGH_CUT_HZ = 12_000.0;
    public static final double DEFAULT_SMOOTHING_SECONDS = 0.02;
    /** Butterworth Q. Pass this to {@link Biquad} for the same corner shape. */
    public static final double BUTTERWORTH_Q = 0.7071067811865476;

    private final AudioFormat format;
    private final SmoothedParameter lowCut;
    private final SmoothedParameter highCut;
    private final Biquad[] rumble;
    private final Biquad[] rolloff;
    private double appliedLow;
    private double appliedHigh;
    private volatile boolean bypassed;

    public VinylFrequencyResponse(AudioFormat format) {
        this(format, DEFAULT_LOW_CUT_HZ, DEFAULT_HIGH_CUT_HZ, DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylFrequencyResponse(AudioFormat format, double lowCutHz, double highCutHz) {
        this(format, lowCutHz, highCutHz, DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylFrequencyResponse(AudioFormat format, double lowCutHz, double highCutHz, double smoothingSeconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        checkFrequency(format, lowCutHz);
        checkFrequency(format, highCutHz);
        this.format = format;
        this.lowCut = new SmoothedParameter(lowCutHz, format.sampleRate(), smoothingSeconds);
        this.highCut = new SmoothedParameter(highCutHz, format.sampleRate(), smoothingSeconds);
        this.rumble = new Biquad[format.channels()];
        this.rolloff = new Biquad[format.channels()];
        for (int channel = 0; channel < format.channels(); channel++) {
            rumble[channel] = new Biquad();
            rolloff[channel] = new Biquad();
        }
        apply(lowCutHz, highCutHz);
    }

    public void setLowCutHz(double hz) {
        checkFrequency(format, hz);
        lowCut.setTarget(hz);
    }

    public void setHighCutHz(double hz) {
        checkFrequency(format, hz);
        highCut.setTarget(hz);
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public double lowCutHz() {
        return lowCut.target();
    }

    public double highCutHz() {
        return highCut.target();
    }

    public boolean bypassed() {
        return bypassed;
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
        if (frames == 0 || bypassed) {
            return;
        }
        double low = lowCut.skip(frames);
        double high = highCut.skip(frames);
        if (low != appliedLow || high != appliedHigh) {
            apply(low, high);
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                float sample = rumble[channel].process(buffer[index]);
                buffer[index] = rolloff[channel].process(sample);
                index++;
            }
        }
    }

    private void apply(double lowHz, double highHz) {
        int channels = format.channels();
        double sampleRate = format.sampleRate();
        for (int channel = 0; channel < channels; channel++) {
            rumble[channel].setHighPass(sampleRate, lowHz, BUTTERWORTH_Q);
            rolloff[channel].setLowPass(sampleRate, highHz, BUTTERWORTH_Q);
        }
        appliedLow = lowHz;
        appliedHigh = highHz;
    }

    private static void checkFrequency(AudioFormat format, double hz) {
        if (!Double.isFinite(hz) || hz <= 0.0 || hz >= format.sampleRate() * 0.5) {
            throw new IllegalArgumentException("frequency must be in (0, Nyquist)");
        }
    }
}
