package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.Control;
import javax.sound.sampled.Line;
import javax.sound.sampled.LineListener;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The capture line is opened before the read loop. The first read has to drop
 * what piled up, and the overflow checks start only after that.
 */
@Timeout(5)
public class JavaSoundSourceTest {
    private static final int FRAMES = 32;

    @Test
    public void aFullLineAtStartupIsFlushedBeforeItIsCounted() {
        StartupLine line = new StartupLine(true);
        JavaSoundSource source = source(line);
        float[] block = new float[audiolab.AudioFormat.DEFAULT.channels() * FRAMES];
        assertEquals(FRAMES, source.read(block));
        assertEquals(0L, source.fullOverflows());
        assertEquals(0L, source.gapOverflows());
        assertTrue(line.events.indexOf("flush") < line.events.indexOf("available"));
        assertTrue(line.events.indexOf("start") < line.events.indexOf("read"));
        assertEquals("stop", line.events.get(0));
        assertEquals(FRAMES, source.read(block));
        assertEquals(0L, source.fullOverflows());
        assertEquals(0L, source.gapOverflows());
        assertEquals(1, line.flushes);
        line.gapFrames = 300L;
        assertEquals(FRAMES, source.read(block));
        assertEquals(0L, source.fullOverflows());
        assertEquals(1L, source.gapOverflows());
        source.close();
    }

    @Test
    public void aStoppedLineStartsOnTheFirstRead() {
        StartupLine line = new StartupLine(false);
        JavaSoundSource source = source(line);
        float[] block = new float[audiolab.AudioFormat.DEFAULT.channels() * FRAMES];
        assertEquals(FRAMES, source.read(block));
        assertEquals(0L, source.fullOverflows());
        assertEquals(0L, source.gapOverflows());
        assertEquals(-1, line.events.indexOf("stop"));
        assertTrue(line.events.indexOf("flush") < line.events.indexOf("start"));
        assertTrue(line.events.indexOf("start") < line.events.indexOf("read"));
        assertEquals(FRAMES, source.read(block));
        assertEquals(1, line.flushes);
        source.close();
    }

    @Test
    public void aMissingLineIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> {
            JavaSoundSource.testing(audiolab.AudioFormat.DEFAULT, PcmEncoding.S16LE, 256, null);
        });
    }

    private static JavaSoundSource source(StartupLine line) {
        return JavaSoundSource.testing(audiolab.AudioFormat.DEFAULT, PcmEncoding.S16LE, 256, line);
    }

    /**
     * Starts full when {@code running} is true, the way a line opened early looks
     * on the first read. {@link #flush()} empties it and leaves the frame position.
     */
    private static final class StartupLine implements TargetDataLine {
        private final List<String> events = new ArrayList<String>();
        private final int bufferBytes = 256 * 4;
        private boolean open = true;
        private boolean running;
        private int availableBytes;
        private long position = 4_096L;
        private int flushes;
        private int reads;
        private long gapFrames;

        private StartupLine(boolean running) {
            this.running = running;
            if (running) {
                availableBytes = bufferBytes;
            }
        }

        @Override
        public void open(AudioFormat format, int bufferSize) {
        }

        @Override
        public void open(AudioFormat format) {
        }

        @Override
        public int read(byte[] b, int off, int len) {
            events.add("read");
            reads++;
            position += len / 4;
            return len;
        }

        @Override
        public void drain() {
        }

        @Override
        public void flush() {
            events.add("flush");
            flushes++;
            availableBytes = 0;
        }

        @Override
        public void start() {
            events.add("start");
            running = true;
        }

        @Override
        public void stop() {
            events.add("stop");
            running = false;
        }

        @Override
        public boolean isRunning() {
            return running;
        }

        @Override
        public boolean isActive() {
            return running;
        }

        @Override
        public AudioFormat getFormat() {
            return null;
        }

        @Override
        public int getBufferSize() {
            return bufferBytes;
        }

        @Override
        public int available() {
            events.add("available");
            return availableBytes;
        }

        @Override
        public int getFramePosition() {
            return (int) position;
        }

        @Override
        public long getLongFramePosition() {
            events.add("position");
            if (reads >= 2) {
                return position + gapFrames;
            }
            return position;
        }

        @Override
        public long getMicrosecondPosition() {
            return 0L;
        }

        @Override
        public float getLevel() {
            return -1.0f;
        }

        @Override
        public Line.Info getLineInfo() {
            return null;
        }

        @Override
        public void open() {
        }

        @Override
        public void close() {
            open = false;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public Control[] getControls() {
            return new Control[0];
        }

        @Override
        public boolean isControlSupported(Control.Type control) {
            return false;
        }

        @Override
        public Control getControl(Control.Type control) {
            return null;
        }

        @Override
        public void addLineListener(LineListener listener) {
        }

        @Override
        public void removeLineListener(LineListener listener) {
        }
    }
}
