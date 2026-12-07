package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.sound.sampled.Mixer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class MixerSelectorTest {
    @Test
    public void emptyNameSelectsTheDefault() {
        Mixer.Info[] mixers = new Mixer.Info[] {mixer("Speakers")};
        assertNull(MixerSelector.find(mixers, null, MixerSelector.Direction.PLAYBACK, ANY));
        assertNull(MixerSelector.find(mixers, "", MixerSelector.Direction.PLAYBACK, ANY));
        assertNull(MixerSelector.find(new Mixer.Info[0], null, MixerSelector.Direction.CAPTURE, ANY));
    }

    @Test
    public void exactNameWinsOverASubstring() {
        Mixer.Info speakers = mixer("Speakers");
        Mixer.Info usb = mixer("USB Speakers");
        Mixer.Info chosen = MixerSelector.find(new Mixer.Info[] {usb, speakers}, "speakers", MixerSelector.Direction.PLAYBACK, ANY);
        assertSame(speakers, chosen);
    }

    @Test
    public void uniqueSubstringMatches() {
        Mixer.Info mac = mixer("MacBook Pro Speakers");
        Mixer.Info chosen = MixerSelector.find(new Mixer.Info[] {mixer("Display"), mac}, "Pro", MixerSelector.Direction.PLAYBACK, ANY);
        assertSame(mac, chosen);
        assertEquals("MacBook Pro Speakers", chosen.getName());
    }

    @Test
    public void missingAndAmbiguousNamesFail() {
        Mixer.Info[] mixers = new Mixer.Info[] {mixer("USB Speakers"), mixer("HDMI Speakers")};
        assertThrows(IllegalArgumentException.class, () -> {
            MixerSelector.find(mixers, "Speakers", MixerSelector.Direction.PLAYBACK, ANY);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MixerSelector.find(mixers, "audio-lab-missing-mixer", MixerSelector.Direction.PLAYBACK, ANY);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MixerSelector.find(mixers, "Speakers", null, ANY);
        });
    }

    @Test
    public void airPodsPlaybackAndCaptureShareAName() {
        Mixer.Info playback = mixer("Mattias – AirPods");
        Mixer.Info capture = mixer("Mattias – AirPods");
        Mixer.Info[] listedMicFirst = new Mixer.Info[] {capture, playback};
        MixerSelector.LineSupport support = (info, direction) -> {
            if (direction == MixerSelector.Direction.PLAYBACK) {
                return info == playback;
            }
            return info == capture;
        };
        assertSame(playback, MixerSelector.find(listedMicFirst, "Mattias – AirPods", MixerSelector.Direction.PLAYBACK, support));
        assertSame(capture, MixerSelector.find(listedMicFirst, "Mattias – AirPods", MixerSelector.Direction.CAPTURE, support));
        Mixer.Info again = mixer("Mattias – AirPods");
        Mixer.Info chosen = MixerSelector.find(
                new Mixer.Info[] {playback, again},
                "Mattias – AirPods",
                MixerSelector.Direction.PLAYBACK,
                (info, direction) -> {
                    return true;
                });
        assertSame(playback, chosen);
    }

    private static final MixerSelector.LineSupport ANY = (info, direction) -> {
        return true;
    };

    private static Mixer.Info mixer(String name) {
        return new Mixer.Info(name, "test", "test", "1") {
        };
    }
}
