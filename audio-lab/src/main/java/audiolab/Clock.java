package audiolab;

/**
 * A clock the needle-drop sequence can wait on. Tests supply a fake that does not sleep.
 */
public interface Clock {
    void sleep(long nanos) throws InterruptedException;
}
