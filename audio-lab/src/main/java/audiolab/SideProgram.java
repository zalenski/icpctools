package audiolab;

/**
 * When to end a side, and how fast to ask now-playing again.
 * After {@link SideTimer#expired()} the window keeps polling, about one round trip apart,
 * and the next track change runs out the same way as an album change.
 * A track change onto a different album does that even before the side has run out.
 * {@link #decide} is safe to call from another thread than {@link #reset}.
 */
public final class SideProgram {
    public static final long SLOW_POLL_NANOS = 1_000_000_000L;
    /** Used after the side has run out, until a round trip has been measured. */
    public static final long FAST_POLL_NANOS = 50_000_000L;

    public enum Action {
        NONE,
        /** Clear the new track from the delay, run out on silence, then lift. */
        CUT
    }

    private NowPlaying previous = NowPlaying.none();
    private boolean latched;

    public synchronized void reset() {
        previous = NowPlaying.none();
        latched = false;
    }

    /**
     * Remembers {@code current} without ending the side.
     * Used while Play time is still counting, so a track that changed then
     * does not count as a new change when the countdown reaches zero.
     */
    public synchronized void follow(NowPlaying current) {
        if (current == null) {
            throw new IllegalArgumentException("current");
        }
        if (!current.hasTrack()) {
            return;
        }
        previous = current;
    }

    public synchronized Action decide(boolean needleDown, NowPlaying current, boolean sideExpired) {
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
        return Action.NONE;
    }

    /**
     * Target time from the start of one poll to the start of the next.
     * After the side has run out, that is one measured round trip, so the call
     * that just finished leaves no extra gap. Otherwise about once a second.
     */
    public static long pollNanos(boolean needleDown, boolean sideExpired, long roundTripNanos) {
        if (needleDown && sideExpired) {
            if (roundTripNanos > 0L) {
                return roundTripNanos;
            }
            return FAST_POLL_NANOS;
        }
        return SLOW_POLL_NANOS;
    }

    /**
     * How long to sleep after a poll that already took {@code spentNanos},
     * so the next one starts {@code targetNanos} after this one started.
     */
    public static long waitNanos(long targetNanos, long spentNanos) {
        if (targetNanos < 0L || spentNanos < 0L) {
            throw new IllegalArgumentException("nanos");
        }
        if (spentNanos >= targetNanos) {
            return 0L;
        }
        return targetNanos - spentNanos;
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
