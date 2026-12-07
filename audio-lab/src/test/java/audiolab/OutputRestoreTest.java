package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class OutputRestoreTest {
    @Test
    public void restoreSetsTheOriginalOutputOnce() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(
                List.of("SwitchAudioSource", "-s", "MacBook Pro Speakers", "-t", "output"),
                0,
                "output audio device set to \"MacBook Pro Speakers\"\n");
        OutputRestore restore = new OutputRestore(new SystemAudioDevices(commands), "MacBook Pro Speakers");
        restore.restore();
        restore.restore();
        assertTrue(restore.restored());
        assertEquals(1, commands.calls().size());
    }

    @Test
    public void failedRestoreCanBeRetried() {
        int[] calls = new int[1];
        CommandRunner runner = command -> {
            calls[0]++;
            if (calls[0] == 1) {
                return new CommandResult(1, "busy", "");
            }
            return new CommandResult(0, "ok", "");
        };
        OutputRestore restore = new OutputRestore(new SystemAudioDevices(runner), "Speakers");
        assertThrows(IllegalStateException.class, () -> {
            restore.restore();
        });
        assertFalse(restore.restored());
        restore.restore();
        assertTrue(restore.restored());
        assertEquals(2, calls[0]);
        restore.restore();
        assertEquals(2, calls[0]);
    }
}
