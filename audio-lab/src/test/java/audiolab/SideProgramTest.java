package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SideProgramTest {
    @Test
    public void anExpiredSideWaitsForTheNextTrack() {
        SideProgram program = new SideProgram();
        NowPlaying early = track("One", "Album", 10.0, 180.0);
        assertEquals(SideProgram.Action.NONE, program.decide(true, early, false));
        assertEquals(SideProgram.Action.NONE, program.decide(true, early, true));
        assertEquals(
                SideProgram.Action.CUT,
                program.decide(true, track("Two", "Album", 0.0, 200.0), true));
        assertEquals(SideProgram.Action.NONE, program.decide(true, track("Three", "Album", 1.0, 200.0), true));
    }

    @Test
    public void albumChangeCutsAndTheSameAlbumDoesNot() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 100.0), false);
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Two", "First", 0.2, 80.0), false));
        assertEquals(
                SideProgram.Action.CUT,
                program.decide(true, track("Three", "Second", 0.1, 90.0), false));
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Four", "Third", 0.0, 90.0), false));
    }

    @Test
    public void missingAlbumDoesNotCutUntilTheSideHasRunOut() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 30.0), true);
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Two", null, 0.2, 40.0), false));
        SideProgram late = new SideProgram();
        late.decide(true, track("One", "First", 1.0, 30.0), true);
        assertEquals(
                SideProgram.Action.CUT,
                late.decide(true, track("Two", "First", 0.2, 40.0), true));
    }

    @Test
    public void lpOffNeverCutsAndDoesNotCatchUpLater() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 100.0), false);
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(false, track("Two", "Second", 0.0, 80.0), true));
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Two", "Second", 1.0, 80.0), true));
        assertEquals(
                SideProgram.Action.CUT,
                program.decide(true, track("Three", "Third", 0.0, 80.0), false));
    }

    @Test
    public void needleUpAndTheFirstLookDoNothing() {
        SideProgram program = new SideProgram();
        NowPlaying playing = track("One", "Album", 1.0, 10.0);
        assertEquals(SideProgram.Action.NONE, program.decide(false, playing, true));
        assertEquals(SideProgram.Action.NONE, program.decide(true, playing, false));
        program.reset();
        assertEquals(
                SideProgram.Action.NONE,
                program.decide(true, track("Other", "Elsewhere", 0.0, 10.0), false));
    }

    @Test
    public void anEmptyReadDoesNotForgetTheAlbum() {
        SideProgram program = new SideProgram();
        program.decide(true, track("One", "First", 1.0, 100.0), false);
        assertEquals(SideProgram.Action.NONE, program.decide(true, NowPlaying.none(), false));
        assertEquals(
                SideProgram.Action.CUT,
                program.decide(true, track("Two", "Second", 0.1, 80.0), false));
    }

    @Test
    public void aFollowedTrackDoesNotCutUntilTheNextChange() {
        SideProgram open = new SideProgram();
        open.decide(true, track("One", "First", 1.0, 100.0), false);
        open.follow(track("Two", "Second", 0.0, 80.0));
        assertEquals(SideProgram.Action.NONE, open.decide(true, track("Two", "Second", 1.0, 80.0), false));
        assertEquals(SideProgram.Action.CUT, open.decide(true, track("Three", "Third", 0.0, 80.0), false));

        SideProgram late = new SideProgram();
        late.decide(true, track("One", "First", 1.0, 100.0), true);
        late.follow(track("Two", "First", 0.0, 100.0));
        assertEquals(SideProgram.Action.NONE, late.decide(true, track("Two", "First", 1.0, 100.0), true));
        assertEquals(SideProgram.Action.CUT, late.decide(true, track("Three", "First", 0.0, 100.0), true));
        assertThrows(IllegalArgumentException.class, () -> {
            late.follow(null);
        });
    }

    @Test
    public void anExpiredSidePollsOneRoundTripApart() {
        assertEquals(SideProgram.SLOW_POLL_NANOS, SideProgram.pollNanos(true, false, 80_000_000L));
        assertEquals(SideProgram.SLOW_POLL_NANOS, SideProgram.pollNanos(false, true, 80_000_000L));
        assertEquals(80_000_000L, SideProgram.pollNanos(true, true, 80_000_000L));
        assertEquals(SideProgram.FAST_POLL_NANOS, SideProgram.pollNanos(true, true, -1L));
        assertEquals(0L, SideProgram.waitNanos(80_000_000L, 80_000_000L));
        assertEquals(0L, SideProgram.waitNanos(80_000_000L, 90_000_000L));
        assertEquals(30_000_000L, SideProgram.waitNanos(80_000_000L, 50_000_000L));
        assertThrows(IllegalArgumentException.class, () -> {
            new SideProgram().decide(true, null, false);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            SideProgram.waitNanos(-1L, 0L);
        });
    }

    private static NowPlaying track(String title, String album, double position, double duration) {
        return new NowPlaying(title, "Artist", album, position, duration);
    }
}
