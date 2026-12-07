package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
public class FeedbackSuppressorTest {
    private static final AudioFormat FORMAT = new AudioFormat(48_000, 1);
    private static final int RATE = 48_000;

    @Test
    public void growingSineIsNotched() {
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        int grow = (int) (0.7 * RATE);
        int hold = (int) (0.5 * RATE);
        int frames = grow + hold;
        float[] input = new float[frames];
        for (int n = 0; n < frames; n++) {
            double amplitude = 0.55;
            if (n < grow) {
                amplitude = 0.02 * Math.pow(0.55 / 0.02, n / (double) grow);
            }
            input[n] = (float) (amplitude * Math.sin((Math.PI * 2.0 * 1000.0 * n) / RATE));
        }
        float[] output = input.clone();
        render(suppressor, output);
        double inTail = rms(input, grow, frames);
        double outTail = rms(output, grow, frames);
        assertTrue(suppressor.activeNotches() >= 1);
        assertTrue(outTail < inTail * 0.5, "out " + outTail + " in " + inTail);
    }

    @Test
    public void steadyChordIsLeftAlone() {
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        double bin = RATE / (double) suppressor.fftSize();
        double[] tones = new double[] {20 * bin, 30 * bin, 40 * bin, 52 * bin};
        int frames = (int) (0.8 * RATE);
        float[] input = new float[frames];
        for (int n = 0; n < frames; n++) {
            double sample = 0.0;
            for (int tone = 0; tone < tones.length; tone++) {
                sample += 0.12 * Math.sin((Math.PI * 2.0 * tones[tone] * n) / RATE);
            }
            input[n] = (float) sample;
        }
        float[] output = input.clone();
        render(suppressor, output);
        double inLevel = rms(input, frames / 2, frames);
        double outLevel = rms(output, frames / 2, frames);
        assertEquals(0, suppressor.activeNotches());
        assertTrue(outLevel > inLevel * 0.95, "out " + outLevel + " in " + inLevel);
    }

    @Test
    public void exponentialRampIsCaughtWhileQuiet() {
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        double nepers = 360.0 * Math.log(10.0) / 20.0;
        int frames = (int) (0.2 * RATE);
        int caughtAt = -1;
        float[] block = new float[256];
        int frame = 0;
        while (frame < frames) {
            int count = 256;
            if (count > frames - frame) {
                count = frames - frame;
            }
            for (int i = 0; i < count; i++) {
                double time = (frame + i) / (double) RATE;
                double amplitude = 0.001 * Math.exp(nepers * time);
                block[i] = (float) (amplitude * Math.sin((Math.PI * 2.0 * 1000.0 * time)));
            }
            suppressor.process(block, count);
            if (caughtAt < 0 && suppressor.activeNotches() > 0) {
                caughtAt = frame + count;
            }
            frame += count;
        }
        assertTrue(caughtAt >= 0, "ramp was not notched");
        double caughtSeconds = caughtAt / (double) RATE;
        double amplitude = 0.001 * Math.exp(nepers * caughtSeconds);
        assertTrue(caughtSeconds < 0.12, "caught at " + caughtSeconds + " s");
        assertTrue(amplitude < 0.08, "amplitude " + amplitude);
    }

    @Test
    public void earlyDetectionCanBeTurnedOff() {
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        assertTrue(suppressor.earlyDetection());
        suppressor.setEarlyDetection(false);
        assertFalse(suppressor.earlyDetection());
        double nepers = 360.0 * Math.log(10.0) / 20.0;
        int quietFrames = (int) (0.09 * RATE);
        float[] block = new float[256];
        int frame = 0;
        while (frame < quietFrames) {
            int count = 256;
            if (count > quietFrames - frame) {
                count = quietFrames - frame;
            }
            for (int i = 0; i < count; i++) {
                double time = (frame + i) / (double) RATE;
                double amplitude = 0.001 * Math.exp(nepers * time);
                block[i] = (float) (amplitude * Math.sin((Math.PI * 2.0 * 1000.0 * time)));
            }
            suppressor.process(block, count);
            frame += count;
        }
        assertEquals(0, suppressor.activeNotches());
        suppressor.setEarlyDetection(true);
        int caughtAt = -1;
        int limit = (int) (0.2 * RATE);
        while (frame < limit && caughtAt < 0) {
            int count = 256;
            if (count > limit - frame) {
                count = limit - frame;
            }
            for (int i = 0; i < count; i++) {
                double time = (frame + i) / (double) RATE;
                double amplitude = 0.001 * Math.exp(nepers * time);
                block[i] = (float) (amplitude * Math.sin((Math.PI * 2.0 * 1000.0 * time)));
            }
            suppressor.process(block, count);
            frame += count;
            if (suppressor.activeNotches() > 0) {
                caughtAt = frame;
            }
        }
        assertTrue(caughtAt >= 0, "early detection did not notch");
        double caughtSeconds = caughtAt / (double) RATE;
        double amplitude = 0.001 * Math.exp(nepers * caughtSeconds);
        assertTrue(caughtSeconds < 0.12, "caught at " + caughtSeconds + " s");
        assertTrue(amplitude < 0.08, "amplitude " + amplitude);
        FeedbackSuppressor bypassed = new FeedbackSuppressor(FORMAT);
        bypassed.setBypassed(true);
        float[] loud = new float[RATE / 2];
        for (int n = 0; n < loud.length; n++) {
            loud[n] = (float) (0.4 * Math.sin((Math.PI * 2.0 * 1000.0 * n) / RATE));
        }
        float[] copy = loud.clone();
        render(bypassed, copy);
        assertEquals(0, bypassed.activeNotches());
        assertEquals(loud[1000], copy[1000], 0.0f);
    }

    @Test
    public void fluteWithVibratoSurvives() {
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        int attack = (int) (0.030 * RATE);
        int frames = (int) (0.6 * RATE);
        float[] input = new float[frames];
        double phase = 0.0;
        for (int n = 0; n < frames; n++) {
            double time = n / (double) RATE;
            double envelope = 1.0;
            if (n < attack) {
                envelope = n / (double) attack;
            }
            double hz = 440.0 + (30.0 * Math.sin((Math.PI * 2.0 * 5.0 * time)));
            phase += (Math.PI * 2.0 * hz) / RATE;
            double sample = Math.sin(phase) + (0.6 * Math.sin(2.0 * phase)) + (0.3 * Math.sin(3.0 * phase));
            input[n] = (float) (envelope * 0.25 * sample);
        }
        float[] output = input.clone();
        render(suppressor, output);
        double inLevel = rms(input, frames / 2, frames);
        double outLevel = rms(output, frames / 2, frames);
        assertEquals(0, suppressor.activeNotches());
        assertTrue(outLevel > inLevel * 0.95, "out " + outLevel + " in " + inLevel);
    }

    @Test
    public void loudSineWithoutARampIsNotched() {
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        int frames = (int) (0.5 * RATE);
        float[] input = new float[frames];
        for (int n = 0; n < frames; n++) {
            input[n] = (float) (0.4 * Math.sin((Math.PI * 2.0 * 1000.0 * n) / RATE));
        }
        float[] output = input.clone();
        render(suppressor, output);
        int tail = (int) (0.2 * RATE);
        double inTail = rms(input, frames - tail, frames);
        double outTail = rms(output, frames - tail, frames);
        assertTrue(suppressor.activeNotches() >= 1);
        assertTrue(outTail < inTail * 0.5, "out " + outTail + " in " + inTail);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new FeedbackSuppressor(null);
        });
        FeedbackSuppressor suppressor = new FeedbackSuppressor(FORMAT);
        assertEquals(2048, suppressor.fftSize());
        assertThrows(IllegalArgumentException.class, () -> {
            suppressor.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            suppressor.process(new float[2], -1);
        });
        float[] tail = new float[] {0.2f, 0.3f};
        suppressor.process(tail, 0);
        assertEquals(0.2f, tail[0], 0.0f);
    }

    private static void render(FeedbackSuppressor suppressor, float[] samples) {
        int block = 256;
        float[] buffer = new float[block];
        int frame = 0;
        while (frame < samples.length) {
            int count = block;
            if (count > samples.length - frame) {
                count = samples.length - frame;
            }
            for (int i = 0; i < count; i++) {
                buffer[i] = samples[frame + i];
            }
            suppressor.process(buffer, count);
            for (int i = 0; i < count; i++) {
                samples[frame + i] = buffer[i];
            }
            frame += count;
        }
    }

    private static double rms(float[] samples, int from, int to) {
        double sum = 0.0;
        int count = to - from;
        for (int i = from; i < to; i++) {
            sum += (double) samples[i] * (double) samples[i];
        }
        if (count <= 0) {
            return 0.0;
        }
        return Math.sqrt(sum / count);
    }
}
