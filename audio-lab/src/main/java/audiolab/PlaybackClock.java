package audiolab;

/**
 * Frame counters for one playback line.
 * {@link #framesPlayed()} is {@code SourceDataLine.getLongFramePosition()}.
 */
public interface PlaybackClock {
    /** Frames passed to the device since it opened. */
    long framesWritten();

    /**
     * Frames the device has rendered since it opened.
     * This is {@code SourceDataLine.getLongFramePosition()}, which moves in bursts.
     */
    long framesPlayed();

    /** Line buffer size, in frames. */
    int bufferFrames();

    /**
     * True when the line has nothing queued.
     * For a {@code SourceDataLine} that is {@code available()} covering the whole buffer.
     */
    boolean starved();
}
