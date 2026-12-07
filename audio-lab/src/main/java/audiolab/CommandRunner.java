package audiolab;

import java.util.List;

/**
 * Runs a command and returns its text. The argument list is passed through as-is, with no shell.
 * A missing executable throws {@link MissingCommandException}.
 * Implementations are for control commands, not the audio thread.
 */
public interface CommandRunner {
    CommandResult run(List<String> command);
}
