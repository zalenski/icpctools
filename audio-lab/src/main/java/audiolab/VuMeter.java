package audiolab;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stereo levels for the VU meter, measured on the block it is given.
 * Place it after every other processor so the reading is the final output.
 * The level is that output divided by {@code volume^k}, with {@code k} =
 * {@link #VU_VOLUME_COMPENSATION}, so the needles mostly ignore the system volume.
 * Near silence the scale is zero, so a tiny volume cannot send the needles off the scale.
 * The audio thread only stores an RMS and a peak per channel. It does not allocate.
 * The window turns those into needle motion.
 */
public final class VuMeter implements Processor {
    /**
     * How much of the system volume to undo. {@code 0.9} leaves a tenth of the change,
     * so {@code -12} dB of volume moves the needles about {@code -1.2} dB.
     */
    public static final double VU_VOLUME_COMPENSATION = 0.9;
    /** A sample this close to full scale lights the lamp even when the block is otherwise quiet. */
    public static final float CLIP_PEAK = 0.99f;
    /** Lamp threshold on the block RMS, in VU. {@code +3} is {@code -15} dBFS with the 0 VU reference. */
    public static final double PEAK_LED_VU = 3.0;
    /** RMS of a 0 VU sine. */
    public static final double REFERENCE_AMPLITUDE = Math.pow(10.0, VuNeedle.REFERENCE_DBFS / 20.0);
    /** Block RMS at which the lamp lights. {@code +3} VU. */
    static final float LED_RMS = (float) (REFERENCE_AMPLITUDE * Math.pow(10.0, PEAK_LED_VU / 20.0));

    private final AudioFormat format;
    private final VolumeCompensation volume;
    private final AtomicInteger leftRms = new AtomicInteger();
    private final AtomicInteger rightRms = new AtomicInteger();
    private final AtomicInteger leftPeak = new AtomicInteger();
    private final AtomicInteger rightPeak = new AtomicInteger();

    public VuMeter(AudioFormat format) {
        this(format, null);
    }

    public VuMeter(AudioFormat format, VolumeCompensation volume) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        this.format = format;
        this.volume = volume;
    }

    /**
     * Scale for the final output: {@code 1 / volume^k}.
     * Below {@link VolumeCompensation#MIN_VOLUME} the scale is {@code 0}.
     */
    public static double compensationGain(double volume) {
        if (!Double.isFinite(volume) || volume < VolumeCompensation.MIN_VOLUME) {
            return 0.0;
        }
        return Math.pow(volume, -VU_VOLUME_COMPENSATION);
    }

    /** Linear deflection for an RMS. {@code 1} is the 0 VU mark. */
    public static double deflection(float rms) {
        if (!(rms > 0f)) {
            return 0.0;
        }
        return rms / REFERENCE_AMPLITUDE;
    }

    /**
     * True when this block should light the lamp: the RMS is at or above {@link #PEAK_LED_VU},
     * or a sample is near 0 dBFS.
     */
    public static boolean peakLed(float rms, float peak) {
        if (peak >= CLIP_PEAK) {
            return true;
        }
        if (rms >= LED_RMS) {
            return true;
        }
        return false;
    }

    public float rms(int channel) {
        return Float.intBitsToFloat(bits(channel, leftRms, rightRms));
    }

    public float peak(int channel) {
        return Float.intBitsToFloat(bits(channel, leftPeak, rightPeak));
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
        if (frames == 0) {
            return;
        }
        double sumLeft = 0.0;
        double sumRight = 0.0;
        float peakLeft = 0f;
        float peakRight = 0f;
        int index = 0;
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                float sample = buffer[index];
                index++;
                float abs = sample;
                if (abs < 0f) {
                    abs = -abs;
                }
                double square = (double) sample * (double) sample;
                if (channel == 0 || channels == 1) {
                    sumLeft += square;
                    if (abs > peakLeft) {
                        peakLeft = abs;
                    }
                }
                if (channel == 1 || channels == 1) {
                    sumRight += square;
                    if (abs > peakRight) {
                        peakRight = abs;
                    }
                }
            }
        }
        double gain = 1.0;
        if (volume != null) {
            gain = compensationGain(volume.appliedGain());
        }
        publish(leftRms, leftPeak, sumLeft, peakLeft, frames, gain);
        publish(rightRms, rightPeak, sumRight, peakRight, frames, gain);
    }

    private static void publish(AtomicInteger rmsBits, AtomicInteger peakBits, double sum, float peak, int frames, double gain) {
        float rms = (float) (Math.sqrt(sum / frames) * gain);
        float scaledPeak = (float) (peak * gain);
        rmsBits.set(Float.floatToIntBits(rms));
        peakBits.set(Float.floatToIntBits(scaledPeak));
    }

    private static int bits(int channel, AtomicInteger left, AtomicInteger right) {
        if (channel == 0) {
            return left.get();
        }
        if (channel == 1) {
            return right.get();
        }
        throw new IllegalArgumentException("channel");
    }
}
