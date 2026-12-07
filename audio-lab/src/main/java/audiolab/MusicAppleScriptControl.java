package audiolab;

/**
 * Music play, pause, and the current track, via {@code osascript}.
 * Position and duration are both in seconds.
 */
public final class MusicAppleScriptControl extends AppleScriptControl {
    public MusicAppleScriptControl() {
        this(new ProcessCommandRunner());
    }

    public MusicAppleScriptControl(CommandRunner runner) {
        super(runner, "Music", false);
    }
}
