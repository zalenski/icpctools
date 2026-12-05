package audiolab;

/**
 * Processes one block of interleaved frames in place.
 * Implementations must not allocate, and must leave samples past the frame count unchanged.
 * The processor is constructed with the channel count it should use.
 */
public interface Processor {
    /**
     * Processes the first {@code frames} frames of {@code buffer} in place.
     * The valid sample count is {@code frames * channels}.
     */
    void process(float[] buffer, int frames);
}
