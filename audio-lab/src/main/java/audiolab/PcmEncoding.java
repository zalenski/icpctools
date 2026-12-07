package audiolab;

/**
 * Little-endian PCM layouts at the byte-stream edge.
 * The in-process format stays 32-bit float; this only describes the bytes on a pipe.
 */
public enum PcmEncoding {
    /** Signed 16-bit little-endian. Full-scale float is about +/-1. */
    S16LE(2),
    /**
     * Signed 24-bit little-endian, packed into 3 bytes. Full scale is {@code 2^23 - 1},
     * so +1 and -1 both round-trip. macOS Java Sound capture uses this layout.
     */
    S24LE(3),
    /**
     * Signed 32-bit little-endian. Full scale is {@code 2^31}, and +1 clips
     * to {@code 2^31 - 1} so the code stays inside a signed int.
     */
    S32LE(4),
    /** IEEE 754 binary32, little-endian. Values are not clipped. */
    F32LE(4);

    private final int bytesPerSample;

    PcmEncoding(int bytesPerSample) {
        this.bytesPerSample = bytesPerSample;
    }

    public int bytesPerSample() {
        return bytesPerSample;
    }

    /**
     * Bytes in one interleaved frame.
     */
    public int bytesPerFrame(int channels) {
        if (channels <= 0) {
            throw new IllegalArgumentException("channels must be positive");
        }
        long bytes = (long) bytesPerSample * (long) channels;
        if (bytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("frame is too large");
        }
        return (int) bytes;
    }
}
