package audiolab;

/**
 * 32-bit float layout for one stream.
 * Samples are interleaved. Frame {@code n}, channel {@code c} is at
 * index {@code n * channels + c}. Full scale is about [-1, 1].
 * The default is stereo at 48 kHz. Integer PCM belongs to the I/O adapters.
 */
public record AudioFormat(int sampleRate, int channels) {
    public static final int DEFAULT_SAMPLE_RATE = 48_000;
    public static final int DEFAULT_CHANNELS = 2;
    public static final AudioFormat DEFAULT = new AudioFormat(DEFAULT_SAMPLE_RATE, DEFAULT_CHANNELS);

    public AudioFormat {
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        if (channels <= 0) {
            throw new IllegalArgumentException("channels must be positive");
        }
    }

    /**
     * Number of float samples occupied by {@code frames} frames.
     */
    public int sampleCount(int frames) {
        if (frames < 0) {
            throw new IllegalArgumentException("frames must be >= 0");
        }
        long samples = (long) frames * (long) channels;
        if (samples > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("frame count is too large");
        }
        return (int) samples;
    }

    /**
     * How many whole frames fit in {@code buffer}.
     * The length must be a positive multiple of the channel count.
     */
    public int framesIn(float[] buffer) {
        if (buffer == null || buffer.length == 0 || (buffer.length % channels) != 0) {
            throw new IllegalArgumentException("buffer length must be a positive multiple of the channel count");
        }
        return buffer.length / channels;
    }
}
