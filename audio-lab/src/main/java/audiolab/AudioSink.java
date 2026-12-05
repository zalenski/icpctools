package audiolab;

/**
 * Accepts one block of interleaved frames.
 * Implementations must not allocate inside {@link #write(float[], int)}.
 */
public interface AudioSink {
    /**
     * Format of every block this sink accepts.
     * Returns the instance the sink was built with.
     */
    AudioFormat format();

    /**
     * Accepts {@code frames} interleaved frames from the front of {@code buffer}.
     * Samples at indexes {@code >= frames * format.channels()} are not part of this block.
     */
    void write(float[] buffer, int frames);
}
