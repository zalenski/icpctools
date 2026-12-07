package audiolab;

/**
 * Converts between interleaved floats and little-endian PCM bytes.
 * Callers own both arrays. These methods do not allocate.
 * s16 clips each sample to [-1, 1] and maps that range onto [-32767, 32767].
 * s24 clips to [-1, 1] and maps onto [-8388607, 8388607], packed 3 bytes little-endian.
 * s32 clips to [-1, 1] and scales by {@code 2^31}. +1 becomes {@code 2^31 - 1}
 * so it does not overflow a signed 32-bit sample; -1 becomes {@code -2^31}.
 * f32 copies the float bits and does not clip.
 */
public final class Pcm {
    /** Signed 24-bit full scale. Both +1 and -1 land on this magnitude so they round-trip. */
    private static final float S24_SCALE = 8388607.0f;
    /** Signed 32-bit full-scale divisor. +1 would be this value, which does not fit in an int. */
    private static final double S32_SCALE = 2147483648.0;

    private Pcm() {
    }

    public static void encode(PcmEncoding encoding, float[] samples, int sampleCount, byte[] dest) {
        if (encoding == null) {
            throw new IllegalArgumentException("encoding");
        }
        if (samples == null || dest == null) {
            throw new IllegalArgumentException("buffers");
        }
        if (sampleCount < 0 || sampleCount > samples.length) {
            throw new IllegalArgumentException("sampleCount");
        }
        if (encoding == PcmEncoding.S16LE) {
            encodeS16(samples, sampleCount, dest);
        } else if (encoding == PcmEncoding.S24LE) {
            encodeS24(samples, sampleCount, dest);
        } else if (encoding == PcmEncoding.S32LE) {
            encodeS32(samples, sampleCount, dest);
        } else if (encoding == PcmEncoding.F32LE) {
            encodeF32(samples, sampleCount, dest);
        } else {
            throw new IllegalArgumentException("encoding");
        }
    }

    public static void decode(PcmEncoding encoding, byte[] source, int sampleCount, float[] dest) {
        if (encoding == null) {
            throw new IllegalArgumentException("encoding");
        }
        if (source == null || dest == null) {
            throw new IllegalArgumentException("buffers");
        }
        if (sampleCount < 0 || sampleCount > dest.length) {
            throw new IllegalArgumentException("sampleCount");
        }
        if (encoding == PcmEncoding.S16LE) {
            decodeS16(source, sampleCount, dest);
        } else if (encoding == PcmEncoding.S24LE) {
            decodeS24(source, sampleCount, dest);
        } else if (encoding == PcmEncoding.S32LE) {
            decodeS32(source, sampleCount, dest);
        } else if (encoding == PcmEncoding.F32LE) {
            decodeF32(source, sampleCount, dest);
        } else {
            throw new IllegalArgumentException("encoding");
        }
    }

    /**
     * Clips to [-1, 1], then rounds onto a signed 16-bit code.
     * +1 becomes 32767 and -1 becomes -32767, so both round-trip to full scale.
     */
    public static int floatToS16(float sample) {
        if (sample >= 1.0f) {
            return 32767;
        }
        if (sample <= -1.0f) {
            return -32767;
        }
        return Math.round(sample * 32767.0f);
    }

    /**
     * Clips to [-1, 1], then rounds onto a signed 24-bit code.
     * +1 becomes 8388607 and -1 becomes -8388607, so both round-trip to full scale.
     */
    public static int floatToS24(float sample) {
        if (sample >= 1.0f) {
            return 8388607;
        }
        if (sample <= -1.0f) {
            return -8388607;
        }
        return Math.round(sample * S24_SCALE);
    }

    /**
     * Clips to [-1, 1], then scales by {@code 2^31}.
     * +1 and anything above it become 2147483647. -1 becomes -2147483648.
     */
    public static int floatToS32(float sample) {
        if (sample >= 1.0f) {
            return Integer.MAX_VALUE;
        }
        if (sample <= -1.0f) {
            return Integer.MIN_VALUE;
        }
        long rounded = Math.round((double) sample * S32_SCALE);
        if (rounded >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (rounded <= Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) rounded;
    }

    private static void encodeS16(float[] samples, int sampleCount, byte[] dest) {
        if ((long) sampleCount * 2L > dest.length) {
            throw new IllegalArgumentException("destination is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int value = floatToS16(samples[i]);
            dest[offset] = (byte) value;
            dest[offset + 1] = (byte) (value >> 8);
            offset += 2;
        }
    }

    private static void decodeS16(byte[] source, int sampleCount, float[] dest) {
        if ((long) sampleCount * 2L > source.length) {
            throw new IllegalArgumentException("source is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int lo = source[offset] & 0xff;
            int hi = source[offset + 1];
            int value = (hi << 8) | lo;
            dest[i] = value / 32767.0f;
            offset += 2;
        }
    }

    private static void encodeS24(float[] samples, int sampleCount, byte[] dest) {
        if ((long) sampleCount * 3L > dest.length) {
            throw new IllegalArgumentException("destination is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int value = floatToS24(samples[i]);
            dest[offset] = (byte) value;
            dest[offset + 1] = (byte) (value >> 8);
            dest[offset + 2] = (byte) (value >> 16);
            offset += 3;
        }
    }

    private static void decodeS24(byte[] source, int sampleCount, float[] dest) {
        if ((long) sampleCount * 3L > source.length) {
            throw new IllegalArgumentException("source is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int lo = source[offset] & 0xff;
            int mid = (source[offset + 1] & 0xff) << 8;
            int hi = source[offset + 2] << 16;
            int value = hi | mid | lo;
            dest[i] = value / S24_SCALE;
            offset += 3;
        }
    }

    private static void encodeS32(float[] samples, int sampleCount, byte[] dest) {
        if ((long) sampleCount * 4L > dest.length) {
            throw new IllegalArgumentException("destination is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int value = floatToS32(samples[i]);
            dest[offset] = (byte) value;
            dest[offset + 1] = (byte) (value >> 8);
            dest[offset + 2] = (byte) (value >> 16);
            dest[offset + 3] = (byte) (value >> 24);
            offset += 4;
        }
    }

    private static void decodeS32(byte[] source, int sampleCount, float[] dest) {
        if ((long) sampleCount * 4L > source.length) {
            throw new IllegalArgumentException("source is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int value = (source[offset] & 0xff)
                    | ((source[offset + 1] & 0xff) << 8)
                    | ((source[offset + 2] & 0xff) << 16)
                    | ((source[offset + 3] & 0xff) << 24);
            dest[i] = (float) (value / S32_SCALE);
            offset += 4;
        }
    }

    private static void encodeF32(float[] samples, int sampleCount, byte[] dest) {
        if ((long) sampleCount * 4L > dest.length) {
            throw new IllegalArgumentException("destination is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int bits = Float.floatToRawIntBits(samples[i]);
            dest[offset] = (byte) bits;
            dest[offset + 1] = (byte) (bits >> 8);
            dest[offset + 2] = (byte) (bits >> 16);
            dest[offset + 3] = (byte) (bits >> 24);
            offset += 4;
        }
    }

    private static void decodeF32(byte[] source, int sampleCount, float[] dest) {
        if ((long) sampleCount * 4L > source.length) {
            throw new IllegalArgumentException("source is shorter than the block");
        }
        int offset = 0;
        for (int i = 0; i < sampleCount; i++) {
            int bits = (source[offset] & 0xff)
                    | ((source[offset + 1] & 0xff) << 8)
                    | ((source[offset + 2] & 0xff) << 16)
                    | ((source[offset + 3] & 0xff) << 24);
            dest[i] = Float.intBitsToFloat(bits);
            offset += 4;
        }
    }
}
