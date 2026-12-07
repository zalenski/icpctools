package audiolab;

/**
 * The executable was not on {@code PATH}, or the operating system reported that it does not exist.
 */
public final class MissingCommandException extends IllegalStateException {
    private final String command;

    public MissingCommandException(String command, Throwable cause) {
        super("command not found: " + command, cause);
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command");
        }
        this.command = command;
    }

    public String command() {
        return command;
    }
}
