package audiolab;

/**
 * One wait on {@link NowPlayingWatch}: the track, whether it is new,
 * and the text the window shows for the active source.
 */
public final class NowPlayingUpdate {
    private final PlaybackSnapshot snapshot;
    private final boolean fresh;
    private final long sincePreviousNanos;
    private final String sourceText;
    private final long roundTripNanos;
    private final long observationNanos;

    NowPlayingUpdate(
            PlaybackSnapshot snapshot,
            boolean fresh,
            long sincePreviousNanos,
            String sourceText,
            long roundTripNanos,
            long observationNanos) {
        if (snapshot == null) {
            throw new IllegalArgumentException("snapshot");
        }
        if (sourceText == null) {
            throw new IllegalArgumentException("sourceText");
        }
        this.snapshot = snapshot;
        this.fresh = fresh;
        this.sincePreviousNanos = sincePreviousNanos;
        this.sourceText = sourceText;
        this.roundTripNanos = roundTripNanos;
        this.observationNanos = observationNanos;
    }

    public PlaybackSnapshot snapshot() {
        return snapshot;
    }

    /**
     * True when this call read a new event or a new poll.
     * A timed-out event wait is false and repeats the last snapshot.
     */
    public boolean fresh() {
        return fresh;
    }

    /**
     * Nanoseconds since the previous fresh reading, or {@code -1} when there was none.
     */
    public long sincePreviousNanos() {
        return sincePreviousNanos;
    }

    /**
     * {@code events: 12 ms} or {@code polling: 73 ms}.
     */
    public String sourceText() {
        return sourceText;
    }

    /**
     * How long to wait for the next reading. Event latency is floored and capped
     * so a tiny or a bogus timestamp does not spin or stall the side timer.
     */
    public long roundTripNanos() {
        return roundTripNanos;
    }

    /**
     * How stale this reading is, for the album run-out estimate.
     * Event mode uses the timestamp delta. Polling uses the {@code nowplaying-cli} call.
     */
    public long observationNanos() {
        return observationNanos;
    }
}
