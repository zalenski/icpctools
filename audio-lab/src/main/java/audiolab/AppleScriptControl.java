package audiolab;

import java.util.List;

/**
 * Spotify or Music through {@code osascript}. The track script asks whether the app is running
 * before the {@code tell}, so a query does not launch it. Spotify reports duration in milliseconds;
 * that script divides by 1000 so {@link NowPlaying} is always in seconds. Music already uses seconds.
 */
class AppleScriptControl implements MediaControl {
    private final CommandRunner runner;
    private final String application;
    private final boolean durationMillis;

    AppleScriptControl(CommandRunner runner, String application, boolean durationMillis) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        if (application == null || application.isEmpty()) {
            throw new IllegalArgumentException("application");
        }
        this.runner = runner;
        this.application = application;
        this.durationMillis = durationMillis;
    }

    String application() {
        return application;
    }

    boolean isRunning() {
        CommandResult result;
        try {
            result = runner.run(List.of("osascript", "-e", runningScript(application)));
        } catch (MissingCommandException ex) {
            return false;
        }
        if (result == null || result.exitCode() != 0) {
            return false;
        }
        return result.stdout().trim().equalsIgnoreCase("true");
    }

    @Override
    public void play() {
        tell("play");
    }

    @Override
    public void pause() {
        tell("pause");
    }

    @Override
    public void toggle() {
        tell("playpause");
    }

    @Override
    public NowPlaying nowPlaying() {
        CommandResult result;
        try {
            result = runner.run(List.of("osascript", "-e", trackScript(application, durationMillis)));
        } catch (MissingCommandException ex) {
            return NowPlaying.none();
        }
        if (result == null || result.exitCode() != 0 || result.stdout().isBlank()) {
            return NowPlaying.none();
        }
        return NowPlaying.parse(result.stdout());
    }

    private void tell(String verb) {
        String script = "tell application \"" + application + "\" to " + verb;
        CommandResult result;
        try {
            result = runner.run(List.of("osascript", "-e", script));
        } catch (MissingCommandException ex) {
            throw new IllegalStateException("osascript is not available", ex);
        }
        if (result == null || result.exitCode() != 0) {
            throw new IllegalStateException(application + " " + verb + " failed: " + detail(result));
        }
    }

    static String runningScript(String application) {
        return "application \"" + application + "\" is running";
    }

    static String trackScript(String application, boolean durationMillis) {
        String duration = "duration of current track";
        if (durationMillis) {
            duration = "(duration of current track) / 1000";
        }
        return "if application \"" + application + "\" is not running then\n"
                + "return \"\"\n"
                + "end if\n"
                + "tell application \"" + application + "\"\n"
                + "if player state is stopped then\n"
                + "return \"\"\n"
                + "end if\n"
                + "set trackName to name of current track\n"
                + "set trackArtist to artist of current track\n"
                + "set trackAlbum to album of current track\n"
                + "set trackPosition to player position\n"
                + "set trackDuration to " + duration + "\n"
                + "return trackName & linefeed & trackArtist & linefeed & trackAlbum & linefeed & trackPosition & linefeed & trackDuration\n"
                + "end tell";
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
