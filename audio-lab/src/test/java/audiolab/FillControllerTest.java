package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class FillControllerTest {
    @Test
    public void oneBlockOnlyMovesByTheSlew() {
        FillController controller = new FillController(48_000, 10.0);
        double step = FillController.DEFAULT_SLEW_PPM_PER_SECOND * 256 / 48_000.0;
        assertEquals(step, controller.nextPpm(0.0, 256), 1.0e-9);
        assertEquals(-step, new FillController(48_000, 10.0).nextPpm(40.0, 256), 1.0e-9);
    }

    @Test
    public void theRatioClampsThenSlewsBackToZeroWhenDisabled() {
        FillController controller = new FillController(48_000, 10.0);
        double previous = -1.0;
        boolean reached = false;
        for (int i = 0; i < 20_000; i++) {
            double ppm = controller.nextPpm(0.0, 256);
            assertTrue(ppm <= DriftResampler.MAX_PPM);
            assertTrue(ppm >= previous);
            previous = ppm;
            if (ppm > DriftResampler.MAX_PPM - 1.0) {
                reached = true;
                break;
            }
        }
        assertTrue(reached);
        controller.setEnabled(false);
        for (int i = 0; i < 20_000; i++) {
            double ppm = controller.nextPpm(0.0, 256);
            assertTrue(ppm >= -1.0e-6);
            assertTrue(ppm <= DriftResampler.MAX_PPM);
        }
        assertEquals(0.0, controller.ppm(), 1.0e-6);
        assertFalse(controller.enabled());
    }

    @Test
    public void aFastClockIsBroughtBackToTheTargetFill() {
        double rate = 48_000.0;
        int block = 256;
        double buffer = 1_024.0;
        double target = 512.0;
        double clockPpm = 100.0;
        FillController controller = new FillController(rate, target / rate * 1000.0);
        double fill = target;
        int blocks = (int) (rate / block * 20);
        for (int i = 0; i < blocks; i++) {
            double ppm = controller.nextPpm(fill / rate * 1000.0, block);
            double produced = block * (1.0 + ppm / 1_000_000.0);
            double consumed = block * (1.0 + clockPpm / 1_000_000.0);
            fill += produced - consumed;
            if (fill > buffer) {
                fill = buffer;
            }
            if (fill < 0.0) {
                fill = 0.0;
            }
        }
        assertEquals(target, fill, 30.0);
        assertEquals(clockPpm, controller.ppm(), 15.0);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new FillController(0.0, 10.0);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new FillController(48_000, -1.0);
        });
        FillController controller = new FillController(48_000, 10.0);
        assertThrows(IllegalArgumentException.class, () -> {
            controller.nextPpm(10.0, -1);
        });
    }
}
