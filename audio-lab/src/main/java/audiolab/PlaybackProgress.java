package audiolab;

/**
 * Where the track is right now.
 * {@code nowplaying-cli} reports {@code elapsedTime} at the last state change.
 * When that reading has a timestamp and a playback rate, the position is
 * {@code elapsedTime + (now - timestamp) * playbackRate}.
 * Otherwise the position is the time since this track was first seen.
 */
public final class PlaybackProgress {
    private PlaybackProgress() {
    }

    /**
     * The position to show, in seconds.
     * {@code sinceTrackChangeSeconds} is used only when the timestamp formula is not available.
     */
    public static Double position(
            Double elapsedSeconds,
            Double timestampEpochSeconds,
            Double playbackRate,
            double nowEpochSeconds,
            Double sinceTrackChangeSeconds) {
        Double advanced = advance(elapsedSeconds, timestampEpochSeconds, playbackRate, nowEpochSeconds);
        if (advanced != null) {
            return advanced;
        }
        if (sinceTrackChangeSeconds == null || !Double.isFinite(sinceTrackChangeSeconds)) {
            return null;
        }
        if (sinceTrackChangeSeconds < 0.0) {
            return 0.0;
        }
        return sinceTrackChangeSeconds;
    }

    /**
     * {@code elapsedTime + (now - timestamp) * playbackRate}, or null when any input is missing.
     * A timestamp in the future does not move the position backward.
     * A negative rate is treated as paused.
     */
    public static Double advance(
            Double elapsedSeconds,
            Double timestampEpochSeconds,
            Double playbackRate,
            double nowEpochSeconds) {
        if (elapsedSeconds == null || timestampEpochSeconds == null || playbackRate == null) {
            return null;
        }
        if (!Double.isFinite(elapsedSeconds) || elapsedSeconds < 0.0) {
            return null;
        }
        if (!Double.isFinite(timestampEpochSeconds) || !Double.isFinite(playbackRate)) {
            return null;
        }
        if (!Double.isFinite(nowEpochSeconds)) {
            return null;
        }
        double rate = playbackRate;
        if (rate < 0.0) {
            rate = 0.0;
        }
        double since = nowEpochSeconds - timestampEpochSeconds;
        if (!Double.isFinite(since)) {
            return null;
        }
        if (since < 0.0) {
            since = 0.0;
        }
        double position = elapsedSeconds + since * rate;
        if (!Double.isFinite(position) || position < 0.0) {
            return null;
        }
        return position;
    }
}
