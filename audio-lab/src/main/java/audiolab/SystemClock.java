package audiolab;

/**
 * {@link Clock} that waits on the calling thread.
 */
public final class SystemClock implements Clock {
    @Override
    public void sleep(long nanos) throws InterruptedException {
        if (nanos < 0L) {
            throw new IllegalArgumentException("nanos");
        }
        if (nanos == 0L) {
            return;
        }
        long millis = nanos / 1_000_000L;
        int extra = (int) (nanos % 1_000_000L);
        Thread.sleep(millis, extra);
    }
}
