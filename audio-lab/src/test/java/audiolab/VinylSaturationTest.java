package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VinylSaturationTest {
    private static final int SAMPLE_RATE = 48_000;
    private static final double DRIVE = 0.8;
    private static final double TONE_HZ = 1_000.0;

    @Test
    public void bypassIsBitExactAndDoesNotPrimeTheFilter() {
        VinylSaturation effect = saturation(DRIVE, 1.0, 0.0);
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
    public void zeroMixIsBitExact() {
        VinylSaturation effect = saturation(DRIVE, 0.0, 0.0);
        float[] block = new float[] {0.4f, -0.2f, 0.1f, -0.8f, 3.0f};
        float[] original = block.clone();
        effect.process(block, 2);
        for (int i = 0; i < block.length; i++) {
            assertEquals(original[i], block[i], 0.0f);
        }
    }

    @Test
    public void smallSignalsStayNearlyLinear() {
        VinylSaturation effect = saturation(DRIVE, 1.0, 0.0);
        double amplitude = 0.01;
        double[] harmonic = measure(effect, amplitude);
        assertEquals(amplitude, harmonic[1], amplitude * 0.03);
        assertTrue(harmonic[2] / harmonic[1] < 0.02);
        assertTrue(harmonic[3] / harmonic[1] < 0.02);
    }

    @Test
    public void moderateDriveAddsSecondAndThirdHarmonics() {
        double amplitude = 0.5;
        VinylSaturation effect = saturation(DRIVE, 1.0, 0.0);
        double[] harmonic = measure(effect, amplitude);
        double[] expected = expectedRatios(DRIVE, 0.0, amplitude);
        assertTrue(expected[2] > 0.01);
        assertTrue(expected[3] > 0.005);
        assertTrue(expected[2] > expected[4]);
        assertEquals(expected[2], harmonic[2] / harmonic[1], 0.004);
        assertEquals(expected[3], harmonic[3] / harmonic[1], 0.004);
        assertTrue(harmonic[4] / harmonic[1] < harmonic[2] / harmonic[1]);
        assertEquals(amplitude, harmonic[1], 0.05);
        assertTrue(harmonic[5] < 2.0);
    }

    @Test
    public void outputStaysBounded() {
        VinylSaturation effect = saturation(DRIVE, 1.0, 1.0);
        float[] block = new float[] {10.0f, -10.0f, 100.0f, -100.0f, 1.0f, -1.0f, 9.0f, -9.0f};
        effect.process(block, 3);
        for (int i = 0; i < 6; i++) {
            assertTrue(Float.isFinite(block[i]));
            assertTrue(Math.abs(block[i]) < 3.0f);
        }
        assertEquals(9.0f, block[6], 0.0f);
        assertEquals(-9.0f, block[7], 0.0f);
        double[] harmonic = measure(saturation(DRIVE, 1.0, 1.0), 1.0);
        assertTrue(harmonic[5] < 2.0);
    }

    @Test
    public void sidePositionIncreasesDistortionMonotonically() {
        double low = distortion(0.0);
        double mid = distortion(0.5);
        double high = distortion(1.0);
        assertTrue(mid > low);
        assertTrue(high > mid);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSaturation(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSaturation(AudioFormat.DEFAULT, -0.1, 1.0, 0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSaturation(AudioFormat.DEFAULT, 0.5, 1.1, 0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSaturation(AudioFormat.DEFAULT, 0.5, 1.0, 1.5);
        });
        VinylSaturation effect = new VinylSaturation(AudioFormat.DEFAULT);
        assertEquals(VinylSaturation.DEFAULT_DRIVE, effect.drive(), 0.0);
        assertEquals(VinylSaturation.DEFAULT_MIX, effect.mix(), 0.0);
        assertEquals(VinylSaturation.DEFAULT_SIDE, effect.sidePosition(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> {
            effect.setDrive(Double.NaN);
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

    private static VinylSaturation saturation(double drive, double mix, double side) {
        return new VinylSaturation(AudioFormat.DEFAULT, drive, mix, side, 0.0);
    }

    private static double distortion(double side) {
        double[] harmonic = measure(saturation(DRIVE, 1.0, side), 0.5);
        return Math.sqrt((harmonic[2] * harmonic[2]) + (harmonic[3] * harmonic[3])) / harmonic[1];
    }

    /**
     * @return fundamental, 2nd, 3rd, 4th, 5th amplitudes on channel 0, then the peak absolute sample
     */
    private static double[] measure(VinylSaturation effect, double amplitude) {
        int settle = SAMPLE_RATE / 2;
        int total = SAMPLE_RATE;
        int blockFrames = 256;
        float[] block = new float[2 * blockFrames];
        double omega = Math.PI * 2.0 * TONE_HZ / SAMPLE_RATE;
        double[] sinSum = new double[5];
        double[] cosSum = new double[5];
        int seen = 0;
        double peak = 0.0;
        int frameIndex = 0;
        while (frameIndex < total) {
            int frames = blockFrames;
            if (frames > total - frameIndex) {
                frames = total - frameIndex;
            }
            for (int i = 0; i < frames; i++) {
                float sample = (float) (amplitude * Math.sin(omega * (frameIndex + i)));
                block[i * 2] = sample;
                block[(i * 2) + 1] = sample;
            }
            effect.process(block, frames);
            for (int i = 0; i < frames; i++) {
                assertEquals(block[i * 2], block[(i * 2) + 1], 0.0f);
                float output = block[i * 2];
                assertTrue(Float.isFinite(output));
                if (Math.abs(output) > peak) {
                    peak = Math.abs(output);
                }
                if (frameIndex + i >= settle) {
                    double angle = omega * (frameIndex + i);
                    for (int harmonic = 1; harmonic <= 4; harmonic++) {
                        sinSum[harmonic] += output * Math.sin(harmonic * angle);
                        cosSum[harmonic] += output * Math.cos(harmonic * angle);
                    }
                    seen++;
                }
            }
            frameIndex += frames;
        }
        double[] level = new double[6];
        for (int harmonic = 1; harmonic <= 4; harmonic++) {
            level[harmonic] = 2.0 * Math.sqrt((sinSum[harmonic] * sinSum[harmonic]) + (cosSum[harmonic] * cosSum[harmonic])) / seen;
        }
        level[5] = peak;
        return level;
    }

    /**
     * Relative harmonic amplitudes of the memoryless curve, before the DC block.
     * Index 2 is the 2nd / fundamental, 3 is the 3rd, 4 is the 4th.
     */
    private static double[] expectedRatios(double drive, double side, double amplitude) {
        double effective = drive + (side * VinylSaturation.SIDE_DRIVE);
        double g = 1.0 + effective;
        double bias = 0.6 * effective / g;
        double biased = Math.tanh(g * bias);
        double slope = g * (1.0 - (biased * biased));
        int points = 4096;
        double[] sinSum = new double[5];
        double[] cosSum = new double[5];
        for (int i = 0; i < points; i++) {
            double theta = (Math.PI * 2.0 * i) / points;
            double x = amplitude * Math.sin(theta);
            double y = (Math.tanh(g * (x + bias)) - biased) / slope;
            for (int harmonic = 1; harmonic <= 4; harmonic++) {
                sinSum[harmonic] += y * Math.sin(harmonic * theta);
                cosSum[harmonic] += y * Math.cos(harmonic * theta);
            }
        }
        double[] ratio = new double[5];
        double fundamental = Math.sqrt((sinSum[1] * sinSum[1]) + (cosSum[1] * cosSum[1]));
        for (int harmonic = 2; harmonic <= 4; harmonic++) {
            ratio[harmonic] = Math.sqrt((sinSum[harmonic] * sinSum[harmonic]) + (cosSum[harmonic] * cosSum[harmonic])) / fundamental;
        }
        return ratio;
    }
}
