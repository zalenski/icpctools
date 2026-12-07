package audiolab;

import java.util.List;

/**
 * macOS system output volume, via {@code osascript}.
 * The level is {@code output volume of (get volume settings)} on a 0–100 scale.
 * {@code output muted} and AppleScript's {@code missing value} are both level 0.
 * {@link #POLL_MILLIS} is the UI poll period. The audio thread never calls this.
 */
public final class SystemOutputVolume {
    /** About one second. The gain smoother covers the step between polls. */
    public static final long POLL_MILLIS = 1_000L;

    static final String VOLUME_SCRIPT = "output volume of (get volume settings)";
    static final String MUTE_SCRIPT = "output muted of (get volume settings)";

    private final CommandRunner runner;

    public SystemOutputVolume() {
        this(new ProcessCommandRunner());
    }

    public SystemOutputVolume(CommandRunner runner) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        this.runner = runner;
    }

    /**
     * Current output level as a fraction from 0 to 1.
     * Muted, or a missing volume, is 0.
     */
    public double read() {
        String volumeText = invoke(List.of("osascript", "-e", VOLUME_SCRIPT)).stdout();
        String muteText = invoke(List.of("osascript", "-e", MUTE_SCRIPT)).stdout();
        return fraction(volumeText, muteText);
    }

    static double fraction(String volumeText, String muteText) {
        if (muted(muteText)) {
            return 0.0;
        }
        if (volumeText == null) {
            throw new IllegalArgumentException("volume");
        }
        String volume = volumeText.trim();
        if (volume.isEmpty() || volume.equalsIgnoreCase("missing value")) {
            return 0.0;
        }
        int percent;
        try {
            percent = Integer.parseInt(volume);
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("output volume: " + volume);
        }
        if (percent < 0) {
            percent = 0;
        }
        if (percent > 100) {
            percent = 100;
        }
        return percent / 100.0;
    }

    static boolean muted(String muteText) {
        if (muteText == null) {
            return false;
        }
        return muteText.trim().equalsIgnoreCase("true");
    }

    /** Window label for a 0..1 level. */
    public static String text(double volume) {
        if (!Double.isFinite(volume)) {
            throw new IllegalArgumentException("volume");
        }
        int percent = (int) Math.round(volume * 100.0);
        if (percent < 0) {
            percent = 0;
        }
        if (percent > 100) {
            percent = 100;
        }
        return "Volume: " + percent + "%";
    }

    private CommandResult invoke(List<String> command) {
        CommandResult result;
        try {
            result = runner.run(command);
        } catch (MissingCommandException ex) {
            throw new IllegalStateException("osascript is not available", ex);
        }
        if (result == null || result.exitCode() != 0) {
            throw new IllegalStateException("output volume failed: " + detail(result));
        }
        return result;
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
