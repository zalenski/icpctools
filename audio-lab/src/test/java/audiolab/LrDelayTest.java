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
}
