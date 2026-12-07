package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(15)
public class ProcessCommandRunnerTest {
    @Test
    public void echoReturnsStdout() {
        assumeTrue(AudioProcess.commandOnPath("echo"), "echo is not on PATH");
        CommandResult result = new ProcessCommandRunner().run(List.of("echo", "MacBook Pro Speakers"));
        assertEquals(0, result.exitCode());
        assertEquals("MacBook Pro Speakers", result.stdout().trim());
        assertEquals("", result.stderr());
    }

    @Test
    public void missingCommandIsReported() {
        MissingCommandException ex = assertThrows(MissingCommandException.class, () -> {
            new ProcessCommandRunner().run(List.of("audio-lab-missing-command-xyz"));
        });
        assertEquals("audio-lab-missing-command-xyz", ex.command());
    }

    @Test
    public void emptyCommandIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> {
            new ProcessCommandRunner().run(List.of());
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new ProcessCommandRunner().run(null);
        });
    }
}
