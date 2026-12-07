package audiolab;

/**
 * Spotify play, pause, and the current track, via {@code osascript}.
 * Duration is converted from milliseconds to seconds.
 */
public final class SpotifyAppleScriptControl extends AppleScriptControl {
    public SpotifyAppleScriptControl() {
        this(new ProcessCommandRunner());
    }

    public SpotifyAppleScriptControl(CommandRunner runner) {
        super(runner, "Spotify", true);
    }
}
