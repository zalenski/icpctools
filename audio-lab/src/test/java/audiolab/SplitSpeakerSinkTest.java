package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SplitSpeakerSinkTest {
    @Test
    public void routesEachChannelAndDuplicatesWhenAsked() {
        AudioFormat stereo = new AudioFormat(48_000, 2);
        int frames = 8;
        float[] block = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            block[i * 2] = (i + 1) * 0.01f;
            block[i * 2 + 1] = -0.5f - i * 0.01f;
        }
        CapturingSink left = new CapturingSink(new AudioFormat(48_000, 1), frames);
        CapturingSink right = new CapturingSink(new AudioFormat(48_000, 2), frames);
        SplitSpeakerSink sink = new SplitSpeakerSink(
                stereo,
                left,
                right,
                SplitSpeakerSink.ChannelMode.MONO,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                0,
                0,
                32,
                frames,
                0.0);
        sink.write(block, frames);
        assertEquals(frames, left.framesWritten());
        assertEquals(frames, right.framesWritten());
        for (int i = 0; i < frames; i++) {
            assertEquals(block[i * 2], left.sample(i, 0), 0f);
            assertEquals(block[i * 2 + 1], right.sample(i, 0), 0f);
            assertEquals(block[i * 2 + 1], right.sample(i, 1), 0f);
        }
    }

    @Test
    public void delayOffsetsAreExactAcrossBlocks() {
        AudioFormat stereo = new AudioFormat(48_000, 2);
        int frames = 20;
        int leftDelay = 3;
        int rightDelay = 5;
        float[] block = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            block[i * 2] = 0.1f * (i + 1);
            block[i * 2 + 1] = -0.2f * (i + 1);
        }
        CapturingSink wholeLeft = new CapturingSink(new AudioFormat(48_000, 1), frames);
        CapturingSink wholeRight = new CapturingSink(new AudioFormat(48_000, 1), frames);
        SplitSpeakerSink whole = sink(stereo, wholeLeft, wholeRight, leftDelay, rightDelay, 0.0);
        whole.write(block, frames);

        CapturingSink partLeft = new CapturingSink(new AudioFormat(48_000, 1), frames);
        CapturingSink partRight = new CapturingSink(new AudioFormat(48_000, 1), frames);
        SplitSpeakerSink parts = sink(stereo, partLeft, partRight, leftDelay, rightDelay, 0.0);
        int at = 0;
        int[] chunks = new int[] {4, 3, 7, 6};
        for (int c = 0; c < chunks.length; c++) {
            float[] chunk = new float[chunks[c] * 2];
            System.arraycopy(block, at * 2, chunk, 0, chunk.length);
            parts.write(chunk, chunks[c]);
            at += chunks[c];
        }
        assertEquals(frames, at);
        for (int i = 0; i < frames; i++) {
            assertEquals(delayed(block, 0, i, leftDelay), wholeLeft.sample(i, 0), 0f);
            assertEquals(delayed(block, 1, i, rightDelay), wholeRight.sample(i, 0), 0f);
            assertEquals(wholeLeft.sample(i, 0), partLeft.sample(i, 0), 0f);
            assertEquals(wholeRight.sample(i, 0), partRight.sample(i, 0), 0f);
        }
    }

    @Test
    public void delayMillisLandsOnTheSameSampleAsAnIntegerDelay() {
        AudioFormat stereo = new AudioFormat(48_000, 2);
        int delay = 480;
        int frames = delay + 6;
        float[] block = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            block[i * 2] = (i % 7) * 0.03f;
            block[i * 2 + 1] = (i % 5) * -0.04f;
        }
        CapturingSink bySamplesLeft = new CapturingSink(new AudioFormat(48_000, 1), frames);
        CapturingSink bySamplesRight = new CapturingSink(new AudioFormat(48_000, 1), frames);
        SplitSpeakerSink bySamples = sink(stereo, bySamplesLeft, bySamplesRight, delay, 0, 0.0);

        CapturingSink byMillisLeft = new CapturingSink(new AudioFormat(48_000, 1), frames);
        CapturingSink byMillisRight = new CapturingSink(new AudioFormat(48_000, 1), frames);
        SplitSpeakerSink byMillis = sink(stereo, byMillisLeft, byMillisRight, 0, 0, 0.0);
        byMillis.setDelayMillis(SplitSpeakerSink.Side.LEFT, 10.0);
        writeChunks(bySamples, block, 128);
        writeChunks(byMillis, block, 128);
        for (int i = 0; i < frames; i++) {
            assertEquals(bySamplesLeft.sample(i, 0), byMillisLeft.sample(i, 0), 0f);
            assertEquals(delayed(block, 1, i, 0), byMillisRight.sample(i, 0), 0f);
        }
    }

    @Test
    public void changingDelayDoesNotClickAndThenMatchesTheNewOffset() {
        int rate = 48_000;
        AudioFormat stereo = new AudioFormat(rate, 2);
        int total = rate;
        int block = 128;
        int changeAt = 2_048;
        int newDelay = 128;
        double hz = 1_000.0;
        float amplitude = 0.8f;
        CapturingSink smoothLeft = new CapturingSink(new AudioFormat(rate, 1), total);
        CapturingSink smoothRight = new CapturingSink(new AudioFormat(rate, 1), total);
        SplitSpeakerSink smooth = sink(stereo, smoothLeft, smoothRight, 0, 0, 0.02);
        CapturingSink snapLeft = new CapturingSink(new AudioFormat(rate, 1), total);
        CapturingSink snapRight = new CapturingSink(new AudioFormat(rate, 1), total);
        SplitSpeakerSink snap = sink(stereo, snapLeft, snapRight, 0, 0, 0.0);
        float[] chunk = new float[block * 2];
        int written = 0;
        while (written < total) {
            int count = block;
            if (written + count > total) {
                count = total - written;
            }
            for (int i = 0; i < count; i++) {
                double t = (written + i) / (double) rate;
                float sample = (float) (amplitude * Math.sin(2.0 * Math.PI * hz * t));
                chunk[i * 2] = sample;
                chunk[i * 2 + 1] = sample;
            }
            if (written == changeAt) {
                smooth.setDelaySamples(SplitSpeakerSink.Side.LEFT, newDelay);
                snap.setDelaySamples(SplitSpeakerSink.Side.LEFT, newDelay);
            }
            smooth.write(chunk, count);
            snap.write(chunk, count);
            written += count;
        }
        double smoothStep = maxStep(smoothLeft, changeAt, total);
        double snapStep = maxStep(snapLeft, changeAt, total);
        assertTrue(smoothStep < 0.16, "smoothed step " + smoothStep);
        assertTrue(snapStep > 0.4, "snapped step " + snapStep);
        for (int i = total - 200; i < total; i++) {
            double t = (i - newDelay) / (double) rate;
            float expected = (float) (amplitude * Math.sin(2.0 * Math.PI * hz * t));
            assertEquals(expected, smoothLeft.sample(i, 0), 1.0e-5f);
            assertEquals(smoothRight.sample(i, 0), snapRight.sample(i, 0), 0f);
        }
    }

    @Test
    public void zeroFramesWriteNothingAndBadArgumentsFail() {
        AudioFormat stereo = new AudioFormat(16_000, 2);
        CapturingSink left = new CapturingSink(new AudioFormat(16_000, 1), 4);
        CapturingSink right = new CapturingSink(new AudioFormat(16_000, 1), 4);
        SplitSpeakerSink sink = sink(stereo, left, right, 0, 0, 0.0);
        sink.write(new float[] {1f, 2f, 3f, 4f}, 0);
        assertEquals(0, left.framesWritten());
        assertEquals(0, right.framesWritten());
        assertThrows(IllegalArgumentException.class, () -> {
            sink.write(new float[] {1f, 2f}, 4);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new SplitSpeakerSink(
                    new AudioFormat(16_000, 1),
                    left,
                    right,
                    SplitSpeakerSink.ChannelMode.MONO,
                    SplitSpeakerSink.ChannelMode.MONO,
                    0,
                    0,
                    8,
                    4,
                    0.0);
        });
        SplitSpeakerSink shortDelay = new SplitSpeakerSink(
                stereo,
                left,
                right,
                SplitSpeakerSink.ChannelMode.MONO,
                SplitSpeakerSink.ChannelMode.MONO,
                0,
                0,
                8,
                4,
                0.0);
        assertThrows(IllegalArgumentException.class, () -> {
            shortDelay.setDelaySamples(SplitSpeakerSink.Side.RIGHT, 9);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new SplitSpeakerSink(
                    stereo,
                    new CapturingSink(new AudioFormat(16_000, 2), 4),
                    right,
                    SplitSpeakerSink.ChannelMode.MONO,
                    SplitSpeakerSink.ChannelMode.MONO,
                    0,
                    0,
                    8,
                    4,
                    0.0);
        });
    }

    private static SplitSpeakerSink sink(
            AudioFormat stereo,
            AudioSink left,
            AudioSink right,
            int leftDelay,
            int rightDelay,
            double smoothingSeconds) {
        return new SplitSpeakerSink(
                stereo,
                left,
                right,
                SplitSpeakerSink.ChannelMode.MONO,
                SplitSpeakerSink.ChannelMode.MONO,
                leftDelay,
                rightDelay,
                4_000,
                256,
                smoothingSeconds);
    }

    private static void writeChunks(SplitSpeakerSink sink, float[] interleaved, int chunkFrames) {
        int channels = 2;
        int frames = interleaved.length / channels;
        int at = 0;
        while (at < frames) {
            int count = chunkFrames;
            if (at + count > frames) {
                count = frames - at;
            }
            float[] chunk = new float[count * channels];
            System.arraycopy(interleaved, at * channels, chunk, 0, chunk.length);
            sink.write(chunk, count);
            at += count;
        }
    }

    private static float delayed(float[] interleaved, int channel, int frame, int delay) {
        if (frame < delay) {
            return 0f;
        }
        return interleaved[(frame - delay) * 2 + channel];
    }

    private static double maxStep(CapturingSink sink, int from, int until) {
        double max = 0.0;
        for (int i = from; i < until; i++) {
            double step = Math.abs(sink.sample(i, 0) - sink.sample(i - 1, 0));
            if (step > max) {
                max = step;
            }
        }
        return max;
    }
}
