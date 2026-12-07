package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class PlayTimeTest {
    @Test
    public void zeroIsTheUsualBehaviour() {
        PlayTime playTime = new PlayTime(new ManualClock());
        assertFalse(playTime.holding());
        assertEquals(0, playTime.remainingMinutes());
        assertEquals("0:00", PlayTime.text(0));
        playTime.setMinutes(0);
        assertFalse(playTime.holding());
    }

    @Test
    public void theCountdownStartsWhenItIsSetAndStaysAtZero() {
        ManualClock clock = new ManualClock();
        PlayTime playTime = new PlayTime(clock);
        playTime.setMinutes(90);
        assertTrue(playTime.holding());
        assertEquals(90, playTime.remainingMinutes());
        assertEquals("1:30", PlayTime.text(playTime.remainingMinutes()));
        clock.advance(60L * 1_000_000_000L);
        assertEquals(89, playTime.remainingMinutes());
        assertEquals("1:29", PlayTime.text(playTime.remainingMinutes()));
        assertTrue(playTime.holding());
        clock.advance(89L * 60L * 1_000_000_000L);
        assertFalse(playTime.holding());
        assertEquals(0, playTime.remainingMinutes());
        assertEquals("0:00", PlayTime.text(playTime.remainingMinutes()));
        clock.advance(5L * 60L * 1_000_000_000L);
        assertEquals(0, playTime.remainingMinutes());
        assertFalse(playTime.holding());
    }

    @Test
    public void settingItAgainStartsANewCountdown() {
        ManualClock clock = new ManualClock();
        PlayTime playTime = new PlayTime(clock);
        playTime.setMinutes(10);
        clock.advance(5L * 60L * 1_000_000_000L);
        playTime.setMinutes(10);
        assertEquals(10, playTime.remainingMinutes());
        assertEquals("0:05", PlayTime.text(5));
        assertEquals("7:00", PlayTime.text(PlayTime.MAX_MINUTES));
        assertEquals(7 * 60, PlayTime.MAX_MINUTES);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new PlayTime(null);
        });
        PlayTime playTime = new PlayTime(new ManualClock());
        assertThrows(IllegalArgumentException.class, () -> {
            playTime.setMinutes(-1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            playTime.setMinutes(PlayTime.MAX_MINUTES + 1);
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
