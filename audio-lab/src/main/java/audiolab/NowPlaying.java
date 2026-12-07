package audiolab;

/**
 * One snapshot of the track that is loaded, or an empty snapshot when nothing is playing.
 * Position and duration are seconds. Either one is null when the source did not report it.
 */
public final class NowPlaying {
    private final String title;
    private final String artist;
    private final String album;
    private final Double positionSeconds;
    private final Double durationSeconds;

    public NowPlaying(String title, String artist, String album, Double positionSeconds, Double durationSeconds) {
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.positionSeconds = positionSeconds;
        this.durationSeconds = durationSeconds;
    }

    public static NowPlaying none() {
        return new NowPlaying(null, null, null, null, null);
    }

    /**
     * Parses five lines: title, artist, album, position, duration.
     * A blank value, {@code null}, or {@code missing value} means that field was not reported.
     * An empty string is {@link #none()}.
     */
    public static NowPlaying parse(String stdout) {
        if (stdout == null) {
            throw new IllegalArgumentException("stdout");
        }
        if (stdout.isBlank()) {
            return none();
        }
        String[] lines = stdout.split("\\R", -1);
        int count = lines.length;
        if (count > 0 && lines[count - 1].isEmpty()) {
            count--;
        }
        return new NowPlaying(
                text(lines, count, 0),
                text(lines, count, 1),
                text(lines, count, 2),
                number(lines, count, 3),
                number(lines, count, 4));
    }

    public String title() {
        return title;
    }

    public String artist() {
        return artist;
    }

    public String album() {
        return album;
    }

    public Double positionSeconds() {
        return positionSeconds;
    }

    public Double durationSeconds() {
        return durationSeconds;
    }

    /**
     * The same track with a computed position, in seconds.
     */
    public NowPlaying withPosition(Double positionSeconds) {
        return new NowPlaying(title, artist, album, positionSeconds, durationSeconds);
    }

    public boolean hasTrack() {
        if (title != null) {
            return true;
        }
        if (artist != null) {
            return true;
        }
        return album != null;
    }

    /**
     * One line for a label. Empty playback is {@code Nothing playing}.
     */
    public String text() {
        if (!hasTrack()) {
            return "Nothing playing";
        }
        StringBuilder line = new StringBuilder();
        append(line, title);
        append(line, artist);
        append(line, album);
        if (positionSeconds != null) {
            if (line.length() > 0) {
                line.append("  ");
            }
            line.append(clock(positionSeconds));
            if (durationSeconds != null) {
                line.append(" / ");
                line.append(clock(durationSeconds));
            }
        }
        return line.toString();
    }

    private static void append(StringBuilder line, String part) {
        if (part == null) {
            return;
        }
        if (line.length() > 0) {
            line.append(" - ");
        }
        line.append(part);
    }

    static String clock(double seconds) {
        int total = (int) Math.floor(seconds);
        if (total < 0) {
            total = 0;
        }
        int minutes = total / 60;
        int remain = total % 60;
        if (remain < 10) {
            return minutes + ":0" + remain;
        }
        return minutes + ":" + remain;
    }

    private static String text(String[] lines, int count, int index) {
        if (index >= count) {
            return null;
        }
        String value = lines[index].trim();
        if (value.isEmpty() || value.equals("null") || value.equals("missing value")) {
            return null;
        }
        return value;
    }

    private static Double number(String[] lines, int count, int index) {
        String value = text(lines, count, index);
        if (value == null) {
            return null;
        }
        Double parsed = parseDouble(value);
        if (parsed == null) {
            parsed = parseDouble(value.replace(',', '.'));
        }
        if (parsed == null || !Double.isFinite(parsed) || parsed < 0.0) {
            return null;
        }
        return parsed;
    }

    private static Double parseDouble(String value) {
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
