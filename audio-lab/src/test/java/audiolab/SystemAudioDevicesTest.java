package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SystemAudioDevicesTest {
    @Test
    public void parseOutputsSkipsBlankLines() {
        List<String> names = SystemAudioDevices.parseOutputs(
                "MacBook Pro Speakers\n\nBlackHole 2ch\r\nExternal Headphones\n");
        assertEquals(List.of("MacBook Pro Speakers", "BlackHole 2ch", "External Headphones"), names);
        assertEquals(List.of(), SystemAudioDevices.parseOutputs("\n\n"));
    }

    @Test
    public void parseCurrentReadsOneName() {
        assertEquals("MacBook Pro Speakers", SystemAudioDevices.parseCurrent("MacBook Pro Speakers\n"));
        assertThrows(IllegalStateException.class, () -> {
            SystemAudioDevices.parseCurrent("\n");
        });
        assertThrows(IllegalStateException.class, () -> {
            SystemAudioDevices.parseCurrent("Speakers\nHeadphones\n");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            SystemAudioDevices.parseOutputs(null);
        });
    }

    @Test
    public void currentOutputUsesTheOutputType() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(
                List.of("SwitchAudioSource", "-c", "-t", "output"),
                0,
                "MacBook Pro Speakers\n");
        SystemAudioDevices devices = new SystemAudioDevices(commands);
        assertEquals("MacBook Pro Speakers", devices.currentOutput());
        assertEquals(List.of(List.of("SwitchAudioSource", "-c", "-t", "output")), commands.calls());
    }

    @Test
    public void outputDevicesListsNames() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(
                List.of("SwitchAudioSource", "-a", "-t", "output"),
                0,
                "MacBook Pro Speakers\nBlackHole 2ch\n");
        SystemAudioDevices devices = new SystemAudioDevices(commands);
        assertEquals(List.of("MacBook Pro Speakers", "BlackHole 2ch"), devices.outputDevices());
    }

    @Test
    public void setOutputPassesTheNameAsOneArgument() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(
                List.of("SwitchAudioSource", "-s", "MacBook Pro Speakers", "-t", "output"),
                0,
                "output audio device set to \"MacBook Pro Speakers\"\n");
        SystemAudioDevices devices = new SystemAudioDevices(commands);
        devices.setOutput("MacBook Pro Speakers");
        assertEquals(
                List.of(List.of("SwitchAudioSource", "-s", "MacBook Pro Speakers", "-t", "output")),
                commands.calls());
        assertThrows(IllegalArgumentException.class, () -> {
            devices.setOutput("");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            devices.setOutput(null);
        });
    }

    @Test
    public void missingToolExplainsTheInstall() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.missing("SwitchAudioSource");
        SystemAudioDevices devices = new SystemAudioDevices(commands);
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            devices.currentOutput();
        });
        assertTrue(ex.getMessage().contains("brew install switchaudio-osx"));
        assertTrue(ex.getCause() instanceof MissingCommandException);
    }

    @Test
    public void failedCommandKeepsTheToolMessage() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(
                List.of("SwitchAudioSource", "-s", "Nope", "-t", "output"),
                1,
                "Could not find an audio device named \"Nope\" of type output. Nothing was changed.\n");
        SystemAudioDevices devices = new SystemAudioDevices(commands);
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            devices.setOutput("Nope");
        });
        assertTrue(ex.getMessage().contains("Nothing was changed"));
    }
}
