package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SideProgramTest {
    @Test
    public void sideEndsJustBeforeTheTrackEnds() {
        SideProgram program = new SideProgram();
        NowPlaying early = track("One", "Album", 10.0, 180.0);
        assertEquals(SideProgram.Action.NONE, program.decide(true, early, false, 0.4));
        assertEquals(SideProgram.Action.NONE, program.decide(true, early, true, 10.0));
        assertEquals(SideProgram.Action.NONE, program.decide(true, early, true, SideProgram.PAUSE_LEAD_SECONDS + 0.0001));
        assertEquals(SideProgram.Action.END_SIDE, program.decide(true, early, true, SideProgram.PAUSE_LEAD_SECONDS));
        assertEquals(SideProgram.Action.NONE, program.decide(true, early, true, 0.1));
    }

    @Test
    public void albumChangeCutsAndTheSameAlbumDoesNot() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 100.0), false, 90.0);
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Two", "First", 0.2, 80.0), false, 79.0));
        assertEquals(
                SideProgram.Action.CUT,
                program.decide(true, track("Three", "Second", 0.1, 90.0), false, 80.0));
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Four", "Third", 0.0, 90.0), false, 90.0));
    }

    @Test
    public void missingAlbumDoesNotCutUntilTheSideHasRunOut() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 30.0), true, 5.0);
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Two", null, 0.2, 40.0), false, 30.0));
        SideProgram late = new SideProgram();
        late.decide(true, track("One", "First", 1.0, 30.0), true, 5.0);
        assertEquals(
                SideProgram.Action.CUT,
                late.decide(true, track("Two", "First", 0.2, 40.0), true, 39.0));
    }

    @Test
    public void needleUpAndTheFirstLookDoNothing() {
        SideProgram program = new SideProgram();
        NowPlaying playing = track("One", "Album", 1.0, 10.0);
        assertEquals(SideProgram.Action.NONE, program.decide(false, playing, true, 0.1));
        assertEquals(SideProgram.Action.NONE, program.decide(true, playing, false, 5.0));
        program.reset();
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Other", "Elsewhere", 0.0, 10.0), false, 9.0));
    }

    @Test
    public void anEmptyReadDoesNotForgetTheAlbum() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 100.0), false, 90.0);
        assertEquals(SideProgram.Action.NONE, program.decide(true, NowPlaying.none(), false, null));
        assertEquals(
                SideProgram.Action.CUT,
                program.decide(true, track("Two", "Second", 0.1, 80.0), false, 70.0));
    }

    @Test
    public void pollSpeedsUpInTheLastSecond() {
        assertEquals(SideProgram.SLOW_POLL_NANOS, SideProgram.pollNanos(true, 1.1));
        assertEquals(SideProgram.FAST_POLL_NANOS, SideProgram.pollNanos(true, 1.0));
        assertEquals(SideProgram.FAST_POLL_NANOS, SideProgram.pollNanos(true, 0.2));
        assertEquals(SideProgram.SLOW_POLL_NANOS, SideProgram.pollNanos(false, 0.2));
        assertEquals(SideProgram.SLOW_POLL_NANOS, SideProgram.pollNanos(true, null));
        assertEquals(50_000_000L, SideProgram.FAST_POLL_NANOS);
        assertThrows(IllegalArgumentException.class, () -> {
            new SideProgram().decide(true, null, false, 1.0);
        });
    }

    private static NowPlaying track(String title, String album, double position, double duration) {
        return new NowPlaying(title, "Artist", album, position, duration);
    }
}
