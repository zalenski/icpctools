package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SystemOutputVolumeTest {
    @Test
    public void readsTheOutputVolumeScript() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(volumeCommand(), 0, "80\n");
        commands.respond(muteCommand(), 0, "false\n");
        SystemOutputVolume volume = new SystemOutputVolume(commands);
        assertEquals(0.8, volume.read(), 0.0);
        assertEquals(List.of(volumeCommand(), muteCommand()), commands.calls());
        assertEquals(1_000L, SystemOutputVolume.POLL_MILLIS);
        assertEquals("Volume: 80%", SystemOutputVolume.text(0.8));
        assertEquals("Volume: 0%", SystemOutputVolume.text(0.0));
        assertEquals("Volume: 100%", SystemOutputVolume.text(1.0));
    }

    @Test
    public void muteAndMissingValueAreZero() {
        assertEquals(0.0, SystemOutputVolume.fraction("40\n", "true\n"), 0.0);
        assertEquals(0.0, SystemOutputVolume.fraction("40", " TRUE "), 0.0);
        assertEquals(0.0, SystemOutputVolume.fraction("missing value\n", "false"), 0.0);
        assertEquals(0.0, SystemOutputVolume.fraction("  missing value  ", "false"), 0.0);
        assertEquals(0.0, SystemOutputVolume.fraction("0\n", "false"), 0.0);
        assertEquals(1.0, SystemOutputVolume.fraction("100", "false"), 0.0);
        assertEquals(0.73, SystemOutputVolume.fraction(" 73 \n", "false"), 0.0);
    }

    @Test
    public void outOfRangePercentsClamp() {
        assertEquals(1.0, SystemOutputVolume.fraction("150", "false"), 0.0);
        assertEquals(0.0, SystemOutputVolume.fraction("-4", "false"), 0.0);
        assertEquals(0.12, SystemOutputVolume.fraction("12", "missing value"), 0.0);
    }

    @Test
    public void badVolumeTextFails() {
        assertThrows(IllegalStateException.class, () -> {
            SystemOutputVolume.fraction("nope", "false");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            SystemOutputVolume.fraction(null, "false");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            SystemOutputVolume.text(Double.NaN);
        });
    }

    @Test
    public void commandFailureAndMissingOsascriptFail() {
        ScriptedCommands failed = new ScriptedCommands();
        failed.respond(volumeCommand(), 1, "", "osascript error");
        SystemOutputVolume volume = new SystemOutputVolume(failed);
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> {
            volume.read();
        });
        assertTrue(error.getMessage().contains("osascript error"));

        ScriptedCommands missing = new ScriptedCommands();
        missing.missing("osascript");
        SystemOutputVolume absent = new SystemOutputVolume(missing);
        IllegalStateException missingError = assertThrows(IllegalStateException.class, () -> {
            absent.read();
        });
        assertTrue(missingError.getCause() instanceof MissingCommandException);
    }

    private static List<String> volumeCommand() {
        return List.of("osascript", "-e", SystemOutputVolume.VOLUME_SCRIPT);
    }

    private static List<String> muteCommand() {
        return List.of("osascript", "-e", SystemOutputVolume.MUTE_SCRIPT);
    }
}
