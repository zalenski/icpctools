package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import javax.sound.sampled.Mixer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class PlaybackDevicesTest {
    @Test
    public void playbackNamesDropBlackHoleAndCaptureOnly() {
        Mixer.Info speakers = mixer("MacBook Pro Speakers");
        Mixer.Info blackHole = mixer("BlackHole 2ch");
        Mixer.Info mic = mixer("MacBook Pro Microphone");
        Mixer.Info usb = mixer("USB Audio");
        List<String> names = PlaybackDevices.playbackNames(
                new Mixer.Info[] {null, speakers, blackHole, mic, usb, mixer("")},
                info -> {
                    if (info == mic) {
                        return 0;
                    }
                    return 2;
                });
        Mixer.Info airPodsOut = mixer("Mattias – AirPods");
        Mixer.Info airPodsMic = mixer("Mattias – AirPods");
        Mixer.Info airPodsOutAgain = mixer("Mattias – AirPods");
        List<String> airPods = PlaybackDevices.playbackNames(
                new Mixer.Info[] {airPodsMic, airPodsOut, airPodsOutAgain},
                info -> {
                    if (info == airPodsMic) {
                        return 0;
                    }
                    return 1;
                });
        assertEquals(List.of("Mattias – AirPods"), airPods);
        assertEquals(List.of("MacBook Pro Speakers", "USB Audio"), names);
    }

    @Test
    public void chooseMatchesTheSystemOutput() {
        List<String> playback = List.of("USB Audio", "MacBook Pro Speakers");
        assertEquals("MacBook Pro Speakers", PlaybackDevices.choose("MacBook Pro Speakers", playback));
        assertEquals("MacBook Pro Speakers", PlaybackDevices.choose("  macbook pro speakers  ", playback));
        assertEquals("USB Audio", PlaybackDevices.choose("USB", List.of("USB Audio")));
        assertEquals("Mattias – AirPods", PlaybackDevices.choose("Mattias – AirPods", List.of("Mattias – AirPods", "Mattias – AirPods")));
    }

    @Test
    public void blackHoleAndAmbiguousOutputsAreRejected() {
        IllegalStateException blackHole = assertThrows(IllegalStateException.class, () -> {
            PlaybackDevices.requireSpeakers("BlackHole 2ch");
        });
        assertTrue(blackHole.getMessage().contains("BlackHole"));
        assertThrows(IllegalStateException.class, () -> {
            PlaybackDevices.requireSpeakers("  ");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            PlaybackDevices.choose("Speakers", List.of("USB Speakers", "HDMI Speakers"));
        });
        assertThrows(IllegalArgumentException.class, () -> {
            PlaybackDevices.choose("Headphones", List.of("MacBook Pro Speakers"));
        });
        assertThrows(IllegalStateException.class, () -> {
            PlaybackDevices.choose("BlackHole 2ch", List.of("MacBook Pro Speakers"));
        });
    }

    private static Mixer.Info mixer(String name) {
        return new Mixer.Info(name, "test", "test", "1") {
        };
    }
}
