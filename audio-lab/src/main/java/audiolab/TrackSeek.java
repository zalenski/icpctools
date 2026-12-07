package audiolab;

/**
 * Moves the current track. A player that cannot seek throws {@link IllegalStateException}.
 */
@FunctionalInterface
public interface TrackSeek {
    void seek(double seconds);
}
