package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class StereoDelayTest {
    @Test
    public void positiveMillisDelaysOnlyTheLeftChannel() {
        int frames = 30;
        float[] block = impulse(frames);
        delay(0.0).apply(block, frames, 20.0);
        assertEquals(0f, block[0], 0f);
        assertEquals(1f, block[20 * 2], 0f);
        for (int i = 0; i < frames; i++) {
            float right = 0f;
            if (i == 0) {
                right = 0.7f;
            }
            assertEquals(right, block[i * 2 + 1], 0f);
            if (i != 20) {
                float left = 0f;
                if (i == 0) {
                    left = 0f;
                }
                assertEquals(left, block[i * 2], 0f);
            }
        }
    }

    @Test
    public void negativeMillisDelaysOnlyTheRightChannel() {
        int frames = 30;
        float[] block = impulse(frames);
        delay(0.0).apply(block, frames, -20.0);
        assertEquals(1f, block[0], 0f);
        assertEquals(0f, block[1], 0f);
        assertEquals(0.7f, block[20 * 2 + 1], 0f);
        for (int i = 0; i < frames; i++) {
            float left = 0f;
            float right = 0f;
            if (i == 0) {
                left = 1f;
            }
            if (i == 20) {
                right = 0.7f;
            }
            assertEquals(left, block[i * 2], 0f);
            assertEquals(right, block[i * 2 + 1], 0f);
        }
    }

    @Test
    public void zeroMillisCopiesBothChannels() {
        int frames = 12;
        float[] block = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            block[i * 2] = 0.01f * (i + 1);
            block[i * 2 + 1] = -0.02f * (i + 1);
        }
        float[] original = block.clone();
        delay(0.0).apply(block, frames, 0.0);
        for (int i = 0; i < block.length; i++) {
            assertEquals(original[i], block[i], 0f);
        }
    }

    @Test
    public void theSignMatchesSplitMode() {
        double[] offsets = new double[] {20.0, -20.0, 0.0};
        for (int n = 0; n < offsets.length; n++) {
            double millis = offsets[n];
            int frames = 30;
            float[] input = impulse(frames);
            float[] through = input.clone();
            delay(0.0).apply(through, frames, millis);

            AudioFormat stereo = new AudioFormat(1_000, 2);
            CapturingSink left = new CapturingSink(new AudioFormat(1_000, 1), frames);
            CapturingSink right = new CapturingSink(new AudioFormat(1_000, 1), frames);
            SplitSpeakerSink sink = new SplitSpeakerSink(
                    stereo,
                    left,
                    right,
                    SplitSpeakerSink.ChannelMode.MONO,
                    SplitSpeakerSink.ChannelMode.MONO,
                    0,
                    0,
                    LpEngine.delayBudget(stereo.sampleRate()),
                    frames,
                    0.0);
            LpEngine.applyRightDelay(sink, millis);
            sink.write(input, frames);
            for (int i = 0; i < frames; i++) {
                assertEquals(left.sample(i, 0), through[i * 2], 0f);
                assertEquals(right.sample(i, 0), through[i * 2 + 1], 0f);
            }
        }
    }

    @Test
    public void aTenMicrosecondStepMovesTheChannelByAFractionOfASample() {
        int rate = 48_000;
        int frames = 80;
        int at = 70;
        float[] one = ramp(frames);
        float[] next = one.clone();
        StereoDelay first = new StereoDelay(rate, LpEngine.delayBudget(rate), 0.0);
        StereoDelay second = new StereoDelay(rate, LpEngine.delayBudget(rate), 0.0);
        double base = LpEngine.fineMillis(100);
        double stepped = LpEngine.fineMillis(101);
        first.apply(one, frames, base);
        second.apply(next, frames, stepped);
        double baseSamples = base * rate / 1000.0;
        double stepSamples = stepped * rate / 1000.0;
        assertEquals(48.0, baseSamples, 0.0);
        assertEquals(0.48, stepSamples - baseSamples, 1e-12);
        assertEquals(at - baseSamples, one[at * 2], 1e-4);
        assertEquals(at - stepSamples, next[at * 2], 1e-4);
        assertEquals(0.48f, one[at * 2] - next[at * 2], 1e-4f);
        assertEquals(-0.7f, one[at * 2 + 1], 0f);
        assertEquals(-0.7f, next[at * 2 + 1], 0f);
    }

    @Test
    public void theCombinedDelayKeepsTheSignOfTheSum() {
        int frames = 40;
        int at = 30;
        float[] leftLate = new float[frames * 2];
        float[] rightLate = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            leftLate[i * 2] = i;
            leftLate[i * 2 + 1] = i + 100;
            rightLate[i * 2] = i;
            rightLate[i * 2 + 1] = i + 100;
        }
        double leftSum = LpEngine.combinedRightDelayMillis(20.0, LpEngine.fineMillis(-50));
        double rightSum = LpEngine.combinedRightDelayMillis(-20.0, LpEngine.fineMillis(40));
        assertEquals(19.5, leftSum, 0.0);
        assertEquals(-20.0 + LpEngine.fineMillis(40), rightSum, 0.0);
        delay(0.0).apply(leftLate, frames, leftSum);
        delay(0.0).apply(rightLate, frames, rightSum);
        assertEquals(at - leftSum, leftLate[at * 2], 1e-3);
        assertEquals(at + 100, leftLate[at * 2 + 1], 0f);
        assertEquals((float) at, rightLate[at * 2], 0f);
        assertEquals(at + 100 + rightSum, rightLate[at * 2 + 1], 1e-3);
    }

    private static float[] ramp(int frames) {
        float[] block = new float[frames * 2];
        for (int i = 0; i < frames; i++) {
            block[i * 2] = i;
            block[i * 2 + 1] = -0.7f;
        }
        return block;
    }

    private static StereoDelay delay(double smoothingSeconds) {
        return new StereoDelay(1_000, LpEngine.delayBudget(1_000), smoothingSeconds);
    }

    private static float[] impulse(int frames) {
        float[] block = new float[frames * 2];
        block[0] = 1f;
        block[1] = 0.7f;
        return block;
    }
}
