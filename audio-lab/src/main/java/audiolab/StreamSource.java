package audiolab;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * Reads little-endian PCM from an {@link InputStream} into caller-owned float blocks.
 * Partial reads are accumulated until a whole frame is available. A trailing partial
 * frame at end of stream is discarded. The byte buffer is allocated once.
 */
public final class StreamSource implements AudioSource, AutoCloseable {
    private final AudioFormat format;
    private final PcmEncoding encoding;
    private final InputStream input;
    private final byte[] bytes;
    private final int frameBytes;
    private final int maxFrames;
    private final boolean closeStream;
    private int filled;
    private boolean eof;
    private boolean closed;

    public StreamSource(AudioFormat format, PcmEncoding encoding, InputStream input, int maxFrames) {
        this(format, encoding, input, maxFrames, true);
    }

    /**
     * @param closeStream when false, {@link #close()} leaves the stream open.
     *     System.in is never closed.
     */
    public StreamSource(AudioFormat format, PcmEncoding encoding, InputStream input, int maxFrames, boolean closeStream) {
        if (format == null || encoding == null || input == null) {
            throw new IllegalArgumentException("format, encoding, and input are required");
        }
        if (maxFrames <= 0) {
            throw new IllegalArgumentException("maxFrames must be positive");
        }
        int frameSize = encoding.bytesPerFrame(format.channels());
        long capacity = (long) maxFrames * (long) frameSize;
        if (capacity > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("block is too large");
        }
        this.format = format;
        this.encoding = encoding;
        this.input = input;
        this.frameBytes = frameSize;
        this.maxFrames = maxFrames;
        this.closeStream = closeStream;
        this.bytes = new byte[(int) capacity];
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    public PcmEncoding encoding() {
        return encoding;
    }

    @Override
    public int read(float[] buffer) {
        if (closed) {
            throw new IllegalStateException("source is closed");
        }
        int capacity = format.framesIn(buffer);
        if (capacity > maxFrames) {
            throw new IllegalArgumentException("buffer exceeds the stream block size");
        }
        int want = capacity * frameBytes;
        while (filled < want && !eof) {
            int count;
            try {
                count = input.read(bytes, filled, want - filled);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
            if (count < 0) {
                eof = true;
                break;
            }
            if (count == 0) {
                throw new UncheckedIOException(new IOException("stream returned no bytes"));
            }
            filled += count;
        }
        int frames = filled / frameBytes;
        if (frames == 0) {
            return -1;
        }
        int samples = frames * format.channels();
        Pcm.decode(encoding, bytes, samples, buffer);
        int used = frames * frameBytes;
        int leftover = filled - used;
        if (leftover > 0) {
            System.arraycopy(bytes, used, bytes, 0, leftover);
        }
        filled = leftover;
        return frames;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (!closeStream || input == System.in) {
            return;
        }
        try {
            input.close();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
