package audiolab;

/**
 * Puts a little punch back on attacks.
 * A fast envelope (about 1 ms of attack) follows the level. A slow one, about 40 ms,
 * follows that fast envelope, so a steady tone settles with the two together.
 * Where the fast envelope pulls ahead, the sample is boosted,
 * up to {@link #MAX_BOOST_DB}, and the boost itself slews so it does not click.
 * A steady tone ends with the two envelopes together, so it is not boosted.
 * The checkbox starts off.
 * {@link #setBypassed(boolean)} is safe to call while {@link #process(float[], int)} runs.
 * {@code process} does not allocate.
 */
public final class TransientShaper implements Processor {
    public static final double FAST_ATTACK_SECONDS = 0.001;
    public static final double SLOW_ATTACK_SECONDS = 0.040;
    public static final double MAX_BOOST_DB = 4.0;

    private static final double FAST_RELEASE_SECONDS = 0.030;
    private static final double GAIN_ATTACK_SECONDS = 0.001;
    private static final double GAIN_RELEASE_SECONDS = 0.030;
    /** Ripple on a steady tone is not an attack. */
    private static final float RATIO_FLOOR = 1.05f;
    private static final float MIN_LEVEL = 1.0e-5f;

    private final AudioFormat format;
    private final float fastAttack;
    private final float fastRelease;
    private final float slowCoeff;
    private final float gainAttack;
    private final float gainRelease;
    private final float maxGain;
    private final float[] fastEnv;
    private final float[] slowEnv;
    private final float[] gain;
    private volatile boolean bypassed = true;

    public TransientShaper(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.format = format;
        double sampleRate = format.sampleRate();
        int channels = format.channels();
        this.fastAttack = coeff(sampleRate, FAST_ATTACK_SECONDS);
        this.fastRelease = coeff(sampleRate, FAST_RELEASE_SECONDS);
        this.slowCoeff = coeff(sampleRate, SLOW_ATTACK_SECONDS);
        this.gainAttack = coeff(sampleRate, GAIN_ATTACK_SECONDS);
        this.gainRelease = coeff(sampleRate, GAIN_RELEASE_SECONDS);
        this.maxGain = (float) Math.pow(10.0, MAX_BOOST_DB / 20.0);
        this.fastEnv = new float[channels];
        this.slowEnv = new float[channels];
        this.gain = new float[channels];
        for (int channel = 0; channel < channels; channel++) {
            gain[channel] = 1f;
        }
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
                float magnitude = input;
                if (magnitude < 0f) {
                    magnitude = -magnitude;
                }
                fastEnv[channel] = follow(fastEnv[channel], magnitude, fastAttack, fastRelease);
                slowEnv[channel] = slowEnv[channel] + (slowCoeff * (fastEnv[channel] - slowEnv[channel]));
                float target = 1f;
                if (slowEnv[channel] > MIN_LEVEL && fastEnv[channel] > slowEnv[channel] * RATIO_FLOOR) {
                    float db = (float) (20.0 * Math.log10(fastEnv[channel] / slowEnv[channel]));
                    if (db > MAX_BOOST_DB) {
                        db = (float) MAX_BOOST_DB;
                    }
                    if (db > 0f) {
                        target = (float) Math.pow(10.0, db / 20.0);
                    }
                }
                if (target > maxGain) {
                    target = maxGain;
                }
                float step = gainRelease;
                if (target > gain[channel]) {
                    step = gainAttack;
                }
                gain[channel] = gain[channel] + (step * (target - gain[channel]));
                buffer[index] = input * gain[channel];
                index++;
            }
        }
    }

    private static float follow(float env, float magnitude, float attack, float release) {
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
