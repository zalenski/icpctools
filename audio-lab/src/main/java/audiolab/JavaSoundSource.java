package audiolab;

import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/**
 * Captures a {@link TargetDataLine} into caller-owned float blocks.
 * Partial line reads are accumulated until a whole frame is available.
 * The byte buffer is allocated once. A null mixer name selects the platform default input.
 * Each read asks only for the caller's block, so a larger line buffer adds no wait when reads are on time.
 * The first read flushes the line, then starts it, and only then checks for a capture full
 * or a capture gap. Audio that arrived while the line was open is dropped, and the
 * position baseline is taken after that flush.
 */
public final class JavaSoundSource implements AudioSource, CaptureClock, AutoCloseable {
    private final AudioFormat format;
    private final PcmEncoding encoding;
    private final TargetDataLine line;
    private final byte[] bytes;
    private final int frameBytes;
    private final int bufferFrames;
    private final CaptureOverflow overflowWatch;
    private int filled;
    private volatile long framesRead;
    private boolean closed;
    private boolean captureStarted;

    public JavaSoundSource(AudioFormat format, PcmEncoding encoding, int bufferFrames, String mixerName) {
        this(format, encoding, bufferFrames, open(format, encoding, bufferFrames, mixerName));
    }

    private JavaSoundSource(AudioFormat format, PcmEncoding encoding, int bufferFrames, TargetDataLine line) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        if (line == null) {
            throw new IllegalArgumentException("line");
        }
        this.format = format;
        this.encoding = encoding;
        this.bufferFrames = bufferFrames;
        this.frameBytes = encoding.bytesPerFrame(format.channels());
        this.bytes = new byte[JavaSoundFormats.bufferBytes(format, encoding, bufferFrames)];
        this.overflowWatch = new CaptureOverflow(new OverflowLog(), format.sampleRate(), frameBytes);
        this.line = line;
        int actualBytes = line.getBufferSize();
        int actualFrames = 0;
        if (frameBytes > 0 && actualBytes > 0) {
            actualFrames = actualBytes / frameBytes;
        }
        if (actualFrames == bufferFrames) {
            System.err.println("capture buffer " + actualFrames + " frames");
        } else {
            System.err.println("capture buffer " + actualFrames + " frames, requested " + bufferFrames);
        }
    }

    /** Test hook. The line is already open. The first {@link #read} flushes and starts it. */
    static JavaSoundSource testing(AudioFormat format, PcmEncoding encoding, int bufferFrames, TargetDataLine line) {
        return new JavaSoundSource(format, encoding, bufferFrames, line);
    }

    private static TargetDataLine open(AudioFormat format, PcmEncoding encoding, int bufferFrames, String mixerName) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        try {
            return JavaSoundLines.openInput(format, encoding, bufferFrames, mixerName);
        } catch (LineUnavailableException ex) {
            throw new IllegalStateException("input line is not available", ex);
        }
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    public PcmEncoding encoding() {
        return encoding;
    }

    public int bufferFrames() {
        return bufferFrames;
    }

    /**
     * Frames {@link #read} has returned since the line opened. This is the capture clock.
     */
    @Override
    public long framesRead() {
        return framesRead;
    }

    @Override
    public long fullOverflows() {
        return overflowWatch.fullCount();
    }

    @Override
    public long gapOverflows() {
        return overflowWatch.gapCount();
    }

    @Override
    public int drainOverflows(java.io.PrintStream out) {
        return overflowWatch.log().drain(out);
    }

    @Override
    public int read(float[] buffer) {
        if (closed) {
            throw new IllegalStateException("source is closed");
        }
        int capacity = format.framesIn(buffer);
        if (capacity > bufferFrames) {
            throw new IllegalArgumentException("buffer exceeds the line block size");
        }
        beginCapture();
        int available = 0;
        int bufferBytes = 0;
        long position = 0L;
        if (line.isOpen()) {
            available = line.available();
            bufferBytes = line.getBufferSize();
            position = line.getLongFramePosition();
        }
        long consumed = framesRead;
        if (frameBytes > 0) {
            consumed += filled / frameBytes;
        }
        overflowWatch.observe(available, bufferBytes, position, consumed, System.currentTimeMillis());
        // The caller's block, not the whole line. Extra queued frames stay in the ring.
        int want = capacity * frameBytes;
        while (filled < want) {
            int count = line.read(bytes, filled, want - filled);
            if (count <= 0) {
                break;
            }
            filled += count;
        }
        int frames = filled / frameBytes;
        if (frames == 0) {
            return -1;
        }
        Pcm.decode(encoding, bytes, frames * format.channels(), buffer);
        int used = frames * frameBytes;
        int leftover = filled - used;
        if (leftover > 0) {
            System.arraycopy(bytes, used, bytes, 0, leftover);
        }
        filled = leftover;
        framesRead += frames;
        return frames;
    }

    /**
     * Drops audio captured before the read loop, then starts the line.
     * Overflow checks run only after this, against the emptied buffer.
     */
    private void beginCapture() {
        if (captureStarted) {
            return;
        }
        if (line.isOpen()) {
            if (line.isRunning()) {
                line.stop();
            }
            line.flush();
            line.start();
        }
        overflowWatch.reset();
        captureStarted = true;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (line.isOpen()) {
            line.stop();
            line.flush();
            line.close();
        }
    }
}
