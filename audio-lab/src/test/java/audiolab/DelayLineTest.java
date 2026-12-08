package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    public void silenceNewestClearsOnlyTheUnreadTail() {
        AudioFormat format = new AudioFormat(10, 1);
        DelayLine delay = new DelayLine(format, 0.4);
        float[] fill = new float[] {1f, 2f, 3f, 4f};
        delay.process(fill, 4);
        delay.silenceNewest(2);
        float[] next = new float[] {9f, 9f, 9f, 9f};
        delay.process(next, 4);
        assertEquals(1f, next[0], 0f);
        assertEquals(2f, next[1], 0f);
        assertEquals(0f, next[2], 0f);
        assertEquals(0f, next[3], 0f);
        float[] after = new float[] {0f, 0f, 0f, 0f};
        delay.process(after, 4);
        assertEquals(9f, after[0], 0f);
        assertEquals(9f, after[1], 0f);
        assertEquals(9f, after[2], 0f);
        assertEquals(9f, after[3], 0f);
    }

    @Test
    public void silenceNewestLargerThanTheBufferClearsEverythingBuffered() {
        AudioFormat format = new AudioFormat(10, 2);
        DelayLine delay = new DelayLine(format, 0.3);
        float[] fill = new float[] {0.4f, -0.4f, 0.2f, -0.2f};
        delay.process(fill, 2);
        delay.silenceNewest(100);
        float[] rest = new float[] {0.7f, 0.7f};
        delay.process(rest, 1);
        float[] played = new float[] {0f, 0f, 0f, 0f, 0f, 0f};
        delay.process(played, 3);
        assertEquals(0f, played[0], 0f);
        assertEquals(0f, played[1], 0f);
        assertEquals(0f, played[2], 0f);
        assertEquals(0f, played[3], 0f);
        assertEquals(0.7f, played[4], 0f);
        assertEquals(0.7f, played[5], 0f);
    }

    @Test
    public void defaultDelayIsTwoTenthsOfASecond() {
        DelayLine delay = new DelayLine(AudioFormat.DEFAULT);
        assertEquals(Math.round(AudioFormat.DEFAULT_SAMPLE_RATE * DelayLine.DEFAULT_SECONDS), delay.delayFrames());
        assertEquals(0.2, DelayLine.DEFAULT_SECONDS, 0.0);
    }

    @Test
    public void bypassLeavesTheLiveBlockAndTheStoredAudio() {
        AudioFormat format = new AudioFormat(10, 1);
        DelayLine delay = new DelayLine(format, 0.3);
        float[] first = new float[] {0.5f, 0f, 0f};
        delay.process(first, 1);
        assertEquals(0f, first[0], 0f);
        delay.setBypassed(true);
        assertTrue(delay.bypassed());
        float[] live = new float[] {0.2f, 0.3f};
        delay.process(live, 2);
        assertEquals(0.2f, live[0], 0f);
        assertEquals(0.3f, live[1], 0f);
        delay.setBypassed(false);
        float[] next = new float[] {0f, 0f, 0f};
        delay.process(next, 3);
        assertEquals(0f, next[0], 0f);
        assertEquals(0f, next[1], 0f);
        assertEquals(0.5f, next[2], 0f);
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
        assertThrows(IllegalArgumentException.class, () -> {
            delay.silenceNewest(-1);
        });
    }
}
