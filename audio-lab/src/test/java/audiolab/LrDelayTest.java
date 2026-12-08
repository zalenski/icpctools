package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class LrDelayTest {
    @Test
    public void theReadoutNamesTheDelayedSide() {
        assertEquals("0 ms", LpPlayerUi.lrDelayText(0));
        assertEquals("L +120 ms", LpPlayerUi.lrDelayText(120));
        assertEquals("R +37 ms", LpPlayerUi.lrDelayText(-37));
        assertEquals("L +500 ms", LpPlayerUi.lrDelayText((int) LpEngine.MAX_RIGHT_DELAY_MILLIS));
        assertEquals("R +500 ms", LpPlayerUi.lrDelayText((int) -LpEngine.MAX_RIGHT_DELAY_MILLIS));
    }

    @Test
    public void theFineReadoutNamesTheSideAndTheTotal() {
        assertEquals("0.00 ms, total 0.00 ms", LpPlayerUi.lrFineText(0.0, 0.0));
        assertEquals("L +0.01 ms, total L +119.01 ms", LpPlayerUi.lrFineText(0.01, 119.01));
        assertEquals("R +1.50 ms, total L +117.50 ms", LpPlayerUi.lrFineText(-1.5, 117.5));
        assertEquals("L +3.00 ms, total R +116.00 ms", LpPlayerUi.lrFineText(3.0, -116.0));
    }

    @Test
    public void coarsePlusFineKeepsTheSign() {
        assertEquals(119.01, LpEngine.combinedRightDelayMillis(119.0, LpEngine.fineMillis(1)), 1e-12);
        assertEquals(-119.01, LpEngine.combinedRightDelayMillis(-119.0, LpEngine.fineMillis(-1)), 1e-12);
        assertEquals(116.0, LpEngine.combinedRightDelayMillis(119.0, LpEngine.fineMillis(-LpEngine.FINE_DELAY_STEPS)), 1e-12);
        assertEquals(2.0, LpEngine.combinedRightDelayMillis(-1.0, LpEngine.fineMillis(LpEngine.FINE_DELAY_STEPS)), 1e-12);
        assertEquals(0.0, LpEngine.combinedRightDelayMillis(1.0, LpEngine.fineMillis(-100)), 1e-12);
        assertEquals(LpEngine.maxTotalDelayMillis(), LpEngine.combinedRightDelayMillis(
                LpEngine.MAX_RIGHT_DELAY_MILLIS,
                LpEngine.fineMillis(LpEngine.FINE_DELAY_STEPS)), 0.0);
    }
}
