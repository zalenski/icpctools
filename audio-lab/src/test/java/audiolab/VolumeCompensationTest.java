package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VolumeCompensationTest {
    private static final AudioFormat FORMAT = new AudioFormat(8_000, 1);

    @Test
    public void unityLeavesAnAddedEffectAtFullLevel() {
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Add(0.2f), 1.0, 0.0);
        float[] block = new float[] {0.25f, -0.5f};
        gain.process(block, 2);
        assertEquals(0.45f, block[0], 1.0e-5f);
        assertEquals(-0.3f, block[1], 1.0e-5f);
    }

    @Test
    public void preGainRestoresTheInputAndPostGainScalesTheEffect() {
        Probe probe = new Probe(0.2f);
        VolumeCompensation gain = new VolumeCompensation(FORMAT, probe, 0.5, 0.0);
        float[] block = new float[] {0.1f, -0.2f};
        gain.process(block, 2);
        assertEquals(0.2f, probe.seen[0], 1.0e-5f);
        assertEquals(-0.4f, probe.seen[1], 1.0e-5f);
        assertEquals(0.1f + (0.2f * 0.5f), block[0], 1.0e-5f);
        assertEquals(-0.2f + (0.2f * 0.5f), block[1], 1.0e-5f);
    }

    @Test
    public void identityChainPassesTheCapturedLevelThrough() {
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Add(0.0f), 0.25, 0.0);
        float[] block = new float[] {0.2f, -0.05f, 0.0f};
        gain.process(block, 3);
        assertEquals(0.2f, block[0], 1.0e-5f);
        assertEquals(-0.05f, block[1], 1.0e-5f);
        assertEquals(0.0f, block[2], 1.0e-5f);
    }

    @Test
    public void belowTheFloorIsSilenceAndDoesNotBoost() {
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Guard(), 0.005, 0.0);
        float[] block = new float[] {0.02f, -0.5f, 0.8f};
        gain.process(block, 3);
        assertEquals(0.0f, block[0], 0.0f);
        assertEquals(0.0f, block[1], 0.0f);
        assertEquals(0.0f, block[2], 0.0f);
        gain.snapVolume(0.0);
        block[0] = 0.4f;
        gain.process(block, 1);
        assertEquals(0.0f, block[0], 0.0f);
    }

    @Test
    public void theFloorStillCompensates() {
        Probe probe = new Probe(0.0f);
        VolumeCompensation gain = new VolumeCompensation(FORMAT, probe, VolumeCompensation.MIN_VOLUME, 0.0);
        float[] block = new float[] {0.01f};
        gain.process(block, 1);
        assertEquals(1.0f, probe.seen[0], 1.0e-4f);
        assertEquals(0.01f, block[0], 1.0e-5f);
    }

    @Test
    public void smoothingDoesNotJumpToTheNewTarget() {
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Replace(1.0f), 1.0, 1.0);
        gain.setVolume(0.0);
        float[] block = new float[] {0.0f};
        gain.process(block, 1);
        assertTrue(block[0] > 0.9f);
        assertTrue(block[0] < 1.0f);
        assertEquals(0.0, gain.volume(), 0.0);
    }

    @Test
    public void snapVolumeAppliesBeforeTheNextBlock() {
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Replace(1.0f), 1.0, 10.0);
        gain.snapVolume(0.25);
        float[] block = new float[] {0.3f};
        gain.process(block, 1);
        assertEquals(0.25f, block[0], 1.0e-5f);
        assertEquals(0.25, gain.volume(), 0.0);
    }

    @Test
    public void setVolumeIsWhatTheNextSnappedBlockUses() {
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Replace(1.0f), 1.0, 0.0);
        gain.setVolume(0.4);
        float[] block = new float[] {9.0f};
        gain.process(block, 1);
        assertEquals(0.4f, block[0], 1.0e-5f);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VolumeCompensation(null, new Add(0.0f));
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VolumeCompensation(FORMAT, null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new VolumeCompensation(FORMAT, new Add(0.0f), 1.5, 0.0);
        });
        VolumeCompensation gain = new VolumeCompensation(FORMAT, new Add(0.0f));
        assertThrows(IllegalArgumentException.class, () -> {
            gain.setVolume(Double.NaN);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gain.snapVolume(-0.01);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gain.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gain.process(new float[1], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            gain.process(new float[1], 2);
        });
        float[] untouched = new float[] {0.5f};
        gain.process(untouched, 0);
        assertEquals(0.5f, untouched[0], 0.0f);
    }

    private static final class Add implements Processor {
        private final float amount;

        private Add(float amount) {
            this.amount = amount;
        }

        @Override
        public void process(float[] buffer, int frames) {
            int count = frames;
            for (int i = 0; i < count; i++) {
                buffer[i] += amount;
            }
        }
    }

    private static final class Replace implements Processor {
        private final float value;

        private Replace(float value) {
            this.value = value;
        }

        @Override
        public void process(float[] buffer, int frames) {
            for (int i = 0; i < frames; i++) {
                buffer[i] = value;
            }
        }
    }

    /**
     * Fails if a quiet input was boosted before the chain. Writes a loud constant so a
     * missing output mute cannot hide the boost.
     */
    private static final class Guard implements Processor {
        @Override
        public void process(float[] buffer, int frames) {
            for (int i = 0; i < frames; i++) {
                if (buffer[i] > 1.0f || buffer[i] < -1.0f) {
                    throw new IllegalStateException("boosted");
                }
                buffer[i] = 5.0f;
            }
        }
    }

    private static final class Probe implements Processor {
        private final float amount;
        private float[] seen = new float[0];

        private Probe(float amount) {
            this.amount = amount;
        }

        @Override
        public void process(float[] buffer, int frames) {
            seen = new float[frames];
            for (int i = 0; i < frames; i++) {
                seen[i] = buffer[i];
                buffer[i] += amount;
            }
        }
    }
}
