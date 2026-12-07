package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class TransientShaperTest {
    @Test
    public void startsBypassed() {
        TransientShaper shaper = new TransientShaper(new AudioFormat(48_000, 1));
        assertTrue(shaper.bypassed());
        float[] block = new float[] {0.2f, -0.5f, 0.7f};
        shaper.process(block, 2);
        assertEquals(0.2f, block[0], 0f);
        assertEquals(-0.5f, block[1], 0f);
        assertEquals(0.7f, block[2], 0f);
    }

    @Test
    public void aHitIsLouderAndASteadyToneIsNot() {
        AudioFormat format = new AudioFormat(48_000, 1);
        int hitFrames = format.sampleRate() / 20;
        float[] hit = new float[hitFrames];
        float inputPeak = 0f;
        for (int i = 0; i < hitFrames; i++) {
            double time = (double) i / format.sampleRate();
            hit[i] = (float) (0.4 * Math.exp(-time / 0.015));
            if (hit[i] > inputPeak) {
                inputPeak = hit[i];
            }
        }
        float[] punched = hit.clone();
        TransientShaper shaper = enabled(format);
        shaper.process(punched, hitFrames);
        float outputPeak = 0f;
        for (int i = 0; i < hitFrames; i++) {
            float abs = punched[i];
            if (abs < 0f) {
                abs = -abs;
            }
            if (abs > outputPeak) {
                outputPeak = abs;
            }
        }
        assertTrue(outputPeak > inputPeak * 1.2f, "attack was not boosted");
        assertTrue(outputPeak < inputPeak * 1.7f, "boost exceeded the cap");

        int toneFrames = format.sampleRate() / 2;
        float[] tone = new float[toneFrames];
        for (int i = 0; i < toneFrames; i++) {
            tone[i] = (float) (0.25 * Math.sin((2.0 * Math.PI * 1_000.0 * i) / format.sampleRate()));
        }
        float[] dry = tone.clone();
        TransientShaper steady = enabled(format);
        steady.process(tone, toneFrames);
        int tail = format.sampleRate() / 10;
        double dryPower = 0.0;
        double wetPower = 0.0;
        for (int i = toneFrames - tail; i < toneFrames; i++) {
            dryPower += (double) dry[i] * (double) dry[i];
            wetPower += (double) tone[i] * (double) tone[i];
        }
        double ratio = Math.sqrt(wetPower / dryPower);
        assertEquals(1.0, ratio, 0.03);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new TransientShaper(null);
        });
        TransientShaper shaper = new TransientShaper(AudioFormat.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> {
            shaper.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            shaper.process(new float[2], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            shaper.process(new float[2], 2);
        });
    }

    private static TransientShaper enabled(AudioFormat format) {
        TransientShaper shaper = new TransientShaper(format);
        shaper.setBypassed(false);
        return shaper;
    }
}
