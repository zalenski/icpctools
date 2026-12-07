package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DriftTextTest {
    @Test
    public void showsPpmAndFillForEachOutput() {
        assertEquals("Clock: measuring", DriftText.line(Double.NaN, Double.NaN, false, 0.0, 0.0));
        assertEquals("Clock: measuring, 11 ms", DriftText.line(Double.NaN, 10.6, false, 0.0, 0.0));
        assertEquals("Clock: +12 ppm, 21 ms", DriftText.line(12.4, 21.2, false, 0.0, 0.0));
        assertEquals(
                "Clock: -3 ppm, 18 ms   right: +40 ppm, 9 ms",
                DriftText.line(-3.2, 18.0, true, 40.4, 9.4));
    }
}
