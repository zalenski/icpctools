package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VuNeedleTest {
    @Test
    public void stepReachesNinetyNinePercentInThreeHundredMilliseconds() {
        VuNeedle needle = new VuNeedle();
        double dt = 0.0001;
        int steps = 5000;
        double t99 = -1.0;
        double max = 0.0;
        for (int i = 1; i <= steps; i++) {
            needle.step(1.0, dt);
            double position = needle.position();
            if (position > max) {
                max = position;
            }
            if (t99 < 0.0 && position >= 0.99) {
                t99 = i * dt;
            }
        }
        assertEquals(VuNeedle.RISE_SECONDS, t99, 0.002);
        assertTrue(max > 1.01, "overshoot was under 1%");
        assertTrue(max < 1.015, "overshoot was over 1.5%");
        for (int i = steps + 1; i <= 20000; i++) {
            needle.step(1.0, dt);
        }
        assertEquals(1.0, needle.position(), 0.001);
    }

    @Test
    public void sixtyFramesPerSecondStillMeetsTheSpec() {
        VuNeedle needle = new VuNeedle();
        double frame = 1.0 / 60.0;
        double atSeventeen = 0.0;
        double max = 0.0;
        for (int i = 1; i <= 120; i++) {
            needle.step(1.0, frame);
            double position = needle.position();
            if (position > max) {
                max = position;
            }
            if (i == 17) {
                atSeventeen = position;
            }
            if (i == 18) {
                assertEquals(0.99, position, 1.0e-4);
                assertEquals(0.300, i * frame, 0.0001);
            }
        }
        assertTrue(atSeventeen < 0.99);
        assertTrue(max > 1.01);
        assertTrue(max < 1.015);
    }

    @Test
    public void rejectsABadStep() {
        VuNeedle needle = new VuNeedle();
        assertThrows(IllegalArgumentException.class, () -> {
            needle.step(Double.NaN, 0.01);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            needle.step(1.0, -0.01);
        });
        needle.step(0.5, 0.0);
        assertEquals(0.0, needle.position(), 0.0);
    }
}
