package audiolab;

/**
 * Seconds since the current title and artist were first seen.
 * Used when now-playing does not give a timestamp to advance {@code elapsedTime}.
 */
public final class TrackClock {
    private String key;
    private long startedNanos = -1L;

    /**
     * Elapsed seconds for {@code current} at {@code nowNanos}.
     * A different track starts at zero. No track returns null.
     */
    public Double seconds(NowPlaying current, long nowNanos) {
        if (current == null) {
            throw new IllegalArgumentException("current");
        }
        if (!current.hasTrack()) {
            key = null;
            startedNanos = -1L;
            return null;
        }
        String next = identity(current);
        if (!next.equals(key)) {
            key = next;
            startedNanos = nowNanos;
        }
        if (nowNanos < startedNanos) {
            return 0.0;
        }
        return (nowNanos - startedNanos) / 1_000_000_000.0;
    }

    private static String identity(NowPlaying current) {
        return String.valueOf(current.title()) + "\n" + String.valueOf(current.artist());
    }
}
