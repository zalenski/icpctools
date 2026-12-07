package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DelayLineTest {
    @Test
    public void delaysByTheConfiguredFramesAndKeepsTheTail() {
        AudioFormat format = new AudioFormat(10, 1);
        DelayLine delay = new DelayLine(format, 0.3);
        assertEquals(3, delay.delayFrames());
        float[] block = new float[] {0.5f, -0.25f, 0.125f, 0.8f};
        delay.process(block, 3);
        assertEquals(0f, block[0], 0f);
        assertEquals(0f, block[1], 0f);
        assertEquals(0f, block[2], 0f);
        assertEquals(0.8f, block[3], 0f);
        float[] next = new float[] {0f, 0f, 0f};
        delay.process(next, 3);
        assertEquals(0.5f, next[0], 0f);
        assertEquals(-0.25f, next[1], 0f);
        assertEquals(0.125f, next[2], 0f);
    }

    @Test
    public void flushDropsAudioThatHasNotPlayed() {
        AudioFormat format = new AudioFormat(8, 2);
        DelayLine delay = new DelayLine(format, 0.5);
        float[] block = new float[] {0.4f, -0.4f, 0.2f, -0.2f};
        delay.process(block, 2);
        assertEquals(0f, block[0], 0f);
        assertEquals(0f, block[2], 0f);
        delay.flush();
        float[] after = new float[] {0.1f, 0.1f, 0.3f, 0.3f, 9f};
        delay.process(after, 2);
        assertEquals(0f, after[0], 0f);
        assertEquals(0f, after[1], 0f);
        assertEquals(0f, after[2], 0f);
        assertEquals(0f, after[3], 0f);
        assertEquals(9f, after[4], 0f);
    }

    @Test
    public void defaultDelayIsThreeTenthsOfASecond() {
        DelayLine delay = new DelayLine(AudioFormat.DEFAULT);
        assertEquals(Math.round(AudioFormat.DEFAULT_SAMPLE_RATE * DelayLine.DEFAULT_SECONDS), delay.delayFrames());
        assertEquals(0.3, DelayLine.DEFAULT_SECONDS, 0.0);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new DelayLine(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new DelayLine(AudioFormat.DEFAULT, 0.0);
        });
        DelayLine delay = new DelayLine(new AudioFormat(10, 1), 0.2);
        assertThrows(IllegalArgumentException.class, () -> {
            delay.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            delay.process(new float[1], 2);
        });
    }
}
