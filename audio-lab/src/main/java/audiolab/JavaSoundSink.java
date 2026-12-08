package audiolab;

import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * Plays float blocks on a {@link SourceDataLine}.
 * Samples are converted to little-endian PCM in a buffer allocated once.
 * {@code bufferFrames} is both the line buffer and the largest block {@link #write} accepts.
 * A null mixer name selects the platform default output.
 */
public final class JavaSoundSink implements AudioSink, PlaybackClock, AutoCloseable {
    private final AudioFormat format;
    private final PcmEncoding encoding;
    private final SourceDataLine line;
    private final byte[] bytes;
    private final int frameBytes;
    private final int bufferFrames;
    private volatile long framesWritten;
    private boolean closed;

    public JavaSoundSink(AudioFormat format, PcmEncoding encoding, int bufferFrames, String mixerName) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        this.format = format;
        this.encoding = encoding;
        this.bufferFrames = bufferFrames;
        this.frameBytes = encoding.bytesPerFrame(format.channels());
        this.bytes = new byte[JavaSoundFormats.bufferBytes(format, encoding, bufferFrames)];
        try {
            this.line = JavaSoundLines.openOutput(format, encoding, bufferFrames, mixerName);
        } catch (LineUnavailableException ex) {
            throw new IllegalStateException("output line is not available", ex);
        }
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    public PcmEncoding encoding() {
        return encoding;
    }

    @Override
    public int bufferFrames() {
        return bufferFrames;
    }

    /**
     * True when the line can accept a full buffer, so nothing is waiting to play.
     */
    @Override
    public boolean starved() {
        if (closed) {
            return false;
        }
        int size = line.getBufferSize();
        if (size <= 0) {
            return false;
        }
        return line.available() >= size;
    }

    @Override
    public long framesWritten() {
        return framesWritten;
    }

    /**
     * Frames the device has rendered. This is {@code SourceDataLine.getLongFramePosition()}.
     */
    @Override
    public long framesPlayed() {
        if (closed) {
            throw new IllegalStateException("sink is closed");
        }
        return line.getLongFramePosition();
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
        if (frames < 0 || frames > bufferFrames || frames > (buffer.length / channels)) {
            throw new IllegalArgumentException("frames");
        }
        if (frames == 0) {
            return;
        }
        Pcm.encode(encoding, buffer, frames * channels, bytes);
        int count = frames * frameBytes;
        int offset = 0;
        while (offset < count) {
            int wrote = line.write(bytes, offset, count - offset);
            if (wrote <= 0) {
                throw new IllegalStateException("output line closed");
            }
            offset += wrote;
        }
        framesWritten += frames;
    }

    /**
     * Drains buffered playback, then closes the line.
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (line.isOpen()) {
            line.drain();
            line.stop();
            line.close();
        }
    }
}
