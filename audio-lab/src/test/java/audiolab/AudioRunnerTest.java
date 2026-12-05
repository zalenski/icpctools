package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class AudioRunnerTest {
    @Test
    public void runStopsAtEndOfStream() {
        AudioFormat format = AudioFormat.DEFAULT;
        int total = 100;
        ToneSource source = new ToneSource(format, 480.0, 0.5f, total);
        CapturingSink sink = new CapturingSink(format, total);
        float[] block = new float[16 * format.channels()];
        BlockLog log = new BlockLog(block, 8);
        AudioRunner runner = new AudioRunner(source, new ProcessorChain(log), sink);

        assertEquals(100L, runner.run(block));
        assertEquals(7, log.calls());
        int[] expected = new int[] {16, 16, 16, 16, 16, 16, 4};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], log.framesAt(i));
        }
        assertEquals(100, sink.framesWritten());
        for (int n = 0; n < total; n++) {
            float sample = (float) (0.5 * Math.sin((Math.PI * 2.0 * 480.0 * n) / format.sampleRate()));
            assertEquals(sample, sink.sample(n, 0), 1.0e-4f);
            assertEquals(sample, sink.sample(n, 1), 1.0e-4f);
        }

        assertEquals(0L, runner.run(block));
        assertEquals(7, log.calls());
        assertEquals(100, sink.framesWritten());
    }

    @Test
    public void runStopsImmediatelyWhenTheSourceIsEmpty() {
        AudioFormat format = AudioFormat.DEFAULT;
        ToneSource source = new ToneSource(format, 440.0, 0.2f, 0);
        CapturingSink sink = new CapturingSink(format, 4);
        float[] block = new float[4 * format.channels()];
        BlockLog log = new BlockLog(block, 4);
        AudioRunner runner = new AudioRunner(source, new ProcessorChain(log), sink);
        assertEquals(0L, runner.run(block));
        assertEquals(0, log.calls());
        assertEquals(0, sink.framesWritten());
    }

    @Test
    public void runAppliesChainInPlaceBeforeWrite() {
        AudioFormat format = AudioFormat.DEFAULT;
        int frames = 5;
        ScriptedSource source = ScriptedSource.constant(format, frames, 1f);
        CapturingSink sink = new CapturingSink(format, frames);
        ProcessorChain chain = new ProcessorChain(
                new AddProcessor(format, 1f),
                new ScaleProcessor(format, 3f));
        float[] block = new float[2 * format.channels()];
        AudioRunner runner = new AudioRunner(source, chain, sink);
        assertEquals(5L, runner.run(block));
        for (int n = 0; n < frames; n++) {
            assertEquals(6f, sink.sample(n, 0), 0f);
            assertEquals(6f, sink.sample(n, 1), 0f);
        }
        assertEquals(6f, block[0], 0f);
        assertEquals(6f, block[1], 0f);
        assertEquals(0L, runner.run(block));
    }

    @Test
    public void runLeavesSamplesPastTheFrameCountUntouched() {
        AudioFormat format = AudioFormat.DEFAULT;
        ScriptedSource source = ScriptedSource.constant(format, 1, 0.5f);
        CapturingSink sink = new CapturingSink(format, 1);
        ProcessorChain chain = new ProcessorChain(new ScaleProcessor(format, 2f));
        float[] block = new float[] {7f, 7f, 7f, 7f};
        AudioRunner runner = new AudioRunner(source, chain, sink);
        assertEquals(1L, runner.run(block));
        assertEquals(1f, block[0], 0f);
        assertEquals(1f, block[1], 0f);
        assertEquals(7f, block[2], 0f);
        assertEquals(7f, block[3], 0f);
        assertEquals(1f, sink.sample(0, 0), 0f);
        assertEquals(1f, sink.sample(0, 1), 0f);
    }

    @Test
    public void emptyChainCopiesSamplesToTheSink() {
        AudioFormat format = AudioFormat.DEFAULT;
        ScriptedSource source = ScriptedSource.constant(format, 4, 0.25f);
        CapturingSink sink = new CapturingSink(format, 4);
        float[] block = new float[2 * format.channels()];
        AudioRunner runner = new AudioRunner(source, new ProcessorChain(), sink);
        assertEquals(4L, runner.run(block));
        for (int n = 0; n < 4; n++) {
            assertEquals(0.25f, sink.sample(n, 0), 0f);
            assertEquals(0.25f, sink.sample(n, 1), 0f);
        }
    }

    @Test
    public void rejectsMismatchedFormatsAndAnEmptyBuffer() {
        AudioFormat stereo = AudioFormat.DEFAULT;
        AudioSource source = new ToneSource(stereo, 440.0, 0.1f, 1);
        AudioSink otherRate = new CapturingSink(new AudioFormat(44_100, 2), 1);
        assertThrows(IllegalArgumentException.class, () -> {
            new AudioRunner(source, new ProcessorChain(), otherRate);
        });
        AudioRunner runner = new AudioRunner(source, new ProcessorChain(), new CapturingSink(stereo, 1));
        assertThrows(IllegalArgumentException.class, () -> {
            runner.run(new float[0]);
        });
    }
}
