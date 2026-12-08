package audiolab;

/**
 * Mach time-constraint numbers for one audio block.
 * The period is the block length. The constraint is that same length, and the
 * computation budget is half of it. {@code preemptible} stays 1.
 * Ticks are nanoseconds converted with {@code mach_timebase_info} ({@code denom / numer}).
 */
public final class MachTimeConstraint {
    /** {@code THREAD_TIME_CONSTRAINT_POLICY}. */
    static final int FLAVOR = 2;
    /** Words in {@code thread_time_constraint_policy_data_t}. */
    static final int COUNT = 4;

    private MachTimeConstraint() {
    }

    static final class Scale {
        final int numer;
        final int denom;

        Scale(int numer, int denom) {
            this.numer = numer;
            this.denom = denom;
        }
    }

    static final class Policy {
        final long period;
        final long computation;
        final long constraint;
        final int preemptible;

        Policy(long period, long computation, long constraint, int preemptible) {
            this.period = period;
            this.computation = computation;
            this.constraint = constraint;
            this.preemptible = preemptible;
        }
    }

    static Policy policy(int blockFrames, double sampleRate, int numer, int denom) {
        if (blockFrames <= 0) {
            throw new IllegalArgumentException("blockFrames");
        }
        if (!Double.isFinite(sampleRate) || sampleRate <= 0.0) {
            throw new IllegalArgumentException("sampleRate");
        }
        if (numer <= 0 || denom <= 0) {
            throw new IllegalArgumentException("timebase");
        }
        long rate = Math.round(sampleRate);
        if (rate <= 0L) {
            throw new IllegalArgumentException("sampleRate");
        }
        long numerator = (long) blockFrames * 1_000_000_000L * (long) denom;
        long denominator = rate * (long) numer;
        long period = (numerator + (denominator / 2L)) / denominator;
        if (period < 1L) {
            period = 1L;
        }
        if (period > 0xFFFFFFFFL) {
            period = 0xFFFFFFFFL;
        }
        long computation = period / 2L;
        if (computation < 1L) {
            computation = 1L;
        }
        return new Policy(period, computation, period, 1);
    }
}
