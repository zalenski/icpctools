package audiolab;

/**
 * Vinyl surface noise: filtered hiss, random crackle, and an optional once-per-revolution scratch.
 * Most of the hiss and every dust click is shared by the channels, with a smaller independent part,
 * the way one dust particle is heard in both groove walls. About one click in fifteen is several times
 * louder. The scratch is one tick per revolution, {@code 1.8} s at 33 1/3 rpm, and is off unless turned on.
 * {@link #setRpm(double)} changes that period. 45 rpm is {@code 60/45} s, about {@code 1.33} s.
 * The generator is the same 48-bit LCG as {@link NoiseSource}, so a seed repeats exactly.
 * {@link #setHissLevel(double)}, {@link #setCrackleLevel(double)}, {@link #setCrackleRate(double)},
 * {@link #setHissEnabled(boolean)}, {@link #setCrackleEnabled(boolean)}, {@link #setScratch(boolean)},
 * {@link #setHissDb(double)}, {@link #setCrackleDb(double)}, {@link #setScratchDb(double)},
 * {@link #setRpm(double)}, and {@link #setOutputDb(double)} are safe to call
 * while {@link #process(float[], int)} runs.
 * Each part has its own enable and a dB trim. {@code 0} dB is today's level for that part.
 * {@link #setOutputDb(double)} is a master trim on top of those. The processor is bypassed when
 * {@link #setBypassed(boolean)} is set, and also when hiss, crackle, and scratch are all off.
 * Bypass copies the next block through unchanged and does not advance the generator.
 * {@code process} does not allocate.
 */
public final class VinylSurfaceNoise implements Processor {
    public static final double DEFAULT_HISS = 0.008;
    public static final double DEFAULT_CRACKLE = 0.1;
    public static final double DEFAULT_CRACKLE_RATE = 12.0;
    /** 33 1/3 revolutions per minute. One revolution is {@link #SCRATCH_PERIOD_SECONDS}. */
    public static final double RPM_33 = 100.0 / 3.0;
    /** A 7-inch single. One revolution is {@code 60/45} seconds. */
    public static final double RPM_45 = 45.0;
    public static final double SCRATCH_PERIOD_SECONDS = 1.8;
    public static final long DEFAULT_SEED = 1L;
    public static final double MAX_LEVEL = 1.0;
    public static final double MAX_CRACKLE_RATE = 200.0;
    /** Output trim for the added hiss, crackle, and scratch. {@code 0} dB is today's level. */
    public static final double MIN_OUTPUT_DB = -24.0;
    /** Top of the fader. The bottom is −∞, not {@link #MIN_OUTPUT_DB}. */
    public static final double MAX_OUTPUT_DB = 12.0;

    private static final long LCG_MULTIPLIER = 0x5DEECE66DL;
    private static final long LCG_ADDEND = 0xBL;
    private static final long LCG_MASK = (1L << 48) - 1L;
    private static final double HISS_SHARED = Math.sqrt(0.9);
    private static final double HISS_DECOR = Math.sqrt(0.1);
    private static final double CRACKLE_DECOR = 0.35;
    private static final double POP_CHANCE = 1.0 / 15.0;
    private static final double POP_GAIN = 5.0;
    private static final double SCRATCH_LEVEL = 0.45;
    private static final double DECAY_SECONDS = 0.0015;
    private static final double HISS_HZ = 2_500.0;
    private static final double FLUSH = 1.0e-8;

    private final AudioFormat format;
    private final SmoothedParameter hissLevel;
    private final SmoothedParameter crackleLevel;
    private final SmoothedParameter crackleRate;
    private final SmoothedParameter hissGain;
    private final SmoothedParameter crackleGain;
    private final SmoothedParameter scratchGain;
    private final SmoothedParameter outputGain;
    private final Biquad sharedHiss;
    private final Biquad[] channelHiss;
    private final double[] channelEnv;
    private final float hissScale;
    private final double decay;
    private volatile long scratchPeriod;
    private volatile double rpm;
    private long state;
    private double sharedEnv;
    private double scratchEnv;
    private long scratchCountdown;
    private volatile boolean hissEnabled = true;
    private volatile boolean crackleEnabled = true;
    private volatile boolean scratch;
    private volatile boolean bypassed;
    private volatile double hissDb;
    private volatile double crackleDb;
    private volatile double scratchDb;
    private volatile double outputDb;

    public VinylSurfaceNoise(AudioFormat format) {
        this(format, DEFAULT_SEED);
    }

    public VinylSurfaceNoise(AudioFormat format, long seed) {
        this(format, seed, DEFAULT_HISS, DEFAULT_CRACKLE, DEFAULT_CRACKLE_RATE, false, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylSurfaceNoise(
            AudioFormat format,
            long seed,
            double hiss,
            double crackle,
            double cracklePerSecond,
            boolean scratch,
            double smoothingSeconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        checkLevel(hiss, "hiss");
        checkLevel(crackle, "crackle");
        checkRate(cracklePerSecond);
        this.format = format;
        double sampleRate = format.sampleRate();
        this.hissLevel = new SmoothedParameter(hiss, sampleRate, smoothingSeconds);
        this.crackleLevel = new SmoothedParameter(crackle, sampleRate, smoothingSeconds);
        this.crackleRate = new SmoothedParameter(cracklePerSecond, sampleRate, smoothingSeconds);
        this.hissGain = new SmoothedParameter(1.0, sampleRate, smoothingSeconds);
        this.crackleGain = new SmoothedParameter(1.0, sampleRate, smoothingSeconds);
        this.scratchGain = new SmoothedParameter(1.0, sampleRate, smoothingSeconds);
        this.outputGain = new SmoothedParameter(1.0, sampleRate, smoothingSeconds);
        this.state = (seed ^ LCG_MULTIPLIER) & LCG_MASK;
        this.sharedHiss = new Biquad();
        this.channelHiss = new Biquad[format.channels()];
        this.channelEnv = new double[format.channels()];
        double cutoff = HISS_HZ;
        if (cutoff >= sampleRate * 0.45) {
            cutoff = sampleRate * 0.2;
        }
        double q = VinylFrequencyResponse.BUTTERWORTH_Q;
        sharedHiss.setHighPass(sampleRate, cutoff, q);
        for (int channel = 0; channel < format.channels(); channel++) {
            channelHiss[channel] = new Biquad();
            channelHiss[channel].setHighPass(sampleRate, cutoff, q);
        }
        this.hissScale = hissScale(sampleRate, cutoff, q);
        this.decay = Math.exp(-1.0 / (sampleRate * DECAY_SECONDS));
        this.rpm = RPM_33;
        this.scratchPeriod = periodFor(sampleRate, RPM_33);
        this.scratchCountdown = this.scratchPeriod;
        this.scratch = scratch;
    }

    public void setHissLevel(double hiss) {
        checkLevel(hiss, "hiss");
        hissLevel.setTarget(hiss);
    }

    public void setCrackleLevel(double crackle) {
        checkLevel(crackle, "crackle");
        crackleLevel.setTarget(crackle);
    }

    public void setCrackleRate(double cracklePerSecond) {
        checkRate(cracklePerSecond);
        crackleRate.setTarget(cracklePerSecond);
    }

    public void setHissEnabled(boolean enabled) {
        this.hissEnabled = enabled;
    }

    public void setCrackleEnabled(boolean enabled) {
        this.crackleEnabled = enabled;
    }

    public void setScratch(boolean scratch) {
        this.scratch = scratch;
    }

    public boolean hissEnabled() {
        return hissEnabled;
    }

    public boolean crackleEnabled() {
        return crackleEnabled;
    }

    /** Trim for the hiss only. {@code 0} dB keeps {@link #hissLevel()}. */
    public void setHissDb(double db) {
        checkDb(db);
        hissDb = db;
        hissGain.setTarget(dbToGain(db));
    }

    /** Trim for crackle and pops only. {@code 0} dB keeps {@link #crackleLevel()}. */
    public void setCrackleDb(double db) {
        checkDb(db);
        crackleDb = db;
        crackleGain.setTarget(dbToGain(db));
    }

    /** Trim for the once-per-revolution tick only. {@code 0} dB keeps today's scratch level. */
    public void setScratchDb(double db) {
        checkDb(db);
        scratchDb = db;
        scratchGain.setTarget(dbToGain(db));
    }

    public double hissDb() {
        return hissDb;
    }

    public double crackleDb() {
        return crackleDb;
    }

    public double scratchDb() {
        return scratchDb;
    }

    /**
     * Master level of the added hiss, crackle, and scratch, in dB. {@code 0} keeps today's level.
     */
    public void setOutputDb(double db) {
        checkDb(db);
        outputDb = db;
        outputGain.setTarget(dbToGain(db));
    }

    public double outputDb() {
        return outputDb;
    }

    /** Linear gain for a dB trim. {@code 0} dB is {@code 1}. −∞ is exactly {@code 0}. */
    public static double dbToGain(double db) {
        checkDb(db);
        return Decibels.toFactor(db);
    }

    /**
     * Platter speed. The scratch period becomes one revolution, {@code 60 / rpm} seconds.
     * 78 rpm is a later control; this method already accepts it.
     */
    public void setRpm(double rpm) {
        long period = periodFor(format.sampleRate(), rpm);
        this.rpm = rpm;
        this.scratchPeriod = period;
    }

    public double rpm() {
        return rpm;
    }

    /**
     * Seconds for one revolution at {@code rpm}. 33 1/3 rpm is 1.8 s. 45 rpm is 1.333... s.
     */
    public static double revolutionSeconds(double rpm) {
        if (!Double.isFinite(rpm) || rpm <= 0.0) {
            throw new IllegalArgumentException("rpm");
        }
        return 60.0 / rpm;
    }

    private static long periodFor(double sampleRate, double rpm) {
        long period = Math.round(sampleRate * revolutionSeconds(rpm));
        if (period < 1L) {
            period = 1L;
        }
        return period;
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public double hissLevel() {
        return hissLevel.target();
    }

    public double crackleLevel() {
        return crackleLevel.target();
    }

    public double crackleRate() {
        return crackleRate.target();
    }

    public boolean scratch() {
        return scratch;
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
        boolean hissOn = hissEnabled;
        boolean crackleOn = crackleEnabled;
        boolean scratchOn = scratch;
        if (frames == 0 || bypassed || (!hissOn && !crackleOn && !scratchOn)) {
            return;
        }
        double hissNow = hissLevel.skip(frames);
        double crackleNow = crackleLevel.skip(frames);
        double rateNow = crackleRate.skip(frames);
        double hissG = hissGain.skip(frames);
        double crackleG = crackleGain.skip(frames);
        double scratchG = scratchGain.skip(frames);
        double gainNow = outputGain.skip(frames);
        if (!hissOn) {
            hissG = 0.0;
        }
        if (!crackleOn) {
            crackleG = 0.0;
        }
        if (!scratchOn) {
            scratchG = 0.0;
        }
        if (gainNow == 0.0 || (hissG == 0.0 && crackleG == 0.0 && scratchG == 0.0)) {
            sharedEnv = 0.0;
            scratchEnv = 0.0;
            for (int channel = 0; channel < channelEnv.length; channel++) {
                channelEnv[channel] = 0.0;
            }
            return;
        }
        double probability = rateNow / format.sampleRate();
        if (probability > 1.0) {
            probability = 1.0;
        }
        boolean scratchNow = scratchOn;
        long period = scratchPeriod;
        if (scratchCountdown > period) {
            scratchCountdown = period;
        }
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            float shared = hissScale * sharedHiss.process(nextSigned());
            boolean click = nextUnit() < probability;
            double clickAmp = 0.0;
            if (click) {
                clickAmp = crackleNow;
                if (nextUnit() < POP_CHANCE) {
                    clickAmp *= POP_GAIN;
                }
                if (nextUnit() < 0.5f) {
                    clickAmp = -clickAmp;
                }
                sharedEnv += clickAmp;
            }
            if (scratchNow) {
                scratchCountdown--;
                if (scratchCountdown <= 0L) {
                    double tick = SCRATCH_LEVEL;
                    if (nextUnit() < 0.5f) {
                        tick = -tick;
                    }
                    scratchEnv += tick;
                    scratchCountdown = period;
                }
            }
            sharedEnv *= decay;
            if (sharedEnv > -FLUSH && sharedEnv < FLUSH) {
                sharedEnv = 0.0;
            }
            scratchEnv *= decay;
            if (scratchEnv > -FLUSH && scratchEnv < FLUSH) {
                scratchEnv = 0.0;
            }
            for (int channel = 0; channel < channels; channel++) {
                if (click) {
                    channelEnv[channel] += clickAmp * CRACKLE_DECOR * nextSigned();
                }
                float indep = hissScale * channelHiss[channel].process(nextSigned());
                channelEnv[channel] *= decay;
                if (channelEnv[channel] > -FLUSH && channelEnv[channel] < FLUSH) {
                    channelEnv[channel] = 0.0;
                }
                double hiss = hissNow * ((HISS_SHARED * shared) + (HISS_DECOR * indep)) * hissG;
                double crackle = (sharedEnv + channelEnv[channel]) * crackleG;
                double tick = scratchEnv * scratchG;
                double added = (hiss + crackle + tick) * gainNow;
                buffer[index] = (float) (buffer[index] + added);
                index++;
            }
        }
    }

    /**
     * Scale that brings the high-passed noise back to RMS 1, measured once and then discarded.
     * The generator state is restored so playback still starts at the seed.
     */
    private float hissScale(double sampleRate, double cutoff, double q) {
        Biquad probe = new Biquad();
        probe.setHighPass(sampleRate, cutoff, q);
        long saved = state;
        int warmup = 4_000;
        int measured = 20_000;
        for (int i = 0; i < warmup; i++) {
            probe.process(nextSigned());
        }
        double sum = 0.0;
        for (int i = 0; i < measured; i++) {
            float sample = probe.process(nextSigned());
            sum += (double) sample * (double) sample;
        }
        state = saved;
        double rms = Math.sqrt(sum / measured);
        if (rms < 1.0e-8) {
            return 1.0f;
        }
        return (float) (1.0 / rms);
    }

    private float nextSigned() {
        state = (state * LCG_MULTIPLIER + LCG_ADDEND) & LCG_MASK;
        int bits = (int) (state >>> 24);
        return (bits * (1.0f / 8_388_608.0f)) - 1.0f;
    }

    private float nextUnit() {
        state = (state * LCG_MULTIPLIER + LCG_ADDEND) & LCG_MASK;
        int bits = (int) (state >>> 24);
        return bits * (1.0f / 16_777_216.0f);
    }

    private static void checkLevel(double level, String name) {
        if (!Double.isFinite(level) || level < 0.0 || level > MAX_LEVEL) {
            throw new IllegalArgumentException(name + " level must be in [0, " + MAX_LEVEL + "]");
        }
    }

    private static void checkDb(double db) {
        if (Double.isNaN(db) || db == Double.POSITIVE_INFINITY || db > MAX_OUTPUT_DB) {
            throw new IllegalArgumentException("output dB must be -inf or at most " + MAX_OUTPUT_DB);
        }
    }

    private static void checkRate(double cracklePerSecond) {
        if (!Double.isFinite(cracklePerSecond) || cracklePerSecond < 0.0 || cracklePerSecond > MAX_CRACKLE_RATE) {
            throw new IllegalArgumentException("crackle rate must be in [0, " + MAX_CRACKLE_RATE + "]");
        }
    }
}
