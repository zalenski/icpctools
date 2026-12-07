package audiolab;

/**
 * {@link System#nanoTime()} for the side timer.
 */
public final class SystemNanoClock implements NanoClock {
    @Override
    public long nanoTime() {
        return System.nanoTime();
    }
}
