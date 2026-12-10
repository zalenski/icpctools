package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class DecibelsTest {
    @Test
    public void sliderPositionsRoundTrip() {
        double[] maxima = new double[] {0.0, 12.0};
        for (int m = 0; m < maxima.length; m++) {
            double maximum = maxima[m];
            for (int position = 0; position <= Decibels.STEPS; position++) {
                double db = Decibels.sliderToDb(position, maximum);
                assertEquals(position, Decibels.dbToSlider(db, maximum));
            }
        }
    }

    @Test
    public void theScaleIsStrictlyIncreasing() {
        double[] maxima = new double[] {0.0, 12.0};
        for (int m = 0; m < maxima.length; m++) {
            double maximum = maxima[m];
            double previous = Decibels.sliderToDb(0, maximum);
            for (int position = 1; position <= Decibels.STEPS; position++) {
                double db = Decibels.sliderToDb(position, maximum);
                assertTrue(db > previous);
                previous = db;
            }
            assertEquals(Double.NEGATIVE_INFINITY, Decibels.sliderToDb(0, maximum), 0.0);
            assertEquals(maximum, Decibels.sliderToDb(Decibels.STEPS, maximum), 0.0);
        }
    }

    @Test
    public void unityStaysOnZeroDecibels() {
        assertEquals(0.0, Decibels.sliderToDb(Decibels.dbToSlider(0.0, 12.0), 12.0), 0.0);
        assertEquals(0.0, Decibels.sliderToDb(850, 12.0), 0.0);
        assertEquals(0.0, Decibels.sliderToDb(Decibels.dbToSlider(0.0, 0.0), 0.0), 0.0);
        assertEquals(Decibels.STEPS, Decibels.dbToSlider(0.0, 0.0));
    }

    @Test
    public void theDeskTaperHitsItsBreakpoints() {
        assertEquals(12.0, Decibels.sliderToDb(Decibels.STEPS, 12.0), 0.0);
        assertEquals(0.0, Decibels.sliderToDb(850, 12.0), 0.0);
        assertEquals(-10.0, Decibels.sliderToDb(600, 12.0), 0.0);
        assertEquals(-20.0, Decibels.sliderToDb(350, 12.0), 0.0);
        assertEquals(-40.0, Decibels.sliderToDb(150, 12.0), 0.0);
        assertEquals(Decibels.FLOOR_DB, Decibels.sliderToDb(1, 12.0), 0.0);
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.sliderToDb(0, 12.0), 0.0);
        assertEquals(0.0, Decibels.sliderToDb(Decibels.STEPS, 0.0), 0.0);
        assertEquals(-10.0, Decibels.sliderToDb(750, 0.0), 0.0);
        assertEquals(-20.0, Decibels.sliderToDb(500, 0.0), 0.0);
        assertEquals(-40.0, Decibels.sliderToDb(250, 0.0), 0.0);
        assertEquals(Decibels.FLOOR_DB, Decibels.sliderToDb(1, 0.0), 0.0);
        double fine = Decibels.sliderToDb(600, 12.0) - Decibels.sliderToDb(601, 12.0);
        double coarse = Decibels.sliderToDb(1, 12.0) - Decibels.sliderToDb(2, 12.0);
        assertTrue(Math.abs(fine) < Math.abs(coarse));
    }

    @Test
    public void negativeInfinityIsSilence() {
        assertEquals(0.0, Decibels.toFactor(Double.NEGATIVE_INFINITY), 0.0);
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.fromFactor(0.0), 0.0);
        assertEquals(1.0, Decibels.toFactor(0.0), 1.0e-12);
        assertEquals(0.0, Decibels.fromFactor(1.0), 1.0e-12);
        assertEquals("−∞ dB", Decibels.format(Double.NEGATIVE_INFINITY));
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.parse(Decibels.format(Double.NEGATIVE_INFINITY)), 0.0);
    }

    @Test
    public void textRoundTripsAndAcceptsTheSpokenForms() {
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.parse("-inf"), 0.0);
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.parse("−∞"), 0.0);
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.parse("off"), 0.0);
        assertEquals(Double.NEGATIVE_INFINITY, Decibels.parse("  -Infinity dB "), 0.0);
        assertEquals(12.0, Decibels.parse("+12.0 dB"), 0.0);
        assertEquals(-3.5, Decibels.parse("−3.5"), 0.0);
        assertEquals(0.0, Decibels.parse("0 dB"), 0.0);
        double[] levels = new double[] {12.0, 0.0, -6.0, -60.0, Double.NEGATIVE_INFINITY};
        for (int i = 0; i < levels.length; i++) {
            String text = Decibels.format(levels[i]);
            assertEquals(text, Decibels.format(Decibels.parse(text)));
        }
        assertThrows(IllegalArgumentException.class, () -> {
            Decibels.parse("loud");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            Decibels.toFactor(Double.NaN);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            Decibels.fromFactor(-1.0);
        });
    }
}
