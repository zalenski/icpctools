package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class AudioFormatTest {
    @Test
    public void defaultFormatIs48kStereo() {
        assertEquals(48_000, AudioFormat.DEFAULT.sampleRate());
        assertEquals(2, AudioFormat.DEFAULT.channels());
        assertEquals(256, AudioFormat.DEFAULT.sampleCount(128));
    }

    @Test
    public void rejectsNonPositiveLayout() {
        assertThrows(IllegalArgumentException.class, () -> {
            new AudioFormat(0, 2);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new AudioFormat(48_000, 0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new AudioFormat(-1, 2);
        });
    }

    @Test
    public void framesInRequiresWholeFrames() {
        AudioFormat format = AudioFormat.DEFAULT;
        assertEquals(4, format.framesIn(new float[8]));
        assertThrows(IllegalArgumentException.class, () -> {
            format.framesIn(new float[3]);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            format.framesIn(new float[0]);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            format.framesIn(null);
        });
    }
}
