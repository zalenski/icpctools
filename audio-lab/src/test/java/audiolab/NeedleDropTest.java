package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
public class NeedleDropTest {
    @Test
    public void renderFadesTheThumpAndCrackle() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] rendered = NeedleDrop.render(format);
        int frames = NeedleDrop.frameCount(format);
        assertEquals(format.sampleCount(frames), rendered.length);
        int window = format.sampleRate() / 20;
        double head = meanAbs(rendered, 0, window, format.channels());
        double tail = meanAbs(rendered, frames - window, window, format.channels());
        assertTrue(head > 0.05, "thump was silent");
        assertTrue(head > tail * 5.0, "needle drop did not fade");
        for (int i = 0; i < rendered.length; i++) {
            assertTrue(Float.isFinite(rendered[i]));
        }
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
