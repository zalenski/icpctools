package audiolab;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class ToneSourceTest {
    @Test
    public void frequencyAndAmplitudeMatchASine() {
        AudioFormat format = AudioFormat.DEFAULT;
        float amplitude = 0.5f;
        double frequency = 480.0;
        int frames = 4_800;
        ToneSource source = new ToneSource(format, frequency, amplitude, frames);
        float[] buffer = new float[frames * format.channels()];
        assertEquals(frames, source.read(buffer));
        for (int n = 0; n < frames; n++) {
            float expected = (float) (amplitude * Math.sin((Math.PI * 2.0 * frequency * n) / format.sampleRate()));
            assertEquals(expected, buffer[n * 2], 1.0e-4f);
            assertEquals(expected, buffer[n * 2 + 1], 1.0e-4f);
        }
        assertEquals(amplitude, buffer[25 * 2], 1.0e-4f);
        assertEquals(amplitude, buffer[25 * 2 + 1], 1.0e-4f);
        assertEquals(-1, source.read(buffer));
    }

    @Test
    public void honorsSampleRateAndChannelCount() {
        AudioFormat format = new AudioFormat(16_000, 1);
        float amplitude = 0.25f;
        ToneSource source = new ToneSource(format, 800.0, amplitude, 20);
        float[] buffer = new float[20];
        assertEquals(20, source.read(buffer));
        for (int n = 0; n < 20; n++) {
            float expected = (float) (amplitude * Math.sin((Math.PI * 2.0 * 800.0 * n) / 16_000.0));
            assertEquals(expected, buffer[n], 1.0e-4f);
        }
        assertEquals(amplitude, buffer[5], 1.0e-4f);
        assertEquals(-1, source.read(buffer));
    }

    @Test
    public void phaseContinuesAcrossReads() {
        AudioFormat format = AudioFormat.DEFAULT;
        int channels = format.channels();
        int total = 200;
        ToneSource whole = new ToneSource(format, 997.0, 0.8f, total);
        ToneSource chunked = new ToneSource(format, 997.0, 0.8f, total);
        float[] full = new float[total * channels];
        assertEquals(total, whole.read(full));

        float[] part = new float[64 * channels];
        float[] stitched = new float[total * channels];
        assertEquals(64, chunked.read(part));
        System.arraycopy(part, 0, stitched, 0, 64 * channels);
        assertEquals(64, chunked.read(part));
        System.arraycopy(part, 0, stitched, 64 * channels, 64 * channels);
        assertEquals(64, chunked.read(part));
        System.arraycopy(part, 0, stitched, 128 * channels, 64 * channels);
        assertEquals(8, chunked.read(part));
        System.arraycopy(part, 0, stitched, 192 * channels, 8 * channels);
        assertEquals(-1, chunked.read(part));
        assertArrayEquals(full, stitched, 0f);
        assertEquals(-1, whole.read(full));
    }

    @Test
    public void stopsAtFrameCountWithoutWritingPastTheBlock() {
        AudioFormat format = AudioFormat.DEFAULT;
        ToneSource source = new ToneSource(format, 480.0, 0.5f, 3);
        float[] buffer = new float[8 * format.channels()];
        for (int i = 0; i < buffer.length; i++) {
            buffer[i] = 4f;
        }
        assertEquals(3, source.read(buffer));
        for (int i = 3 * format.channels(); i < buffer.length; i++) {
            assertEquals(4f, buffer[i], 0f);
        }
        buffer[0] = 4f;
        assertEquals(-1, source.read(buffer));
        assertEquals(4f, buffer[0], 0f);
    }

    @Test
    public void readRejectsABufferThatIsNotAWholeNumberOfFrames() {
        ToneSource source = new ToneSource(AudioFormat.DEFAULT, 440.0, 0.2f, 8);
        assertThrows(IllegalArgumentException.class, () -> {
            source.read(new float[3]);
        });
    }
}
