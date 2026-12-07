package audiolab;

/**
 * Carries out a {@link SideProgram.Action}.
 * Ending a side pauses first, waits out the needle delay so audio already in the
 * {@link DelayLine} can finish, then lifts. A cut silences immediately, then pauses,
 * seeks to the start when that works, and lifts. Pause and seek failures still lift.
 */
public final class SidePerformer {
    public void endSide(MediaControl media, Clock clock, double needleWaitSeconds, Runnable lift)
            throws InterruptedException {
        if (media == null || clock == null || lift == null) {
            throw new IllegalArgumentException("endSide");
        }
        if (!Double.isFinite(needleWaitSeconds) || needleWaitSeconds < 0.0) {
            throw new IllegalArgumentException("wait");
        }
        try {
            media.pause();
        } catch (RuntimeException ex) {
            // The lift still has to happen if the player is already stopped.
        }
        long wait = Math.round(needleWaitSeconds * 1_000_000_000.0);
        long floor = Math.round(DelayLine.DEFAULT_SECONDS * 1_000_000_000.0);
        if (wait < floor) {
            wait = floor;
        }
        clock.sleep(wait);
        lift.run();
    }

    public void cut(MediaControl media, TrackSeek seek, Runnable silence, Runnable lift) {
        if (media == null || seek == null || silence == null || lift == null) {
            throw new IllegalArgumentException("cut");
        }
        silence.run();
        try {
            media.pause();
        } catch (RuntimeException ex) {
            // The speakers are already quiet.
        }
        try {
            seek.seek(0.0);
        } catch (RuntimeException ex) {
            // Not every player can seek. The next drop still starts from silence.
        }
        lift.run();
    }
}
