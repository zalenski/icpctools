package audiolab;

/**
 * Carries out a {@link SideProgram.Action}.
 * A side end and an album change share one sequence: pause, wait out the needle
 * delay so audio already in the {@link DelayLine} can finish, then lift.
 * The album change finds the boundary first. That step clears the new album
 * from the delay and leaves the source silent, then seeks the new track to 0.
 * Pause and seek failures still lift.
 */
public final class SidePerformer {
    /**
     * Extra time past the measured position, so a late sample still cuts the new album
     * and does not leave a scrap of it in the delay.
     */
    public static final double ALBUM_MARGIN_SECONDS = 0.020;

    public void endSide(MediaControl media, Clock clock, double needleWaitSeconds, Runnable lift)
            throws InterruptedException {
        finish(media, clock, needleWaitSeconds, null, null, lift);
    }

    /**
     * Same ending as {@link #endSide}, after {@code boundary} has marked where the old album stops.
     */
    public void changeAlbum(
            MediaControl media,
            Clock clock,
            double needleWaitSeconds,
            TrackSeek seek,
            Runnable boundary,
            Runnable lift) throws InterruptedException {
        if (seek == null || boundary == null) {
            throw new IllegalArgumentException("changeAlbum");
        }
        finish(media, clock, needleWaitSeconds, seek, boundary, lift);
    }

    /**
     * How many seconds of the new album are already in the delay.
     * A known elapsed time uses that time, plus half the measured round trip,
     * plus {@link #ALBUM_MARGIN_SECONDS}.
     * Elapsed time of zero, or none at all, uses the time since the previous
     * successful poll, plus the whole round trip, plus the margin.
     * That estimate is never longer than {@link DelayLine#DEFAULT_SECONDS}.
     * An unknown round trip or poll gap counts as zero.
     */
    public static double albumSeconds(Double elapsedSeconds, long roundTripNanos, long sincePollNanos) {
        double trip = 0.0;
        if (roundTripNanos > 0L) {
            trip = roundTripNanos / 1_000_000_000.0;
        }
        if (elapsedSeconds != null && Double.isFinite(elapsedSeconds) && elapsedSeconds > 0.0) {
            return elapsedSeconds + (trip * 0.5) + ALBUM_MARGIN_SECONDS;
        }
        double since = 0.0;
        if (sincePollNanos > 0L) {
            since = sincePollNanos / 1_000_000_000.0;
        }
        double seconds = since + trip + ALBUM_MARGIN_SECONDS;
        if (seconds > DelayLine.DEFAULT_SECONDS) {
            seconds = DelayLine.DEFAULT_SECONDS;
        }
        return seconds;
    }

    /**
     * {@link #albumSeconds} as a frame count at {@code format}'s sample rate.
     */
    public static int albumFrames(
            AudioFormat format,
            Double elapsedSeconds,
            long roundTripNanos,
            long sincePollNanos) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        double seconds = albumSeconds(elapsedSeconds, roundTripNanos, sincePollNanos);
        if (!Double.isFinite(seconds) || seconds <= 0.0) {
            return 0;
        }
        double frames = format.sampleRate() * seconds;
        if (frames >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.round(frames);
    }

    private void finish(
            MediaControl media,
            Clock clock,
            double needleWaitSeconds,
            TrackSeek seek,
            Runnable boundary,
            Runnable lift) throws InterruptedException {
        if (media == null || clock == null || lift == null) {
            throw new IllegalArgumentException("endSide");
        }
        if (!Double.isFinite(needleWaitSeconds) || needleWaitSeconds < 0.0) {
            throw new IllegalArgumentException("wait");
        }
        if (boundary != null) {
            boundary.run();
        }
        try {
            media.pause();
        } catch (RuntimeException ex) {
            // The lift still has to happen if the player is already stopped.
        }
        if (seek != null) {
            try {
                seek.seek(0.0);
            } catch (RuntimeException ex) {
                // Not every player can seek. The next drop still starts from silence.
            }
        }
        long wait = Math.round(needleWaitSeconds * 1_000_000_000.0);
        long floor = Math.round(DelayLine.DEFAULT_SECONDS * 1_000_000_000.0);
        if (wait < floor) {
            wait = floor;
        }
        clock.sleep(wait);
        lift.run();
    }
}
