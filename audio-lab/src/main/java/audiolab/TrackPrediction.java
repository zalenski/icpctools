package audiolab;

/**
 * How many seconds are left in the track that {@code playing} described at {@code observedNanos}.
 * A playback rate of {@code 1} moves with the clock. {@code 0} is paused, so the end stays put.
 * A missing rate is treated as playing. The result is null when position or duration was not reported.
 */
public final class TrackPrediction {
    private TrackPrediction() {
    }

    public static Double remainingSeconds(
            NowPlaying playing,
            Double playbackRate,
            long observedNanos,
            long nowNanos) {
        if (playing == null) {
            throw new IllegalArgumentException("playing");
        }
        if (playing.positionSeconds() == null || playing.durationSeconds() == null) {
            return null;
        }
        double rate = 1.0;
        if (playbackRate != null) {
            if (!Double.isFinite(playbackRate)) {
                return null;
            }
            rate = playbackRate;
            if (rate < 0.0) {
                rate = 0.0;
            }
        }
        double since = 0.0;
        if (nowNanos > observedNanos) {
            since = (nowNanos - observedNanos) / 1_000_000_000.0;
        }
        return playing.durationSeconds() - (playing.positionSeconds() + (since * rate));
    }
}
