package audiolab;

import java.io.PrintStream;

/**
 * Puts the calling thread on the Mach time-constraint policy.
 * Call it from the audio thread. A failure is logged and playback continues.
 * Other systems log one skip line.
 */
public final class MachRealtime {
    private MachRealtime() {
    }

    /**
     * @return true when macOS accepted the policy
     */
    public static boolean enable(int blockFrames, double sampleRate, PrintStream log) {
        if (log == null) {
            throw new IllegalArgumentException("log");
        }
        if (!AppNap.macOs()) {
            log.println("Realtime policy skipped: not macOS");
            return false;
        }
        return enable(blockFrames, sampleRate, log, MacThreads::timebase, MacThreads::apply);
    }

    static boolean enable(
            int blockFrames,
            double sampleRate,
            PrintStream log,
            Timebase timebase,
            Setter setter) {
        if (log == null || timebase == null || setter == null) {
            throw new IllegalArgumentException("realtime");
        }
        try {
            MachTimeConstraint.Scale scale = timebase.scale();
            MachTimeConstraint.Policy policy = MachTimeConstraint.policy(
                    blockFrames,
                    sampleRate,
                    scale.numer,
                    scale.denom);
            int kern = setter.apply(policy);
            if (kern != 0) {
                log.println("Realtime policy failed: " + kern);
                return false;
            }
            log.println("Realtime policy enabled");
            return true;
        } catch (Throwable ex) {
            log.println("Realtime policy failed: " + text(ex));
            return false;
        }
    }

    private static String text(Throwable ex) {
        String message = ex.getMessage();
        if (message == null || message.isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }

    interface Timebase {
        MachTimeConstraint.Scale scale();
    }

    interface Setter {
        int apply(MachTimeConstraint.Policy policy);
    }
}
