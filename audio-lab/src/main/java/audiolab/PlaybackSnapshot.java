package audiolab;

/**
 * One now-playing read: the track, plus {@code playbackRate} when the tool reported it.
 * A rate of {@code 0} is paused. A missing rate is null.
 */
public final class PlaybackSnapshot {
    private final NowPlaying playing;
    private final Double playbackRate;

    public PlaybackSnapshot(NowPlaying playing, Double playbackRate) {
        if (playing == null) {
            throw new IllegalArgumentException("playing");
        }
        this.playing = playing;
        this.playbackRate = playbackRate;
    }

    public static PlaybackSnapshot none() {
        return new PlaybackSnapshot(NowPlaying.none(), null);
    }

    /**
     * Parses the six lines from {@code nowplaying-cli get title artist album elapsedTime duration playbackRate}.
     * The first five match {@link NowPlaying#parse(String)}. The sixth is the rate.
     */
    public static PlaybackSnapshot parse(String stdout) {
        if (stdout == null) {
            throw new IllegalArgumentException("stdout");
        }
        return new PlaybackSnapshot(NowPlaying.parse(stdout), rate(stdout));
    }

    public NowPlaying playing() {
        return playing;
    }

    public Double playbackRate() {
        return playbackRate;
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

    private static Double parseDouble(String value) {
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
