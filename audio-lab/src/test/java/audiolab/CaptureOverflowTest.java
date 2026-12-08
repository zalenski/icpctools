package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class CaptureOverflowTest {
    private static final int FRAME_BYTES = 4;
    private static final int BUFFER_BYTES = 4096;
    private static final double RATE = 48_000.0;

    @Test
    public void aFullLineCountsOnceUntilItHasRoom() {
        CaptureOverflow watch = watch();
        int full = BUFFER_BYTES;
        int mid = BUFFER_BYTES * 70 / 100;
        int room = BUFFER_BYTES * 40 / 100;
        assertEquals(0L, watch.observe(full, BUFFER_BYTES, queued(full), 0L, 1_000L));
        assertEquals(1L, watch.fullCount());
        assertEquals(0L, watch.gapCount());
        assertEquals(0L, watch.observe(full, BUFFER_BYTES, queued(full), 0L, 1_100L));
        assertEquals(1L, watch.fullCount());
        assertEquals(0L, watch.observe(mid, BUFFER_BYTES, queued(mid), 0L, 1_200L));
        assertEquals(1L, watch.fullCount());
        assertEquals(0L, watch.observe(room, BUFFER_BYTES, queued(room), 0L, 1_300L));
        assertEquals(0L, watch.observe(full, BUFFER_BYTES, queued(full), 0L, 2_000L));
        assertEquals(2L, watch.fullCount());
        assertEquals(0L, watch.gapCount());
    }

    @Test
    public void aPositionGapEstimatesTheFramesLost() {
        CaptureOverflow watch = watch();
        int available = 800;
        long read = 10_000L;
        watch.observe(available, BUFFER_BYTES, read + queued(available), read, 1_000L);
        assertEquals(0L, watch.gapCount());
        assertEquals(0L, watch.fullCount());
        long lost = 300L;
        long position = read + queued(available) + lost;
        assertEquals(lost, watch.observe(available, BUFFER_BYTES, position, read, 2_000L));
        assertEquals(1L, watch.gapCount());
        assertEquals(0L, watch.fullCount());
        assertEquals(0L, watch.observe(available, BUFFER_BYTES, position + 100L, read, 2_100L));
        assertEquals(1L, watch.gapCount());
        int room = BUFFER_BYTES * 20 / 100;
        watch.observe(room, BUFFER_BYTES, position + 100L, read + queued(available) - queued(room), 3_000L);
        assertEquals(200L, watch.observe(available, BUFFER_BYTES, read + queued(available) + lost + 100L + 200L, read, 4_000L));
        assertEquals(2L, watch.gapCount());
        assertEquals(0L, watch.fullCount());
    }

    @Test
    public void furtherLossInTheSameSpellDoesNotCountAgain() {
        OverflowLog log = new OverflowLog();
        CaptureOverflow watch = new CaptureOverflow(log, RATE, FRAME_BYTES);
        int available = BUFFER_BYTES * 80 / 100;
        long read = 500L;
        watch.observe(available, BUFFER_BYTES, read + queued(available), read, 1_000L);
        long first = 200L;
        long position = read + queued(available) + first;
        watch.observe(available, BUFFER_BYTES, position, read, 2_000L);
        long more = 128L;
        watch.observe(available, BUFFER_BYTES, position + more, read, 2_050L);
        assertEquals(1L, watch.gapCount());
        assertEquals(0L, watch.fullCount());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(1, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String text = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("capture gap lost " + (first + more) + " frames"));
        assertTrue(text.contains("1970-01-01T00:00:02Z"));
        assertTrue(text.contains("fill "));
        assertEquals(0, log.drain(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)));
        assertEquals(1L, log.gapCount());
        assertEquals(0L, log.fullCount());
    }

    @Test
    public void theFirstReadingDoesNotTreatALeadingPositionAsALoss() {
        CaptureOverflow watch = watch();
        int available = 400;
        assertEquals(0L, watch.observe(available, BUFFER_BYTES, 50_000L, 0L, 1_000L));
        assertEquals(0L, watch.fullCount());
        assertEquals(0L, watch.gapCount());
        assertEquals(0L, watch.observe(available, BUFFER_BYTES, 50_000L, 0L, 1_100L));
        assertEquals(0L, watch.fullCount());
        assertEquals(0L, watch.gapCount());
    }

    @Test
    public void theLogNamesTheTimeTheFramesAndTheFill() {
        OverflowLog log = new OverflowLog();
        CaptureOverflow watch = new CaptureOverflow(log, RATE, FRAME_BYTES);
        int available = 800;
        long read = 1_000L;
        watch.observe(available, BUFFER_BYTES, read + queued(available), read, 0L);
        long lost = 256L;
        watch.observe(available, BUFFER_BYTES, read + queued(available) + lost, read, 50L);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(1, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String text = bytes.toString(StandardCharsets.UTF_8);
        double fill = queued(available) * 1000.0 / RATE;
        String fillText = String.format(java.util.Locale.US, "%.1f", Double.valueOf(fill));
        assertTrue(text.contains("capture gap lost 256 frames fill " + fillText + " ms"));
        assertTrue(text.contains("1970-01-01T00:00:00.050Z"));
    }

    @Test
    public void aFullRingDropsTheLineAndStillCounts() {
        OverflowLog log = new OverflowLog();
        CaptureOverflow watch = new CaptureOverflow(log, RATE, FRAME_BYTES);
        int full = BUFFER_BYTES;
        int room = BUFFER_BYTES / 10;
        for (int i = 0; i < OverflowLog.CAPACITY + 3; i++) {
            watch.observe(full, BUFFER_BYTES, queued(full), 0L, i);
            watch.observe(room, BUFFER_BYTES, queued(room), 0L, i);
        }
        assertEquals(OverflowLog.CAPACITY + 3L, log.fullCount());
        assertEquals(0L, log.gapCount());
        assertEquals(3, log.dropped());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(OverflowLog.CAPACITY, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
    }

    @Test
    public void aFullBufferLogsCaptureFull() {
        OverflowLog log = new OverflowLog();
        CaptureOverflow watch = new CaptureOverflow(log, RATE, FRAME_BYTES);
        int full = BUFFER_BYTES;
        watch.observe(full, BUFFER_BYTES, queued(full), 0L, 50L);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(1, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String text = bytes.toString(StandardCharsets.UTF_8);
        double fill = queued(full) * 1000.0 / RATE;
        String fillText = String.format(java.util.Locale.US, "%.1f", Double.valueOf(fill));
        assertTrue(text.contains("capture full fill " + fillText + " ms"));
        assertTrue(text.contains("1970-01-01T00:00:00.050Z"));
        assertEquals(1L, watch.fullCount());
        assertEquals(0L, watch.gapCount());
    }

    @Test
    public void aFullBufferWithAGapOnTheSameReadIsAGap() {
        OverflowLog log = new OverflowLog();
        CaptureOverflow watch = new CaptureOverflow(log, RATE, FRAME_BYTES);
        int available = 800;
        long read = 1_000L;
        watch.observe(available, BUFFER_BYTES, read + queued(available), read, 1_000L);
        long lost = 300L;
        long position = read + queued(BUFFER_BYTES) + lost;
        assertEquals(lost, watch.observe(BUFFER_BYTES, BUFFER_BYTES, position, read, 2_000L));
        assertEquals(0L, watch.fullCount());
        assertEquals(1L, watch.gapCount());
        assertEquals(0L, watch.observe(BUFFER_BYTES, BUFFER_BYTES, position, read, 2_100L));
        assertEquals(1L, watch.fullCount());
        assertEquals(1L, watch.gapCount());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(2, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String text = bytes.toString(StandardCharsets.UTF_8);
        double fill = queued(BUFFER_BYTES) * 1000.0 / RATE;
        String fillText = String.format(java.util.Locale.US, "%.1f", Double.valueOf(fill));
        assertTrue(text.contains("capture gap lost 300 frames"));
        assertTrue(text.contains("capture full fill " + fillText + " ms"));
    }

    @Test
    public void aResetDropsThePositionBaseline() {
        CaptureOverflow watch = watch();
        int available = 800;
        long read = 1_000L;
        watch.observe(available, BUFFER_BYTES, read + queued(available), read, 1_000L);
        long lost = 300L;
        watch.observe(available, BUFFER_BYTES, read + queued(available) + lost, read, 2_000L);
        assertEquals(1L, watch.gapCount());
        watch.reset();
        assertEquals(0L, watch.observe(available, BUFFER_BYTES, 80_000L, read, 3_000L));
        assertEquals(1L, watch.gapCount());
        assertEquals(0L, watch.fullCount());
        assertEquals(0L, watch.observe(available, BUFFER_BYTES, 80_000L, read, 3_100L));
        assertEquals(1L, watch.gapCount());
    }

    @Test
    public void rejectsBadArguments() {
        OverflowLog log = new OverflowLog();
        assertThrows(IllegalArgumentException.class, () -> {
            new CaptureOverflow(null, RATE, FRAME_BYTES);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new CaptureOverflow(log, 0.0, FRAME_BYTES);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new CaptureOverflow(log, RATE, 0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            log.drain(null);
        });
    }

    private static CaptureOverflow watch() {
        return new CaptureOverflow(new OverflowLog(), RATE, FRAME_BYTES);
    }

    private static long queued(int availableBytes) {
        return availableBytes / FRAME_BYTES;
    }
}
