package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SlewedDelayTest {
    @Test
    public void integerPositionsAreExact() {
        int max = 8;
        int[] offsets = new int[] {0, 1, 4, max};
        int frames = (max + 3) * 4;
        for (int n = 0; n < offsets.length; n++) {
            int offset = offsets[n];
            SlewedDelay delay = new SlewedDelay(offset, max, 48_000, 0.0);
            for (int i = 0; i < frames; i++) {
                float in = (i * 17) - 40;
                float out = delay.push(in);
                float expected = 0f;
                if (i >= offset) {
                    expected = ((i - offset) * 17) - 40;
                }
                assertEquals(expected, out, 0f);
            }
        }
    }

    @Test
    public void aFractionalDelayAtTheEndUsesTheOlderSamples() {
        int max = 8;
        double delaySamples = max - 0.5;
        SlewedDelay delay = new SlewedDelay(0, max, 48_000, 0.0);
        delay.setTarget(delaySamples);
        int frames = (max + 3) * 4;
        float[] input = new float[frames];
        for (int n = 0; n < frames; n++) {
            input[n] = ((n * n) % 23) - 11;
            float out = delay.push(input[n]);
            assertEquals(expected(input, n, delaySamples), out, 1e-5f);
        }
    }

    @Test
    public void aHalfSampleDelayKeepsMoreOfA15kHzSineThanLinear() {
        int rate = 48_000;
        double frequency = 15_000.0;
        double delaySamples = 8.5;
        SlewedDelay delay = new SlewedDelay(0, 64, rate, 0.0);
        delay.setTarget(delaySamples);
        int frames = 4_000;
        int measureFrom = 200;
        double hermitePower = 0.0;
        double linearPower = 0.0;
        double inputPower = 0.0;
        int count = 0;
        for (int n = 0; n < frames; n++) {
            float in = (float) Math.sin((2.0 * Math.PI * frequency * n) / rate);
            float out = delay.push(in);
            if (n >= measureFrom) {
                double read = n - delaySamples;
                int i1 = (int) Math.floor(read);
                double t = read - i1;
                float older = (float) Math.sin((2.0 * Math.PI * frequency * i1) / rate);
                float newer = (float) Math.sin((2.0 * Math.PI * frequency * (i1 + 1)) / rate);
                float linear = (float) ((older * (1.0 - t)) + (newer * t));
                hermitePower += (double) out * out;
                linearPower += (double) linear * linear;
                inputPower += (double) in * in;
                count++;
            }
        }
        double hermiteGain = Math.sqrt(hermitePower / count) / Math.sqrt(inputPower / count);
        double linearGain = Math.sqrt(linearPower / count) / Math.sqrt(inputPower / count);
        assertTrue(linearGain < 0.60);
        assertTrue(hermiteGain > 0.70);
        assertTrue(hermiteGain > linearGain);
    }

    private static float expected(float[] input, int frame, double delaySamples) {
        double read = frame - delaySamples;
        int i1 = (int) Math.floor(read);
        double t = read - i1;
        return Hermite.interpolate(stored(input, i1 - 1), stored(input, i1), stored(input, i1 + 1), stored(input, i1 + 2), t);
    }

    private static float stored(float[] input, int index) {
        if (index < 0 || index >= input.length) {
            return 0f;
        }
        return input[index];
    }
}
