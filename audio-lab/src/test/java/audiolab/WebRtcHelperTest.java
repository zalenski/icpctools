package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class WebRtcHelperTest {
    @Test
    public void locatesTheBinaryAndBuildsTheCommand() throws Exception {
        Path file = Files.createTempFile("audiolab-webrtc", ".bin");
        Path dir = Files.createTempDirectory("webrtc-missing");
        try {
            assertEquals(file, NowPlayingHelper.firstExisting(List.of(dir, Path.of("missing-binary"), file)));
            Map<String, String> env = Map.of(WebRtcHelper.ENV_PATH, file.toString());
            assertEquals(file, WebRtcHelper.locate(env, Path.of("/none")));
            assertNull(WebRtcHelper.locate(Map.of(), Path.of("/none")));
            List<String> command = WebRtcHelper.command(env, Path.of("/none"), AudioFormat.DEFAULT, "127.0.0.1:9");
            assertEquals(List.of(
                    file.toString(),
                    "--addr", "127.0.0.1:9",
                    "--rate", "48000",
                    "--channels", "2"), command);
            assertEquals(List.of(), WebRtcHelper.command(Map.of(), Path.of("/none"), AudioFormat.DEFAULT, WebRtcHelper.DEFAULT_ADDR));
            assertFalse(WebRtcHelper.available(Map.of(), Path.of("/none")));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    @Test
    public void formatAndAddressAreChecked() {
        assertEquals("0.0.0.0:8787", WebRtcHelper.checkAddr(WebRtcHelper.DEFAULT_ADDR));
        assertEquals(":8787", WebRtcHelper.checkAddr(":8787"));
        assertEquals("[::1]:8787", WebRtcHelper.checkAddr("[::1]:8787"));
        WebRtcHelper.checkFormat(AudioFormat.DEFAULT);
        WebRtcHelper.checkFormat(new AudioFormat(48_000, 1));
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkFormat(new AudioFormat(44_100, 2));
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkFormat(new AudioFormat(48_000, 6));
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkFormat(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkAddr("8787");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkAddr("127.0.0.1:0");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkAddr("127.0.0.1:");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.checkAddr("127.0.0.1:8787 ");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.arguments(null, AudioFormat.DEFAULT, WebRtcHelper.DEFAULT_ADDR);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.locate(null, Path.of("."));
        });
        Path binary = Path.of("audiolab-webrtc");
        assertThrows(IllegalArgumentException.class, () -> {
            WebRtcHelper.arguments(binary, new AudioFormat(44_100, 2), WebRtcHelper.DEFAULT_ADDR);
        });
        assertTrue(WebRtcHelper.arguments(binary, new AudioFormat(48_000, 1), ":9").contains("--channels"));
    }
}
