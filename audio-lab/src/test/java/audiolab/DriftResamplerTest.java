package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DriftResamplerTest {
    @Test
    public void unityCopiesSamplesAfterTheLookahead() {
        AudioFormat format = new AudioFormat(48_000, 1);
        DriftResampler resampler = new DriftResampler(format, 64);
        resampler.setPpm(0.0);
        float[] in = new float[64];
        for (int i = 0; i < in.length; i++) {
            in[i] = i * 0.01f;
        }
        float[] out = new float[80];
        int produced = resampler.process(in, 64, out, 80);
        assertEquals(64 - DriftResampler.LATENCY_FRAMES, produced);
        for (int i = 0; i < produced; i++) {
            assertEquals(in[i], out[i], 1.0e-5f);
        }
        float[] next = new float[64];
        for (int i = 0; i < next.length; i++) {
            next[i] = (64 + i) * 0.01f;
        }
        int more = resampler.process(next, 64, out, 80);
        assertEquals(64, more);
        for (int i = 0; i < DriftResampler.LATENCY_FRAMES; i++) {
            assertEquals(in[64 - DriftResampler.LATENCY_FRAMES + i], out[i], 1.0e-5f);
        }
        for (int i = 0; i < 64 - DriftResampler.LATENCY_FRAMES; i++) {
            assertEquals(next[i], out[DriftResampler.LATENCY_FRAMES + i], 1.0e-5f);
        }
    }

    @Test
    public void channelsDoNotCross() {
        AudioFormat format = new AudioFormat(48_000, 2);
        DriftResampler resampler = new DriftResampler(format, 64);
        resampler.setPpm(0.0);
        float[] in = new float[128];
        for (int i = 0; i < 64; i++) {
            in[i * 2] = 0.25f;
            in[i * 2 + 1] = -0.5f;
        }
        float[] out = new float[160];
        int produced = resampler.process(in, 64, out, 80);
        for (int i = 0; i < produced; i++) {
            assertEquals(0.25f, out[i * 2], 1.0e-5f);
            assertEquals(-0.5f, out[i * 2 + 1], 1.0e-5f);
        }
    }

    @Test
    public void aFasterRatioWritesMoreFrames() {
        int block = 256;
        int blocks = 400;
        DriftResampler faster = new DriftResampler(new AudioFormat(48_000, 1), block);
        faster.setPpm(DriftResampler.MAX_PPM);
        DriftResampler slower = new DriftResampler(new AudioFormat(48_000, 1), block);
        slower.setPpm(-DriftResampler.MAX_PPM);
        float[] in = new float[block];
        float[] out = new float[block + 8];
        int fed = 0;
        int up = 0;
        int down = 0;
        for (int i = 0; i < blocks; i++) {
            fed += block;
            up += faster.process(in, block, out, out.length);
            down += slower.process(in, block, out, out.length);
        }
        double extra = fed * DriftResampler.MAX_PPM / 1_000_000.0;
        assertEquals(fed + extra - DriftResampler.LATENCY_FRAMES, up, 3.0);
        assertEquals(fed - extra - DriftResampler.LATENCY_FRAMES, down, 3.0);
    }

    @Test
    public void aMovingRatioDoesNotClick() {
        int block = 256;
        DriftResampler resampler = new DriftResampler(new AudioFormat(48_000, 1), block);
        float[] in = new float[block];
        float[] out = new float[block + 8];
        double previous = 0.0;
        boolean havePrevious = false;
        double ppm = 0.0;
        for (int n = 0; n < 80; n++) {
            ppm += 25.0;
            if (ppm > DriftResampler.MAX_PPM) {
                ppm = -DriftResampler.MAX_PPM;
            }
            resampler.setPpm(ppm);
            for (int i = 0; i < block; i++) {
                double t = (n * block + i) / 48_000.0;
                in[i] = (float) (0.8 * Math.sin(2.0 * Math.PI * 1000.0 * t));
            }
            int produced = resampler.process(in, block, out, out.length);
            for (int i = 0; i < produced; i++) {
                assertTrue(out[i] < 0.95f);
                assertTrue(out[i] > -0.95f);
                if (havePrevious) {
                    assertTrue(Math.abs(out[i] - previous) < 0.25);
                }
                previous = out[i];
                havePrevious = true;
            }
        }
    }

    @Test
    public void clampsAndRejectsABadRatio() {
        DriftResampler resampler = new DriftResampler(AudioFormat.DEFAULT, 32);
        resampler.setPpm(10_000.0);
        assertEquals(DriftResampler.MAX_PPM, resampler.ppm(), 1.0e-6);
        resampler.setPpm(-10_000.0);
        assertEquals(-DriftResampler.MAX_PPM, resampler.ppm(), 1.0e-6);
        assertThrows(IllegalArgumentException.class, () -> {
            resampler.setPpm(Double.NaN);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new DriftResampler(null, 32);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            resampler.process(new float[8], 0, new float[8], -1);
        });
    }
}
