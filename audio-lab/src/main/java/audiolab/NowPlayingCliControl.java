package audiolab;

import java.util.List;

/**
 * macOS Now Playing, via {@code nowplaying-cli} ({@code brew install nowplaying-cli}).
 * Properties come back one per line: title, artist, album, elapsed time, duration.
 * A missing tool, a non-zero exit, or empty output is {@link NowPlaying#none()},
 * because newer macOS versions can restrict the private media API this tool uses.
 */
public final class NowPlayingCliControl implements MediaControl, TrackSeek {
    static final String COMMAND = "nowplaying-cli";
    static final String INSTALL = "brew install nowplaying-cli";
    private static final List<String> GET = List.of(
            COMMAND, "get", "title", "artist", "album", "elapsedTime", "duration");
    private static final List<String> SNAPSHOT = List.of(
            COMMAND, "get", "title", "artist", "album", "elapsedTime", "duration", "playbackRate", "timestamp");

    private final CommandRunner runner;
    private final NanoClock clock;
    private volatile long lastRoundTripNanos = -1L;

    public NowPlayingCliControl() {
        this(new ProcessCommandRunner());
    }

    public NowPlayingCliControl(CommandRunner runner) {
        this(runner, new SystemNanoClock());
    }

    public NowPlayingCliControl(CommandRunner runner, NanoClock clock) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock");
        }
        this.runner = runner;
        this.clock = clock;
    }

    /**
     * Nanoseconds for the most recent {@code nowplaying-cli} call, or {@code -1} before the first one.
     */
    public long lastRoundTripNanos() {
        return lastRoundTripNanos;
    }

    /**
     * Milliseconds for the most recent {@code nowplaying-cli} call, or {@code -1} before the first one.
     */
    public long lastRoundTripMillis() {
        long nanos = lastRoundTripNanos;
        if (nanos < 0L) {
            return -1L;
        }
        return nanos / 1_000_000L;
    }

    /**
     * The latest round trip, for example {@code nowplaying: 73 ms}.
     */
    public String roundTripText() {
        long millis = lastRoundTripMillis();
        if (millis < 0L) {
            return "nowplaying: —";
        }
        return "nowplaying: " + millis + " ms";
    }

    @Override
    public void play() {
        action(List.of(COMMAND, "play"), "play");
    }

    @Override
    public void pause() {
        action(List.of(COMMAND, "pause"), "pause");
    }

    @Override
    public void toggle() {
        action(List.of(COMMAND, "togglePlayPause"), "toggle");
    }

    @Override
    public void seek(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0.0) {
            throw new IllegalArgumentException("seconds");
        }
        String text;
        if (seconds == Math.rint(seconds)) {
            text = Long.toString((long) seconds);
        } else {
            text = Double.toString(seconds);
        }
        action(List.of(COMMAND, "seek", text), "seek");
    }

    /**
     * Title, artist, album, position, duration, playback rate, and the timestamp of that reading.
     * A missing tool or an empty reply is {@link PlaybackSnapshot#none()}.
     */
    public PlaybackSnapshot snapshot() {
        CommandResult result;
        try {
            result = timed(SNAPSHOT);
        } catch (MissingCommandException ex) {
            return PlaybackSnapshot.none();
        }
        if (result == null || result.exitCode() != 0 || result.stdout().isBlank()) {
            return PlaybackSnapshot.none();
        }
        return PlaybackSnapshot.parse(result.stdout());
    }

    @Override
    public NowPlaying nowPlaying() {
        CommandResult result;
        try {
            result = timed(GET);
        } catch (MissingCommandException ex) {
            return NowPlaying.none();
        }
        if (result == null || result.exitCode() != 0 || result.stdout().isBlank()) {
            return NowPlaying.none();
        }
        return NowPlaying.parse(result.stdout());
    }

    private void action(List<String> command, String name) {
        CommandResult result;
        try {
            result = timed(command);
        } catch (MissingCommandException ex) {
            throw new IllegalStateException(
                    "nowplaying-cli is not installed. Install it with: " + INSTALL,
                    ex);
        }
        if (result == null || result.exitCode() != 0) {
            throw new IllegalStateException("nowplaying-cli " + name + " failed: " + detail(result));
        }
    }

    private CommandResult timed(List<String> command) {
        long started = clock.nanoTime();
        try {
            return runner.run(command);
        } finally {
            long elapsed = clock.nanoTime() - started;
            if (elapsed < 0L) {
                elapsed = 0L;
            }
            lastRoundTripNanos = elapsed;
        }
    }

    private static String detail(CommandResult result) {
        if (result == null) {
            return "no result";
        }
        String text = result.stderr().trim();
        if (text.isEmpty()) {
            text = result.stdout().trim();
        }
        if (text.isEmpty()) {
            return "exit " + result.exitCode();
        }
        return text;
    }
}
