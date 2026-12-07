package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SmoothedParameterTest {
    @Test
    public void startsAtTheInitialValue() {
        SmoothedParameter parameter = new SmoothedParameter(440.0, 48_000, 0.02);
        assertEquals(440.0, parameter.current(), 0.0);
        assertEquals(440.0, parameter.target(), 0.0);
        assertEquals(440.0, parameter.skip(256), 0.0);
    }

    @Test
    public void movesTowardTheTargetWithoutOvershoot() {
        SmoothedParameter parameter = new SmoothedParameter(0.0, 1_000.0, 1.0);
        parameter.setTarget(100.0);
        double first = parameter.next();
        assertTrue(first > 0.0);
        assertTrue(first < 100.0);
        double previous = first;
        for (int i = 0; i < 1_000; i++) {
            double value = parameter.next();
            assertTrue(value >= previous);
            assertTrue(value <= 100.0);
            previous = value;
        }
        assertTrue(previous > 50.0);
    }

    @Test
    public void skipLandsOnTheTarget() {
        SmoothedParameter parameter = new SmoothedParameter(12_000.0, 48_000, 0.02);
        parameter.setTarget(1_000.0);
        assertEquals(1_000.0, parameter.skip(48_000), 0.0);
        assertEquals(1_000.0, parameter.skip(0), 0.0);
    }

    @Test
    public void snapSetsTheCurrentValueImmediately() {
        SmoothedParameter parameter = new SmoothedParameter(1.0, 48_000, 10.0);
        parameter.snap(0.25);
        assertEquals(0.25, parameter.target(), 0.0);
        assertEquals(0.25, parameter.current(), 0.0);
        assertEquals(0.25, parameter.next(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> {
            parameter.snap(Double.NaN);
        });
    }

    @Test
    public void zeroTimeConstantSnaps() {
        SmoothedParameter parameter = new SmoothedParameter(1.0, 48_000, 0.0);
        parameter.setTarget(2.5);
        assertEquals(2.5, parameter.next(), 0.0);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new SmoothedParameter(Double.NaN, 48_000, 0.02);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new SmoothedParameter(1.0, 0.0, 0.02);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new SmoothedParameter(1.0, 48_000, -1.0);
        });
        SmoothedParameter parameter = new SmoothedParameter(1.0, 48_000, 0.02);
        assertThrows(IllegalArgumentException.class, () -> {
            parameter.setTarget(Double.POSITIVE_INFINITY);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            parameter.skip(-1);
        });
    }
}
