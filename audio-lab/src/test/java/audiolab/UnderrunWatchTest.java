package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class UnderrunWatchTest {
    @Test
    public void anEmptyBufferCountsOnceUntilItRecovers() {
        FillController controller = new FillController(48_000, 40.0);
        UnderrunLog log = new UnderrunLog("Speakers");
        UnderrunWatch watch = new UnderrunWatch(controller, log, 80.0);
        assertTrue(watch.observe(0.2, false, 1_000L));
        assertFalse(watch.observe(0.0, false, 1_100L));
        assertFalse(watch.observe(-2.0, true, 1_200L));
        assertEquals(1L, watch.count());
        assertEquals(50.0, controller.targetMillis(), 1.0e-9);
        assertFalse(watch.observe(3.0, false, 1_300L));
        assertEquals(1L, watch.count());
        assertFalse(watch.observe(UnderrunWatch.RECOVER_MILLIS, false, 1_400L));
        assertTrue(watch.observe(0.4, false, 2_000L));
        assertEquals(2L, watch.count());
        assertEquals(60.0, controller.targetMillis(), 1.0e-9);
    }

    @Test
    public void aStarvedLineCountsEvenWhenThePositionStillLooksFull() {
        FillController controller = new FillController(48_000, 40.0);
        UnderrunWatch watch = new UnderrunWatch(controller, new UnderrunLog("Right"), 45.0);
        assertTrue(watch.observe(30.0, true, 5_000L));
        assertEquals(1L, watch.count());
        assertEquals(45.0, controller.targetMillis(), 1.0e-9);
        assertFalse(watch.observe(12.0, false, 6_000L));
        assertTrue(watch.observe(0.0, false, 7_000L));
        assertEquals(2L, watch.count());
        assertEquals(45.0, controller.targetMillis(), 1.0e-9);
        assertFalse(watch.observe(0.0, true, 8_000L));
    }

    @Test
    public void theLogNamesTheOutputAndTheFill() {
        UnderrunLog log = new UnderrunLog("Speakers");
        UnderrunWatch watch = new UnderrunWatch(new FillController(48_000, 40.0), log, 80.0);
        watch.observe(0.4, false, 0L);
        watch.observe(0.1, false, 50L);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(1, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String text = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("underrun Speakers fill 0.4 ms"));
        assertTrue(text.contains("1970-01-01T00:00:00Z"));
        assertEquals(0, log.drain(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)));
        assertEquals(1L, log.count());
    }

    @Test
    public void aFullRingDropsTheLineAndStillCounts() {
        UnderrunLog log = new UnderrunLog("Speakers");
        UnderrunWatch watch = new UnderrunWatch(new FillController(48_000, 10.0), log, 10_000.0);
        for (int i = 0; i < UnderrunLog.CAPACITY + 3; i++) {
            assertTrue(watch.observe(0.0, false, i));
            assertFalse(watch.observe(UnderrunWatch.RECOVER_MILLIS, false, i));
        }
        assertEquals(UnderrunLog.CAPACITY + 3L, log.count());
        assertEquals(3, log.dropped());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(UnderrunLog.CAPACITY, log.drain(new PrintStream(bytes, true, StandardCharsets.UTF_8)));
    }

    @Test
    public void rejectsBadArguments() {
        FillController controller = new FillController(48_000, 10.0);
        UnderrunLog log = new UnderrunLog("Speakers");
        assertThrows(IllegalArgumentException.class, () -> {
            new UnderrunWatch(null, log, 20.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new UnderrunWatch(controller, null, 20.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new UnderrunWatch(controller, log, -1.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new UnderrunLog("");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            controller.raiseTarget(-1.0, 20.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            log.drain(null);
        });
    }
}
