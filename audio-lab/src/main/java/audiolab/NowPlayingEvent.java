package audiolab;

import java.util.Map;

/**
 * One JSON line from the now-playing helper.
 * {@code state} is {@code playing} or {@code paused}. Times are seconds.
 * {@code timestamp} is unix seconds when the helper wrote the line.
 */
public final class NowPlayingEvent {
    private final String source;
    private final String state;
    private final String title;
    private final String artist;
    private final String album;
    private final Double durationSeconds;
    private final Double elapsedSeconds;
    private final Double timestampEpochSeconds;
    private final Double playbackRate;

    private NowPlayingEvent(
            String source,
            String state,
            String title,
            String artist,
            String album,
            Double durationSeconds,
            Double elapsedSeconds,
            Double timestampEpochSeconds,
            Double playbackRate) {
        this.source = source;
        this.state = state;
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.durationSeconds = durationSeconds;
        this.elapsedSeconds = elapsedSeconds;
        this.timestampEpochSeconds = timestampEpochSeconds;
        this.playbackRate = playbackRate;
    }

    static NowPlayingEvent fromFields(
            String source,
            String state,
            String title,
            String artist,
            String album,
            Double durationSeconds,
            Double elapsedSeconds,
            Double timestampEpochSeconds,
            Double playbackRate) {
        return new NowPlayingEvent(
                source,
                state,
                title,
                artist,
                album,
                durationSeconds,
                elapsedSeconds,
                timestampEpochSeconds,
                playbackRate);
    }

    /**
     * Parses one JSON object from the Swift helper. A blank or malformed line is rejected.
     */
    public static NowPlayingEvent parse(String line) {
        if (line == null || line.isBlank()) {
            throw new IllegalArgumentException("line");
        }
        Map<String, Object> object = JsonLine.parse(line);
        return new NowPlayingEvent(
                text(object, "source"),
                text(object, "state"),
                text(object, "title"),
                text(object, "artist"),
                text(object, "album"),
                number(object, "duration"),
                number(object, "elapsed"),
                number(object, "timestamp"),
                number(object, "playbackRate"));
    }

    public String source() {
        return source;
    }

    public String state() {
        return state;
    }

    public Double timestampEpochSeconds() {
        return timestampEpochSeconds;
    }

    public Double playbackRate() {
        return playbackRate;
    }

    /**
     * The same reading as a {@link PlaybackSnapshot}.
     * A missing rate is {@code 1} while playing and {@code 0} while paused.
     */
    public PlaybackSnapshot snapshot() {
        Double rate = playbackRate;
        if (rate == null) {
            if (state != null && state.equalsIgnoreCase("playing")) {
                rate = Double.valueOf(1.0);
            } else if (state != null && state.equalsIgnoreCase("paused")) {
                rate = Double.valueOf(0.0);
            }
        }
        NowPlaying playing = new NowPlaying(
                title,
                artist,
                album,
                nonNegative(elapsedSeconds),
                nonNegative(durationSeconds));
        return new PlaybackSnapshot(playing, rate, timestampEpochSeconds);
    }

    /**
     * Milliseconds from the helper's timestamp to {@code nowMillis}.
     * A timestamp in the future is {@code 0}. A non-finite timestamp is {@code -1}.
     */
    public static long latencyMillis(double timestampEpochSeconds, long nowMillis) {
        if (!Double.isFinite(timestampEpochSeconds)) {
            return -1L;
        }
        long stamp = Math.round(timestampEpochSeconds * 1000.0);
        long delta = nowMillis - stamp;
        if (delta < 0L) {
            return 0L;
        }
        return delta;
    }

    private static String text(Map<String, Object> object, String key) {
        Object value = object.get(key);
        if (!(value instanceof String)) {
            return null;
        }
        String text = (String) value;
        if (text.isEmpty()) {
            return null;
        }
        return text;
    }

    private static Double number(Map<String, Object> object, String key) {
        Object value = object.get(key);
        if (!(value instanceof Double)) {
            return null;
        }
        double number = ((Double) value).doubleValue();
        if (!Double.isFinite(number)) {
            return null;
        }
        return (Double) value;
    }

    private static Double nonNegative(Double value) {
        if (value == null || value.doubleValue() < 0.0) {
            return null;
        }
        return value;
    }
}
