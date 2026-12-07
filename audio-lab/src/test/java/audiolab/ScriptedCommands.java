package audiolab;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link CommandRunner} that returns canned results. An unknown command fails the test that issued it.
 */
final class ScriptedCommands implements CommandRunner {
    private final Map<List<String>, CommandResult> results = new HashMap<>();
    private final List<List<String>> calls = new ArrayList<>();
    private final List<String> missing = new ArrayList<>();

    void respond(List<String> command, int exitCode, String stdout, String stderr) {
        results.put(List.copyOf(command), new CommandResult(exitCode, stdout, stderr));
    }

    void respond(List<String> command, int exitCode, String stdout) {
        respond(command, exitCode, stdout, "");
    }

    void missing(String command) {
        missing.add(command);
    }

    List<List<String>> calls() {
        return List.copyOf(calls);
    }

    @Override
    public CommandResult run(List<String> command) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command");
        }
        List<String> copy = List.copyOf(command);
        calls.add(copy);
        if (missing.contains(copy.get(0))) {
            throw new MissingCommandException(copy.get(0), null);
        }
        CommandResult result = results.get(copy);
        if (result == null) {
            throw new IllegalStateException("unexpected command: " + copy);
        }
        return result;
    }
}
