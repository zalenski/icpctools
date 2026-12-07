package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class NeedleGateTest {
    @Test
    public void needleUpIsSilenceAndSkipsTheChain() {
        int[] calls = new int[1];
        NeedleGate gate = new NeedleGate(AudioFormat.DEFAULT, (buffer, frames) -> {
            calls[0]++;
            buffer[0] = 1f;
        });
        float[] block = new float[] {0.5f, -0.25f, 0.5f, -0.25f, 0.8f, -0.8f};
        gate.process(block, 2);
        assertFalse(gate.down());
        assertEquals(0, calls[0]);
        assertEquals(0f, block[0], 0f);
        assertEquals(0f, block[1], 0f);
        assertEquals(0f, block[2], 0f);
        assertEquals(0f, block[3], 0f);
        assertEquals(0.8f, block[4], 0f);
        assertEquals(-0.8f, block[5], 0f);
    }

    @Test
    public void needleDownRunsTheChainAndLiftSilencesAgain() {
        int[] calls = new int[1];
        NeedleGate gate = new NeedleGate(new AudioFormat(48_000, 1), (buffer, frames) -> {
            calls[0]++;
            buffer[0] = 0.4f;
        });
        float[] block = new float[] {0.2f, 0.9f};
        gate.setDown(true);
        gate.process(block, 1);
        assertTrue(gate.down());
        assertEquals(1, calls[0]);
        assertEquals(0.4f, block[0], 0f);
        assertEquals(0.9f, block[1], 0f);
        gate.setDown(false);
        block[0] = 0.2f;
        gate.process(block, 1);
        assertEquals(1, calls[0]);
        assertEquals(0f, block[0], 0f);
        assertEquals(0.9f, block[1], 0f);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new NeedleGate(null, (buffer, frames) -> {
            });
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new NeedleGate(AudioFormat.DEFAULT, null);
        });
        NeedleGate gate = new NeedleGate(AudioFormat.DEFAULT, (buffer, frames) -> {
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gate.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gate.process(new float[2], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gate.process(new float[2], 2);
        });
    }
}
