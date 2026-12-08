package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The window's chain, driven the way Needle drop drives it.
 * The drop has to reach the sink at the rendered level, not after the delay.
 */
@Timeout(10)
public class NeedleDropEngineTest {
    @Test
    public void needleDropReachesTheSinkAtFullLevel() {
        AudioFormat format = new AudioFormat(48_000, 2);
        LpPlayerUi.Effects effects = LpPlayerUi.effects(format, DelayLine.DEFAULT_SECONDS);
        float[] needle = NeedleDrop.render(format);
        int channels = format.channels();
        int needleFrames = needle.length / channels;
        int block = LpPlayerUi.BLOCK_FRAMES;
        int total = needleFrames + block;
        float[] live = new float[format.sampleCount(total)];
        for (int i = 0; i < live.length; i++) {
            live[i] = 0.8f;
        }
        List<float[]> written = new ArrayList<>();
        LpEngine engine = new LpEngine(
                new ClipSource(format, live),
                new ProcessorChain(effects.gate, effects.vu),
                name -> new MemorySink(format, written),
                "Speakers",
                needle,
                block);
        effects.gate.follow(engine.needleLevel());
        engine.setNeedleDb(0.0);
        engine.setInputSilent(false);
        effects.lp.setWanted(true);
        effects.gate.setDown(true);
        engine.armNeedle();
        engine.run();
        assertNull(engine.failure());
        float[] output = joined(written);
        assertTrue(output.length >= needle.length);
        float peak = 0f;
        for (int i = 0; i < needle.length; i++) {
            assertEquals(needle[i], output[i], 0f);
            float abs = needle[i];
            if (abs < 0f) {
                abs = -abs;
            }
            if (abs > peak) {
                peak = abs;
            }
        }
        assertTrue(peak > 0.2f);
    }

    private static float[] joined(List<float[]> written) {
        int count = 0;
        for (int i = 0; i < written.size(); i++) {
            count += written.get(i).length;
        }
        float[] joined = new float[count];
        int at = 0;
        for (int i = 0; i < written.size(); i++) {
            float[] block = written.get(i);
            System.arraycopy(block, 0, joined, at, block.length);
            at += block.length;
        }
        return joined;
    }

    private static final class ClipSource implements AudioSource {
        private final AudioFormat format;
        private final float[] samples;
        private int frame;

        private ClipSource(AudioFormat format, float[] samples) {
            this.format = format;
            this.samples = samples;
        }

        @Override
        public AudioFormat format() {
            return format;
        }

        @Override
        public int read(float[] buffer) {
            int total = samples.length / format.channels();
            if (frame >= total) {
                return -1;
            }
            int frames = format.framesIn(buffer);
            if (frames > total - frame) {
                frames = total - frame;
            }
            int count = frames * format.channels();
            System.arraycopy(samples, frame * format.channels(), buffer, 0, count);
            frame += frames;
            return frames;
        }
    }

    private static final class MemorySink implements AudioSink {
        private final AudioFormat format;
        private final List<float[]> written;

        private MemorySink(AudioFormat format, List<float[]> written) {
            this.format = format;
            this.written = written;
        }

        @Override
        public AudioFormat format() {
            return format;
        }

        @Override
        public void write(float[] buffer, int frames) {
            float[] copy = new float[frames * format.channels()];
            System.arraycopy(buffer, 0, copy, 0, copy.length);
            written.add(copy);
        }
    }
}
