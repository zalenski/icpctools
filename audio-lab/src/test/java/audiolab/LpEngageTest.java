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
    public void startsDryThenFadesInAndStopsOnlyWhenTheChainIsGone() {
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
        lp.process(block, 256);
        assertFalse(lp.wanted());
        assertFalse(lp.engaged());
        assertEquals(0, calls[0]);
        assertEquals(0f, block[0], 0f);
        assertEquals(0, edges[0]);

        lp.setWanted(true);
        lp.process(block, 256);
        assertTrue(lp.engaged());
        assertEquals(1, calls[0]);
        assertTrue(block[0] > 0.05f);
        assertTrue(block[0] < 1f);
        assertEquals(1, edges[0]);

        int during = calls[0];
        lp.setWanted(false);
        boolean heardWhileLeaving = false;
        for (int i = 0; i < 400; i++) {
            if (lp.engaged()) {
                heardWhileLeaving = true;
            }
            lp.process(block, 256);
            if (!lp.engaged()) {
                break;
            }
        }
        assertTrue(heardWhileLeaving);
        assertFalse(lp.engaged());
        assertTrue(calls[0] > during);
        int stopped = calls[0];
        block[0] = 0.25f;
        lp.process(block, 256);
        assertEquals(stopped, calls[0]);
        assertEquals(0.25f, block[0], 0f);
        assertEquals(2, edges[0]);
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
        LpEngage lp = new LpEngage(AudioFormat.DEFAULT, chain, 4);
        assertThrows(IllegalArgumentException.class, () -> {
            lp.process(new float[2], 8);
        });
    }
}
