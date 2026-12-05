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
        assertNull(MixerSelector.find(mixers, null));
        assertNull(MixerSelector.find(mixers, ""));
        assertNull(MixerSelector.find(new Mixer.Info[0], null));
    }

    @Test
    public void exactNameWinsOverASubstring() {
        Mixer.Info speakers = mixer("Speakers");
        Mixer.Info usb = mixer("USB Speakers");
        Mixer.Info chosen = MixerSelector.find(new Mixer.Info[] {usb, speakers}, "speakers");
        assertSame(speakers, chosen);
    }

    @Test
    public void uniqueSubstringMatches() {
        Mixer.Info mac = mixer("MacBook Pro Speakers");
        Mixer.Info chosen = MixerSelector.find(new Mixer.Info[] {mixer("Display"), mac}, "Pro");
        assertSame(mac, chosen);
        assertEquals("MacBook Pro Speakers", chosen.getName());
    }

    @Test
    public void missingAndAmbiguousNamesFail() {
        Mixer.Info[] mixers = new Mixer.Info[] {mixer("USB Speakers"), mixer("HDMI Speakers")};
        assertThrows(IllegalArgumentException.class, () -> {
            MixerSelector.find(mixers, "Speakers");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MixerSelector.find(mixers, "audio-lab-missing-mixer");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MixerSelector.find(new Mixer.Info[] {mixer("Mic"), mixer("Mic")}, "mic");
        });
    }

    private static Mixer.Info mixer(String name) {
        return new Mixer.Info(name, "test", "test", "1") {
        };
    }
}
