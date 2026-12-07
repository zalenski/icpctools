package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
public class AudioProcessTest {
    @Test
    public void commandBuildersCarryFormatFlags() {
        assertEquals(List.of("shairport-sync", "-o", "stdout"), AudioProcess.shairportStdout());
        assertEquals(
                List.of("pw-play", "--raw", "--format", "s16", "--rate", "48000", "--channels", "2", "-"),
                AudioProcess.pwPlay(AudioFormat.DEFAULT, PcmEncoding.S16LE));
        assertEquals(
                List.of("pw-play", "--raw", "--format", "s24", "--rate", "48000", "--channels", "2", "-"),
                AudioProcess.pwPlay(AudioFormat.DEFAULT, PcmEncoding.S24LE));
        assertEquals(
                List.of("pw-play", "--raw", "--format", "s32", "--rate", "48000", "--channels", "2", "-"),
                AudioProcess.pwPlay(AudioFormat.DEFAULT, PcmEncoding.S32LE));
        assertEquals(
                List.of("pw-play", "--raw", "--format", "f32", "--rate", "44100", "--channels", "1", "-"),
                AudioProcess.pwPlay(new AudioFormat(44_100, 1), PcmEncoding.F32LE));
        assertEquals(
                List.of("pw-play", "--raw", "--format", "s32", "--rate", "48000", "--channels", "2", "--target", "bluez_output.Left", "-"),
                AudioProcess.pwPlay(AudioFormat.DEFAULT, PcmEncoding.S32LE, "bluez_output.Left"));
    }

    @Test
    public void catPassesPcmAndShutsDownCleanly() {
        assumeTrue(AudioProcess.commandOnPath("cat"), "cat is not on PATH");
        AudioFormat format = new AudioFormat(22_050, 2);
        float[] input = new float[] {0f, -0.25f, 0.5f, 1f, -1f, 0.125f};
        int frames = input.length / format.channels();
        AudioProcess cat = AudioProcess.start(
                List.of("cat"),
                format,
                PcmEncoding.F32LE,
                16,
                AudioProcess.StderrMode.DRAIN);
        try {
            cat.sink().write(input, frames);
            cat.sink().close();
            float[] output = new float[input.length];
            assertEquals(frames, cat.source().read(output));
            for (int i = 0; i < input.length; i++) {
                assertEquals(input[i], output[i], 0f);
            }
            output[0] = 4f;
            assertEquals(-1, cat.source().read(output));
            assertEquals(4f, output[0], 0f);
        } finally {
            cat.close();
        }
        assertFalse(cat.process().isAlive());
        assertEquals(0, cat.exitCode());
    }

    @Test
    public void catWithInheritedStderrExits() {
        assumeTrue(AudioProcess.commandOnPath("cat"), "cat is not on PATH");
        AudioFormat format = new AudioFormat(48_000, 1);
        AudioProcess cat = AudioProcess.start(
                List.of("cat"),
                format,
                PcmEncoding.S16LE,
                8,
                AudioProcess.StderrMode.INHERIT);
        try {
            cat.sink().write(new float[] {0f, 1f, -1f}, 3);
            cat.sink().close();
            float[] output = new float[3];
            assertEquals(3, cat.source().read(output));
            assertEquals(0f, output[0], 0f);
            assertEquals(1f, output[1], 0f);
            assertEquals(-1f, output[2], 0f);
            assertEquals(-1, cat.source().read(output));
        } finally {
            cat.close();
        }
        assertFalse(cat.process().isAlive());
        assertEquals(0, cat.exitCode());
    }
}
