package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DriftTextTest {
    @Test
    public void showsPpmAndFillForEachOutput() {
        assertEquals(
                "Clock: measuring, capture full 0, capture gap 0",
                DriftText.line(Double.NaN, Double.NaN, Double.NaN, 0L, false, 0.0, 0.0, 0.0, 0L, 0L, 0L));
        assertEquals(
                "Clock: measuring, 11 ms, target 43 ms, underruns 0, capture full 3, capture gap 1",
                DriftText.line(Double.NaN, 10.6, 42.6, 0L, false, 0.0, 0.0, 0.0, 0L, 3L, 1L));
        assertEquals(
                "Clock: +12 ppm, 21 ms, target 43 ms, underruns 2, capture full 1, capture gap 0",
                DriftText.line(12.4, 21.2, 43.0, 2L, false, 0.0, 0.0, 0.0, 0L, 1L, 0L));
        assertEquals(
                "Clock: -3 ppm, 18 ms, target 43 ms, underruns 1, capture full 5, capture gap 2   right: +40 ppm, 9 ms, target 40 ms, underruns 4",
                DriftText.line(-3.2, 18.0, 42.6, 1L, true, 40.4, 9.4, 40.2, 4L, 5L, 2L));
    }
}
