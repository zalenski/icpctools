package audiolab;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Where the WebRTC helper binary lives, and the arguments used to start it.
 * {@code AUDIOLAB_WEBRTC} is an explicit path.
 * Otherwise the built binary is checked under {@code helpers/webrtc}
 * and {@code audio-lab/helpers/webrtc}, relative to the working directory.
 * The helper reads 48 kHz s16le on stdin and exits when that pipe closes.
 */
public final class WebRtcHelper {
    public static final String ENV_PATH = "AUDIOLAB_WEBRTC";
    /** Opus and the helper both require this rate. */
    public static final int OPUS_RATE = 48_000;
    /** Page and signaling. The phone opens the LAN address the helper prints. */
    public static final String DEFAULT_ADDR = "0.0.0.0:8787";
    static final String BINARY_NAME = "audiolab-webrtc";

    private WebRtcHelper() {
    }

    /**
     * The command to start, or an empty list when no binary was found.
     */
    public static List<String> command(Map<String, String> env, Path userDir, AudioFormat format, String addr) {
        Path binary = locate(env, userDir);
        if (binary == null) {
            return List.of();
        }
        return arguments(binary, format, addr);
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
            candidates.add(userDir.resolve("helpers/webrtc/" + BINARY_NAME));
            candidates.add(userDir.resolve("audio-lab/helpers/webrtc/" + BINARY_NAME));
        }
        return NowPlayingHelper.firstExisting(candidates);
    }

    /**
     * {@code audiolab-webrtc --addr HOST:PORT --rate 48000 --channels N}.
     * The rate is fixed because the helper's Opus encoder is 48 kHz.
     */
    public static List<String> arguments(Path binary, AudioFormat format, String addr) {
        if (binary == null) {
            throw new IllegalArgumentException("binary");
        }
        checkFormat(format);
        String checked = checkAddr(addr);
        return List.of(
                binary.toString(),
                "--addr", checked,
                "--rate", Integer.toString(format.sampleRate()),
                "--channels", Integer.toString(format.channels()));
    }

    /**
     * Rejects anything the helper cannot encode. Call this before opening a device
     * so a bad flag fails without touching playback.
     */
    public static void checkFormat(AudioFormat format) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (format.sampleRate() != OPUS_RATE) {
            throw new IllegalArgumentException("webrtc needs 48000 Hz");
        }
        if (format.channels() != 1 && format.channels() != 2) {
            throw new IllegalArgumentException("webrtc needs 1 or 2 channels");
        }
    }

    /**
     * {@code host:port}, or {@code :port} for every interface. The port is 1–65535.
     */
    public static String checkAddr(String addr) {
        if (addr == null || addr.isEmpty()) {
            throw new IllegalArgumentException("webrtc address");
        }
        for (int i = 0; i < addr.length(); i++) {
            if (Character.isWhitespace(addr.charAt(i))) {
                throw new IllegalArgumentException("webrtc address");
            }
        }
        String portText;
        if (addr.startsWith("[")) {
            int end = addr.indexOf(']');
            if (end < 2 || end + 2 > addr.length() || addr.charAt(end + 1) != ':') {
                throw new IllegalArgumentException("webrtc address");
            }
            portText = addr.substring(end + 2);
        } else {
            int colon = addr.lastIndexOf(':');
            if (colon < 0) {
                throw new IllegalArgumentException("webrtc address");
            }
            portText = addr.substring(colon + 1);
        }
        if (portText.isEmpty()) {
            throw new IllegalArgumentException("webrtc address");
        }
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("webrtc address");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("webrtc address");
        }
        return addr;
    }

    /** True when a built helper is visible from {@code userDir} or {@code env}. */
    public static boolean available(Map<String, String> env, Path userDir) {
        Path binary = locate(env, userDir);
        if (binary == null) {
            return false;
        }
        return Files.isExecutable(binary);
    }
}
