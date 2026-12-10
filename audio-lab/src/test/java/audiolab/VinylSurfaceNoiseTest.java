package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VinylSurfaceNoiseTest {
    private static final AudioFormat STEREO = AudioFormat.DEFAULT;
    private static final int SAMPLE_RATE = 48_000;

    @Test
    public void outputDbScalesOnlyTheAddedNoise() {
        assertEquals(1.0, VinylSurfaceNoise.dbToGain(0.0), 1.0e-12);
        assertEquals(Math.pow(10.0, -24.0 / 20.0), VinylSurfaceNoise.dbToGain(VinylSurfaceNoise.MIN_OUTPUT_DB), 1.0e-12);
        assertEquals(Math.pow(10.0, 12.0 / 20.0), VinylSurfaceNoise.dbToGain(VinylSurfaceNoise.MAX_OUTPUT_DB), 1.0e-9);
        VinylSurfaceNoise plain = noise(11L, 0.02, 0.15, 20.0, true);
        VinylSurfaceNoise louder = noise(11L, 0.02, 0.15, 20.0, true);
        louder.setOutputDb(12.0);
        assertEquals(12.0, louder.outputDb(), 0.0);
        float[] dry = new float[] {0.25f, -0.4f, 0.1f, 0.0f, -0.2f, 0.05f};
        float[] base = dry.clone();
        float[] boosted = dry.clone();
        plain.process(base, 3);
        louder.process(boosted, 3);
        double gain = VinylSurfaceNoise.dbToGain(12.0);
        for (int i = 0; i < dry.length; i++) {
            double added = base[i] - dry[i];
            assertEquals(dry[i] + (added * gain), boosted[i], 1.0e-5);
        }
        VinylSurfaceNoise dryPath = noise(11L, 0.0, 0.0, 0.0, false);
        dryPath.setOutputDb(-24.0);
        float[] tone = dry.clone();
        dryPath.process(tone, 3);
        for (int i = 0; i < dry.length; i++) {
            assertEquals(dry[i], tone[i], 0.0f);
        }
        assertThrows(IllegalArgumentException.class, () -> {
            plain.setOutputDb(12.5);
        });
        plain.setOutputDb(Double.NEGATIVE_INFINITY);
        assertEquals(Double.NEGATIVE_INFINITY, plain.outputDb(), 0.0);
        assertEquals(0.0, VinylSurfaceNoise.dbToGain(Double.NEGATIVE_INFINITY), 0.0);
        float[] silenced = dry.clone();
        plain.process(silenced, 3);
        for (int i = 0; i < dry.length; i++) {
            assertEquals(dry[i], silenced[i], 0.0f);
        }
        assertThrows(IllegalArgumentException.class, () -> {
            VinylSurfaceNoise.dbToGain(Double.NaN);
        });
    }

    @Test
    public void scratchOnlyPlaysAndEachDisabledPartIsSilent() {
        VinylSurfaceNoise scratchOnly = noise(3L, 0.02, 0.2, 40.0, true);
        scratchOnly.setHissEnabled(false);
        scratchOnly.setCrackleEnabled(false);
        float[] ticks = render(scratchOnly, SAMPLE_RATE * 2, 256);
        assertTrue(peak(ticks) > 0.2f);

        VinylSurfaceNoise hiss = noise(3L, 0.02, 0.0, 0.0, false);
        hiss.setCrackleEnabled(false);
        assertTrue(peak(render(hiss, SAMPLE_RATE / 2, 256)) > 0.001f);
        hiss.setHissEnabled(false);
        assertSilence(render(hiss, 2048, 256));

        VinylSurfaceNoise crackle = noise(9L, 0.0, 0.25, 30.0, false);
        crackle.setHissEnabled(false);
        assertTrue(peak(render(crackle, SAMPLE_RATE, 256)) > 0.05f);
        crackle.setCrackleEnabled(false);
        assertSilence(render(crackle, SAMPLE_RATE, 256));

        VinylSurfaceNoise noScratch = noise(9L, 0.0, 0.0, 0.0, false);
        noScratch.setHissEnabled(false);
        noScratch.setCrackleEnabled(false);
        assertSilence(render(noScratch, SAMPLE_RATE * 2, 256));
        float[] tone = new float[] {0.25f, -0.5f, 0.125f, -0.75f};
        float[] kept = tone.clone();
        noScratch.process(tone, 2);
        for (int i = 0; i < tone.length; i++) {
            assertEquals(kept[i], tone[i], 0.0f);
        }
    }

    @Test
    public void partDbScalesThatPartOnly() {
        VinylSurfaceNoise plain = noise(4L, 0.02, 0.0, 0.0, false);
        VinylSurfaceNoise louder = noise(4L, 0.02, 0.0, 0.0, false);
        plain.setCrackleEnabled(false);
        louder.setCrackleEnabled(false);
        louder.setHissDb(12.0);
        assertEquals(12.0, louder.hissDb(), 0.0);
        float[] dry = new float[] {0.2f, -0.1f, 0.0f, 0.05f};
        float[] base = dry.clone();
        float[] boosted = dry.clone();
        plain.process(base, 2);
        louder.process(boosted, 2);
        double gain = VinylSurfaceNoise.dbToGain(12.0);
        for (int i = 0; i < dry.length; i++) {
            double added = base[i] - dry[i];
            assertEquals(dry[i] + (added * gain), boosted[i], 1.0e-5);
        }
        assertThrows(IllegalArgumentException.class, () -> {
            plain.setCrackleDb(20.0);
        });
        plain.setScratchDb(-30.0);
        assertEquals(-30.0, plain.scratchDb(), 0.0);
        plain.setHissDb(Double.NEGATIVE_INFINITY);
        assertEquals(Double.NEGATIVE_INFINITY, plain.hissDb(), 0.0);
    }

    @Test
    public void bypassIsBitExact() {
        VinylSurfaceNoise effect = noise(99L, 0.02, 0.2, 30.0, false);
        effect.setBypassed(true);
        float[] block = new float[] {0.25f, -0.5f, Float.MIN_VALUE, 0.8f, 42.0f, -7.0f};
        float[] original = block.clone();
        effect.process(block, 2);
        for (int i = 0; i < block.length; i++) {
            assertEquals(original[i], block[i], 0.0f);
        }
        effect.setBypassed(false);
        effect.setHissLevel(0.0);
        effect.setCrackleLevel(0.0);
        float[] tone = new float[] {0.25f, -0.5f, 0.125f, -0.75f};
        float[] toneOriginal = tone.clone();
        effect.process(tone, 2);
        for (int i = 0; i < tone.length; i++) {
            assertEquals(toneOriginal[i], tone[i], 0.0f);
        }
    }

    @Test
    public void hissRmsIsNearTheConfiguredLevel() {
        double level = 0.02;
        VinylSurfaceNoise effect = noise(7L, level, 0.0, 0.0, false);
        int settle = SAMPLE_RATE / 2;
        int total = SAMPLE_RATE * 2;
        double sum = 0.0;
        int seen = 0;
        int frame = 0;
        float[] block = new float[STEREO.sampleCount(256)];
        while (frame < total) {
            int frames = 256;
            if (frames > total - frame) {
                frames = total - frame;
            }
            for (int i = 0; i < block.length; i++) {
                block[i] = 0.0f;
            }
            effect.process(block, frames);
            for (int i = 0; i < frames; i++) {
                if (frame + i >= settle) {
                    float sample = block[i * 2];
                    sum += (double) sample * (double) sample;
                    seen++;
                }
            }
            frame += frames;
        }
        double rms = Math.sqrt(sum / seen);
        assertEquals(level, rms, level * 0.12);
    }

    @Test
    public void clickRateMatchesOverALongWindow() {
        double rate = 10.0;
        double level = 0.2;
        VinylSurfaceNoise effect = noise(12345L, 0.0, level, rate, false);
        int total = SAMPLE_RATE * 12;
        int clicks = countClicks(effect, total, level * 0.4);
        double expected = rate * 12.0;
        assertEquals(expected, clicks, expected * 0.2);
    }

    @Test
    public void crackleIsHighlyCorrelatedBetweenChannels() {
        VinylSurfaceNoise effect = noise(99L, 0.0, 0.25, 40.0, false);
        int total = SAMPLE_RATE * 4;
        double sumL = 0.0;
        double sumR = 0.0;
        double sumLL = 0.0;
        double sumRR = 0.0;
        double sumLR = 0.0;
        int seen = 0;
        int frame = 0;
        float[] block = new float[STEREO.sampleCount(256)];
        while (frame < total) {
            int frames = 256;
            if (frames > total - frame) {
                frames = total - frame;
            }
            for (int i = 0; i < block.length; i++) {
                block[i] = 0.0f;
            }
            effect.process(block, frames);
            for (int i = 0; i < frames; i++) {
                double left = block[i * 2];
                double right = block[(i * 2) + 1];
                sumL += left;
                sumR += right;
                sumLL += left * left;
                sumRR += right * right;
                sumLR += left * right;
                seen++;
            }
            frame += frames;
        }
        double cov = (seen * sumLR) - (sumL * sumR);
        double varL = (seen * sumLL) - (sumL * sumL);
        double varR = (seen * sumRR) - (sumR * sumR);
        double correlation = cov / Math.sqrt(varL * varR);
        assertTrue(correlation > 0.85);
    }

    @Test
    public void sameSeedRepeatsAndBlockSizeDoesNotMatter() {
        int frames = 1_500;
        float[] wide = render(noise(42L, 0.01, 0.15, 20.0, false), frames, 300);
        float[] narrow = render(noise(42L, 0.01, 0.15, 20.0, false), frames, 64);
        float[] other = render(noise(43L, 0.01, 0.15, 20.0, false), frames, 300);
        boolean differed = false;
        for (int i = 0; i < wide.length; i++) {
            assertEquals(wide[i], narrow[i], 0.0f);
            if (wide[i] != other[i]) {
                differed = true;
            }
        }
        assertTrue(differed);
    }

    @Test
    public void scratchTicksOncePerRevolution() {
        VinylSurfaceNoise effect = noise(3L, 0.0, 0.0, 0.0, true);
        int before = (int) (SAMPLE_RATE * 1.5);
        int after = (int) (SAMPLE_RATE * 2.0);
        assertEquals(0, countClicks(effect, before, 0.15));
        VinylSurfaceNoise later = noise(3L, 0.0, 0.0, 0.0, true);
        assertEquals(1, countClicks(later, after, 0.15));
    }

    @Test
    public void fortyFiveRpmShortensTheRevolution() {
        assertEquals(1.8, VinylSurfaceNoise.revolutionSeconds(VinylSurfaceNoise.RPM_33), 1e-12);
        assertEquals(60.0 / 45.0, VinylSurfaceNoise.revolutionSeconds(VinylSurfaceNoise.RPM_45), 1e-12);
        VinylSurfaceNoise effect = noise(3L, 0.0, 0.0, 0.0, true);
        assertEquals(VinylSurfaceNoise.RPM_33, effect.rpm(), 0.0);
        effect.setRpm(VinylSurfaceNoise.RPM_45);
        assertEquals(VinylSurfaceNoise.RPM_45, effect.rpm(), 0.0);
        int period = (int) Math.round(SAMPLE_RATE * VinylSurfaceNoise.revolutionSeconds(VinylSurfaceNoise.RPM_45));
        assertEquals(0, countClicks(effect, period - 1, 0.15));
        VinylSurfaceNoise later = noise(3L, 0.0, 0.0, 0.0, true);
        later.setRpm(78.0);
        int shellac = (int) Math.round(SAMPLE_RATE * VinylSurfaceNoise.revolutionSeconds(78.0));
        assertEquals(1, countClicks(later, shellac, 0.15));
        assertThrows(IllegalArgumentException.class, () -> {
            effect.setRpm(0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            effect.setRpm(Double.NaN);
        });
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSurfaceNoise(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSurfaceNoise(STEREO, 1L, -0.01, 0.1, 10.0, false, 0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylSurfaceNoise(STEREO, 1L, 0.01, 0.1, -1.0, false, 0.0);
        });
        VinylSurfaceNoise effect = new VinylSurfaceNoise(STEREO);
        assertEquals(VinylSurfaceNoise.DEFAULT_HISS, effect.hissLevel(), 0.0);
        assertEquals(VinylSurfaceNoise.DEFAULT_CRACKLE, effect.crackleLevel(), 0.0);
        assertEquals(VinylSurfaceNoise.DEFAULT_CRACKLE_RATE, effect.crackleRate(), 0.0);
        assertTrue(!effect.scratch());
        assertThrows(IllegalArgumentException.class, () -> {
            effect.setHissLevel(Double.NaN);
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

    private static VinylSurfaceNoise noise(long seed, double hiss, double crackle, double rate, boolean scratch) {
        return new VinylSurfaceNoise(STEREO, seed, hiss, crackle, rate, scratch, 0.0);
    }

    private static int countClicks(VinylSurfaceNoise effect, int totalFrames, double threshold) {
        int clicks = 0;
        boolean armed = true;
        int frame = 0;
        float[] block = new float[STEREO.sampleCount(256)];
        while (frame < totalFrames) {
            int frames = 256;
            if (frames > totalFrames - frame) {
                frames = totalFrames - frame;
            }
            for (int i = 0; i < block.length; i++) {
                block[i] = 0.0f;
            }
            effect.process(block, frames);
            for (int i = 0; i < frames; i++) {
                float sample = Math.abs(block[i * 2]);
                if (armed && sample > threshold) {
                    clicks++;
                    armed = false;
                }
                if (sample < threshold * 0.3) {
                    armed = true;
                }
            }
            frame += frames;
        }
        return clicks;
    }

    private static float peak(float[] samples) {
        float peak = 0.0f;
        for (int i = 0; i < samples.length; i++) {
            float abs = Math.abs(samples[i]);
            if (abs > peak) {
                peak = abs;
            }
        }
        return peak;
    }

    private static void assertSilence(float[] samples) {
        for (int i = 0; i < samples.length; i++) {
            assertEquals(0.0f, samples[i], 0.0f);
        }
    }

    private static float[] render(VinylSurfaceNoise effect, int frames, int blockFrames) {
        float[] rendered = new float[STEREO.sampleCount(frames)];
        float[] block = new float[STEREO.sampleCount(blockFrames)];
        int frame = 0;
        while (frame < frames) {
            int count = blockFrames;
            if (count > frames - frame) {
                count = frames - frame;
            }
            for (int i = 0; i < block.length; i++) {
                block[i] = 0.0f;
            }
            effect.process(block, count);
            int samples = count * 2;
            System.arraycopy(block, 0, rendered, frame * 2, samples);
            frame += count;
        }
        return rendered;
    }
}
