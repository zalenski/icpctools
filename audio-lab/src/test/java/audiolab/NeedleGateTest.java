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
    public void needleUpPassesAudioAndRunsTheChain() {
        int[] calls = new int[1];
        int[] standby = new int[1];
        NeedleGate gate = new NeedleGate(AudioFormat.DEFAULT, (buffer, frames) -> {
            calls[0]++;
            buffer[0] = buffer[0] + 0.25f;
        });
        gate.onStandby(() -> {
            standby[0]++;
        });
        float[] block = new float[] {0.5f, -0.25f, 0.5f, -0.25f, 0.8f, -0.8f};
        gate.process(block, 2);
        gate.process(block, 2);
        assertFalse(gate.down());
        assertEquals(2, calls[0]);
        assertEquals(1, standby[0]);
        assertEquals(1.0f, block[0], 0f);
        assertEquals(-0.25f, block[1], 0f);
        assertEquals(0.5f, block[2], 0f);
        assertEquals(-0.25f, block[3], 0f);
        assertEquals(0.8f, block[4], 0f);
        assertEquals(-0.8f, block[5], 0f);
    }

    @Test
    public void needleDownRunsTheChainAndLiftDoesNotCut() {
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
        assertEquals(2, calls[0]);
        assertEquals(0.4f, block[0], 1.0e-5f);
        assertEquals(0.9f, block[1], 0f);
    }

    @Test
    public void liftFadesToSilenceWithoutAStep() {
        AudioFormat format = new AudioFormat(48_000, 1);
        int[] calls = new int[1];
        int[] settled = new int[1];
        NeedleGate gate = new NeedleGate(format, (buffer, frames) -> {
            calls[0]++;
            for (int i = 0; i < frames; i++) {
                buffer[i] = 0.5f;
            }
        });
        gate.follow(new SmoothedParameter(0.5, format.sampleRate(), 0.0));
        gate.afterLift(() -> {
            settled[0]++;
        });
        float[] lift = NeedleDrop.renderLift(format);
        int fade = (int) Math.round(format.sampleRate() * NeedleGate.FADE_SECONDS);
        int liftFrames = NeedleDrop.liftFrameCount(format);
        int block = 64;
        float[] audio = new float[block];
        gate.setDown(true);
        gate.process(audio, block);
        assertEquals(0.5f, audio[block - 1], 0f);
        float before = audio[block - 1];
        int playing = calls[0];
        gate.setDown(false);
        float[] heard = new float[liftFrames];
        int filled = 0;
        while (filled < heard.length) {
            gate.process(audio, block);
            int count = block;
            if (count > heard.length - filled) {
                count = heard.length - filled;
            }
            System.arraycopy(audio, 0, heard, filled, count);
            filled += count;
        }
        assertEquals(before, heard[0], 1.0e-5f);
        assertTrue(Math.abs(heard[1] - heard[0]) < 0.02f);
        assertEquals(lift[fade - 1] * 0.5f, heard[fade - 1], 1.0e-5f);
        int mid = fade + ((liftFrames - fade) / 2);
        assertEquals(lift[mid] * 0.5f, heard[mid], 1.0e-5f);
        assertEquals(lift[liftFrames - 1] * 0.5f, heard[liftFrames - 1], 1.0e-5f);
        assertTrue(calls[0] > playing);
        int quiet = calls[0];
        int[] standby = new int[1];
        gate.onStandby(() -> {
            standby[0]++;
        });
        gate.process(audio, block);
        assertTrue(calls[0] > quiet);
        assertEquals(1, standby[0]);
        assertEquals(0.5f, audio[0], 1.0e-5f);
        gate.process(audio, block);
        assertEquals(1, standby[0]);
        assertEquals(1, settled[0]);
        assertTrue(NeedleGate.FADE_SECONDS >= 0.020);
        assertTrue(NeedleGate.FADE_SECONDS <= 0.050);
    }

    @Test
    public void liftNotifiesOnceBeforeTheChain() {
        int[] lifts = new int[1];
        int[] seen = new int[1];
        NeedleGate gate = new NeedleGate(new AudioFormat(48_000, 1), (buffer, frames) -> {
            seen[0] = lifts[0];
        });
        gate.onLift(() -> {
            lifts[0]++;
        });
        float[] block = new float[8];
        gate.setDown(true);
        gate.process(block, 8);
        assertEquals(0, lifts[0]);
        gate.setDown(false);
        gate.process(block, 8);
        assertEquals(1, lifts[0]);
        assertEquals(1, seen[0]);
        gate.process(block, 8);
        assertEquals(1, lifts[0]);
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
        assertThrows(IllegalArgumentException.class, () -> {
            gate.onLift(null);
        });
    }
}
