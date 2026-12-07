package audiolab;

/**
 * Crest factor of the output, peak against RMS, over about a second.
 * The audio thread updates a {@code volatile} reading. The window reads it.
 * {@link #process(float[], int)} does not allocate, and it always runs,
 * so the number is there when the transient shaper is bypassed.
 */
public final class CrestMeter implements Processor {
    public static final double WINDOW_SECONDS = 1.0;

    private final AudioFormat format;
    private final int windowSamples;
    private double sumSquares;
    private float peak;
    private int count;
    private volatile double crestDb = Double.NaN;

    public CrestMeter(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.format = format;
        long samples = Math.round(format.sampleRate() * WINDOW_SECONDS) * (long) format.channels();
        if (samples < 1L || samples > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("window");
        }
        this.windowSamples = (int) samples;
    }

    /**
     * Crest factor in dB for the last full window, or {@link Double#NaN} before the first one.
     */
    public double crestDb() {
        return crestDb;
    }

    public static String text(double crestDb) {
        if (!Double.isFinite(crestDb)) {
            return "Crest: —";
        }
        return "Crest: " + String.format("%.1f", crestDb) + " dB";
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
        int countSamples = (int) samples;
        for (int i = 0; i < countSamples; i++) {
            float sample = buffer[i];
            float abs = sample;
            if (abs < 0f) {
                abs = -abs;
            }
            if (abs > peak) {
                peak = abs;
            }
            sumSquares += (double) sample * (double) sample;
            count++;
            if (count >= windowSamples) {
                publish();
            }
        }
    }

    private void publish() {
        double rms = Math.sqrt(sumSquares / count);
        if (rms > 0.0 && peak > 0f) {
            crestDb = 20.0 * Math.log10(peak / rms);
        } else {
            crestDb = 0.0;
        }
        sumSquares = 0.0;
        peak = 0f;
        count = 0;
    }
}
