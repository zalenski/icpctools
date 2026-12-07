package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class ClockDriftTest {
    @Test
    public void regressionReportsTheOutputAgainstTheInput() {
        ClockDrift drift = new ClockDrift(48_000);
        feed(drift, 48_000, 120.0, 6.0, false);
        assertEquals(120.0, drift.ppm(), 1.0);
        assertEquals(0.0, drift.inputWallPpm(), 1.0);
        assertEquals(120.0, drift.outputWallPpm(), 1.5);
    }

    @Test
    public void aSlowOutputIsNegative() {
        ClockDrift drift = new ClockDrift(48_000);
        feed(drift, 48_000, -80.0, 6.0, false);
        assertEquals(-80.0, drift.ppm(), 1.0);
        assertEquals(-80.0, drift.outputWallPpm(), 1.5);
    }

    @Test
    public void aShortWindowStaysQuiet() {
        ClockDrift drift = new ClockDrift(48_000);
        feed(drift, 48_000, 50.0, 1.0, false);
        assertTrue(Double.isNaN(drift.ppm()));
    }

    @Test
    public void quantizedFramePositionStillFindsTheSlope() {
        ClockDrift drift = new ClockDrift(48_000, 12.0);
        feed(drift, 48_000, 200.0, 14.0, true);
        assertEquals(200.0, drift.ppm(), 80.0);
        assertTrue(Math.abs(drift.inputWallPpm()) < 5.0);
    }

    @Test
    public void aSmallBackwardStepDoesNotWipeTheWindow() {
        ClockDrift drift = new ClockDrift(48_000);
        feed(drift, 48_000, 40.0, 6.0, false);
        double ppm = drift.ppm();
        long nanos = 6_000_000_000L + ClockDrift.MIN_SPACING_NANOS;
        long input = Math.round(6.0 * 48_000) + 100L;
        long output = Math.round(Math.round(6.0 * 48_000) * (1.0 + 40.0 / 1_000_000.0)) - 100L;
        drift.observe(input, output, nanos);
        assertEquals(ppm, drift.ppm(), 0.0);
        assertFalse(Double.isNaN(drift.ppm()));
    }

    @Test
    public void aReopenedLineRestartsTheWindow() {
        ClockDrift drift = new ClockDrift(48_000);
        feed(drift, 48_000, 40.0, 6.0, false);
        assertFalse(Double.isNaN(drift.ppm()));
        drift.observe(0L, 0L, 7_000_000_000L);
        assertTrue(Double.isNaN(drift.ppm()));
        assertTrue(Double.isNaN(drift.inputWallPpm()));
    }

    @Test
    public void aStuckCounterFailsTheWallCheck() {
        ClockDrift drift = new ClockDrift(48_000);
        long step = ClockDrift.MIN_SPACING_NANOS;
        for (long t = 0L; t <= 6_000_000_000L; t += step) {
            long output = Math.round((t / 1_000_000_000.0) * 48_000);
            drift.observe(0L, output, t);
        }
        assertTrue(Double.isNaN(drift.ppm()));
        assertTrue(drift.outputWallPpm() > -1.0);
        assertTrue(drift.inputWallPpm() < -100_000.0);
    }

    @Test
    public void rejectsABadClock() {
        assertThrows(IllegalArgumentException.class, () -> {
            new ClockDrift(0.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new ClockDrift(48_000, 0.5);
        });
        ClockDrift drift = new ClockDrift(48_000);
        assertThrows(IllegalArgumentException.class, () -> {
            drift.observe(0L, 0L, -1L);
        });
    }

    private static void feed(ClockDrift drift, int rate, double ppm, double seconds, boolean quantize) {
        long step = ClockDrift.MIN_SPACING_NANOS;
        long span = (long) (seconds * 1_000_000_000.0);
        double ratio = 1.0 + ppm / 1_000_000.0;
        for (long t = 0L; t <= span; t += step) {
            double secs = t / 1_000_000_000.0;
            long input = Math.round(secs * rate);
            long output = Math.round(input * ratio);
            if (quantize) {
                output = (output / 1024L) * 1024L;
            }
            drift.observe(input, output, t);
        }
    }
}
