package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.sound.sampled.AudioFormat.Encoding;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class JavaSoundFormatTest {
    @Test
    public void s16leIsSignedLittleEndian() {
        javax.sound.sampled.AudioFormat line = JavaSoundFormats.toLineFormat(AudioFormat.DEFAULT, PcmEncoding.S16LE);
        assertEquals(Encoding.PCM_SIGNED, line.getEncoding());
        assertEquals(48_000f, line.getSampleRate(), 0f);
        assertEquals(48_000f, line.getFrameRate(), 0f);
        assertEquals(16, line.getSampleSizeInBits());
        assertEquals(2, line.getChannels());
        assertEquals(4, line.getFrameSize());
        assertFalse(line.isBigEndian());
    }

    @Test
    public void s24leIsPackedSignedLittleEndian() {
        javax.sound.sampled.AudioFormat line = JavaSoundFormats.toLineFormat(AudioFormat.DEFAULT, PcmEncoding.S24LE);
        assertEquals(Encoding.PCM_SIGNED, line.getEncoding());
        assertEquals(24, line.getSampleSizeInBits());
        assertEquals(2, line.getChannels());
        assertEquals(6, line.getFrameSize());
        assertFalse(line.isBigEndian());
        assertEquals(256 * 6, JavaSoundFormats.bufferBytes(AudioFormat.DEFAULT, PcmEncoding.S24LE, 256));
    }

    @Test
    public void s32leIsSigned32BitLittleEndian() {
        javax.sound.sampled.AudioFormat line = JavaSoundFormats.toLineFormat(AudioFormat.DEFAULT, PcmEncoding.S32LE);
        assertEquals(Encoding.PCM_SIGNED, line.getEncoding());
        assertEquals(32, line.getSampleSizeInBits());
        assertEquals(2, line.getChannels());
        assertEquals(8, line.getFrameSize());
        assertFalse(line.isBigEndian());
        assertEquals(256 * 8, JavaSoundFormats.bufferBytes(AudioFormat.DEFAULT, PcmEncoding.S32LE, 256));
    }

    @Test
    public void f32leIsFloatLittleEndian() {
        AudioFormat format = new AudioFormat(44_100, 1);
        javax.sound.sampled.AudioFormat line = JavaSoundFormats.toLineFormat(format, PcmEncoding.F32LE);
        assertEquals(Encoding.PCM_FLOAT, line.getEncoding());
        assertEquals(44_100f, line.getSampleRate(), 0f);
        assertEquals(32, line.getSampleSizeInBits());
        assertEquals(1, line.getChannels());
        assertEquals(4, line.getFrameSize());
        assertFalse(line.isBigEndian());
    }

    @Test
    public void bufferBytesFollowChannelsAndEncoding() {
        assertEquals(1024, JavaSoundFormats.bufferBytes(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256));
        assertEquals(256 * 4, JavaSoundFormats.bufferBytes(new AudioFormat(16_000, 1), PcmEncoding.F32LE, 256));
        assertThrows(IllegalArgumentException.class, () -> {
            JavaSoundFormats.bufferBytes(AudioFormat.DEFAULT, PcmEncoding.S16LE, 0);
        });
    }

    @Test
    public void lineInfoSelectsDirectionWithoutOpeningADevice() {
        DataLine.Info output = JavaSoundFormats.outputInfo(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256);
        DataLine.Info input = JavaSoundFormats.inputInfo(AudioFormat.DEFAULT, PcmEncoding.S16LE, 256);
        assertEquals(SourceDataLine.class, output.getLineClass());
        assertEquals(TargetDataLine.class, input.getLineClass());
        assertEquals(1024, output.getMinBufferSize());
        assertEquals(1024, input.getMinBufferSize());
        assertFalse(output.isFormatSupported(JavaSoundFormats.toLineFormat(new AudioFormat(8_000, 1), PcmEncoding.F32LE)));
    }
}
