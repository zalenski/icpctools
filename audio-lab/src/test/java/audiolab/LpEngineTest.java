package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class LpEngineTest {
    @Test
    public void needleReplacesTheFirstBlock() {
        AudioFormat format = new AudioFormat(8_000, 2);
        float[] needle = new float[format.sampleCount(4)];
        for (int i = 0; i < needle.length; i++) {
            needle[i] = 0.9f;
        }
        List<float[]> written = new ArrayList<>();
        LpEngine engine = new LpEngine(
                new FiniteSource(format, 8, 0.25f),
                new ProcessorChain(),
                name -> new MemorySink(format, written),
                "Speakers",
                needle,
                4);
        engine.armNeedle();
        engine.run();
        assertEquals(2, written.size());
        assertEquals(0.9f, written.get(0)[0], 0f);
        assertEquals(0.9f, written.get(0)[7], 0f);
        assertEquals(0.25f, written.get(1)[0], 0f);
        assertTrue(engine.ready());
    }

    @Test
    public void silentInputDropsTheSourceAndKeepsTheChain() {
        AudioFormat format = new AudioFormat(8_000, 1);
        List<float[]> written = new ArrayList<>();
        LpEngine engine = new LpEngine(
                new FiniteSource(format, 4, 0.5f),
                (buffer, frames) -> {
                    for (int i = 0; i < frames; i++) {
                        buffer[i] = buffer[i] + 0.1f;
                    }
                },
                name -> new MemorySink(format, written),
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                4);
        engine.setInputSilent(true);
        engine.run();
        assertEquals(1, written.size());
        assertEquals(0.1f, written.get(0)[0], 0f);
        assertEquals(0.1f, written.get(0)[3], 0f);
    }

    @Test
    public void outputSwitchOpensTheNewDevice() {
        AudioFormat format = new AudioFormat(8_000, 1);
        AtomicReference<LpEngine> engine = new AtomicReference<>();
        int[] reads = new int[1];
        List<String> writes = new ArrayList<>();
        AudioSource source = new AudioSource() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public int read(float[] buffer) {
                reads[0]++;
                if (reads[0] == 1) {
                    engine.get().setOutput("Headphones");
                }
                if (reads[0] > 3) {
                    return -1;
                }
                for (int i = 0; i < 4; i++) {
                    buffer[i] = 0.1f;
                }
                return 4;
            }
        };
        LpEngine running = new LpEngine(
                source,
                new ProcessorChain(),
                name -> new NamedSink(name, writes),
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                4);
        engine.set(running);
        running.run();
        assertEquals(List.of("Speakers", "Headphones", "Headphones"), writes);
        assertEquals("Headphones", running.output());
    }

    @Test
    public void failedSwitchKeepsTheCurrentDevice() {
        AudioFormat format = new AudioFormat(8_000, 1);
        AtomicReference<LpEngine> engine = new AtomicReference<>();
        int[] reads = new int[1];
        List<String> writes = new ArrayList<>();
        AudioSource source = new AudioSource() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public int read(float[] buffer) {
                reads[0]++;
                if (reads[0] == 1) {
                    engine.get().setOutput("Headphones");
                }
                if (reads[0] > 2) {
                    return -1;
                }
                buffer[0] = 0.1f;
                return 1;
            }
        };
        LpEngine running = new LpEngine(
                source,
                new ProcessorChain(),
                name -> {
                    if (name.equals("Headphones")) {
                        throw new IllegalStateException("line busy");
                    }
                    return new NamedSink(name, writes);
                },
                "Speakers",
                new float[] {0f},
                1);
        engine.set(running);
        running.run();
        assertEquals(List.of("Speakers", "Speakers"), writes);
        assertEquals("Speakers", running.output());
    }

    @Test
    public void rightChannelSplitsThenReturnsToStereo() {
        AudioFormat format = new AudioFormat(8_000, 2);
        AtomicReference<LpEngine> engine = new AtomicReference<>();
        int[] reads = new int[1];
        List<String> writes = new ArrayList<>();
        List<Float> first = new ArrayList<>();
        AudioSource source = new AudioSource() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public int read(float[] buffer) {
                reads[0]++;
                if (reads[0] == 1) {
                    engine.get().setRightOutput("Headphones");
                }
                if (reads[0] == 2) {
                    engine.get().setRightOutput("");
                }
                if (reads[0] > 3) {
                    return -1;
                }
                for (int i = 0; i < 2; i++) {
                    buffer[i * 2] = 0.25f;
                    buffer[i * 2 + 1] = 0.75f;
                }
                return 2;
            }
        };
        LpEngine running = new LpEngine(
                source,
                new ProcessorChain(),
                name -> new SideSink(format, name, writes, first),
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                2);
        engine.set(running);
        running.run();
        assertEquals(List.of("Speakers", "Speakers", "Headphones", "Speakers"), writes);
        assertEquals(0.25f, first.get(0), 0f);
        assertEquals(0.25f, first.get(1), 0f);
        assertEquals(0.75f, first.get(2), 0f);
        assertEquals(0.25f, first.get(3), 0f);
        assertEquals(null, running.rightOutput());
    }

    @Test
    public void aFailedRightChannelKeepsTheStereoOutput() {
        AudioFormat format = new AudioFormat(8_000, 2);
        AtomicReference<LpEngine> engine = new AtomicReference<>();
        int[] reads = new int[1];
        List<String> writes = new ArrayList<>();
        AudioSource source = new AudioSource() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public int read(float[] buffer) {
                reads[0]++;
                if (reads[0] == 1) {
                    engine.get().setRightOutput("Headphones");
                }
                if (reads[0] > 2) {
                    return -1;
                }
                return 2;
            }
        };
        LpEngine running = new LpEngine(
                source,
                new ProcessorChain(),
                name -> {
                    if (name.equals("Headphones")) {
                        throw new IllegalStateException("line busy");
                    }
                    return new SideSink(format, name, writes, new ArrayList<>());
                },
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                2);
        engine.set(running);
        running.run();
        assertEquals(List.of("Speakers", "Speakers"), writes);
        assertEquals(null, running.rightOutput());
        assertEquals("Speakers", running.output());
    }

    @Test
    public void oneStereoOutputMatchesTheSplitDelay() {
        double[] offsets = new double[] {20.0, -20.0, 0.0};
        for (int n = 0; n < offsets.length; n++) {
            assertStereoMatchesSplit(offsets[n]);
        }
    }

    @Test
    public void aMonoOutputIgnoresTheDelay() {
        AudioFormat mono = new AudioFormat(1_000, 1);
        int frames = 32;
        float[] input = new float[frames];
        for (int i = 0; i < frames; i++) {
            input[i] = 0.01f * (i + 1);
        }
        List<float[]> written = new ArrayList<>();
        LpEngine engine = new LpEngine(
                new ScriptedSource(mono, input),
                new ProcessorChain(),
                name -> new MemorySink(mono, written),
                "Speakers",
                new float[] {0f},
                8);
        engine.setRightDelayMillis(200.0);
        engine.run();
        int at = 0;
        for (int chunk = 0; chunk < written.size(); chunk++) {
            float[] block = written.get(chunk);
            for (int i = 0; i < block.length; i++) {
                assertEquals(input[at], block[i], 0f);
                at++;
            }
        }
        assertEquals(frames, at);
    }

    private static void assertStereoMatchesSplit(double millis) {
        AudioFormat stereo = new AudioFormat(1_000, 2);
        int frames = 48;
        int block = 16;
        float[] input = new float[frames * 2];
        input[0] = 1f;
        input[1] = 0.4f;
        input[8] = -0.3f;
        input[9] = 0.8f;
        List<float[]> written = new ArrayList<>();
        LpEngine engine = new LpEngine(
                new ScriptedSource(stereo, input),
                new ProcessorChain(),
                name -> new MemorySink(stereo, written),
                "Speakers",
                new float[] {0f, 0f},
                block);
        engine.setRightDelayMillis(millis);
        engine.run();

        CapturingSide left = new CapturingSide(new AudioFormat(1_000, 2), frames);
        CapturingSide right = new CapturingSide(new AudioFormat(1_000, 2), frames);
        SplitSpeakerSink sink = new SplitSpeakerSink(
                stereo,
                left,
                right,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                0,
                0,
                LpEngine.delayBudget(stereo.sampleRate()),
                block,
                SplitSpeakerSink.DEFAULT_SMOOTHING_SECONDS);
        LpEngine.applyRightDelay(sink, millis);
        int at = 0;
        while (at < frames) {
            int count = block;
            if (at + count > frames) {
                count = frames - at;
            }
            float[] chunk = new float[count * 2];
            System.arraycopy(input, at * 2, chunk, 0, chunk.length);
            sink.write(chunk, count);
            at += count;
        }
        int frame = 0;
        for (int chunk = 0; chunk < written.size(); chunk++) {
            float[] samples = written.get(chunk);
            int count = samples.length / 2;
            for (int i = 0; i < count; i++) {
                assertEquals(left.sample(frame), samples[i * 2], 0f);
                assertEquals(right.sample(frame), samples[i * 2 + 1], 0f);
                frame++;
            }
        }
        assertEquals(frames, frame);
    }

    @Test
    public void negativeDelayHoldsTheRightSide() {
        AudioFormat stereo = new AudioFormat(1_000, 2);
        AudioFormat side = new AudioFormat(1_000, 2);
        int frames = 30;
        float[] block = new float[frames * 2];
        block[0] = 1f;
        block[1] = 1f;
        CapturingSide left = new CapturingSide(side, frames);
        CapturingSide right = new CapturingSide(side, frames);
        SplitSpeakerSink sink = new SplitSpeakerSink(
                stereo,
                left,
                right,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                0,
                0,
                LpEngine.delayBudget(stereo.sampleRate()),
                frames,
                0.0);
        LpEngine.applyRightDelay(sink, -20.0);
        sink.write(block, frames);
        assertEquals(1f, left.sample(0), 0f);
        assertEquals(0f, left.sample(20), 0f);
        assertEquals(0f, right.sample(0), 0f);
        assertEquals(1f, right.sample(20), 0f);

        CapturingSide laterLeft = new CapturingSide(side, frames);
        CapturingSide laterRight = new CapturingSide(side, frames);
        SplitSpeakerSink later = new SplitSpeakerSink(
                stereo,
                laterLeft,
                laterRight,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                0,
                0,
                LpEngine.delayBudget(stereo.sampleRate()),
                frames,
                0.0);
        LpEngine.applyRightDelay(later, 20.0);
        later.write(block, frames);
        assertEquals(0f, laterLeft.sample(0), 0f);
        assertEquals(1f, laterLeft.sample(20), 0f);
        assertEquals(1f, laterRight.sample(0), 0f);
        assertEquals(0f, laterRight.sample(20), 0f);
    }

    @Test
    public void fiveHundredMillisecondsDelaysOnlyTheNamedSide() {
        assertEquals(500.0, LpEngine.MAX_RIGHT_DELAY_MILLIS, 0.0);
        AudioFormat stereo = new AudioFormat(1_000, 2);
        AudioFormat side = new AudioFormat(1_000, 2);
        int frames = 510;
        float[] block = new float[frames * 2];
        block[0] = 1f;
        block[1] = 1f;
        int budget = LpEngine.delayBudget(stereo.sampleRate());

        CapturingSide positiveLeft = new CapturingSide(side, frames);
        CapturingSide positiveRight = new CapturingSide(side, frames);
        SplitSpeakerSink positive = split(stereo, positiveLeft, positiveRight, frames, budget);
        LpEngine.applyRightDelay(positive, 500.0);
        positive.write(block, frames);
        assertEquals(0f, positiveLeft.sample(499), 0f);
        assertEquals(1f, positiveLeft.sample(500), 0f);
        assertEquals(1f, positiveRight.sample(0), 0f);

        CapturingSide negativeLeft = new CapturingSide(side, frames);
        CapturingSide negativeRight = new CapturingSide(side, frames);
        SplitSpeakerSink negative = split(stereo, negativeLeft, negativeRight, frames, budget);
        LpEngine.applyRightDelay(negative, -500.0);
        negative.write(block, frames);
        assertEquals(1f, negativeLeft.sample(0), 0f);
        assertEquals(0f, negativeRight.sample(499), 0f);
        assertEquals(1f, negativeRight.sample(500), 0f);

        CapturingSide zeroLeft = new CapturingSide(side, frames);
        CapturingSide zeroRight = new CapturingSide(side, frames);
        SplitSpeakerSink zero = split(stereo, zeroLeft, zeroRight, frames, budget);
        LpEngine.applyRightDelay(zero, 0.0);
        zero.write(block, frames);
        assertEquals(1f, zeroLeft.sample(0), 0f);
        assertEquals(1f, zeroRight.sample(0), 0f);
    }

    private static SplitSpeakerSink split(
            AudioFormat stereo,
            CapturingSide left,
            CapturingSide right,
            int frames,
            int budget) {
        return new SplitSpeakerSink(
                stereo,
                left,
                right,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                SplitSpeakerSink.ChannelMode.DUPLICATE,
                0,
                0,
                budget,
                frames,
                0.0);
    }

    @Test
    public void blackHoleAndAnExtremeDelayAreRejected() {
        AudioFormat format = AudioFormat.DEFAULT;
        LpEngine engine = new LpEngine(
                new FiniteSource(format, 1, 0f),
                new ProcessorChain(),
                name -> new MemorySink(format, new ArrayList<>()),
                "Speakers",
                new float[] {0f, 0f},
                1);
        assertThrows(IllegalArgumentException.class, () -> {
            engine.setRightOutput("BlackHole 2ch");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            engine.setRightDelayMillis(LpEngine.maxTotalDelayMillis() + LpEngine.fineStepMillis());
        });
        assertThrows(IllegalArgumentException.class, () -> {
            engine.setRightDelayMillis(Double.NaN);
        });
        engine.setRightOutput(null);
        engine.setRightDelayMillis(LpEngine.MAX_RIGHT_DELAY_MILLIS);
        engine.setRightDelayMillis(-LpEngine.MAX_RIGHT_DELAY_MILLIS);
        engine.setRightDelayMillis(LpEngine.maxTotalDelayMillis());
        engine.setRightDelayMillis(-LpEngine.maxTotalDelayMillis());
        assertEquals(null, engine.rightOutput());
    }

    @Test
    public void playbackClocksPublishFillForEachDevice() {
        AudioFormat format = new AudioFormat(8_000, 2);
        LpEngine engine = new LpEngine(
                new FiniteSource(format, 16, 0.2f),
                new ProcessorChain(),
                name -> new ClockedSink(format),
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                4);
        engine.setRightOutput("Headphones");
        engine.run();
        assertEquals(10.0, engine.mainFillMillis(), 0.01);
        assertTrue(engine.driftCorrection());
        engine.setDriftCorrection(false);
        assertFalse(engine.driftCorrection());
        assertTrue(engine.rightClockActive());
        assertEquals(10.0, engine.rightFillMillis(), 0.01);
        assertTrue(Double.isNaN(engine.mainDriftPpm()));
        assertTrue(Double.isNaN(engine.rightDriftPpm()));
    }

    @Test
    public void blackHoleOutputIsRejected() {
        AudioFormat format = AudioFormat.DEFAULT;
        assertThrows(IllegalArgumentException.class, () -> {
            new LpEngine(
                    new FiniteSource(format, 1, 0f),
                    new ProcessorChain(),
                    name -> new MemorySink(format, new ArrayList<>()),
                    "BlackHole 2ch",
                    new float[] {0f, 0f},
                    1);
        });
    }

    @Test
    public void webRtcHearsTheSpeakerBlockAndAFailureStaysOffTheSpeakers() {
        AudioFormat format = new AudioFormat(8_000, 1);
        List<float[]> speakers = new ArrayList<>();
        List<float[]> phone = new ArrayList<>();
        LpEngine engine = new LpEngine(
                new FiniteSource(format, 8, 0.25f),
                new ProcessorChain(),
                name -> new MemorySink(format, speakers),
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                4);
        engine.setWebRtc(new MemorySink(format, phone));
        engine.run();
        assertEquals(2, speakers.size());
        assertEquals(2, phone.size());
        assertEquals(0.25f, speakers.get(0)[0], 0f);
        assertEquals(speakers.get(0)[0], phone.get(0)[0], 0f);
        assertEquals(speakers.get(1)[3], phone.get(1)[3], 0f);

        List<float[]> again = new ArrayList<>();
        int[] calls = new int[1];
        LpEngine broken = new LpEngine(
                new FiniteSource(format, 8, 0.5f),
                new ProcessorChain(),
                name -> new MemorySink(format, again),
                "Speakers",
                new float[] {0f, 0f, 0f, 0f},
                4);
        broken.setWebRtc(new AudioSink() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public void write(float[] buffer, int frames) {
                calls[0]++;
                throw new IllegalStateException("down");
            }
        });
        broken.run();
        assertEquals(2, again.size());
        assertEquals(0.5f, again.get(0)[0], 0f);
        assertEquals(0.5f, again.get(1)[0], 0f);
        assertEquals(1, calls[0]);
    }

    @Test
    public void sinkThatFailsToOpenIsNotReady() {
        AudioFormat format = AudioFormat.DEFAULT;
        LpEngine engine = new LpEngine(
                new FiniteSource(format, 1, 0f),
                new ProcessorChain(),
                name -> {
                    throw new IllegalStateException("line busy");
                },
                "Speakers",
                new float[] {0f, 0f},
                1);
        engine.run();
        assertFalse(engine.ready());
        assertEquals("line busy", engine.status());
    }

    private static final class FiniteSource implements AudioSource, AutoCloseable {
        private final AudioFormat format;
        private final int totalFrames;
        private final float sample;
        private int frame;

        private FiniteSource(AudioFormat format, int totalFrames, float sample) {
            this.format = format;
            this.totalFrames = totalFrames;
            this.sample = sample;
        }

        @Override
        public AudioFormat format() {
            return format;
        }

        @Override
        public int read(float[] buffer) {
            int capacity = format.framesIn(buffer);
            if (frame >= totalFrames) {
                return -1;
            }
            int frames = capacity;
            if (frames > totalFrames - frame) {
                frames = totalFrames - frame;
            }
            int count = frames * format.channels();
            for (int i = 0; i < count; i++) {
                buffer[i] = sample;
            }
            frame += frames;
            return frames;
        }

        @Override
        public void close() {
        }
    }

    private static final class MemorySink implements AudioSink, AutoCloseable {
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

        @Override
        public void close() {
        }
    }

    private static final class SideSink implements AudioSink, AutoCloseable {
        private final AudioFormat format;
        private final String name;
        private final List<String> writes;
        private final List<Float> first;

        private SideSink(AudioFormat format, String name, List<String> writes, List<Float> first) {
            this.format = format;
            this.name = name;
            this.writes = writes;
            this.first = first;
        }

        @Override
        public AudioFormat format() {
            return format;
        }

        @Override
        public void write(float[] buffer, int frames) {
            writes.add(name);
            if (frames > 0) {
                first.add(Float.valueOf(buffer[0]));
            }
        }

        @Override
        public void close() {
        }
    }

    private static final class CapturingSide implements AudioSink {
        private final AudioFormat format;
        private final float[] samples;
        private int frame;

        private CapturingSide(AudioFormat format, int frames) {
            this.format = format;
            this.samples = new float[frames];
        }

        @Override
        public AudioFormat format() {
            return format;
        }

        @Override
        public void write(float[] buffer, int frames) {
            for (int i = 0; i < frames; i++) {
                samples[frame] = buffer[i * format.channels()];
                frame++;
            }
        }

        private float sample(int index) {
            return samples[index];
        }
    }

    private static final class ClockedSink implements AudioSink, PlaybackClock, AutoCloseable {
        private final AudioFormat format;
        private long written;

        private ClockedSink(AudioFormat format) {
            this.format = format;
        }

        @Override
        public AudioFormat format() {
            return format;
        }

        @Override
        public void write(float[] buffer, int frames) {
            written += frames;
        }

        @Override
        public long framesWritten() {
            return written;
        }

        @Override
        public long framesPlayed() {
            return written - 80L;
        }

        @Override
        public int bufferFrames() {
            return 256;
        }

        @Override
        public boolean starved() {
            return false;
        }

        @Override
        public void close() {
        }
    }

    private static final class NamedSink implements AudioSink, AutoCloseable {
        private final String name;
        private final List<String> writes;

        private NamedSink(String name, List<String> writes) {
            this.name = name;
            this.writes = writes;
        }

        @Override
        public AudioFormat format() {
            return AudioFormat.DEFAULT;
        }

        @Override
        public void write(float[] buffer, int frames) {
            writes.add(name);
        }

        @Override
        public void close() {
        }
    }
}
