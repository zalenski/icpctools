package audiolab;

/**
 * Acoustic feedback suppressor. It is not an LP effect: any live mic path can use it.
 * A short FFT looks for one persistent, strong, narrow peak. A fixed bank of narrow
 * peaking cuts deepens in steps while that peak stays, and releases slowly once it is gone.
 * That rule also catches a loud sine whose early ramp was missed.
 * While the tone is still quiet, a peak whose magnitude grows by a steady number of
 * decibels per frame is notched early. The test is the interframe magnitude slope
 * deviation of van Waterschoot and Moonen (2011): howling is a straight line in decibels.
 * A strong harmonic, or a frequency that wanders, keeps a flute with vibrato from being cut.
 * The FFT, the slope history, and the notch states are allocated up front, so
 * {@link #process(float[], int)} does not allocate.
 * {@link #setBypassed(boolean)} and {@link #setEarlyDetection(boolean)} are safe to change while audio runs.
 */
public final class FeedbackSuppressor implements Processor {
    public static final int REFERENCE_FFT = 2048;
    public static final int REFERENCE_RATE = 48_000;
    public static final double HOP_SECONDS = 0.005;
    public static final int NOTCHES = 8;
    public static final double NOTCH_Q = 20.0;
    public static final double DEPTH_STEP_DB = 6.0;
    public static final double MAX_DEPTH_DB = 24.0;
    public static final double RELEASE_STEP_DB = 1.0;
    /** Peak power over the mean bin power, in dB. */
    public static final double PAPR_MIN_DB = 18.0;
    /** Peak power over the next musical peak, in dB. A chord or a harmonic fails this. */
    public static final double DOMINANCE_MIN_DB = 12.0;
    /** How loud the tone must be before this fallback rule cuts it. */
    public static final double LOUD_AMPLITUDE = 0.12;
    /** Frames of magnitude history used for the early slope test. */
    public static final int EARLY_FRAMES = 8;
    /** Minimum mean rise, in dB per hop, before a quiet peak counts as howling. */
    public static final double EARLY_SLOPE_DB = 0.5;
    /** Maximum standard deviation of that slope, in dB. */
    public static final double EARLY_IMSD_DB = 1.0;
    /** Peak must sit this far above its strongest harmonic. */
    public static final double EARLY_PHPR_DB = 12.0;
    /** Maximum frequency wander across the early window, in Hz. */
    public static final double EARLY_FREQ_STDEV_HZ = 6.0;
    /** Early detection stops once the estimated amplitude reaches this. */
    public static final double QUIET_AMPLITUDE = 0.08;

    private static final int PERSIST_HOPS = 4;
    private static final int RELEASE_HOLD_HOPS = 8;
    private static final int GUARD_BINS = 4;
    private static final int MAIN_LOBE_BINS = 3;
    private static final int NARROW_SPAN = 8;

    private final AudioFormat format;
    private final int fftSize;
    private final int hop;
    private final double binHz;
    private final Fft fft;
    private final float[] ring;
    private final double[] window;
    private final double[] real;
    private final double[] imag;
    private final double[] power;
    private final Biquad[][] notches;
    private final double[] notchHz;
    private final double[] notchDepth;
    private final int[] notchIdle;
    private int write;
    private int seen;
    private int sinceHop;
    private final double[] magDb;
    private final double[] freqHz;
    private int histCount;
    private int histAt;
    private int histBin = -1;
    private int trackedBin = -1;
    private int persist;
    private volatile boolean bypassed;
    /** Early detection is on until a caller turns it off. The base peak rule always stays available. */
    private volatile boolean earlyDetection = true;

    public FeedbackSuppressor(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.format = format;
        this.fftSize = fftSize(format.sampleRate());
        int hopFrames = (int) Math.round(format.sampleRate() * HOP_SECONDS);
        if (hopFrames < 1) {
            hopFrames = 1;
        }
        if (hopFrames >= fftSize) {
            hopFrames = fftSize / 4;
        }
        this.hop = hopFrames;
        this.binHz = format.sampleRate() / (double) fftSize;
        this.fft = new Fft(fftSize);
        this.ring = new float[fftSize];
        this.window = new double[fftSize];
        this.real = new double[fftSize];
        this.imag = new double[fftSize];
        this.power = new double[fftSize / 2];
        for (int i = 0; i < fftSize; i++) {
            window[i] = 0.5 - (0.5 * Math.cos((Math.PI * 2.0 * i) / (fftSize - 1)));
        }
        this.notches = new Biquad[NOTCHES][format.channels()];
        this.notchHz = new double[NOTCHES];
        this.notchDepth = new double[NOTCHES];
        this.notchIdle = new int[NOTCHES];
        this.magDb = new double[EARLY_FRAMES];
        this.freqHz = new double[EARLY_FRAMES];
        for (int slot = 0; slot < NOTCHES; slot++) {
            for (int channel = 0; channel < format.channels(); channel++) {
                notches[slot][channel] = new Biquad();
            }
        }
    }

    public int fftSize() {
        return fftSize;
    }

    public int activeNotches() {
        int count = 0;
        for (int slot = 0; slot < NOTCHES; slot++) {
            if (notchDepth[slot] > 0.0) {
                count++;
            }
        }
        return count;
    }

    public double notchDepthDb(int slot) {
        if (slot < 0 || slot >= NOTCHES) {
            throw new IllegalArgumentException("slot");
        }
        return notchDepth[slot];
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public boolean bypassed() {
        return bypassed;
    }

    /**
     * Turns the quiet-ramp rule on or off. The loud-peak rule is unchanged.
     * The flag is read on the audio thread and the call does not allocate.
     */
    public void setEarlyDetection(boolean earlyDetection) {
        this.earlyDetection = earlyDetection;
    }

    public boolean earlyDetection() {
        return earlyDetection;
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
            float mixed = 0.0f;
            for (int channel = 0; channel < channels; channel++) {
                mixed += buffer[index + channel];
            }
            mixed = mixed / channels;
            ring[write] = mixed;
            write++;
            if (write == fftSize) {
                write = 0;
            }
            seen++;
            sinceHop++;
            if (seen >= fftSize && sinceHop >= hop) {
                sinceHop = 0;
                analyze();
            }
            for (int channel = 0; channel < channels; channel++) {
                float sample = buffer[index + channel];
                for (int slot = 0; slot < NOTCHES; slot++) {
                    if (notchDepth[slot] > 0.0) {
                        sample = notches[slot][channel].process(sample);
                    }
                }
                buffer[index + channel] = sample;
            }
            index += channels;
        }
    }

    private void analyze() {
        int oldest = write;
        for (int i = 0; i < fftSize; i++) {
            real[i] = ring[oldest] * window[i];
            imag[i] = 0.0;
            oldest++;
            if (oldest == fftSize) {
                oldest = 0;
            }
        }
        fft.forward(real, imag);
        int bins = fftSize / 2;
        for (int k = 0; k < bins; k++) {
            power[k] = (real[k] * real[k]) + (imag[k] * imag[k]);
        }
        int peak = strongestPeak(bins);
        if (peak < 0) {
            trackedBin = -1;
            persist = 0;
            clearHistory();
            releaseAll();
            return;
        }
        if (trackedBin >= 0 && Math.abs(peak - trackedBin) <= 2) {
            persist++;
        } else {
            persist = 1;
        }
        trackedBin = peak;
        double hz = frequency(peak);
        remember(peak, hz, 10.0 * Math.log10(power[peak]));
        double mean = meanPower(bins);
        double papr = decibels(power[peak], mean);
        double dominance = dominance(bins, peak);
        double amplitude = Math.sqrt(power[peak]) * 2.0 / fftSize;
        boolean howl = papr >= PAPR_MIN_DB
                && dominance >= DOMINANCE_MIN_DB
                && narrow(peak)
                && amplitude >= LOUD_AMPLITUDE
                && persist >= PERSIST_HOPS;
        boolean cut = howl;
        if (!cut && earlyDetection) {
            cut = earlyHowl(peak, hz, amplitude);
        }
        int held = -1;
        if (cut) {
            held = hold(hz);
        }
        releaseExcept(held);
    }

    private void remember(int peak, double hz, double db) {
        if (!Double.isFinite(db) || !Double.isFinite(hz)) {
            clearHistory();
            return;
        }
        if (histBin < 0 || Math.abs(peak - histBin) > 2) {
            magDb[0] = db;
            freqHz[0] = hz;
            histAt = 1;
            histCount = 1;
            histBin = peak;
            return;
        }
        magDb[histAt] = db;
        freqHz[histAt] = hz;
        histAt++;
        if (histAt == EARLY_FRAMES) {
            histAt = 0;
        }
        if (histCount < EARLY_FRAMES) {
            histCount++;
        }
        histBin = peak;
    }

    private void clearHistory() {
        histCount = 0;
        histAt = 0;
        histBin = -1;
    }

    private boolean earlyHowl(int peak, double hz, double amplitude) {
        if (histCount < EARLY_FRAMES) {
            return false;
        }
        if (amplitude < 1.0e-4 || amplitude >= QUIET_AMPLITUDE) {
            return false;
        }
        int slopes = EARLY_FRAMES - 1;
        double slopeSum = 0.0;
        double slopeSq = 0.0;
        double previous = magDb[histAt];
        int index = histAt + 1;
        if (index == EARLY_FRAMES) {
            index = 0;
        }
        for (int i = 0; i < slopes; i++) {
            double db = magDb[index];
            double slope = db - previous;
            slopeSum += slope;
            slopeSq += slope * slope;
            previous = db;
            index++;
            if (index == EARLY_FRAMES) {
                index = 0;
            }
        }
        double meanSlope = slopeSum / slopes;
        if (meanSlope < EARLY_SLOPE_DB) {
            return false;
        }
        double variance = (slopeSq / slopes) - (meanSlope * meanSlope);
        if (variance < 0.0) {
            variance = 0.0;
        }
        if (Math.sqrt(variance) > EARLY_IMSD_DB) {
            return false;
        }
        if (frequencyStdev() > EARLY_FREQ_STDEV_HZ) {
            return false;
        }
        if (peakToHarmonicDb(peak, hz) < EARLY_PHPR_DB) {
            return false;
        }
        return true;
    }

    private double frequencyStdev() {
        double sum = 0.0;
        for (int i = 0; i < EARLY_FRAMES; i++) {
            sum += freqHz[i];
        }
        double mean = sum / EARLY_FRAMES;
        double acc = 0.0;
        for (int i = 0; i < EARLY_FRAMES; i++) {
            double delta = freqHz[i] - mean;
            acc += delta * delta;
        }
        return Math.sqrt(acc / EARLY_FRAMES);
    }

    private double peakToHarmonicDb(int peak, double hz) {
        double harmonic = harmonicPower(hz * 2.0, peak);
        double third = harmonicPower(hz * 3.0, peak);
        if (third > harmonic) {
            harmonic = third;
        }
        if (harmonic <= 0.0 || harmonic < power[peak] * 1.0e-8) {
            return 100.0;
        }
        return decibels(power[peak], harmonic);
    }

    private double harmonicPower(double hz, int peak) {
        int center = (int) Math.round(hz / binHz);
        if (center <= peak + MAIN_LOBE_BINS || center >= power.length - 1) {
            return 0.0;
        }
        double level = power[center];
        if (power[center - 1] > level) {
            level = power[center - 1];
        }
        if (power[center + 1] > level) {
            level = power[center + 1];
        }
        return level;
    }

    /**
     * Keeps or deepens a notch at {@code hz}. Returns the slot, or {@code -1} when the bank is full.
     */
    final int hold(double hz) {
        if (!(hz > 0.0) || hz >= format.sampleRate() * 0.45) {
            return -1;
        }
        int slot = slotFor(hz);
        if (slot < 0) {
            slot = freeSlot();
        }
        if (slot < 0) {
            return -1;
        }
        notchHz[slot] = hz;
        notchIdle[slot] = 0;
        if (notchDepth[slot] < MAX_DEPTH_DB) {
            notchDepth[slot] += DEPTH_STEP_DB;
            if (notchDepth[slot] > MAX_DEPTH_DB) {
                notchDepth[slot] = MAX_DEPTH_DB;
            }
        }
        tune(slot);
        return slot;
    }

    private int strongestPeak(int bins) {
        int best = -1;
        double bestPower = 0.0;
        for (int k = GUARD_BINS; k < bins - GUARD_BINS; k++) {
            if (power[k] >= power[k - 1] && power[k] >= power[k + 1] && power[k] > bestPower) {
                best = k;
                bestPower = power[k];
            }
        }
        return best;
    }

    private double meanPower(int bins) {
        double sum = 0.0;
        int count = 0;
        for (int k = 1; k < bins; k++) {
            sum += power[k];
            count++;
        }
        if (count == 0) {
            return 0.0;
        }
        return sum / count;
    }

    private double dominance(int bins, int peak) {
        double second = 0.0;
        for (int k = GUARD_BINS; k < bins - GUARD_BINS; k++) {
            if (Math.abs(k - peak) <= MAIN_LOBE_BINS) {
                continue;
            }
            if (power[k] >= power[k - 1] && power[k] >= power[k + 1] && power[k] > second) {
                second = power[k];
            }
        }
        if (second <= 0.0) {
            return 100.0;
        }
        return decibels(power[peak], second);
    }

    private boolean narrow(int peak) {
        double neighbor = 0.0;
        int count = 0;
        for (int distance = 4; distance <= NARROW_SPAN; distance++) {
            int left = peak - distance;
            int right = peak + distance;
            if (left > 0) {
                neighbor += power[left];
                count++;
            }
            if (right < power.length) {
                neighbor += power[right];
                count++;
            }
        }
        if (count == 0 || neighbor <= 0.0) {
            return true;
        }
        return decibels(power[peak], neighbor / count) >= DOMINANCE_MIN_DB;
    }

    private double frequency(int peak) {
        double offset = 0.0;
        if (peak > 0 && peak + 1 < power.length) {
            double left = Math.sqrt(power[peak - 1]);
            double mid = Math.sqrt(power[peak]);
            double right = Math.sqrt(power[peak + 1]);
            double denom = left - (2.0 * mid) + right;
            if (denom != 0.0) {
                offset = 0.5 * (left - right) / denom;
            }
            if (offset > 0.5) {
                offset = 0.5;
            }
            if (offset < -0.5) {
                offset = -0.5;
            }
        }
        return (peak + offset) * binHz;
    }

    private int slotFor(double hz) {
        double match = 3.0 * binHz;
        int found = -1;
        for (int slot = 0; slot < NOTCHES; slot++) {
            if (notchDepth[slot] > 0.0 && Math.abs(notchHz[slot] - hz) <= match) {
                found = slot;
            }
        }
        return found;
    }

    private int freeSlot() {
        for (int slot = 0; slot < NOTCHES; slot++) {
            if (notchDepth[slot] <= 0.0) {
                return slot;
            }
        }
        return -1;
    }

    private void tune(int slot) {
        double gain = -notchDepth[slot];
        for (int channel = 0; channel < format.channels(); channel++) {
            notches[slot][channel].setPeak(format.sampleRate(), notchHz[slot], NOTCH_Q, gain);
        }
    }

    private void releaseExcept(int held) {
        for (int slot = 0; slot < NOTCHES; slot++) {
            if (slot == held || notchDepth[slot] <= 0.0) {
                continue;
            }
            notchIdle[slot]++;
            if (notchIdle[slot] <= RELEASE_HOLD_HOPS) {
                continue;
            }
            notchDepth[slot] -= RELEASE_STEP_DB;
            if (notchDepth[slot] <= 0.0) {
                notchDepth[slot] = 0.0;
                notchHz[slot] = 0.0;
                notchIdle[slot] = 0;
                for (int channel = 0; channel < format.channels(); channel++) {
                    notches[slot][channel].reset();
                }
            } else {
                tune(slot);
            }
        }
    }

    private void releaseAll() {
        releaseExcept(-1);
    }

    private static double decibels(double numerator, double denominator) {
        if (numerator <= 0.0 || denominator <= 0.0) {
            return 0.0;
        }
        return 10.0 * Math.log10(numerator / denominator);
    }

    static int fftSize(int sampleRate) {
        int target = (int) Math.round(REFERENCE_FFT * (sampleRate / (double) REFERENCE_RATE));
        int size = 256;
        while (size < target) {
            size *= 2;
        }
        if (size > 8192) {
            size = 8192;
        }
        return size;
    }
}
