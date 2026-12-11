package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class LpPlayerUiTest {
    @Test
    public void defaultsMatchTheMacLoopback() {
        LpPlayerUi.Options options = LpPlayerUi.parse(new String[0]);
        assertEquals(PlaybackDevices.BLACKHOLE_2CH, options.blackHole);
        assertEquals(NeedleDropSequence.DEFAULT_WAIT_SECONDS, options.waitSeconds, 0.0);
        assertEquals(AudioFormat.DEFAULT_SAMPLE_RATE, options.sampleRate);
        assertFalse(options.realtime);
        assertFalse(options.webRtc);
        assertEquals(WebRtcHelper.DEFAULT_ADDR, options.webRtcAddr);
    }

    @Test
    public void flagsOverrideTheDefaults() {
        LpPlayerUi.Options options = LpPlayerUi.parse(new String[] {
                "--blackhole=BlackHole 2ch",
                "--wait", "2.5",
                "--rate=44100"
        });
        assertEquals("BlackHole 2ch", options.blackHole);
        assertEquals(2.5, options.waitSeconds, 0.0);
        assertEquals(44_100, options.sampleRate);
        assertFalse(options.realtime);
        LpPlayerUi.Options realtime = LpPlayerUi.parse(new String[] {"--realtime"});
        assertTrue(realtime.realtime);
    }

    @Test
    public void badArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> {
            LpPlayerUi.parse(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            LpPlayerUi.parse(new String[] {"--wait", "40"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            LpPlayerUi.parse(new String[] {"--nope"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            LpPlayerUi.parse(new String[] {"--help"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            LpPlayerUi.parse(new String[] {"--webrtc", "--rate", "44100"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            LpPlayerUi.parse(new String[] {"--webrtc-addr", "127.0.0.1:9"});
        });
        LpPlayerUi.Options phone = LpPlayerUi.parse(new String[] {"--webrtc", "--webrtc-addr=127.0.0.1:9000"});
        assertTrue(phone.webRtc);
        assertEquals("127.0.0.1:9000", phone.webRtcAddr);
    }
}
