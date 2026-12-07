package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DeclipperTest {
    @Test
    public void bypassKeepsTheBlock() {
        Declipper declipper = new Declipper(new AudioFormat(48_000, 1));
        assertTrue(declipper.bypassed());
        float[] block = new float[] {1f, 1f, 1f, -0.2f, 0.4f};
        declipper.process(block, 4);
        assertEquals(1f, block[0], 0f);
        assertEquals(1f, block[1], 0f);
        assertEquals(1f, block[2], 0f);
        assertEquals(-0.2f, block[3], 0f);
        assertEquals(0.4f, block[4], 0f);
    }

    @Test
    public void clippedSineIsCloserToTheOriginal() {
        AudioFormat format = new AudioFormat(48_000, 1);
        int frames = format.sampleRate() / 5;
        float[] original = new float[frames];
        float[] clipped = new float[frames];
        for (int i = 0; i < frames; i++) {
            float sample = (float) (1.05 * Math.sin((2.0 * Math.PI * 1_000.0 * i) / format.sampleRate()));
            original[i] = sample;
            if (sample > 1f) {
                sample = 1f;
            }
            if (sample < -1f) {
                sample = -1f;
            }
            clipped[i] = sample;
        }
        Declipper declipper = new Declipper(format);
        declipper.setBypassed(false);
        float[] repaired = clipped.clone();
        declipper.process(repaired, frames);
        float preGain = (float) Math.pow(10.0, Declipper.PRE_GAIN_DB / 20.0);
        int start = Declipper.LOOKAHEAD + 2;
        double clippedError = 0.0;
        double repairedError = 0.0;
        int count = 0;
        for (int i = start; i < frames; i++) {
            int source = i - Declipper.LOOKAHEAD;
            double want = original[source] * preGain;
            double clippedDelta = (clipped[source] * preGain) - want;
            double repairedDelta = repaired[i] - want;
            clippedError += clippedDelta * clippedDelta;
            repairedError += repairedDelta * repairedDelta;
            count++;
        }
        assertTrue(count > 1000);
        assertTrue(repairedError < clippedError, "reconstruction was not closer than the flat top");
        assertEquals(0f, repaired[0], 0f);
        assertTrue(Math.abs(repaired[frames / 2]) < 1f);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new Declipper(null);
        });
        Declipper declipper = new Declipper(AudioFormat.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> {
            declipper.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            declipper.process(new float[2], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            declipper.process(new float[2], 2);
        });
    }
}
