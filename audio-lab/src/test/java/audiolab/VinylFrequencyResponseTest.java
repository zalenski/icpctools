package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VinylFrequencyResponseTest {
    private static final int SAMPLE_RATE = 48_000;
    private static final float AMPLITUDE = 0.5f;

    @Test
    public void bypassIsBitExactAndDoesNotPrimeTheFilter() {
        AudioFormat format = AudioFormat.DEFAULT;
        VinylFrequencyResponse eq = new VinylFrequencyResponse(format, 80.0, 8_000.0);
        eq.setBypassed(true);
        float[] block = new float[] {
                0.25f, -0.5f, Float.MIN_VALUE, 0.8f, 42.0f, -7.0f
        };
        float[] original = block.clone();
        eq.process(block, 2);
        for (int i = 0; i < block.length; i++) {
            assertEquals(original[i], block[i], 0.0f);
        }

        eq.setBypassed(false);
        float[] silence = new float[format.sampleCount(256)];
        eq.process(silence, 256);
        for (int i = 0; i < silence.length; i++) {
            assertEquals(0.0f, silence[i], 0.0f);
        }
    }

    @Test
    public void gainMatchesTheButterworthCorners() {
        AudioFormat format = AudioFormat.DEFAULT;
        double low = 80.0;
        double high = 8_000.0;
        assertEquals(1.0, expectedGain(low, high, 1_000.0), 0.01);
        assertEquals(Math.sqrt(0.5), expectedGain(low, high, high), 0.02);
        assertEquals(Math.sqrt(0.5), expectedGain(low, high, low), 0.02);
        double stop = expectedGain(low, 2_000.0, 8_000.0);
        assertTrue(stop > 0.01);
        assertTrue(stop < 0.1);

        VinylFrequencyResponse eq = new VinylFrequencyResponse(format, low, high);
        assertGain(eq, 1_000.0, expectedGain(low, high, 1_000.0));
        assertGain(new VinylFrequencyResponse(format, low, high), high, expectedGain(low, high, high));
        assertGain(new VinylFrequencyResponse(format, low, high), low, expectedGain(low, high, low));
        assertGain(new VinylFrequencyResponse(format, low, 2_000.0), 8_000.0, stop);
    }

    @Test
    public void liveCutoffChangeReachesTheNewResponse() {
        AudioFormat format = AudioFormat.DEFAULT;
        VinylFrequencyResponse eq = new VinylFrequencyResponse(format, 80.0, 8_000.0);
        eq.setHighCutHz(500.0);
        assertEquals(500.0, eq.highCutHz(), 0.0);
        double expected = expectedGain(80.0, 500.0, 4_000.0);
        assertTrue(expected < 0.05);
        assertGain(eq, 4_000.0, expected);
    }

    @Test
    public void channelsAreIndependent() {
        AudioFormat stereo = AudioFormat.DEFAULT;
        AudioFormat mono = new AudioFormat(SAMPLE_RATE, 1);
        double low = 80.0;
        double high = 8_000.0;
        VinylFrequencyResponse leftRight = new VinylFrequencyResponse(stereo, low, high, 0.0);
        VinylFrequencyResponse leftOnly = new VinylFrequencyResponse(mono, low, high, 0.0);
        VinylFrequencyResponse rightOnly = new VinylFrequencyResponse(mono, low, high, 0.0);
        int frames = 4_800;
        float[] block = new float[stereo.sampleCount(frames) + 2];
        float[] left = new float[frames];
        float[] right = new float[frames];
        for (int n = 0; n < frames; n++) {
            left[n] = (float) Math.sin(2.0 * Math.PI * 200.0 * n / SAMPLE_RATE);
            right[n] = (float) (0.5 * Math.sin(2.0 * Math.PI * 4_000.0 * n / SAMPLE_RATE));
            block[n * 2] = left[n];
            block[(n * 2) + 1] = right[n];
        }
        block[frames * 2] = 42.0f;
        block[(frames * 2) + 1] = -7.0f;
        leftRight.process(block, frames);
        leftOnly.process(left, frames);
        rightOnly.process(right, frames);
        for (int n = 0; n < frames; n++) {
            assertEquals(left[n], block[n * 2], 0.0f);
            assertEquals(right[n], block[(n * 2) + 1], 0.0f);
        }
        assertEquals(42.0f, block[frames * 2], 0.0f);
        assertEquals(-7.0f, block[(frames * 2) + 1], 0.0f);
        assertTrue(left[frames - 1] != 0.0f);
        assertTrue(right[frames - 1] != 0.0f);
    }

    @Test
    public void silenceStaysFiniteAndOutOfTheSubnormalRange() {
        AudioFormat format = AudioFormat.DEFAULT;
        VinylFrequencyResponse eq = new VinylFrequencyResponse(format, 80.0, 8_000.0);
        float[] block = new float[format.sampleCount(256)];
        for (int i = 0; i < 200; i++) {
            eq.process(block, 256);
            assertClean(block, 256);
            for (int sample = 0; sample < block.length; sample++) {
                assertEquals(0.0f, block[sample], 0.0f);
            }
        }

        VinylFrequencyResponse tiny = new VinylFrequencyResponse(format, 80.0, 8_000.0);
        float[] denormal = new float[format.sampleCount(256)];
        for (int sample = 0; sample < denormal.length; sample++) {
            denormal[sample] = Float.MIN_VALUE;
        }
        for (int i = 0; i < 8; i++) {
            tiny.process(denormal, 256);
            assertClean(denormal, 256);
        }
        for (int sample = 0; sample < denormal.length; sample++) {
            assertEquals(0.0f, denormal[sample], 0.0f);
        }

        float[] tone = new float[format.sampleCount(256)];
        for (int n = 0; n < 256; n++) {
            float sample = (float) Math.sin(2.0 * Math.PI * 1_000.0 * n / SAMPLE_RATE);
            tone[n * 2] = sample;
            tone[(n * 2) + 1] = sample;
        }
        tiny.process(tone, 256);
        assertClean(tone, 256);
        assertTrue(tone[0] != 0.0f || tone[2] != 0.0f);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylFrequencyResponse(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylFrequencyResponse(AudioFormat.DEFAULT, 0.0, 8_000.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylFrequencyResponse(AudioFormat.DEFAULT, 30.0, 24_000.0);
        });
        VinylFrequencyResponse eq = new VinylFrequencyResponse(AudioFormat.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> {
            eq.setLowCutHz(Double.NaN);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            eq.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            eq.process(new float[4], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            eq.process(new float[2], 2);
        });
        float[] untouched = new float[] {1.0f, 2.0f};
        eq.process(untouched, 0);
        assertEquals(1.0f, untouched[0], 0.0f);
        assertEquals(2.0f, untouched[1], 0.0f);
    }

    private static void assertGain(VinylFrequencyResponse eq, double hz, double expected) {
        int channels = AudioFormat.DEFAULT_CHANNELS;
        int settle = SAMPLE_RATE / 2;
        int total = SAMPLE_RATE;
        int blockFrames = 256;
        float[] block = new float[channels * blockFrames];
        double omega = Math.PI * 2.0 * hz / SAMPLE_RATE;
        double inSin = 0.0;
        double inCos = 0.0;
        double outSin = 0.0;
        double outCos = 0.0;
        int seen = 0;
        int frameIndex = 0;
        while (frameIndex < total) {
            int frames = blockFrames;
            if (frames > total - frameIndex) {
                frames = total - frameIndex;
            }
            for (int i = 0; i < frames; i++) {
                float sample = (float) (AMPLITUDE * Math.sin(omega * (frameIndex + i)));
                for (int channel = 0; channel < channels; channel++) {
                    block[(i * channels) + channel] = sample;
                }
            }
            eq.process(block, frames);
            for (int i = 0; i < frames; i++) {
                assertEquals(block[i * channels], block[(i * channels) + 1], 0.0f);
                if (frameIndex + i >= settle) {
                    double angle = omega * (frameIndex + i);
                    double sine = Math.sin(angle);
                    double cosine = Math.cos(angle);
                    float output = block[i * channels];
                    float input = (float) (AMPLITUDE * Math.sin(angle));
                    inSin += input * sine;
                    inCos += input * cosine;
                    outSin += output * sine;
                    outCos += output * cosine;
                    seen++;
                    assertTrue(Float.isFinite(output));
                }
            }
            frameIndex += frames;
        }
        double inMagnitude = 2.0 * Math.sqrt((inSin * inSin) + (inCos * inCos)) / seen;
        double outMagnitude = 2.0 * Math.sqrt((outSin * outSin) + (outCos * outCos)) / seen;
        assertEquals(AMPLITUDE, inMagnitude, AMPLITUDE * 0.01);
        assertEquals(expected, outMagnitude / inMagnitude, 0.005);
    }

    /**
     * Cascaded bilinear Butterworth magnitude. At a corner this is {@code 1/sqrt(2)} when the other corner is far away.
     */
    private static double expectedGain(double lowCutHz, double highCutHz, double frequencyHz) {
        return highPass(lowCutHz, frequencyHz) * lowPass(highCutHz, frequencyHz);
    }

    private static double lowPass(double cutoffHz, double frequencyHz) {
        double ratio = warp(frequencyHz) / warp(cutoffHz);
        double squared = ratio * ratio;
        return 1.0 / Math.sqrt(1.0 + (squared * squared));
    }

    private static double highPass(double cutoffHz, double frequencyHz) {
        double ratio = warp(cutoffHz) / warp(frequencyHz);
        double squared = ratio * ratio;
        return 1.0 / Math.sqrt(1.0 + (squared * squared));
    }

    private static double warp(double frequencyHz) {
        return Math.tan(Math.PI * frequencyHz / SAMPLE_RATE);
    }

    private static void assertClean(float[] block, int frames) {
        int samples = frames * AudioFormat.DEFAULT_CHANNELS;
        for (int i = 0; i < samples; i++) {
            assertFalse(Float.isNaN(block[i]));
            assertFalse(Float.isInfinite(block[i]));
            assertFalse(block[i] != 0.0f && Math.abs(block[i]) < Float.MIN_NORMAL);
        }
    }
}
