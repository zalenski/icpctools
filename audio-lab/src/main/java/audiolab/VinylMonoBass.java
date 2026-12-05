package audiolab;

/**
 * Mono bass and limited channel separation.
 * A Linkwitz-Riley 4th-order crossover (two cascaded Butterworth biquads) splits each channel.
 * The low band is summed to mono as {@code (left + right) / 2}. The high band stays stereo, with
 * crosstalk mixed in and scaled so a centered signal keeps its level:
 * {@code outL = low + (highL + k * highR) / (1 + k)} and the same with the channels swapped.
 * {@code k} is the linear crosstalk gain. The default is -25 dB.
 * {@link #setCrossoverHz(double)}, {@link #setCrosstalkDb(double)}, and {@link #setBypassed(boolean)}
 * are safe to call while {@link #process(float[], int)} runs. The crossover and the crosstalk slew.
 * Bypass takes effect on the next block, copies that block through unchanged, and does not update filter state.
 * This effect needs stereo. {@code process} does not allocate.
 */
public final class VinylMonoBass implements Processor {
    public static final double DEFAULT_CROSSOVER_HZ = 150.0;
    public static final double DEFAULT_CROSSTALK_DB = -25.0;

    private final AudioFormat format;
    private final SmoothedParameter crossover;
    private final SmoothedParameter crosstalkDb;
    private final Biquad[] lowFirst = new Biquad[2];
    private final Biquad[] lowSecond = new Biquad[2];
    private final Biquad[] highFirst = new Biquad[2];
    private final Biquad[] highSecond = new Biquad[2];
    private double appliedCrossover;
    private volatile boolean bypassed;

    public VinylMonoBass(AudioFormat format) {
        this(format, DEFAULT_CROSSOVER_HZ, DEFAULT_CROSSTALK_DB, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylMonoBass(AudioFormat format, double crossoverHz, double crosstalkDb) {
        this(format, crossoverHz, crosstalkDb, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylMonoBass(AudioFormat format, double crossoverHz, double crosstalkDb, double smoothingSeconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (format.channels() != 2) {
            throw new IllegalArgumentException("VinylMonoBass needs stereo");
        }
        checkCrossover(format, crossoverHz);
        checkCrosstalk(crosstalkDb);
        this.format = format;
        this.crossover = new SmoothedParameter(crossoverHz, format.sampleRate(), smoothingSeconds);
        this.crosstalkDb = new SmoothedParameter(crosstalkDb, format.sampleRate(), smoothingSeconds);
        for (int channel = 0; channel < 2; channel++) {
            lowFirst[channel] = new Biquad();
            lowSecond[channel] = new Biquad();
            highFirst[channel] = new Biquad();
            highSecond[channel] = new Biquad();
        }
        apply(crossoverHz);
    }

    public void setCrossoverHz(double hz) {
        checkCrossover(format, hz);
        crossover.setTarget(hz);
    }

    public void setCrosstalkDb(double db) {
        checkCrosstalk(db);
        crosstalkDb.setTarget(db);
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public double crossoverHz() {
        return crossover.target();
    }

    public double crosstalkDb() {
        return crosstalkDb.target();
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
        long samples = (long) frames * 2L;
        if (samples > buffer.length) {
            throw new IllegalArgumentException("frames do not fit in the buffer");
        }
        if (frames == 0 || bypassed) {
            return;
        }
        double hz = crossover.skip(frames);
        if (hz != appliedCrossover) {
            apply(hz);
        }
        double mix = Math.pow(10.0, crosstalkDb.skip(frames) / 20.0);
        double norm = 1.0 / (1.0 + mix);
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float inLeft = buffer[index];
            float inRight = buffer[index + 1];
            float lowLeft = lowSecond[0].process(lowFirst[0].process(inLeft));
            float lowRight = lowSecond[1].process(lowFirst[1].process(inRight));
            float highLeft = highSecond[0].process(highFirst[0].process(inLeft));
            float highRight = highSecond[1].process(highFirst[1].process(inRight));
            double low = 0.5 * ((double) lowLeft + (double) lowRight);
            buffer[index] = (float) (low + ((double) highLeft + mix * (double) highRight) * norm);
            buffer[index + 1] = (float) (low + ((double) highRight + mix * (double) highLeft) * norm);
            index += 2;
        }
    }

    private void apply(double crossoverHz) {
        double sampleRate = format.sampleRate();
        double q = VinylFrequencyResponse.BUTTERWORTH_Q;
        for (int channel = 0; channel < 2; channel++) {
            lowFirst[channel].setLowPass(sampleRate, crossoverHz, q);
            lowSecond[channel].setLowPass(sampleRate, crossoverHz, q);
            highFirst[channel].setHighPass(sampleRate, crossoverHz, q);
            highSecond[channel].setHighPass(sampleRate, crossoverHz, q);
        }
        appliedCrossover = crossoverHz;
    }

    private static void checkCrossover(AudioFormat format, double hz) {
        if (!Double.isFinite(hz) || hz <= 0.0 || hz >= format.sampleRate() * 0.5) {
            throw new IllegalArgumentException("crossover must be in (0, Nyquist)");
        }
    }

    private static void checkCrosstalk(double db) {
        if (!Double.isFinite(db) || db > 0.0) {
            throw new IllegalArgumentException("crosstalkDb must be <= 0");
        }
    }
}
