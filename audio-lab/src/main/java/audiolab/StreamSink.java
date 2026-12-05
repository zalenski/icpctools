package audiolab;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;

/**
 * Writes caller-owned float blocks as little-endian PCM to an {@link OutputStream}.
 * s16 and s32 samples outside [-1, 1] are clipped. The byte buffer is allocated once.
 */
public final class StreamSink implements AudioSink, AutoCloseable {
    private final AudioFormat format;
    private final PcmEncoding encoding;
    private final OutputStream output;
    private final byte[] bytes;
    private final int frameBytes;
    private final int maxFrames;
    private final boolean closeStream;
    private boolean closed;

    public StreamSink(AudioFormat format, PcmEncoding encoding, OutputStream output, int maxFrames) {
        this(format, encoding, output, maxFrames, true);
    }

    /**
     * @param closeStream when false, {@link #close()} leaves the stream open.
     *     System.out and System.err are never closed.
     */
    public StreamSink(AudioFormat format, PcmEncoding encoding, OutputStream output, int maxFrames, boolean closeStream) {
        if (format == null || encoding == null || output == null) {
            throw new IllegalArgumentException("format, encoding, and output are required");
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
        this.output = output;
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
    public void write(float[] buffer, int frames) {
        if (closed) {
            throw new IllegalStateException("sink is closed");
        }
        int channels = format.channels();
        if (buffer == null || buffer.length == 0 || (buffer.length % channels) != 0) {
            throw new IllegalArgumentException("buffer length must be a positive multiple of the channel count");
        }
        if (frames < 0 || frames > maxFrames || frames > (buffer.length / channels)) {
            throw new IllegalArgumentException("frames");
        }
        if (frames == 0) {
            return;
        }
        int samples = frames * channels;
        Pcm.encode(encoding, buffer, samples, bytes);
        int count = frames * frameBytes;
        try {
            output.write(bytes, 0, count);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (!closeStream || output == System.out || output == System.err) {
            return;
        }
        try {
            output.close();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
