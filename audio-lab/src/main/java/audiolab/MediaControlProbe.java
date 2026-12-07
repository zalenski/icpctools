package audiolab;

import java.util.List;
import java.util.Map;

/**
 * {@code media-control} from
 * <a href="https://github.com/ungive/media-control">ungive/media-control</a>.
 * {@code test} exits 0 when the adapter can read Now Playing.
 * {@code stream} then prints one JSON object per line.
 * {@code AUDIOLAB_MEDIA_CONTROL} overrides the binary name.
 */
final class MediaControlProbe {
    static final String COMMAND = "media-control";
    static final String ENV_PATH = "AUDIOLAB_MEDIA_CONTROL";

    private MediaControlProbe() {
    }

    static List<String> testCommand(Map<String, String> env) {
        return List.of(binary(env), "test");
    }

    /**
     * Live updates. {@code --no-artwork} leaves out the base64 cover.
     * {@code --micros} reports {@code timestampEpochMicros} in unix microseconds.
     * A {@code diff:true} line carries only the keys that changed.
     */
    static List<String> streamCommand(Map<String, String> env) {
        return List.of(binary(env), "stream", "--no-artwork", "--micros");
    }

    /**
     * True when {@code media-control test} exits 0.
     * A missing binary or a non-zero exit is false.
     */
    static boolean functional(CommandRunner runner, Map<String, String> env) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        if (env == null) {
            throw new IllegalArgumentException("env");
        }
        try {
            CommandResult result = runner.run(testCommand(env));
            if (result == null) {
                return false;
            }
            return result.exitCode() == 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static String binary(Map<String, String> env) {
        if (env == null) {
            return COMMAND;
        }
        String override = env.get(ENV_PATH);
        if (override == null || override.isBlank()) {
            return COMMAND;
        }
        return override.trim();
    }
}
