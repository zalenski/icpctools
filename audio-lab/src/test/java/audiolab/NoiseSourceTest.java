package audiolab;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class NoiseSourceTest {
    @Test
    public void sameSeedMatchesAndStaysWithinAmplitude() {
        AudioFormat format = AudioFormat.DEFAULT;
        float amplitude = 0.8f;
        int frames = 128;
        float[] first = readAll(new NoiseSource(format, amplitude, 42L, frames), frames);
        float[] second = readAll(new NoiseSource(format, amplitude, 42L, frames), frames);
        float[] other = readAll(new NoiseSource(format, amplitude, 43L, frames), frames);
        assertArrayEquals(first, second, 0f);
        boolean different = false;
        boolean split = false;
        for (int n = 0; n < frames; n++) {
            float left = first[n * 2];
            float right = first[n * 2 + 1];
            assertTrue(Math.abs(left) <= amplitude);
            assertTrue(Math.abs(right) <= amplitude);
            if (left != other[n * 2] || right != other[n * 2 + 1]) {
                different = true;
            }
            if (left != right) {
                split = true;
            }
        }
        assertTrue(different);
        assertTrue(split);
    }

    @Test
    public void zeroAmplitudeIsSilence() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] buffer = readAll(new NoiseSource(format, 0f, 1L, 32), 32);
        for (int i = 0; i < buffer.length; i++) {
            assertEquals(0f, buffer[i], 0f);
        }
    }

    @Test
    public void sequenceContinuesAcrossReadsAndStops() {
        AudioFormat format = AudioFormat.DEFAULT;
        int channels = format.channels();
        int total = 50;
        NoiseSource whole = new NoiseSource(format, 0.7f, 7L, total);
        NoiseSource parts = new NoiseSource(format, 0.7f, 7L, total);
        float[] full = new float[total * channels];
        assertEquals(total, whole.read(full));

        float[] part = new float[20 * channels];
        float[] stitched = new float[total * channels];
        assertEquals(20, parts.read(part));
        System.arraycopy(part, 0, stitched, 0, 20 * channels);
        assertEquals(20, parts.read(part));
        System.arraycopy(part, 0, stitched, 20 * channels, 20 * channels);
        assertEquals(10, parts.read(part));
        System.arraycopy(part, 0, stitched, 40 * channels, 10 * channels);
        assertEquals(-1, parts.read(part));
        assertArrayEquals(full, stitched, 0f);
    }

    @Test
    public void shortReadDoesNotWritePastTheFrameCount() {
        AudioFormat format = AudioFormat.DEFAULT;
        NoiseSource source = new NoiseSource(format, 0.5f, 9L, 3);
        float[] buffer = new float[8 * format.channels()];
        for (int i = 0; i < buffer.length; i++) {
            buffer[i] = 100f;
        }
        assertEquals(3, source.read(buffer));
        for (int i = 0; i < 3 * format.channels(); i++) {
            assertTrue(Math.abs(buffer[i]) <= 0.5f);
        }
        for (int i = 3 * format.channels(); i < buffer.length; i++) {
            assertEquals(100f, buffer[i], 0f);
        }
        buffer[0] = 100f;
        assertEquals(-1, source.read(buffer));
        assertEquals(100f, buffer[0], 0f);
    }

    private static float[] readAll(NoiseSource source, int frames) {
        float[] buffer = new float[frames * source.format().channels()];
        assertEquals(frames, source.read(buffer));
        assertEquals(-1, source.read(buffer));
        return buffer;
    }
}
