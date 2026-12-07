package audiolab;

/**
 * When to end a side, and how fast to ask now-playing again.
 * The side keeps playing after {@link SideTimer#expired()} until the current track is
 * within {@link #PAUSE_LEAD_SECONDS} of its predicted end. A track change onto a
 * different album runs out like a side end, and so does a track change after the side has
 * already run out. {@link #decide} is safe to call from another thread than {@link #reset}.
 */
public final class SideProgram {
    /**
     * Pause this long before the predicted end, once the side length has passed.
     * 50 ms. The 0.2 s delay covers the rest of a 176 ms round trip plus a 50 ms poll gap.
     */
    public static final double PAUSE_LEAD_SECONDS = 0.05;
    /** Poll quickly during the last second, when the track or the album is about to change. */
    public static final double FAST_WINDOW_SECONDS = 1.0;
    public static final long SLOW_POLL_NANOS = 1_000_000_000L;
    public static final long FAST_POLL_NANOS = 50_000_000L;

    public enum Action {
        NONE,
        /** Pause, let the needle-down delay finish, then lift. */
        END_SIDE,
        /** Clear the new album from the delay, run out on silence, then lift like a side end. */
        CUT
    }

    private NowPlaying previous = NowPlaying.none();
    private boolean latched;

    public synchronized void reset() {
        previous = NowPlaying.none();
        latched = false;
    }

    public synchronized Action decide(
            boolean needleDown,
            NowPlaying current,
            boolean sideExpired,
            Double remainingSeconds) {
        if (current == null) {
            throw new IllegalArgumentException("current");
        }
        if (!needleDown || latched) {
            return Action.NONE;
        }
        if (!current.hasTrack()) {
            return Action.NONE;
        }
        if (trackChanged(previous, current)) {
            boolean cut = differentAlbum(previous, current) || sideExpired;
            previous = current;
            if (cut) {
                latched = true;
                return Action.CUT;
            }
            return Action.NONE;
        }
        previous = current;
        if (sideExpired && remainingSeconds != null && remainingSeconds <= PAUSE_LEAD_SECONDS) {
            latched = true;
            return Action.END_SIDE;
        }
        return Action.NONE;
    }

    public static long pollNanos(boolean needleDown, Double remainingSeconds) {
        if (needleDown && remainingSeconds != null && remainingSeconds <= FAST_WINDOW_SECONDS) {
            return FAST_POLL_NANOS;
        }
        return SLOW_POLL_NANOS;
    }

    private static boolean trackChanged(NowPlaying previous, NowPlaying current) {
        if (!previous.hasTrack() || !current.hasTrack()) {
            return false;
        }
        if (!same(previous.title(), current.title())) {
            return true;
        }
        return !same(previous.artist(), current.artist());
    }

    private static boolean differentAlbum(NowPlaying previous, NowPlaying current) {
        String before = album(previous);
        String after = album(current);
        if (before == null || after == null) {
            return false;
        }
        return !before.equals(after);
    }

    private static String album(NowPlaying playing) {
        String album = playing.album();
        if (album == null || album.isBlank()) {
            return null;
        }
        return album;
    }

    private static boolean same(String left, String right) {
        if (left == null) {
            return right == null;
        }
        return left.equals(right);
    }
}
