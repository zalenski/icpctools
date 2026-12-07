package audiolab;

/**
 * Pauses playback, arms the needle-drop sound, waits, then plays.
 * The wait is the groove between the needle and the music. It does not run on the audio thread.
 */
public final class NeedleDropSequence {
    public static final double DEFAULT_WAIT_SECONDS = 1.5;
    public static final double MAX_WAIT_SECONDS = 30.0;

    /**
     * Starts the needle sound without blocking until it finishes.
     */
    public interface Player {
        void arm();
    }

    private final MediaControl media;
    private final Player player;
    private final Clock clock;
    private final long waitNanos;

    public NeedleDropSequence(MediaControl media, Player player, Clock clock, double waitSeconds) {
        if (media == null || player == null || clock == null) {
            throw new IllegalArgumentException("needle drop");
        }
        if (!Double.isFinite(waitSeconds) || waitSeconds < 0.0 || waitSeconds > MAX_WAIT_SECONDS) {
            throw new IllegalArgumentException("waitSeconds must be in [0, " + MAX_WAIT_SECONDS + "]");
        }
        this.media = media;
        this.player = player;
        this.clock = clock;
        this.waitNanos = Math.round(waitSeconds * 1_000_000_000.0);
    }

    public long waitNanos() {
        return waitNanos;
    }

    public void run() throws InterruptedException {
        media.pause();
        player.arm();
        clock.sleep(waitNanos);
        if (Thread.interrupted()) {
            Thread.currentThread().interrupt();
            throw new InterruptedException("needle lifted");
        }
        media.play();
    }
}
