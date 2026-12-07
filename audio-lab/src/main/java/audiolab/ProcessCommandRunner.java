package audiolab;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * {@link CommandRunner} backed by {@link ProcessBuilder}.
 * Stdin is closed immediately. Stdout and stderr are captured separately, with a bound on the wait.
 */
public final class ProcessCommandRunner implements CommandRunner {
    private static final long TIMEOUT_SECONDS = 10L;

    @Override
    public CommandResult run(List<String> command) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command");
        }
        List<String> copy = List.copyOf(command);
        for (int i = 0; i < copy.size(); i++) {
            String arg = copy.get(i);
            if (arg == null || arg.isEmpty()) {
                throw new IllegalArgumentException("command");
            }
        }
        String executable = copy.get(0);
        if (isSimpleName(executable) && !AudioProcess.commandOnPath(executable)) {
            throw new MissingCommandException(executable, null);
        }
        ProcessBuilder builder = new ProcessBuilder(copy);
        builder.redirectInput(ProcessBuilder.Redirect.PIPE);
        builder.redirectOutput(ProcessBuilder.Redirect.PIPE);
        builder.redirectError(ProcessBuilder.Redirect.PIPE);
        Process process;
        try {
            process = builder.start();
        } catch (IOException ex) {
            if (isMissing(ex)) {
                throw new MissingCommandException(executable, ex);
            }
            throw new UncheckedIOException(ex);
        }
        try {
            process.getOutputStream().close();
        } catch (IOException ex) {
            process.destroyForcibly();
            throw new UncheckedIOException(ex);
        }
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Thread drain = new Thread(() -> copy(process.getErrorStream(), stderr), "audio-lab-cmd-err");
        drain.setDaemon(true);
        drain.start();
        try {
            copy(process.getInputStream(), stdout);
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("command timed out: " + executable);
            }
            drain.join(1_000L);
        } catch (InterruptedException ex) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("command interrupted: " + executable, ex);
        } catch (UncheckedIOException ex) {
            process.destroyForcibly();
            throw ex;
        }
        return new CommandResult(
                process.exitValue(),
                stdout.toString(StandardCharsets.UTF_8),
                stderr.toString(StandardCharsets.UTF_8));
    }

    private static boolean isSimpleName(String executable) {
        if (executable.indexOf('/') >= 0) {
            return false;
        }
        if (executable.indexOf('\\') >= 0) {
            return false;
        }
        return true;
    }

    private static boolean isMissing(IOException ex) {
        String message = ex.getMessage();
        if (message == null) {
            return false;
        }
        if (message.contains("No such file")) {
            return true;
        }
        if (message.contains("error=2")) {
            return true;
        }
        return false;
    }

    private static void copy(InputStream input, OutputStream output) {
        byte[] buffer = new byte[4096];
        try {
            while (true) {
                int count = input.read(buffer);
                if (count < 0) {
                    return;
                }
                output.write(buffer, 0, count);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
