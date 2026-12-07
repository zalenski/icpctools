package audiolab;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * One now-playing read: the track, {@code playbackRate}, and the timestamp of that reading.
 * A rate of {@code 0} is paused. A missing rate or timestamp is null.
 * The timestamp is unix seconds. {@code nowplaying-cli} prints an {@code NSDate}
 * as {@code yyyy-MM-dd HH:mm:ss +0000}, or a number of seconds or milliseconds.
 */
public final class PlaybackSnapshot {
    private static final DateTimeFormatter[] TIMESTAMPS = new DateTimeFormatter[] {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XX", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS XX", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS XXX", Locale.ROOT)
    };

    private final NowPlaying playing;
    private final Double playbackRate;
    private final Double timestampEpochSeconds;

    public PlaybackSnapshot(NowPlaying playing, Double playbackRate) {
        this(playing, playbackRate, null);
    }

    public PlaybackSnapshot(NowPlaying playing, Double playbackRate, Double timestampEpochSeconds) {
        if (playing == null) {
            throw new IllegalArgumentException("playing");
        }
        this.playing = playing;
        this.playbackRate = playbackRate;
        this.timestampEpochSeconds = timestampEpochSeconds;
    }

    public static PlaybackSnapshot none() {
        return new PlaybackSnapshot(NowPlaying.none(), null);
    }

    /**
     * Parses lines from
     * {@code nowplaying-cli get title artist album elapsedTime duration playbackRate timestamp}.
     * The first five match {@link NowPlaying#parse(String)}. The sixth is the rate.
     * The seventh is the timestamp.
     */
    public static PlaybackSnapshot parse(String stdout) {
        if (stdout == null) {
            throw new IllegalArgumentException("stdout");
        }
        return new PlaybackSnapshot(NowPlaying.parse(stdout), rate(stdout), timestamp(stdout));
    }

    public NowPlaying playing() {
        return playing;
    }

    public Double playbackRate() {
        return playbackRate;
    }

    public Double timestampEpochSeconds() {
        return timestampEpochSeconds;
    }

    private static Double rate(String stdout) {
        if (stdout.isBlank()) {
            return null;
        }
        String[] lines = stdout.split("\\R", -1);
        int count = lines.length;
        if (count > 0 && lines[count - 1].isEmpty()) {
            count--;
        }
        if (count < 6) {
            return null;
        }
        String value = lines[5].trim();
        if (value.isEmpty() || value.equals("null") || value.equals("missing value")) {
            return null;
        }
        Double parsed = parseDouble(value);
        if (parsed == null) {
            parsed = parseDouble(value.replace(',', '.'));
        }
        if (parsed == null || !Double.isFinite(parsed)) {
            return null;
        }
        return parsed;
    }

    private static Double timestamp(String stdout) {
        if (stdout.isBlank()) {
            return null;
        }
        String[] lines = stdout.split("\\R", -1);
        int count = lines.length;
        if (count > 0 && lines[count - 1].isEmpty()) {
            count--;
        }
        if (count < 7) {
            return null;
        }
        return epochSeconds(lines[6]);
    }

    static Double epochSeconds(String line) {
        if (line == null) {
            return null;
        }
        String value = line.trim();
        if (value.isEmpty() || value.equals("null") || value.equals("missing value")) {
            return null;
        }
        Double parsed = parseDouble(value);
        if (parsed == null) {
            parsed = parseDouble(value.replace(',', '.'));
        }
        if (parsed != null && Double.isFinite(parsed)) {
            return epochFromNumber(parsed);
        }
        for (int i = 0; i < TIMESTAMPS.length; i++) {
            try {
                OffsetDateTime parsedTime = OffsetDateTime.parse(value, TIMESTAMPS[i]);
                return parsedTime.toEpochSecond() + parsedTime.getNano() / 1_000_000_000.0;
            } catch (DateTimeParseException ex) {
                // The next pattern may match.
            }
        }
        try {
            Instant instant = Instant.parse(value);
            return instant.getEpochSecond() + instant.getNano() / 1_000_000_000.0;
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static Double epochFromNumber(double number) {
        double seconds = number;
        if (number >= 1.0e12) {
            seconds = number / 1000.0;
        }
        if (seconds < 1.0e9 || seconds > 4.0e9) {
            return null;
        }
        return seconds;
    }

    private static Double parseDouble(String value) {
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
