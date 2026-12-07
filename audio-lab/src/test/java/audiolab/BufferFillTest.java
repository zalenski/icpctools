package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class BufferFillTest {
    @Test
    public void convertsQueuedFramesToMilliseconds() {
        assertEquals(100.0, BufferFill.millis(4_800L, 0L, 48_000), 0.0);
        assertEquals(-10.0, BufferFill.millis(0L, 480L, 48_000), 0.0);
    }

    @Test
    public void theFirstSampleSnapsAndLaterSamplesSlew() {
        BufferFill fill = new BufferFill(1.0);
        fill.observe(4_800L, 0L, 48_000, 0.0);
        assertEquals(100.0, fill.millis(), 0.0);
        assertEquals(100.0, fill.rawMillis(), 0.0);
        fill.observe(0L, 0L, 48_000, 1.0);
        assertEquals(0.0, fill.rawMillis(), 0.0);
        assertTrue(fill.millis() < 100.0);
        assertTrue(fill.millis() > 30.0);
    }

    @Test
    public void rejectsABadRate() {
        assertThrows(IllegalArgumentException.class, () -> {
            BufferFill.millis(0L, 0L, 0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new BufferFill(-1.0);
        });
        BufferFill fill = new BufferFill();
        assertThrows(IllegalArgumentException.class, () -> {
            fill.observe(0L, 0L, 48_000, -0.1);
        });
    }
}
