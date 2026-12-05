package audiolab;

/**
 * Soft saturation with a little asymmetry, so a sine picks up a 2nd harmonic as well as a 3rd.
 * The curve is an offset {@code tanh}, divided by its slope at zero. Quiet samples stay near unity gain.
 * Once per block the wet path is scaled so a sine near quarter-scale keeps its fundamental, which holds
 * the loudness of ordinary program material close to the dry signal.
 * A high-pass {@link Biquad} removes the DC the asymmetry would otherwise leave behind.
 * There is no oversampling. The curve is smooth and the drive stays modest, so almost all of the new
 * energy is the 2nd and 3rd harmonic. Those alias only for content above Nyquist/3, and at that drive
 * the folded energy is negligible next to the fundamental.
 * {@link #setDrive(double)}, {@link #setMix(double)}, {@link #setSidePosition(double)}, and
 * {@link #setBypassed(boolean)} are safe to call while {@link #process(float[], int)} runs.
 * Side position is 0 at the outer groove and 1 at the inner groove; it adds drive, and the smoother
 * glides the change. Bypass copies the next block through unchanged and does not touch filter state.
 * {@code process} does not allocate.
 */
public final class VinylSaturation implements Processor {
    public static final double DEFAULT_DRIVE = 0.45;
    public static final double DEFAULT_MIX = 1.0;
    public static final double DEFAULT_SIDE = 0.0;
    public static final double MAX_DRIVE = 4.0;
    /** Extra drive added when {@code sidePosition} is 1. */
    public static final double SIDE_DRIVE = 1.0;
    private static final double BIAS_SCALE = 0.6;
    private static final double LEVEL_REFERENCE = 0.25;
    private static final double DC_BLOCK_HZ = 20.0;
    private static final int LEVEL_POINTS = 64;

    private final AudioFormat format;
    private final SmoothedParameter drive;
    private final SmoothedParameter mix;
    private final SmoothedParameter side;
    private final Biquad[] dcBlock;
    private volatile boolean bypassed;

    public VinylSaturation(AudioFormat format) {
        this(format, DEFAULT_DRIVE, DEFAULT_MIX, DEFAULT_SIDE, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylSaturation(AudioFormat format, double drive, double mix, double sidePosition) {
        this(format, drive, mix, sidePosition, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylSaturation(AudioFormat format, double drive, double mix, double sidePosition, double smoothingSeconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        checkDrive(drive);
        checkMix(mix);
        checkSide(sidePosition);
        this.format = format;
        double sampleRate = format.sampleRate();
        this.drive = new SmoothedParameter(drive, sampleRate, smoothingSeconds);
        this.mix = new SmoothedParameter(mix, sampleRate, smoothingSeconds);
        this.side = new SmoothedParameter(sidePosition, sampleRate, smoothingSeconds);
        this.dcBlock = new Biquad[format.channels()];
        double dcHz = DC_BLOCK_HZ;
        if (dcHz >= sampleRate * 0.5) {
            dcHz = sampleRate * 0.05;
        }
        for (int channel = 0; channel < format.channels(); channel++) {
            dcBlock[channel] = new Biquad();
            dcBlock[channel].setHighPass(sampleRate, dcHz, VinylFrequencyResponse.BUTTERWORTH_Q);
        }
    }

    public void setDrive(double drive) {
        checkDrive(drive);
        this.drive.setTarget(drive);
    }

    public void setMix(double mix) {
        checkMix(mix);
        this.mix.setTarget(mix);
    }

    public void setSidePosition(double sidePosition) {
        checkSide(sidePosition);
        this.side.setTarget(sidePosition);
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public double drive() {
        return drive.target();
    }

    public double mix() {
        return mix.target();
    }

    public double sidePosition() {
        return side.target();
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
        double driveNow = drive.skip(frames);
        double mixNow = mix.skip(frames);
        double sideNow = side.skip(frames);
        double effective = driveNow + (sideNow * SIDE_DRIVE);
        double g = 1.0 + effective;
        double bias = BIAS_SCALE * effective / g;
        double biased = Math.tanh(g * bias);
        double slope = g * (1.0 - (biased * biased));
        double invSlope = 1.0 / slope;
        double makeup = levelGain(g, bias, biased, invSlope);
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                float in = buffer[index];
                if (mixNow == 0.0) {
                    index++;
                    continue;
                }
                double shaped = (Math.tanh(g * (in + bias)) - biased) * invSlope;
                float wet = dcBlock[channel].process((float) (makeup * shaped));
                if (mixNow == 1.0) {
                    buffer[index] = wet;
                } else {
                    buffer[index] = (float) (in + (mixNow * (wet - in)));
                }
                index++;
            }
        }
    }

    /**
     * Gain that puts the fundamental of a quarter-scale sine back at that amplitude.
     * Computed from the drive, not from the block, so the sample loop stays a straight waveshaper.
     */
    private static double levelGain(double g, double bias, double biased, double invSlope) {
        double sinSum = 0.0;
        double cosSum = 0.0;
        for (int i = 0; i < LEVEL_POINTS; i++) {
            double theta = (Math.PI * 2.0 * i) / LEVEL_POINTS;
            double x = LEVEL_REFERENCE * Math.sin(theta);
            double y = (Math.tanh(g * (x + bias)) - biased) * invSlope;
            sinSum += y * Math.sin(theta);
            cosSum += y * Math.cos(theta);
        }
        double fundamental = 2.0 * Math.sqrt((sinSum * sinSum) + (cosSum * cosSum)) / LEVEL_POINTS;
        if (fundamental < 1.0e-8) {
            return 1.0;
        }
        return LEVEL_REFERENCE / fundamental;
    }

    private static void checkDrive(double drive) {
        if (!Double.isFinite(drive) || drive < 0.0 || drive > MAX_DRIVE) {
            throw new IllegalArgumentException("drive must be in [0, " + MAX_DRIVE + "]");
        }
    }

    private static void checkMix(double mix) {
        if (!Double.isFinite(mix) || mix < 0.0 || mix > 1.0) {
            throw new IllegalArgumentException("mix must be in [0, 1]");
        }
    }

    private static void checkSide(double sidePosition) {
        if (!Double.isFinite(sidePosition) || sidePosition < 0.0 || sidePosition > 1.0) {
            throw new IllegalArgumentException("sidePosition must be in [0, 1]");
        }
    }
}
