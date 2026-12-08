package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class LpEngageTest {
    @Test
    public void offKeepsTheInputAndOnIsTheChainOnTheNextBlock() {
        int[] calls = new int[1];
        int[] edges = new int[1];
        AudioFormat format = new AudioFormat(48_000, 1);
        LpEngage lp = new LpEngage(format, (buffer, frames) -> {
            calls[0]++;
            for (int i = 0; i < frames; i++) {
                buffer[i] = 1f;
            }
        }, 256);
        lp.onEngaged(() -> {
            edges[0]++;
        });
        float[] block = new float[256];
        block[0] = 0.25f;
        lp.process(block, 256);
        assertFalse(lp.wanted());
        assertFalse(lp.engaged());
        assertEquals(1, calls[0]);
        assertEquals(0.25f, block[0], 0f);
        assertEquals(0, edges[0]);

        lp.setWanted(true);
        block[0] = 0.25f;
        lp.process(block, 256);
        assertTrue(lp.engaged());
        assertEquals(1f, block[0], 0f);
        assertEquals(1, edges[0]);

        lp.setWanted(false);
        block[0] = 0.25f;
        lp.process(block, 256);
        assertFalse(lp.engaged());
        assertEquals(0.25f, block[0], 0f);
        assertEquals(2, edges[0]);
    }

    @Test
    public void checkboxFadesAndTheNeedleSwitchDoesNot() {
        AudioFormat format = new AudioFormat(8_000, 1);
        LpEngage lp = new LpEngage(format, (buffer, frames) -> {
            for (int i = 0; i < frames; i++) {
                buffer[i] = 1f;
            }
        }, 64);
        float[] block = new float[64];
        lp.fadeWanted(true);
        lp.process(block, 64);
        int fade = (int) Math.round(format.sampleRate() * LpEngage.FADE_SECONDS);
        assertEquals(0f, block[0], 0f);
        assertTrue(block[fade / 2] > 0.2f);
        assertTrue(block[fade / 2] < 0.8f);
        assertEquals(1f, block[fade - 1], 0f);
        assertEquals(1f, block[fade], 0f);
        assertTrue(lp.engaged());
        for (int i = 0; i < block.length; i++) {
            block[i] = 0.25f;
        }
        lp.setWanted(false);
        lp.process(block, 64);
        assertEquals(0.25f, block[0], 0f);
        assertEquals(0.25f, block[fade / 2], 0f);
        assertFalse(lp.engaged());
    }

    @Test
    public void theDryPathMatchesTheChainDelay() {
        AudioFormat format = new AudioFormat(8_000, 1);
        int latency = 5;
        LpEngage lp = new LpEngage(format, (buffer, frames) -> {
            for (int i = frames - 1; i >= 0; i--) {
                float sample = 0f;
                if (i >= latency) {
                    sample = buffer[i - latency];
                }
                buffer[i] = sample;
            }
        }, 16, latency);
        float[] off = impulse();
        lp.process(off, off.length);
        lp.setWanted(true);
        float[] on = impulse();
        LpEngage engaged = new LpEngage(format, (buffer, frames) -> {
            for (int i = frames - 1; i >= 0; i--) {
                float sample = 0f;
                if (i >= latency) {
                    sample = buffer[i - latency];
                }
                buffer[i] = sample;
            }
        }, 16, latency);
        engaged.setWanted(true);
        engaged.process(on, on.length);
        assertEquals(latency, peak(off));
        assertEquals(peak(off), peak(on));
    }

    @Test
    public void rejectsBadArguments() {
        Processor chain = (buffer, frames) -> {
        };
        assertThrows(IllegalArgumentException.class, () -> {
            new LpEngage(null, chain, 8);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new LpEngage(AudioFormat.DEFAULT, null, 8);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new LpEngage(AudioFormat.DEFAULT, chain, 4, -1);
        });
        LpEngage lp = new LpEngage(AudioFormat.DEFAULT, chain, 4);
        assertThrows(IllegalArgumentException.class, () -> {
            lp.process(new float[2], 8);
        });
    }

    private static float[] impulse() {
        float[] block = new float[16];
        block[0] = 1f;
        return block;
    }

    private static int peak(float[] block) {
        int at = -1;
        for (int i = 0; i < block.length; i++) {
            if (block[i] == 1f) {
                if (at >= 0) {
                    return -2;
                }
                at = i;
            }
        }
        return at;
    }
}
