package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class MachTimeConstraintTest {
    @Test
    public void oneBlockIsThePeriodAndHalfOfItIsTheBudget() {
        MachTimeConstraint.Policy policy = MachTimeConstraint.policy(256, 48_000.0, 1, 1);
        assertEquals(5_333_333L, policy.period);
        assertEquals(policy.period, policy.constraint);
        assertEquals(policy.period / 2L, policy.computation);
        assertEquals(1, policy.preemptible);
        MachTimeConstraint.Policy silicon = MachTimeConstraint.policy(256, 48_000.0, 125, 3);
        assertEquals(128_000L, silicon.period);
        assertEquals(64_000L, silicon.computation);
        assertEquals(1, silicon.preemptible);
    }

    @Test
    public void otherSystemsSkipAndAFailureKeepsGoing() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream log = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        if (!AppNap.macOs()) {
            assertTrue(!MachRealtime.enable(256, 48_000.0, log));
            assertEquals("Realtime policy skipped: not macOS\n", bytes.toString(StandardCharsets.UTF_8));
        }
        AtomicReference<MachTimeConstraint.Policy> seen = new AtomicReference<>();
        boolean failed = MachRealtime.enable(256, 48_000.0, log, () -> {
            return new MachTimeConstraint.Scale(1, 1);
        }, policy -> {
            seen.set(policy);
            return 46;
        });
        assertTrue(!failed);
        assertEquals(5_333_333L, seen.get().period);
        assertEquals(1, seen.get().preemptible);
        assertTrue(bytes.toString(StandardCharsets.UTF_8).contains("Realtime policy failed: 46"));
        boolean enabled = MachRealtime.enable(LpPlayerUi.BLOCK_FRAMES, 48_000.0, log, () -> {
            return new MachTimeConstraint.Scale(1, 1);
        }, policy -> {
            return 0;
        });
        assertTrue(enabled);
        assertTrue(bytes.toString(StandardCharsets.UTF_8).contains("Realtime policy enabled"));
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            MachTimeConstraint.policy(0, 48_000.0, 1, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MachTimeConstraint.policy(256, 0.0, 1, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MachTimeConstraint.policy(256, 48_000.0, 0, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            MachRealtime.enable(256, 48_000.0, null);
        });
    }
}
