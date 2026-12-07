package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
    }
}
