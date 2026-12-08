package audiolab;

import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;

/**
 * {@code thread_policy_set(THREAD_TIME_CONSTRAINT_POLICY)} for the calling thread.
 * {@code mach_thread_self} has to run on that same thread. The send right is released after the call.
 */
final class MacThreads {
    private MacThreads() {
    }

    static MachTimeConstraint.Scale timebase() {
        NativeLibrary system = NativeLibrary.getInstance("c");
        TimebaseInfo info = new TimebaseInfo();
        int kern = integer(system.getFunction("mach_timebase_info").invoke(Integer.class, new Object[] {info}));
        info.read();
        if (kern != 0) {
            throw new IllegalStateException("mach_timebase_info " + kern);
        }
        return new MachTimeConstraint.Scale(info.numer, info.denom);
    }

    /**
     * @return the kern result. Zero is success.
     */
    static int apply(MachTimeConstraint.Policy policy) {
        if (policy == null) {
            throw new IllegalArgumentException("policy");
        }
        NativeLibrary system = NativeLibrary.getInstance("c");
        int thread = integer(system.getFunction("mach_thread_self").invoke(Integer.class, new Object[0]));
        int kern;
        try {
            int[] data = new int[] {
                    (int) policy.period,
                    (int) policy.computation,
                    (int) policy.constraint,
                    policy.preemptible
            };
            kern = integer(system.getFunction("thread_policy_set").invoke(Integer.class, new Object[] {
                    Integer.valueOf(thread),
                    Integer.valueOf(MachTimeConstraint.FLAVOR),
                    data,
                    Integer.valueOf(MachTimeConstraint.COUNT)
            }));
        } finally {
            release(system, thread);
        }
        return kern;
    }

    private static void release(NativeLibrary system, int thread) {
        try {
            Pointer task = system.getGlobalVariableAddress("mach_task_self_");
            int port = task.getInt(0);
            system.getFunction("mach_port_deallocate").invoke(Integer.class, new Object[] {
                    Integer.valueOf(port),
                    Integer.valueOf(thread)
            });
        } catch (Throwable ex) {
            // The policy call already finished. One send right is not worth stopping playback.
        }
    }

    private static int integer(Object value) {
        if (!(value instanceof Integer)) {
            throw new IllegalStateException("mach result");
        }
        return ((Integer) value).intValue();
    }

    @Structure.FieldOrder({"numer", "denom"})
    public static class TimebaseInfo extends Structure {
        public int numer;
        public int denom;
    }
}
