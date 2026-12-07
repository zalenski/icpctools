package audiolab;

/**
 * Monotonic time in nanoseconds. Tests supply a clock that does not move on its own.
 */
public interface NanoClock {
    long nanoTime();
}
