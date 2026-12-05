package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VinylMonoBassTest {
    private static final int SAMPLE_RATE = 48_000;
    private static final float AMPLITUDE = 0.5f;
    private static final double CROSSOVER_HZ = 150.0;

    @Test
    public void bypassIsBitExactAndDoesNotPrimeTheFilter() {
        VinylMonoBass effect = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, -25.0, 0.0);
        effect.setBypassed(true);
        float[] block = new float[] {0.25f, -0.5f, Float.MIN_VALUE, 0.8f, 42.0f, -7.0f};
        float[] original = block.clone();
        effect.process(block, 2);
        for (int i = 0; i < block.length; i++) {
            assertEquals(original[i], block[i], 0.0f);
        }

        effect.setBypassed(false);
        float[] silence = new float[AudioFormat.DEFAULT.sampleCount(256)];
        effect.process(silence, 256);
        for (int i = 0; i < silence.length; i++) {
            assertEquals(0.0f, silence[i], 0.0f);
        }
    }

    @Test
    public void lowToneInOneChannelAppearsEquallyInBoth() {
        VinylMonoBass effect = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, -25.0, 0.0);
        double[] level = amplitudes(effect, 40.0, 0);
        assertEquals(level[0], level[1], 0.01);
        assertEquals(AMPLITUDE * 0.5, level[0], 0.03);
        assertEquals(AMPLITUDE * 0.5, level[1], 0.03);
    }

    @Test
    public void highToneKeepsCrosstalkAtTheConfiguredLevel() {
        double crosstalkDb = -25.0;
        double expected = Math.pow(10.0, crosstalkDb / 20.0);
        VinylMonoBass leftOnly = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, crosstalkDb, 0.0);
        double[] left = amplitudes(leftOnly, 4_000.0, 0);
        assertTrue(left[0] > AMPLITUDE * 0.8);
        assertEquals(expected, left[1] / left[0], 0.005);

        VinylMonoBass rightOnly = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, crosstalkDb, 0.0);
        double[] right = amplitudes(rightOnly, 4_000.0, 1);
        assertTrue(right[1] > AMPLITUDE * 0.8);
        assertEquals(expected, right[0] / right[1], 0.005);
    }

    @Test
    public void monoInputKeepsItsLevel() {
        VinylMonoBass low = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, -25.0, 0.0);
        double[] lowLevel = amplitudes(low, 40.0, 2);
        assertEquals(AMPLITUDE, lowLevel[0], 0.02);
        assertEquals(AMPLITUDE, lowLevel[1], 0.02);

        VinylMonoBass high = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, -25.0, 0.0);
        double[] highLevel = amplitudes(high, 2_000.0, 2);
        assertEquals(AMPLITUDE, highLevel[0], 0.02);
        assertEquals(AMPLITUDE, highLevel[1], 0.02);

        VinylMonoBass corner = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, -25.0, 0.0);
        double[] cornerLevel = amplitudes(corner, CROSSOVER_HZ, 2);
        assertEquals(AMPLITUDE, cornerLevel[0], 0.02);
        assertEquals(AMPLITUDE, cornerLevel[1], 0.02);
    }

    @Test
    public void liveCrosstalkChangeReachesTheNewMix() {
        VinylMonoBass effect = new VinylMonoBass(AudioFormat.DEFAULT, CROSSOVER_HZ, -25.0);
        effect.setCrosstalkDb(-6.0);
        assertEquals(-6.0, effect.crosstalkDb(), 0.0);
        double expected = Math.pow(10.0, -6.0 / 20.0);
        double[] level = amplitudes(effect, 4_000.0, 0);
        assertEquals(expected, level[1] / level[0], 0.01);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylMonoBass(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylMonoBass(new AudioFormat(SAMPLE_RATE, 1));
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylMonoBass(AudioFormat.DEFAULT, 0.0, -25.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylMonoBass(AudioFormat.DEFAULT, 24_000.0, -25.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylMonoBass(AudioFormat.DEFAULT, 150.0, 1.0);
        });
        VinylMonoBass effect = new VinylMonoBass(AudioFormat.DEFAULT);
        assertEquals(VinylMonoBass.DEFAULT_CROSSOVER_HZ, effect.crossoverHz(), 0.0);
        assertEquals(VinylMonoBass.DEFAULT_CROSSTALK_DB, effect.crosstalkDb(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> {
            effect.setCrosstalkDb(Double.NaN);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            effect.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            effect.process(new float[4], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            effect.process(new float[2], 2);
        });
        float[] untouched = new float[] {1.0f, 2.0f};
        effect.process(untouched, 0);
        assertEquals(1.0f, untouched[0], 0.0f);
        assertEquals(2.0f, untouched[1], 0.0f);
    }

    /**
     * @param activeChannel 0 = left only, 1 = right only, 2 = both channels (a centered mono tone)
     * @return steady-state amplitude of the left channel, then the right
     */
    private static double[] amplitudes(VinylMonoBass effect, double hz, int activeChannel) {
        int settle = SAMPLE_RATE / 2;
        int total = SAMPLE_RATE;
        int blockFrames = 256;
        float[] block = new float[2 * blockFrames];
        double omega = Math.PI * 2.0 * hz / SAMPLE_RATE;
        double[] inSin = new double[2];
        double[] inCos = new double[2];
        double[] outSin = new double[2];
        double[] outCos = new double[2];
        int seen = 0;
        int frameIndex = 0;
        while (frameIndex < total) {
            int frames = blockFrames;
            if (frames > total - frameIndex) {
                frames = total - frameIndex;
            }
            for (int i = 0; i < frames; i++) {
                float sample = (float) (AMPLITUDE * Math.sin(omega * (frameIndex + i)));
                block[i * 2] = 0.0f;
                block[(i * 2) + 1] = 0.0f;
                if (activeChannel == 0 || activeChannel == 2) {
                    block[i * 2] = sample;
                }
                if (activeChannel == 1 || activeChannel == 2) {
                    block[(i * 2) + 1] = sample;
                }
            }
            effect.process(block, frames);
            for (int i = 0; i < frames; i++) {
                if (frameIndex + i >= settle) {
                    double angle = omega * (frameIndex + i);
                    double sine = Math.sin(angle);
                    double cosine = Math.cos(angle);
                    for (int channel = 0; channel < 2; channel++) {
                        float input = 0.0f;
                        if (activeChannel == channel || activeChannel == 2) {
                            input = (float) (AMPLITUDE * Math.sin(angle));
                        }
                        float output = block[(i * 2) + channel];
                        inSin[channel] += input * sine;
                        inCos[channel] += input * cosine;
                        outSin[channel] += output * sine;
                        outCos[channel] += output * cosine;
                        assertTrue(Float.isFinite(output));
                    }
                    seen++;
                }
            }
            frameIndex += frames;
        }
        double[] level = new double[2];
        for (int channel = 0; channel < 2; channel++) {
            level[channel] = 2.0 * Math.sqrt((outSin[channel] * outSin[channel]) + (outCos[channel] * outCos[channel])) / seen;
            if (activeChannel == channel || activeChannel == 2) {
                double inMagnitude = 2.0 * Math.sqrt((inSin[channel] * inSin[channel]) + (inCos[channel] * inCos[channel])) / seen;
                assertEquals(AMPLITUDE, inMagnitude, AMPLITUDE * 0.01);
            }
        }
        return level;
    }
}
