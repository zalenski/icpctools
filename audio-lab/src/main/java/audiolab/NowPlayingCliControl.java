package audiolab;

import java.util.List;

/**
 * macOS Now Playing, via {@code nowplaying-cli} ({@code brew install nowplaying-cli}).
 * Properties come back one per line: title, artist, album, elapsed time, duration.
 * A missing tool, a non-zero exit, or empty output is {@link NowPlaying#none()},
 * because newer macOS versions can restrict the private media API this tool uses.
 */
public final class NowPlayingCliControl implements MediaControl {
    static final String COMMAND = "nowplaying-cli";
    static final String INSTALL = "brew install nowplaying-cli";
    private static final List<String> GET = List.of(
            COMMAND, "get", "title", "artist", "album", "elapsedTime", "duration");

    private final CommandRunner runner;

    public NowPlayingCliControl() {
        this(new ProcessCommandRunner());
    }

    public NowPlayingCliControl(CommandRunner runner) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        this.runner = runner;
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
    public NowPlaying nowPlaying() {
        CommandResult result;
        try {
            result = runner.run(GET);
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
            result = runner.run(command);
        } catch (MissingCommandException ex) {
            throw new IllegalStateException(
                    "nowplaying-cli is not installed. Install it with: " + INSTALL,
                    ex);
        }
        if (result == null || result.exitCode() != 0) {
            throw new IllegalStateException("nowplaying-cli " + name + " failed: " + detail(result));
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
