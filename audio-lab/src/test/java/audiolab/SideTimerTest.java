package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SideTimerTest {
    @Test
    public void countsOnlyWhileTheRecordIsPlaying() {
        ManualClock clock = new ManualClock();
        SideTimer timer = new SideTimer(clock, 10.0);
        timer.setRunning(true);
        clock.advance(4_000_000_000L);
        assertEquals(4.0, timer.elapsedSeconds(), 1e-9);
        timer.setRunning(false);
        clock.advance(5_000_000_000L);
        assertEquals(4.0, timer.elapsedSeconds(), 1e-9);
        timer.setRunning(true);
        clock.advance(1_000_000_000L);
        assertEquals(5.0, timer.elapsedSeconds(), 1e-9);
        assertFalse(timer.expired());
    }

    @Test
    public void expiresAtTheSideLengthAndASingleIsShorter() {
        ManualClock clock = new ManualClock();
        SideTimer timer = new SideTimer(clock);
        assertEquals(SideTimer.LP_SIDE_SECONDS, timer.sideSeconds(), 0.0);
        timer.setRunning(true);
        clock.advance(Math.round(SideTimer.LP_SIDE_SECONDS * 1_000_000_000.0) - 1L);
        assertFalse(timer.expired());
        clock.advance(1L);
        assertTrue(timer.expired());
        timer.setSideSeconds(SideTimer.SINGLE_SIDE_SECONDS);
        assertTrue(timer.expired());
        timer.reset();
        assertEquals(0.0, timer.elapsedSeconds(), 0.0);
        assertFalse(timer.expired());
        clock.advance(Math.round(SideTimer.SINGLE_SIDE_SECONDS * 1_000_000_000.0));
        assertEquals(0.0, timer.elapsedSeconds(), 0.0);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new SideTimer(null);
        });
        ManualClock clock = new ManualClock();
        assertThrows(IllegalArgumentException.class, () -> {
            new SideTimer(clock, 0.0);
        });
        SideTimer timer = new SideTimer(clock, 1.0);
        assertThrows(IllegalArgumentException.class, () -> {
            timer.setSideSeconds(Double.NaN);
        });
    }

    private static final class ManualClock implements NanoClock {
        private long now;

        @Override
        public long nanoTime() {
            return now;
        }

        private void advance(long nanos) {
            now += nanos;
        }
    }
}
