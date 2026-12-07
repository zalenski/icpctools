package audiolab;

/**
 * Text captured from one child process. The runner does not throw for a non-zero exit;
 * the caller decides what that means.
 */
public record CommandResult(int exitCode, String stdout, String stderr) {
    public CommandResult {
        if (stdout == null || stderr == null) {
            throw new IllegalArgumentException("stdout and stderr are required");
        }
    }
}
