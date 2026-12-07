package audiolab;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class StreamPcmTest {
    @Test
    public void s16RoundTripClipsAndKeepsTheFrame() {
        AudioFormat format = new AudioFormat(48_000, 2);
        float[] input = new float[] {2.0f, 0.25f, -2.0f, -1.0f, 0.0f, 1.0f, Float.POSITIVE_INFINITY, 0.5f};
        byte[] encoded = encode(format, PcmEncoding.S16LE, input, 4);
        assertEquals(16, encoded.length);
        assertEquals(32767, Pcm.floatToS16(2.0f));
        assertEquals(-32767, Pcm.floatToS16(-2.0f));
        assertEquals(32767, Pcm.floatToS16(Float.POSITIVE_INFINITY));
        assertEquals(-32767, Pcm.floatToS16(Float.NEGATIVE_INFINITY));
        assertEquals((byte) 0xff, encoded[0]);
        assertEquals((byte) 0x7f, encoded[1]);
        assertEquals(code(encoded, 2), Pcm.floatToS16(0.25f));
        assertEquals(code(encoded, 4), -32767);
        assertEquals(16384, Pcm.floatToS16(0.5f));
        assertEquals(code(encoded, 14), 16384);

        float[] output = new float[input.length];
        for (int i = 0; i < output.length; i++) {
            output[i] = 9f;
        }
        StreamSource source = new StreamSource(format, PcmEncoding.S16LE, new ByteArrayInputStream(encoded), 8);
        assertEquals(4, source.read(output));
        assertEquals(1.0f, output[0], 0f);
        assertEquals(Pcm.floatToS16(0.25f) / 32767.0f, output[1], 0f);
        assertEquals(-1.0f, output[2], 0f);
        assertEquals(-1.0f, output[3], 0f);
        assertEquals(0.0f, output[4], 0f);
        assertEquals(1.0f, output[5], 0f);
        assertEquals(1.0f, output[6], 0f);
        assertEquals(16384 / 32767.0f, output[7], 0f);
        output[0] = 9f;
        assertEquals(-1, source.read(output));
        assertEquals(9f, output[0], 0f);
        source.close();
    }

    @Test
    public void s24RoundTripUsesThreeLittleEndianBytes() {
        AudioFormat format = new AudioFormat(48_000, 1);
        float[] input = new float[] {1.0f, -1.0f, 0.5f, 0.0f, 2.0f, -2.0f};
        assertEquals(8388607, Pcm.floatToS24(1.0f));
        assertEquals(8388607, Pcm.floatToS24(2.0f));
        assertEquals(-8388607, Pcm.floatToS24(-1.0f));
        assertEquals(-8388607, Pcm.floatToS24(-2.0f));
        assertEquals(0, Pcm.floatToS24(Float.NaN));
        byte[] encoded = encode(format, PcmEncoding.S24LE, input, input.length);
        assertEquals(18, encoded.length);
        assertEquals((byte) 0xff, encoded[0]);
        assertEquals((byte) 0xff, encoded[1]);
        assertEquals((byte) 0x7f, encoded[2]);
        assertEquals((byte) 0x01, encoded[3]);
        assertEquals((byte) 0x00, encoded[4]);
        assertEquals((byte) 0x80, encoded[5]);
        float[] output = readFully(format, PcmEncoding.S24LE, encoded, input.length);
        assertEquals(1.0f, output[0], 0f);
        assertEquals(-1.0f, output[1], 0f);
        assertEquals(Pcm.floatToS24(0.5f) / 8388607.0f, output[2], 0f);
        assertEquals(0.0f, output[3], 0f);
        assertEquals(1.0f, output[4], 0f);
        assertEquals(-1.0f, output[5], 0f);
    }

    @Test
    public void s32RoundTripScalesByTwoToThe31AndClipsPlusOne() {
        AudioFormat format = new AudioFormat(48_000, 2);
        float[] input = new float[] {1.0f, -1.0f, 0.5f, 0.25f, 2.0f, -2.0f, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        assertEquals(Integer.MAX_VALUE, Pcm.floatToS32(1.0f));
        assertEquals(Integer.MAX_VALUE, Pcm.floatToS32(2.0f));
        assertEquals(Integer.MAX_VALUE, Pcm.floatToS32(Float.POSITIVE_INFINITY));
        assertEquals(Integer.MIN_VALUE, Pcm.floatToS32(-1.0f));
        assertEquals(Integer.MIN_VALUE, Pcm.floatToS32(-2.0f));
        assertEquals(Integer.MIN_VALUE, Pcm.floatToS32(Float.NEGATIVE_INFINITY));
        assertEquals(1_073_741_824, Pcm.floatToS32(0.5f));
        assertEquals(536_870_912, Pcm.floatToS32(0.25f));
        assertEquals(0, Pcm.floatToS32(0.0f));
        assertEquals(0, Pcm.floatToS32(Float.NaN));

        byte[] encoded = encode(format, PcmEncoding.S32LE, input, 4);
        assertEquals(32, encoded.length);
        assertEquals(Integer.MAX_VALUE, code32(encoded, 0));
        assertEquals(Integer.MIN_VALUE, code32(encoded, 4));
        assertEquals(1_073_741_824, code32(encoded, 8));
        assertEquals(536_870_912, code32(encoded, 12));
        assertEquals((byte) 0xff, encoded[0]);
        assertEquals((byte) 0xff, encoded[1]);
        assertEquals((byte) 0xff, encoded[2]);
        assertEquals((byte) 0x7f, encoded[3]);
        assertEquals((byte) 0x00, encoded[4]);
        assertEquals((byte) 0x00, encoded[5]);
        assertEquals((byte) 0x00, encoded[6]);
        assertEquals((byte) 0x80, encoded[7]);

        float[] output = new float[input.length];
        for (int i = 0; i < output.length; i++) {
            output[i] = 9f;
        }
        StreamSource source = new StreamSource(format, PcmEncoding.S32LE, new ByteArrayInputStream(encoded), 8);
        assertEquals(4, source.read(output));
        assertEquals(1.0f, output[0], 0f);
        assertEquals(-1.0f, output[1], 0f);
        assertEquals(0.5f, output[2], 0f);
        assertEquals(0.25f, output[3], 0f);
        assertEquals(1.0f, output[4], 0f);
        assertEquals(-1.0f, output[5], 0f);
        assertEquals(1.0f, output[6], 0f);
        assertEquals(-1.0f, output[7], 0f);
        output[0] = 9f;
        assertEquals(-1, source.read(output));
        assertEquals(9f, output[0], 0f);
        source.close();
    }

    @Test
    public void s32PartialReadsAssembleWholeFramesAndDropATrailingPartial() {
        AudioFormat format = new AudioFormat(48_000, 1);
        float[] input = new float[] {0.5f, -0.25f, 0.125f, -1.0f};
        byte[] encoded = encode(format, PcmEncoding.S32LE, input, input.length);
        float[] oneByte = readFully(format, PcmEncoding.S32LE, new CappedInputStream(encoded, 1), 4);
        float[] direct = readFully(format, PcmEncoding.S32LE, encoded, 4);
        assertArrayEquals(direct, oneByte, 0f);

        byte[] raw = new byte[] {0x00, 0x00, 0x00, 0x40, 0x55};
        float[] block = new float[] {3f, 3f, 3f, 3f};
        StreamSource source = new StreamSource(format, PcmEncoding.S32LE, new ByteArrayInputStream(raw), 4);
        assertEquals(1, source.read(block));
        assertEquals(0.5f, block[0], 0f);
        assertEquals(3f, block[1], 0f);
        block[0] = 3f;
        assertEquals(-1, source.read(block));
        assertEquals(3f, block[0], 0f);
        source.close();
    }

    @Test
    public void f32RoundTripIsBitExactAndDoesNotClip() {
        AudioFormat format = new AudioFormat(44_100, 1);
        float[] input = new float[] {0f, -0.5f, 1f, 2.5f, -4f};
        byte[] encoded = encode(format, PcmEncoding.F32LE, input, input.length);
        assertEquals(input.length * 4, encoded.length);
        float[] output = readFully(format, PcmEncoding.F32LE, encoded, input.length);
        for (int i = 0; i < input.length; i++) {
            assertEquals(Float.floatToRawIntBits(input[i]), Float.floatToRawIntBits(output[i]));
        }
    }

    @Test
    public void sampleRateIsMetadataAndChannelsSetTheFrameSize() {
        float[] input = new float[] {0.25f, -0.5f};
        byte[] slow = encode(new AudioFormat(8_000, 1), PcmEncoding.S16LE, input, 2);
        byte[] fast = encode(new AudioFormat(48_000, 1), PcmEncoding.S16LE, input, 2);
        assertArrayEquals(slow, fast);
        byte[] stereo = encode(new AudioFormat(48_000, 2), PcmEncoding.S16LE, input, 1);
        assertEquals(4, stereo.length);
        assertEquals(slow.length, stereo.length);

        AudioFormat format = new AudioFormat(22_050, 1);
        StreamSource source = new StreamSource(format, PcmEncoding.S16LE, new ByteArrayInputStream(slow), 4);
        assertEquals(22_050, source.format().sampleRate());
        assertEquals(1, source.format().channels());
        assertEquals(PcmEncoding.S16LE, source.encoding());
        source.close();
    }

    @Test
    public void partialReadsAssembleWholeFrames() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] input = new float[] {0.2f, -0.4f, 0.6f, -0.8f, 0.1f, 0.3f, -0.7f, 0.9f};
        byte[] encoded = encode(format, PcmEncoding.S16LE, input, 4);
        float[] oneByte = readFully(format, PcmEncoding.S16LE, new CappedInputStream(encoded, 1), 8);
        float[] direct = readFully(format, PcmEncoding.S16LE, encoded, 8);
        assertArrayEquals(direct, oneByte, 0f);
        byte[] f32 = encode(format, PcmEncoding.F32LE, input, 4);
        float[] f32Direct = readFully(format, PcmEncoding.F32LE, f32, 8);
        float[] f32Partial = readFully(format, PcmEncoding.F32LE, new CappedInputStream(f32, 3), 8);
        assertArrayEquals(f32Direct, f32Partial, 0f);
    }

    @Test
    public void shortReadStopsAtEndAndDropsAPartialFrame() {
        AudioFormat format = new AudioFormat(16_000, 1);
        byte[] raw = new byte[] {0x00, 0x00, (byte) 0xff, 0x7f, 0x55};
        float[] block = new float[] {3f, 3f, 3f, 3f};
        StreamSource source = new StreamSource(format, PcmEncoding.S16LE, new ByteArrayInputStream(raw), 4);
        assertEquals(2, source.read(block));
        assertEquals(0f, block[0], 0f);
        assertEquals(1f, block[1], 0f);
        assertEquals(3f, block[2], 0f);
        assertEquals(3f, block[3], 0f);
        block[0] = 3f;
        assertEquals(-1, source.read(block));
        assertEquals(3f, block[0], 0f);
        source.close();
    }

    @Test
    public void emptyStreamEndsWithoutWriting() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] block = new float[] {9f, 9f, 9f, 9f};
        StreamSource source = new StreamSource(format, PcmEncoding.F32LE, new ByteArrayInputStream(new byte[0]), 2);
        assertEquals(-1, source.read(block));
        assertEquals(9f, block[0], 0f);
        assertEquals(9f, block[3], 0f);
        assertEquals(-1, source.read(block));
        source.close();
    }

    @Test
    public void zeroFrameWriteAddsNoBytes() {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        StreamSink sink = new StreamSink(AudioFormat.DEFAULT, PcmEncoding.S16LE, raw, 4);
        sink.write(new float[] {1f, 1f, 1f, 1f}, 0);
        assertEquals(0, raw.size());
        sink.close();
    }

    @Test
    public void rejectsABlockLargerThanTheConfiguredMaximum() {
        AudioFormat format = AudioFormat.DEFAULT;
        StreamSource source = new StreamSource(format, PcmEncoding.S16LE, new ByteArrayInputStream(new byte[0]), 1);
        assertThrows(IllegalArgumentException.class, () -> {
            source.read(new float[4]);
        });
        source.close();
        StreamSink sink = new StreamSink(format, PcmEncoding.S16LE, new ByteArrayOutputStream(), 1);
        assertThrows(IllegalArgumentException.class, () -> {
            sink.write(new float[] {1f, 1f, 1f, 1f}, 2);
        });
        sink.close();
    }

    @Test
    public void runnerRoundTripsF32ThroughAByteStream() {
        AudioFormat format = new AudioFormat(16_000, 1);
        int total = 32;
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        StreamSink sink = new StreamSink(format, PcmEncoding.F32LE, raw, 8);
        float[] block = new float[8];
        AudioRunner runner = new AudioRunner(new ToneSource(format, 440.0, 0.4f, total), new ProcessorChain(), sink);
        assertEquals(total, runner.run(block));
        sink.close();

        StreamSource source = new StreamSource(format, PcmEncoding.F32LE, new ByteArrayInputStream(raw.toByteArray()), 8);
        CapturingSink captured = new CapturingSink(format, total);
        AudioRunner back = new AudioRunner(source, new ProcessorChain(), captured);
        assertEquals(total, back.run(block));
        assertEquals(0L, back.run(block));
        source.close();

        float[] expected = new float[total];
        assertEquals(total, new ToneSource(format, 440.0, 0.4f, total).read(expected));
        for (int i = 0; i < total; i++) {
            assertEquals(expected[i], captured.sample(i, 0), 0f);
        }
    }

    private static byte[] encode(AudioFormat format, PcmEncoding encoding, float[] samples, int frames) {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        StreamSink sink = new StreamSink(format, encoding, raw, frames);
        sink.write(samples, frames);
        sink.close();
        return raw.toByteArray();
    }

    private static float[] readFully(AudioFormat format, PcmEncoding encoding, byte[] encoded, int maxFrames) {
        return readFully(format, encoding, new ByteArrayInputStream(encoded), maxFrames);
    }

    private static float[] readFully(AudioFormat format, PcmEncoding encoding, InputStream input, int maxFrames) {
        StreamSource source = new StreamSource(format, encoding, input, maxFrames);
        float[] output = new float[maxFrames * format.channels()];
        int frames = source.read(output);
        assertEquals(-1, source.read(new float[format.channels()]));
        source.close();
        if (frames < 0) {
            return new float[0];
        }
        float[] trimmed = new float[frames * format.channels()];
        System.arraycopy(output, 0, trimmed, 0, trimmed.length);
        return trimmed;
    }

    private static int code(byte[] encoded, int offset) {
        int lo = encoded[offset] & 0xff;
        int hi = encoded[offset + 1];
        return (hi << 8) | lo;
    }

    private static int code32(byte[] encoded, int offset) {
        return (encoded[offset] & 0xff)
                | ((encoded[offset + 1] & 0xff) << 8)
                | ((encoded[offset + 2] & 0xff) << 16)
                | ((encoded[offset + 3] & 0xff) << 24);
    }

    /**
     * Returns at most {@code maxPerRead} bytes from each read, including a short final read.
     */
    private static final class CappedInputStream extends InputStream {
        private final byte[] data;
        private final int maxPerRead;
        private int pos;

        private CappedInputStream(byte[] data, int maxPerRead) {
            this.data = data.clone();
            this.maxPerRead = maxPerRead;
        }

        @Override
        public int read() {
            if (pos >= data.length) {
                return -1;
            }
            return data[pos++] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int off, int len) throws IOException {
            if (pos >= data.length) {
                return -1;
            }
            if (len == 0) {
                return 0;
            }
            int count = len;
            int remaining = data.length - pos;
            if (count > remaining) {
                count = remaining;
            }
            if (count > maxPerRead) {
                count = maxPerRead;
            }
            System.arraycopy(data, pos, buffer, off, count);
            pos += count;
            return count;
        }
    }
}
