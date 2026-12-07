package audiolab;

import javax.sound.sampled.AudioFormat.Encoding;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * Maps the lab's float format onto a Java Sound line format.
 * Lines are little-endian PCM. s16le and s32le are signed integer; f32le is {@link Encoding#PCM_FLOAT}.
 * These methods do not open a device.
 */
public final class JavaSoundFormats {
    private JavaSoundFormats() {
    }

    public static javax.sound.sampled.AudioFormat toLineFormat(AudioFormat format, PcmEncoding encoding) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        Encoding lineEncoding;
        int bits;
        if (encoding == PcmEncoding.S16LE) {
            lineEncoding = Encoding.PCM_SIGNED;
            bits = 16;
        } else if (encoding == PcmEncoding.S24LE) {
            lineEncoding = Encoding.PCM_SIGNED;
            bits = 24;
        } else if (encoding == PcmEncoding.S32LE) {
            lineEncoding = Encoding.PCM_SIGNED;
            bits = 32;
        } else if (encoding == PcmEncoding.F32LE) {
            lineEncoding = Encoding.PCM_FLOAT;
            bits = 32;
        } else {
            throw new IllegalArgumentException("encoding");
        }
        int frameSize = encoding.bytesPerFrame(format.channels());
        float rate = format.sampleRate();
        return new javax.sound.sampled.AudioFormat(lineEncoding, rate, bits, format.channels(), frameSize, rate, false);
    }

    /**
     * Byte size of a line buffer that holds {@code bufferFrames} interleaved frames.
     */
    public static int bufferBytes(AudioFormat format, PcmEncoding encoding, int bufferFrames) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        if (bufferFrames <= 0) {
            throw new IllegalArgumentException("bufferFrames must be positive");
        }
        long bytes = (long) bufferFrames * (long) encoding.bytesPerFrame(format.channels());
        if (bytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("buffer is too large");
        }
        return (int) bytes;
    }

    public static DataLine.Info outputInfo(AudioFormat format, PcmEncoding encoding, int bufferFrames) {
        return new DataLine.Info(SourceDataLine.class, toLineFormat(format, encoding), bufferBytes(format, encoding, bufferFrames));
    }

    public static DataLine.Info inputInfo(AudioFormat format, PcmEncoding encoding, int bufferFrames) {
        return new DataLine.Info(TargetDataLine.class, toLineFormat(format, encoding), bufferBytes(format, encoding, bufferFrames));
    }
}
