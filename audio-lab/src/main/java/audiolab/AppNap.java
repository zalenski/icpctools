package audiolab;

import java.io.PrintStream;
import java.util.Locale;

/**
 * Holds an App Nap activity for the life of the player.
 * On macOS that is {@code beginActivityWithOptions:reason:} with
 * user-initiated and latency-critical. Elsewhere {@link #begin} does nothing.
 * {@link #end} is safe to call more than once.
 */
public final class AppNap {
    /** {@code NSActivityUserInitiated}. */
    static final long USER_INITIATED = 0x00FFFFFFL;
    /** {@code NSActivityLatencyCritical}. */
    static final long LATENCY_CRITICAL = 0xFF00000000L;
    /** Both flags, passed to {@code beginActivityWithOptions:reason:}. */
    static final long OPTIONS = USER_INITIATED | LATENCY_CRITICAL;

    private Activity activity;
    private boolean ended;

    private AppNap(Activity activity) {
        this.activity = activity;
    }

    /**
     * Asks macOS to leave App Nap off, and logs one line.
     * A failure still returns a holder whose {@link #end} does nothing.
     */
    public static AppNap begin(PrintStream log) {
        if (log == null) {
            throw new IllegalArgumentException("log");
        }
        if (!macOs()) {
            log.println("App Nap disable skipped: not macOS");
            return new AppNap(null);
        }
        return begin(log, MacActivities::begin);
    }

    static AppNap begin(PrintStream log, Starter starter) {
        if (log == null || starter == null) {
            throw new IllegalArgumentException("log");
        }
        Activity activity;
        try {
            activity = starter.start();
        } catch (Throwable ex) {
            log.println("App Nap disable failed: " + text(ex));
            return new AppNap(null);
        }
        if (activity == null) {
            log.println("App Nap disable failed: no activity token");
            return new AppNap(null);
        }
        log.println("App Nap disabled");
        return new AppNap(activity);
    }

    /** Ends the activity. A second call does nothing. */
    public void end() {
        Activity current;
        synchronized (this) {
            if (ended) {
                return;
            }
            ended = true;
            current = activity;
            activity = null;
        }
        if (current == null) {
            return;
        }
        try {
            current.end();
        } catch (Throwable ex) {
            System.err.println("App Nap end failed: " + text(ex));
        }
    }

    static boolean macOs() {
        String name = System.getProperty("os.name", "");
        return name.toLowerCase(Locale.ROOT).contains("mac");
    }

    private static String text(Throwable ex) {
        String message = ex.getMessage();
        if (message == null || message.isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }

    interface Activity {
        void end();
    }

    interface Starter {
        Activity start();
    }
}
