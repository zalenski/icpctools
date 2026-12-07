package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.abort;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Device tests. Format conversion and mixer selection are covered without hardware.
 * Opening a real line is skipped when this machine has no matching device.
 */
@Timeout(5)
public class JavaSoundLineTest {
    @Test
    public void unknownMixerFailsBeforeOpeningADevice() {
        assertThrows(IllegalArgumentException.class, () -> {
            new JavaSoundSink(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256, "audio-lab-missing-mixer");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new JavaSoundSource(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256, "audio-lab-missing-mixer");
        });
    }

    @Test
    public void writesSilenceWhenAnOutputLineExists() {
        JavaSoundSink sink;
        try {
            sink = new JavaSoundSink(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256, null);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            abort("no output line");
            return;
        }
        try {
            float[] silence = new float[AudioFormat.DEFAULT.sampleCount(32)];
            sink.write(silence, 32);
            assertEquals(32L, sink.framesWritten());
            assertTrue(sink.framesPlayed() >= 0L);
        } finally {
            sink.close();
        }
    }

    @Test
    public void readsWhenAnInputLineExists() {
        JavaSoundSource source;
        try {
            source = new JavaSoundSource(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256, null);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            abort("no input line");
            return;
        }
        try {
            float[] block = new float[AudioFormat.DEFAULT.sampleCount(32)];
            int frames = source.read(block);
            if (frames < 0) {
                abort("input line produced no frames");
            }
            assertEquals(frames, source.framesRead());
        } finally {
            source.close();
        }
    }
}
