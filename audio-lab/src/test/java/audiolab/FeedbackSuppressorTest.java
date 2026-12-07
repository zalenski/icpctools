package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
