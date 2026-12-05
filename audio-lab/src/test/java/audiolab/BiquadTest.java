package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class BiquadTest {
    private static final double Q = VinylFrequencyResponse.BUTTERWORTH_Q;

    @Test
    public void lowPassPassesDcAndHighPassRemovesIt() {
        Biquad lowPass = new Biquad();
        lowPass.setLowPass(48_000, 1_000, Q);
        float low = 0.0f;
        for (int i = 0; i < 48_000; i++) {
            low = lowPass.process(0.5f);
        }
        assertEquals(0.5f, low, 1.0e-4f);

        Biquad highPass = new Biquad();
        highPass.setHighPass(48_000, 1_000, Q);
        float high = 0.0f;
        for (int i = 0; i < 48_000; i++) {
            high = highPass.process(0.5f);
        }
        assertEquals(0.0f, high, 1.0e-5f);
    }

    @Test
    public void cutoffSineLosesAboutThreeDecibels() {
        Biquad lowPass = new Biquad();
        lowPass.setLowPass(48_000, 1_000, Q);
        double gain = sineGain(lowPass, 48_000, 1_000, 0.5f);
        assertEquals(Math.sqrt(0.5), gain, 0.005);

        Biquad highPass = new Biquad();
        highPass.setHighPass(48_000, 1_000, Q);
        double highGain = sineGain(highPass, 48_000, 1_000, 0.5f);
        assertEquals(Math.sqrt(0.5), highGain, 0.005);
    }

    @Test
    public void resetDropsTheTail() {
        Biquad highPass = new Biquad();
        highPass.setHighPass(48_000, 100, Q);
        for (int i = 0; i < 64; i++) {
            highPass.process(1.0f);
        }
        highPass.reset();
        assertEquals(0.0f, highPass.process(0.0f), 0.0f);
    }

    private static double sineGain(Biquad filter, int sampleRate, double hz, float amplitude) {
        int settle = sampleRate / 2;
        int measure = sampleRate / 2;
        double omega = Math.PI * 2.0 * hz / sampleRate;
        double inSin = 0.0;
        double inCos = 0.0;
        double outSin = 0.0;
        double outCos = 0.0;
        int seen = 0;
        for (int n = 0; n < settle + measure; n++) {
            double angle = omega * n;
            float input = (float) (amplitude * Math.sin(angle));
            float output = filter.process(input);
            if (n >= settle) {
                double sine = Math.sin(angle);
                double cosine = Math.cos(angle);
                inSin += input * sine;
                inCos += input * cosine;
                outSin += output * sine;
                outCos += output * cosine;
                seen++;
            }
        }
        double inMagnitude = 2.0 * Math.sqrt((inSin * inSin) + (inCos * inCos)) / seen;
        double outMagnitude = 2.0 * Math.sqrt((outSin * outSin) + (outCos * outCos)) / seen;
        assertTrue(Double.isFinite(outMagnitude));
        return outMagnitude / inMagnitude;
    }
}
