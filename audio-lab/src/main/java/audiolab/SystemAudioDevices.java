package audiolab;

import java.util.ArrayList;
import java.util.List;

/**
 * macOS system output, via {@code SwitchAudioSource} from {@code brew install switchaudio-osx}.
 * Current output is {@code -c -t output}. The device list is {@code -a -t output}.
 * Setting the output is {@code -s <name> -t output}. The default type of the tool is already output;
 * {@code -t output} keeps an input device from being selected.
 * Human format is one device name per line. A missing tool fails with the install command.
 */
public final class SystemAudioDevices {
    public static final String COMMAND = "SwitchAudioSource";
    public static final String INSTALL = "brew install switchaudio-osx";

    private final CommandRunner runner;

    public SystemAudioDevices() {
        this(new ProcessCommandRunner());
    }

    public SystemAudioDevices(CommandRunner runner) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        this.runner = runner;
    }

    /**
     * Name of the current system output device.
     */
    public String currentOutput() {
        CommandResult result = invoke(List.of(COMMAND, "-c", "-t", "output"));
        return parseCurrent(result.stdout());
    }

    /**
     * Output device names, in the order {@code SwitchAudioSource} prints them.
     */
    public List<String> outputDevices() {
        CommandResult result = invoke(List.of(COMMAND, "-a", "-t", "output"));
        return parseOutputs(result.stdout());
    }

    /**
     * Selects the system output device by name.
     */
    public void setOutput(String name) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("name");
        }
        invoke(List.of(COMMAND, "-s", name, "-t", "output"));
    }

    static String parseCurrent(String stdout) {
        List<String> names = parseOutputs(stdout);
        if (names.isEmpty()) {
            throw new IllegalStateException("SwitchAudioSource returned no current output");
        }
        if (names.size() > 1) {
            throw new IllegalStateException("SwitchAudioSource returned more than one current output");
        }
        return names.get(0);
    }

    static List<String> parseOutputs(String stdout) {
        if (stdout == null) {
            throw new IllegalArgumentException("stdout");
        }
        String[] lines = stdout.split("\\R", -1);
        List<String> names = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String name = lines[i].trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return List.copyOf(names);
    }

    private CommandResult invoke(List<String> command) {
        CommandResult result;
        try {
            result = runner.run(command);
        } catch (MissingCommandException ex) {
            throw new IllegalStateException(
                    "SwitchAudioSource is not installed. Install it with: " + INSTALL,
                    ex);
        }
        if (result == null) {
            throw new IllegalStateException("SwitchAudioSource returned no result");
        }
        if (result.exitCode() != 0) {
            throw new IllegalStateException(failure(result));
        }
        return result;
    }

    private static String failure(CommandResult result) {
        String text = result.stderr().trim();
        if (text.isEmpty()) {
            text = result.stdout().trim();
        }
        if (text.isEmpty()) {
            return "SwitchAudioSource failed with exit " + result.exitCode();
        }
        return "SwitchAudioSource failed: " + text;
    }
}
