package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SideMessageTest {
    @Test
    public void resumeClearsOnlyTheSideAndAlbumNotices() {
        assertEquals(" ", LpPlayerUi.clearedOnResume("Side ended"));
        assertEquals(" ", LpPlayerUi.clearedOnResume("Album changed"));
        assertEquals("needle up", LpPlayerUi.clearedOnResume("needle up"));
        assertEquals("line busy", LpPlayerUi.clearedOnResume("line busy"));
        assertEquals(" ", LpPlayerUi.clearedOnResume(" "));
        assertEquals(" ", LpPlayerUi.clearedOnResume(null));
    }
}
