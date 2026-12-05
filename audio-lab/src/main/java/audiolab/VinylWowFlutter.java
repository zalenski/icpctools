package audiolab;

/**
 * Wow and flutter: one fractional delay shared by every channel.
 * Wow is a sine at 33 1/3 rpm ({@code 5/9} Hz, about 0.55 Hz), the once-around
 * speed error of an eccentric record. Flutter sits near 6.5 Hz and wanders
 * between about 4.5 Hz and 8.5 Hz, inside the 4–10 Hz band, so it is not a
 * pure tone. Both read the same delay.
 * <p>
 * Depth is the peak pitch deviation in percent. A delay of {@code A} samples
 * at frequency {@code f} swings the pitch by {@code 2 pi f A / sampleRate},
 * because the pitch ratio is {@code 1 - d(delay)/dn}. The line is allocated
 * for {@link #MAX_PERCENT} on both terms, so {@link #process(float[], int)}
 * does not allocate and a deeper setting does not resize it. At zero depth
 * the read position is the integer {@link #baseDelayFrames()} and, with
 * Hermite interpolation, the sample comes back unchanged.
 * <p>
 * {@link #setWowPercent(double)} and {@link #setFlutterPercent(double)} slew,
 * including down to zero, so enabling, disabling, or changing the depth does
 * not jump the delay. {@link #setBypassed(boolean)} copies the next block
 * through unchanged and does not touch the line.
 */
public final class VinylWowFlutter implements Processor {
    /** 33 1/3 revolutions per minute, in hertz. */
    public static final double WOW_HZ = 5.0 / 9.0;
    public static final double DEFAULT_WOW_PERCENT = 0.08;
    public static final double DEFAULT_FLUTTER_PERCENT = 0.05;
    /** Largest wow or flutter depth, in percent. The delay line is sized for this. */
    public static final double MAX_PERCENT = 2.0;
    public static final double FLUTTER_CENTER_HZ = 6.5;

    private static final double FLUTTER_MIN_HZ = 4.0;
    private static final double WANDER_A_HZ = 0.17;
    private static final double WANDER_A_DEPTH_HZ = 1.6;
    private static final double WANDER_B_HZ = 0.07;
    private static final double WANDER_B_DEPTH_HZ = 0.4;
    private static final double TWO_PI = Math.PI * 2.0;

    private final AudioFormat format;
    private final double sampleRate;
    private final int baseDelay;
    private final int length;
    private final float[][] lines;
    private final SmoothedParameter wowDepth;
    private final SmoothedParameter flutterDepth;
    private final double wowInc;
    private final double wanderIncA;
    private final double wanderIncB;
    private int writePos;
    private double wowPhase;
    private double flutterPhase;
    private double wanderA;
    private double wanderB;
    private volatile boolean bypassed;

    public VinylWowFlutter(AudioFormat format) {
        this(format, DEFAULT_WOW_PERCENT, DEFAULT_FLUTTER_PERCENT, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylWowFlutter(AudioFormat format, double wowPercent, double flutterPercent) {
        this(format, wowPercent, flutterPercent, VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
    }

    public VinylWowFlutter(AudioFormat format, double wowPercent, double flutterPercent, double smoothingSeconds) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        checkPercent(wowPercent, "wow");
        checkPercent(flutterPercent, "flutter");
        this.format = format;
        this.sampleRate = format.sampleRate();
        double maxMod = modulationSamples(MAX_PERCENT, WOW_HZ, sampleRate)
                + modulationSamples(MAX_PERCENT, FLUTTER_MIN_HZ, sampleRate);
        int span = (int) Math.ceil(maxMod);
        int delay = span + 2;
        if (delay < 4) {
            delay = 4;
        }
        this.baseDelay = delay;
        // The center sits `delay` frames back. Modulation reaches ±span, and the
        // cubic read looks two samples past that, so the line has to hold the
        // whole swing or a long delay aliases to a short one.
        this.length = delay + span + 8;
        this.lines = new float[format.channels()][length];
        this.wowDepth = new SmoothedParameter(wowPercent, sampleRate, smoothingSeconds);
        this.flutterDepth = new SmoothedParameter(flutterPercent, sampleRate, smoothingSeconds);
        this.wowInc = TWO_PI * WOW_HZ / sampleRate;
        this.wanderIncA = TWO_PI * WANDER_A_HZ / sampleRate;
        this.wanderIncB = TWO_PI * WANDER_B_HZ / sampleRate;
    }

    /** Samples of latency when the depth is zero. */
    public int baseDelayFrames() {
        return baseDelay;
    }

    public void setWowPercent(double percent) {
        checkPercent(percent, "wow");
        wowDepth.setTarget(percent);
    }

    public void setFlutterPercent(double percent) {
        checkPercent(percent, "flutter");
        flutterDepth.setTarget(percent);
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
            double wowPercent = wowDepth.next();
            double flutterPercent = flutterDepth.next();
            double flutterHz = FLUTTER_CENTER_HZ
                    + (WANDER_A_DEPTH_HZ * Math.sin(wanderA))
                    + (WANDER_B_DEPTH_HZ * Math.sin(wanderB));
            if (flutterHz < FLUTTER_MIN_HZ) {
                flutterHz = FLUTTER_MIN_HZ;
            }
            double wowAmp = modulationSamples(wowPercent, WOW_HZ, sampleRate);
            double flutterAmp = modulationSamples(flutterPercent, flutterHz, sampleRate);
            double mod = (wowAmp * Math.sin(wowPhase)) + (flutterAmp * Math.sin(flutterPhase));
            double delay = baseDelay + mod;
            for (int channel = 0; channel < channels; channel++) {
                float in = buffer[index];
                buffer[index] = read(lines[channel], writePos, delay);
                lines[channel][writePos] = in;
                index++;
            }
            writePos++;
            if (writePos == length) {
                writePos = 0;
            }
            wowPhase += wowInc;
            if (wowPhase >= TWO_PI) {
                wowPhase -= TWO_PI;
            }
            flutterPhase += TWO_PI * flutterHz / sampleRate;
            if (flutterPhase >= TWO_PI) {
                flutterPhase -= TWO_PI;
            }
            wanderA += wanderIncA;
            if (wanderA >= TWO_PI) {
                wanderA -= TWO_PI;
            }
            wanderB += wanderIncB;
            if (wanderB >= TWO_PI) {
                wanderB -= TWO_PI;
            }
        }
    }

    /**
     * 4-point Catmull-Rom. At an integer delay {@code t == 0} and the stored sample is returned as-is.
     */
    private float read(float[] line, int writtenAt, double delay) {
        double readPos = writtenAt - delay;
        int i1 = (int) Math.floor(readPos);
        double t = readPos - i1;
        if (t == 0.0) {
            return line[index(i1)];
        }
        double y0 = line[index(i1 - 1)];
        double y1 = line[index(i1)];
        double y2 = line[index(i1 + 1)];
        double y3 = line[index(i1 + 2)];
        double t2 = t * t;
        double t3 = t2 * t;
        double h00 = (2.0 * t3) - (3.0 * t2) + 1.0;
        double h10 = t3 - (2.0 * t2) + t;
        double h01 = (-2.0 * t3) + (3.0 * t2);
        double h11 = t3 - t2;
        double m1 = 0.5 * (y2 - y0);
        double m2 = 0.5 * (y3 - y1);
        return (float) ((h00 * y1) + (h10 * m1) + (h01 * y2) + (h11 * m2));
    }

    private int index(int pos) {
        int wrapped = pos % length;
        if (wrapped < 0) {
            wrapped += length;
        }
        return wrapped;
    }

    private static double modulationSamples(double percent, double hertz, double rate) {
        return (percent / 100.0) * rate / (TWO_PI * hertz);
    }

    private static void checkPercent(double percent, String name) {
        if (!Double.isFinite(percent) || percent < 0.0 || percent > MAX_PERCENT) {
            throw new IllegalArgumentException(name + " percent must be in [0, " + MAX_PERCENT + "]");
        }
    }
}
