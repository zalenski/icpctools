package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
public class NeedleDropTest {
    @Test
    public void renderRisesGentlyAndStaysDull() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] rendered = NeedleDrop.render(format);
        int frames = NeedleDrop.frameCount(format);
        int channels = format.channels();
        assertEquals(format.sampleCount(frames), rendered.length);
        assertEquals(0.0f, rendered[0], 0.0f);
        assertEquals(0.0f, rendered[1], 0.0f);
        float firstStep = Math.abs(rendered[channels] - rendered[0]);
        float peak = 0.0f;
        for (int i = 0; i < rendered.length; i++) {
            assertTrue(Float.isFinite(rendered[i]));
            float abs = Math.abs(rendered[i]);
            if (abs > peak) {
                peak = abs;
            }
        }
        assertTrue(peak > 0.05f, "thump was silent");
        assertTrue(peak < 0.55f, "needle drop is still too loud");
        assertTrue(firstStep < peak * 0.05f, "onset stepped");
        int window = format.sampleRate() / 20;
        double head = meanAbs(rendered, 0, window, channels);
        double tail = meanAbs(rendered, frames - window, window, channels);
        assertTrue(head > tail * 3.0, "needle drop did not fade");
        assertTrue(lowBandShare(rendered, channels, format.sampleRate()) > 0.85, "click is too bright");
        float[] lift = NeedleDrop.renderLift(format);
        int liftFrames = NeedleDrop.liftFrameCount(format);
        assertEquals(format.sampleCount(liftFrames), lift.length);
        assertEquals(0.0f, lift[0], 0.0f);
        assertEquals(0.0f, lift[1], 0.0f);
        float liftStep = Math.abs(lift[channels] - lift[0]);
        float liftPeak = 0.0f;
        for (int i = 0; i < lift.length; i++) {
            assertTrue(Float.isFinite(lift[i]));
            float abs = Math.abs(lift[i]);
            if (abs > liftPeak) {
                liftPeak = abs;
            }
        }
        assertTrue(liftPeak > 0.02f, "lift was silent");
        assertTrue(liftPeak < peak, "lift should be softer than the drop");
        assertTrue(liftStep < liftPeak * 0.05f, "lift onset stepped");
        assertTrue(lowBandShare(lift, channels, format.sampleRate()) > 0.85, "lift click is too bright");
        assertEquals(1.0, NeedleDrop.dbToGain(0.0), 1.0e-12);
        assertEquals(Math.pow(10.0, -24.0 / 20.0), NeedleDrop.dbToGain(NeedleDrop.MIN_DB), 1.0e-12);
        assertEquals(Math.pow(10.0, 12.0 / 20.0), NeedleDrop.dbToGain(NeedleDrop.MAX_DB), 1.0e-9);
    }

    @Test
    public void mixReplacesTheHeadAndKeepsTheLiveTail() {
        float[] needle = new float[] {0.5f, 0.5f, 0.25f, 0.25f, 0.7f, 0.7f};
        float[] block = new float[] {0.1f, 0.1f, 0.1f, 0.1f, 0.1f, 0.1f};
        assertEquals(1, NeedleDrop.mix(block, 1, 2, needle, 0));
        assertEquals(0.5f, block[0], 0f);
        assertEquals(0.5f, block[1], 0f);
        assertEquals(0.1f, block[2], 0f);
        assertEquals(-1, NeedleDrop.mix(block, 3, 2, needle, 1));
        assertEquals(0.25f, block[0], 0f);
        assertEquals(0.25f, block[1], 0f);
        assertEquals(0.7f, block[2], 0f);
        assertEquals(0.7f, block[3], 0f);
        assertEquals(0.1f, block[4], 0f);
        assertEquals(0.0, NeedleDrop.dbToGain(Double.NEGATIVE_INFINITY), 0.0);
        assertEquals(Math.pow(10.0, -25.0 / 20.0), NeedleDrop.dbToGain(-25.0), 1.0e-12);
        assertThrows(IllegalArgumentException.class, () -> {
            NeedleDrop.dbToGain(13.0);
        });
    }

    /**
     * Share of the left-channel energy at or below 3 kHz.
     */
    private static double lowBandShare(float[] rendered, int channels, int sampleRate) {
        int size = 2048;
        double[] real = new double[size];
        double[] imag = new double[size];
        for (int i = 0; i < size; i++) {
            double window = 0.5 - (0.5 * Math.cos((2.0 * Math.PI * i) / (size - 1)));
            real[i] = rendered[i * channels] * window;
        }
        new Fft(size).forward(real, imag);
        double low = 0.0;
        double high = 0.0;
        for (int bin = 1; bin < size / 2; bin++) {
            double power = (real[bin] * real[bin]) + (imag[bin] * imag[bin]);
            double hz = bin * (sampleRate / (double) size);
            if (hz <= 3_000.0) {
                low += power;
            } else {
                high += power;
            }
        }
        return low / (low + high);
    }

    private static double meanAbs(float[] buffer, int frame, int frames, int channels) {
        double sum = 0.0;
        int index = frame * channels;
        int count = frames * channels;
        for (int i = 0; i < count; i++) {
            float sample = buffer[index];
            if (sample < 0f) {
                sample = -sample;
            }
            sum += sample;
            index++;
        }
        return sum / count;
    }
}
