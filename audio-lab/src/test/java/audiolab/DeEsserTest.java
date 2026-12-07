package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DeEsserTest {
    @Test
    public void startsBypassedAndACheckedBoxWouldEnableIt() {
        DeEsser deesser = new DeEsser(new AudioFormat(48_000, 1));
        assertTrue(deesser.bypassed());
        float[] block = new float[] {0.2f, -0.4f, 0.9f};
        float[] original = block.clone();
        deesser.process(block, 2);
        assertEquals(original[0], block[0], 0f);
        assertEquals(original[1], block[1], 0f);
        assertEquals(0.9f, block[2], 0f);
    }

    @Test
    public void sibilanceIsReducedAndALowToneIsNot() {
        AudioFormat format = new AudioFormat(48_000, 1);
        int frames = format.sampleRate() / 5;
        float[] tone = sine(format, frames, 1_000.0, 0.4f);
        float[] toneCopy = tone.clone();
        DeEsser low = enabled();
        low.process(tone, frames);
        assertEquals(0.0, rms(tone, toneCopy), 1.0e-4);

        float[] hiss = sine(format, frames, 7_000.0, 0.4f);
        float before = rms(hiss, null);
        DeEsser high = enabled();
        high.process(hiss, frames);
        float after = rms(hiss, null);
        assertTrue(after < before * 0.75f, "sibilant band was not reduced");
        assertTrue(after > before * 0.35f, "sibilant band was removed");
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new DeEsser(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new DeEsser(new AudioFormat(8_000, 1));
        });
        DeEsser deesser = new DeEsser(new AudioFormat(48_000, 1));
        assertThrows(IllegalArgumentException.class, () -> {
            deesser.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            deesser.process(new float[1], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            deesser.process(new float[1], 2);
        });
    }

    private static DeEsser enabled() {
        DeEsser deesser = new DeEsser(new AudioFormat(48_000, 1));
        deesser.setBypassed(false);
        return deesser;
    }

    private static float[] sine(AudioFormat format, int frames, double hz, float amplitude) {
        float[] buffer = new float[frames];
        for (int i = 0; i < frames; i++) {
            buffer[i] = (float) (amplitude * Math.sin((2.0 * Math.PI * hz * i) / format.sampleRate()));
        }
        return buffer;
    }

    /**
     * Root-mean-square of {@code block}, or of the difference when {@code other} is not null.
     * The first 20 ms are skipped so the band filters can settle.
     */
    private static float rms(float[] block, float[] other) {
        int skip = 48_000 / 50;
        double sum = 0.0;
        int count = 0;
        for (int i = skip; i < block.length; i++) {
            float sample = block[i];
            if (other != null) {
                sample = block[i] - other[i];
            }
            sum += (double) sample * (double) sample;
            count++;
        }
        return (float) Math.sqrt(sum / count);
    }
}
