package audiolab;

/**
 * Pulls the next block of frames into a caller-owned buffer.
 * Implementations must not allocate inside {@link #read(float[])}.
 */
public interface AudioSource {
    /**
     * Format of every block this source produces.
     * Returns the instance the source was built with.
     */
    AudioFormat format();

    /**
     * Writes the next interleaved frames into {@code buffer} and returns how many frames
     * were written. Returns {@code -1} when the source has no further audio.
     * Only the first {@code frames * format.channels()} samples are written.
     * {@code buffer.length} must be a positive multiple of the channel count.
     */
    int read(float[] buffer);
}
