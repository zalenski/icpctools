package audiolab;

/**
 * Split-band de-esser. A 5–9 kHz band is followed with a fast envelope.
 * When that band is loud relative to the broadband level, only the band is reduced, by a few dB.
 * A 1 kHz tone never crosses the threshold, so it is left alone.
 * The checkbox starts off: {@link #setBypassed(boolean)} defaults to bypassed.
 * {@code setBypassed} is safe to call while {@link #process(float[], int)} runs.
 * {@code process} does not allocate.
 */
public final class DeEsser implements Processor {
    public static final double BAND_LOW_HZ = 5_000.0;
    public static final double BAND_HIGH_HZ = 9_000.0;
    /** High-band level, relative to the broadband envelope, that starts the reduction. */
    public static final double THRESHOLD_RATIO = 0.40;
    public static final double REDUCTION_DB = 6.0;
    public static final double ATTACK_SECONDS = 0.001;
    public static final double RELEASE_SECONDS = 0.030;

    private static final double MIN_BROAD = 1.0e-4;

    private final AudioFormat format;
    private final Biquad[] highPass;
    private final Biquad[] lowPass;
    private final float[] highEnv;
    private final float[] broadEnv;
    private final float[] gain;
    private final float attack;
    private final float release;
    private final float reductionGain;
    private volatile boolean bypassed = true;

    public DeEsser(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.format = format;
        int channels = format.channels();
        double sampleRate = format.sampleRate();
        if (BAND_HIGH_HZ >= sampleRate * 0.5) {
            throw new IllegalArgumentException("sample rate is too low for the de-esser band");
        }
        this.highPass = new Biquad[channels];
        this.lowPass = new Biquad[channels];
        this.highEnv = new float[channels];
        this.broadEnv = new float[channels];
        this.gain = new float[channels];
        for (int channel = 0; channel < channels; channel++) {
            highPass[channel] = new Biquad();
            highPass[channel].setHighPass(sampleRate, BAND_LOW_HZ, VinylFrequencyResponse.BUTTERWORTH_Q);
            lowPass[channel] = new Biquad();
            lowPass[channel].setLowPass(sampleRate, BAND_HIGH_HZ, VinylFrequencyResponse.BUTTERWORTH_Q);
            gain[channel] = 1f;
        }
        this.attack = coeff(sampleRate, ATTACK_SECONDS);
        this.release = coeff(sampleRate, RELEASE_SECONDS);
        this.reductionGain = (float) Math.pow(10.0, -REDUCTION_DB / 20.0);
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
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
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                float input = buffer[index];
                float high = lowPass[channel].process(highPass[channel].process(input));
                highEnv[channel] = follow(highEnv[channel], Math.abs(high));
                broadEnv[channel] = follow(broadEnv[channel], Math.abs(input));
                float target = 1f;
                if (broadEnv[channel] > MIN_BROAD && highEnv[channel] > broadEnv[channel] * (float) THRESHOLD_RATIO) {
                    target = reductionGain;
                }
                float step = release;
                if (target < gain[channel]) {
                    step = attack;
                }
                gain[channel] = gain[channel] + (step * (target - gain[channel]));
                buffer[index] = input - (high * (1f - gain[channel]));
                index++;
            }
        }
    }

    private float follow(float env, float magnitude) {
        float step = release;
        if (magnitude > env) {
            step = attack;
        }
        return env + (step * (magnitude - env));
    }

    private static float coeff(double sampleRate, double seconds) {
        return (float) (1.0 - Math.exp(-1.0 / (seconds * sampleRate)));
    }
}
