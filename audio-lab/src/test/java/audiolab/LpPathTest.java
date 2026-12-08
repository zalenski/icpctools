package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Standby and the vinyl chain share one delay, so a switch does not repeat a stretch
 * and the needle drop is still in the output.
 */
@Timeout(5)
public class LpPathTest {
    @Test
    public void standbyAndLpHaveTheSameLatency() {
        int off = peakIndex(false);
        int on = peakIndex(true);
        assertTrue(off > 0);
        assertEquals(off, on);
    }

    @Test
    public void switchingDoesNotRepeatOrSkip() {
        AudioFormat format = new AudioFormat(8_000, 1);
        VinylWowFlutter wow = new VinylWowFlutter(format, 0.0, 0.0, 0.0);
        Path path = path(format, wow);
        int latency = wow.baseDelayFrames() + path.delay.delayFrames();
        int frames = latency + 400;
        float[] input = new float[frames];
        for (int i = 0; i < frames; i++) {
            input[i] = i + 1f;
        }
        float[] output = run(path, input, latency);
        for (int i = 0; i < frames; i++) {
            float expect = 0f;
            if (i >= latency) {
                expect = input[i - latency];
            }
            assertEquals(expect, output[i], 0f);
        }
    }

    @Test
    public void theDropIsPresentOnceAtTheSameDelay() {
        AudioFormat format = new AudioFormat(8_000, 1);
        VinylWowFlutter wow = new VinylWowFlutter(format, 0.0, 0.0, 0.0);
        Path plain = path(format, wow);
        int latency = wow.baseDelayFrames() + plain.delay.delayFrames();
        int frames = latency + 32;
        float[] impulse = new float[frames];
        impulse[0] = 1f;
        float[] delayed = run(plain, impulse, -1);
        assertEquals(1, count(delayed, 1f));
        assertEquals(latency, indexOf(delayed, 1f));

        Path dropped = path(format, new VinylWowFlutter(format, 0.0, 0.0, 0.0));
        float[] withDrop = runDrop(dropped, frames, latency);
        assertEquals(1, count(withDrop, 1f));
        assertEquals(latency, indexOf(withDrop, 1f));
    }

    private static int peakIndex(boolean wanted) {
        AudioFormat format = new AudioFormat(8_000, 1);
        VinylWowFlutter wow = new VinylWowFlutter(format, 0.0, 0.0, 0.0);
        Path path = path(format, wow);
        if (wanted) {
            path.lp.setWanted(true);
            path.gate.setDown(true);
        }
        int frames = wow.baseDelayFrames() + path.delay.delayFrames() + 8;
        float[] input = new float[frames];
        input[0] = 1f;
        float[] output = run(path, input, -1);
        return indexOf(output, 1f);
    }

    /**
     * @param switchAt frame at which LP turns on. Negative keeps the starting state.
     */
    private static float[] run(Path path, float[] input, int switchAt) {
        int block = 32;
        float[] output = new float[input.length];
        float[] chunk = new float[block];
        int offset = 0;
        while (offset < input.length) {
            int count = block;
            if (count > input.length - offset) {
                count = input.length - offset;
            }
            if (switchAt >= offset && switchAt < offset + count) {
                path.lp.setWanted(true);
            }
            for (int i = 0; i < count; i++) {
                chunk[i] = input[offset + i];
            }
            path.gate.process(chunk, count);
            System.arraycopy(chunk, 0, output, offset, count);
            offset += count;
        }
        return output;
    }

    private static float[] runDrop(Path path, int frames, int latency) {
        int block = 32;
        float[] output = new float[frames];
        float[] chunk = new float[block];
        int offset = 0;
        boolean armed = false;
        while (offset < frames) {
            int count = block;
            if (count > frames - offset) {
                count = frames - offset;
            }
            for (int i = 0; i < count; i++) {
                chunk[i] = 0f;
            }
            if (!armed && offset == 0) {
                path.lp.setWanted(true);
                path.gate.setDown(true);
                chunk[0] = 1f;
                armed = true;
            }
            path.gate.process(chunk, count);
            System.arraycopy(chunk, 0, output, offset, count);
            offset += count;
        }
        assertTrue(latency > 0);
        return output;
    }

    private static Path path(AudioFormat format, VinylWowFlutter wow) {
        LpEngage lp = new LpEngage(format, wow, 64, wow.baseDelayFrames());
        DelayLine delay = new DelayLine(format, 0.05);
        NeedleGate gate = new NeedleGate(format, new ProcessorChain(lp, delay));
        gate.onStandby(() -> {
            lp.setWanted(false);
        });
        return new Path(lp, delay, gate);
    }

    private static int indexOf(float[] samples, float value) {
        for (int i = 0; i < samples.length; i++) {
            if (samples[i] == value) {
                return i;
            }
        }
        return -1;
    }

    private static int count(float[] samples, float value) {
        int found = 0;
        for (int i = 0; i < samples.length; i++) {
            if (samples[i] == value) {
                found++;
            }
        }
        return found;
    }

    private static final class Path {
        private final LpEngage lp;
        private final DelayLine delay;
        private final NeedleGate gate;

        private Path(LpEngage lp, DelayLine delay, NeedleGate gate) {
            this.lp = lp;
            this.delay = delay;
            this.gate = gate;
        }
    }
}
