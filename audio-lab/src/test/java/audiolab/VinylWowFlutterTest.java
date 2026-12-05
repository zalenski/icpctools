package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VinylWowFlutterTest {
    private static final AudioFormat STEREO = AudioFormat.DEFAULT;
    private static final int SAMPLE_RATE = 48_000;
    private static final double TONE_HZ = 1_000.0;
    private static final double WOW_PERCENT = 0.5;

    @Test
    public void bypassIsBitExactAndDoesNotPrimeTheDelay() {
        VinylWowFlutter effect = new VinylWowFlutter(STEREO, 0.4, 0.2);
        effect.setBypassed(true);
        float[] block = new float[] {0.25f, -0.5f, Float.MIN_VALUE, 0.8f, 42.0f, -7.0f};
        float[] original = block.clone();
        effect.process(block, 2);
        for (int i = 0; i < block.length; i++) {
            assertEquals(original[i], block[i], 0.0f);
        }

        effect.setBypassed(false);
        int frames = effect.baseDelayFrames() + 8;
        float[] silence = new float[STEREO.sampleCount(frames)];
        effect.process(silence, frames);
        for (int i = 0; i < silence.length; i++) {
            assertEquals(0.0f, silence[i], 0.0f);
        }
    }

    @Test
    public void depthZeroIsTheFixedBaseDelay() {
        VinylWowFlutter effect = new VinylWowFlutter(STEREO, 0.0, 0.0, 0.0);
        int delay = effect.baseDelayFrames();
        assertTrue(delay >= 2);
        int frames = 8_000;
        float[] input = new float[STEREO.sampleCount(frames)];
        for (int n = 0; n < frames; n++) {
            input[n * 2] = ((n % 50) - 25) / 25.0f;
            input[n * 2 + 1] = ((n % 37) - 18) / 30.0f;
        }
        int blockFrames = 100;
        float[] block = new float[STEREO.sampleCount(blockFrames) + 2];
        for (int offset = 0; offset < frames; offset += blockFrames) {
            int count = blockFrames;
            if (count > frames - offset) {
                count = frames - offset;
            }
            for (int i = 0; i < count; i++) {
                block[i * 2] = input[(offset + i) * 2];
                block[i * 2 + 1] = input[(offset + i) * 2 + 1];
            }
            for (int i = count * 2; i < block.length; i++) {
                block[i] = 3.5f;
            }
            effect.process(block, count);
            for (int i = 0; i < count; i++) {
                int at = offset + i;
                float expectLeft = 0.0f;
                float expectRight = 0.0f;
                if (at >= delay) {
                    expectLeft = input[(at - delay) * 2];
                    expectRight = input[(at - delay) * 2 + 1];
                }
                assertEquals(expectLeft, block[i * 2], 0.0f);
                assertEquals(expectRight, block[i * 2 + 1], 0.0f);
            }
            for (int i = count * 2; i < block.length; i++) {
                assertEquals(3.5f, block[i], 0.0f);
            }
        }
    }

    @Test
    public void steadyToneDeviationMatchesDepthAndWowPeriod() {
        VinylWowFlutter effect = new VinylWowFlutter(STEREO, WOW_PERCENT, 0.0, 0.0);
        int delay = effect.baseDelayFrames();
        int warmup = delay + SAMPLE_RATE / 5;
        int measured = (int) Math.round(4.0 / VinylWowFlutter.WOW_HZ * SAMPLE_RATE);
        int total = warmup + measured;
        int maxCrossings = measured / 20;
        double[] freq = new double[maxCrossings];
        double[] time = new double[maxCrossings];
        int crossings = 0;
        double previous = 0.0;
        double lastCross = -1.0;
        boolean havePrevious = false;
        int mismatches = 0;
        float[] block = new float[STEREO.sampleCount(256)];
        int frame = 0;
        while (frame < total) {
            int count = 256;
            if (count > total - frame) {
                count = total - frame;
            }
            for (int i = 0; i < count; i++) {
                double theta = TWO_PI * TONE_HZ * (frame + i) / SAMPLE_RATE;
                float sample = (float) (0.5 * Math.sin(theta));
                block[i * 2] = sample;
                block[i * 2 + 1] = sample;
            }
            effect.process(block, count);
            for (int i = 0; i < count; i++) {
                if (block[i * 2] != block[i * 2 + 1]) {
                    mismatches++;
                }
                int at = frame + i;
                double y = block[i * 2];
                if (havePrevious && at >= warmup && previous <= 0.0 && y > 0.0) {
                    double span = y - previous;
                    if (span != 0.0 && crossings < maxCrossings) {
                        double cross = (at - 1) + ((0.0 - previous) / span);
                        if (lastCross >= 0.0) {
                            double period = cross - lastCross;
                            if (period > 0.0) {
                                freq[crossings] = SAMPLE_RATE / period;
                                time[crossings] = cross / SAMPLE_RATE;
                                crossings++;
                            }
                        }
                        lastCross = cross;
                    }
                }
                previous = y;
                havePrevious = true;
            }
            frame += count;
        }
        assertEquals(0, mismatches);
        assertTrue(crossings > 1_000);

        int smooth = 21;
        double[] smoothed = new double[crossings];
        for (int i = 0; i < crossings; i++) {
            int from = i - smooth / 2;
            int to = i + smooth / 2;
            if (from < 0) {
                from = 0;
            }
            if (to >= crossings) {
                to = crossings - 1;
            }
            double sum = 0.0;
            int n = 0;
            for (int k = from; k <= to; k++) {
                sum += freq[k];
                n++;
            }
            smoothed[i] = sum / n;
        }

        double minFreq = Double.POSITIVE_INFINITY;
        double maxFreq = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < crossings; i++) {
            if (smoothed[i] < minFreq) {
                minFreq = smoothed[i];
            }
            if (smoothed[i] > maxFreq) {
                maxFreq = smoothed[i];
            }
        }
        double measuredPercent = ((maxFreq - minFreq) / 2.0) / TONE_HZ * 100.0;
        assertEquals(WOW_PERCENT, measuredPercent, WOW_PERCENT * 0.15,
                "peak deviation " + measuredPercent + " percent");

        double mean = 0.0;
        for (int i = 0; i < crossings; i++) {
            mean += smoothed[i];
        }
        mean /= crossings;
        double lastMeanCross = -1.0;
        int intervals = 0;
        double periodSum = 0.0;
        for (int i = 1; i < crossings; i++) {
            double before = smoothed[i - 1] - mean;
            double after = smoothed[i] - mean;
            if (before <= 0.0 && after > 0.0) {
                double span = after - before;
                double frac = 0.0;
                if (span != 0.0) {
                    frac = (0.0 - before) / span;
                }
                double crossTime = time[i - 1] + ((time[i] - time[i - 1]) * frac);
                if (lastMeanCross >= 0.0) {
                    double gap = crossTime - lastMeanCross;
                    assertEquals(1.0 / VinylWowFlutter.WOW_HZ, gap, 0.12, "wow period " + gap + " s");
                    periodSum += gap;
                    intervals++;
                }
                lastMeanCross = crossTime;
            }
        }
        assertTrue(intervals >= 2, "intervals " + intervals);
        double average = periodSum / intervals;
        assertEquals(1.0 / VinylWowFlutter.WOW_HZ, average, 0.05);
    }

    @Test
    public void changingDepthDoesNotClick() {
        VinylWowFlutter effect = new VinylWowFlutter(STEREO, 0.0, 0.0);
        int total = SAMPLE_RATE;
        int primed = effect.baseDelayFrames() + 64;
        int blockFrames = 256;
        float[] block = new float[STEREO.sampleCount(blockFrames)];
        float previous = 0.0f;
        float beforeThat = 0.0f;
        boolean haveTwo = false;
        double maxFirst = 0.0;
        double maxSecond = 0.0;
        double maxAbs = 0.0;
        int frame = 0;
        boolean raised = false;
        boolean changed = false;
        boolean cleared = false;
        while (frame < total) {
            if (!raised && frame >= SAMPLE_RATE / 4) {
                effect.setWowPercent(1.0);
                effect.setFlutterPercent(0.4);
                raised = true;
            }
            if (!changed && frame >= SAMPLE_RATE / 2) {
                effect.setWowPercent(0.3);
                effect.setFlutterPercent(0.15);
                changed = true;
            }
            if (!cleared && frame >= (3 * SAMPLE_RATE) / 4) {
                effect.setWowPercent(0.0);
                effect.setFlutterPercent(0.0);
                cleared = true;
            }
            int count = blockFrames;
            if (count > total - frame) {
                count = total - frame;
            }
            for (int i = 0; i < count; i++) {
                double theta = TWO_PI * 200.0 * (frame + i) / SAMPLE_RATE;
                float sample = (float) (0.5 * Math.sin(theta));
                block[i * 2] = sample;
                block[i * 2 + 1] = sample;
            }
            effect.process(block, count);
            for (int i = 0; i < count; i++) {
                float y = block[i * 2];
                int at = frame + i;
                double abs = Math.abs(y);
                if (abs > maxAbs) {
                    maxAbs = abs;
                }
                if (at >= primed) {
                    double step = Math.abs(y - previous);
                    if (step > maxFirst) {
                        maxFirst = step;
                    }
                    if (haveTwo) {
                        double bend = Math.abs(y - (2.0f * previous) + beforeThat);
                        if (bend > maxSecond) {
                            maxSecond = bend;
                        }
                    }
                }
                beforeThat = previous;
                previous = y;
                haveTwo = true;
            }
            frame += count;
        }
        assertTrue(raised);
        assertTrue(changed);
        assertTrue(cleared);
        assertTrue(maxAbs > 0.2);
        assertTrue(maxFirst < 0.05, "first difference " + maxFirst);
        assertTrue(maxSecond < 0.01, "second difference " + maxSecond);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylWowFlutter(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylWowFlutter(STEREO, -0.1, 0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VinylWowFlutter(STEREO, 0.0, VinylWowFlutter.MAX_PERCENT + 0.1);
        });
        VinylWowFlutter effect = new VinylWowFlutter(STEREO);
        assertThrows(IllegalArgumentException.class, () -> {
            effect.process(new float[2], 2);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            effect.setWowPercent(Double.NaN);
        });
    }

    private static final double TWO_PI = Math.PI * 2.0;
}
