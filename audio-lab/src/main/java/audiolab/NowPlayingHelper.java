package audiolab;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the now-playing helper binary lives, and the arguments used to start it.
 * {@code AUDIOLAB_NOWPLAYING_EVENTS} is an explicit path.
 * Otherwise the release build is checked under {@code helpers/nowplaying-events}
 * and {@code audio-lab/helpers/nowplaying-events}, relative to the working directory.
 * The helper only hears Spotify and Music. It does not call MediaRemote.
 */
public final class NowPlayingHelper {
    public static final String ENV_PATH = "AUDIOLAB_NOWPLAYING_EVENTS";
    static final String BINARY_NAME = "NowPlayingEvents";

    private NowPlayingHelper() {
    }

    /**
     * The command to start, or an empty list when no binary was found.
     */
    public static List<String> command(Map<String, String> env, Path userDir) {
        Path binary = locate(env, userDir);
        if (binary == null) {
            return List.of();
        }
        return List.of(binary.toString());
    }

    public static Path locate(Map<String, String> env, Path userDir) {
        if (env == null) {
            throw new IllegalArgumentException("env");
        }
        List<Path> candidates = new ArrayList<>();
        String override = env.get(ENV_PATH);
        if (override != null && !override.isBlank()) {
            candidates.add(Path.of(override));
        }
        if (userDir != null) {
            candidates.add(userDir.resolve("helpers/nowplaying-events/.build/release/" + BINARY_NAME));
            candidates.add(userDir.resolve("audio-lab/helpers/nowplaying-events/.build/release/" + BINARY_NAME));
        }
        return firstExisting(candidates);
    }

    static Path firstExisting(List<Path> candidates) {
        if (candidates == null) {
            throw new IllegalArgumentException("candidates");
        }
        for (int i = 0; i < candidates.size(); i++) {
            Path path = candidates.get(i);
            if (path != null && Files.isRegularFile(path)) {
                return path;
            }
        }
        return null;
    }
}
