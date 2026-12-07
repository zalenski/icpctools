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
