package audiolab;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * A child process whose stdin is an {@link AudioSink} and whose stdout is an {@link AudioSource}.
 * Use one side for a live pipe: stdout of {@code shairport-sync -o stdout}, or stdin of {@code pw-play}.
 * The byte buffers are allocated at start. {@link #close()} closes both pipes, reaps the process,
 * and does not leave a drain thread behind.
 */
public final class AudioProcess implements AutoCloseable {
    /**
     * What to do with the child's stderr. It is never mixed into the PCM stdout.
     */
    public enum StderrMode {
        /** Child stderr shares this process's stderr. */
        INHERIT,
        /** A daemon thread reads stderr and discards it so the pipe cannot fill. */
        DRAIN
    }

    private final Process process;
    private final StreamSource source;
    private final StreamSink sink;
    private final Thread stderrDrain;
    private boolean closed;
    private int exitCode = Integer.MIN_VALUE;

    private AudioProcess(Process process, StreamSource source, StreamSink sink, Thread stderrDrain) {
        this.process = process;
        this.source = source;
        this.sink = sink;
        this.stderrDrain = stderrDrain;
    }

    /**
     * Starts {@code command} with piped stdin and stdout.
     * Sample rate and channel count are the float format of both ends; they are not resampled.
     */
    public static AudioProcess start(
            List<String> command,
            AudioFormat format,
            PcmEncoding encoding,
            int maxFrames,
            StderrMode stderrMode) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command");
        }
        if (stderrMode == null) {
            throw new IllegalArgumentException("stderrMode");
        }
        List<String> copy = List.copyOf(command);
        for (int i = 0; i < copy.size(); i++) {
            String arg = copy.get(i);
            if (arg.isEmpty()) {
                throw new IllegalArgumentException("command");
            }
        }
        ProcessBuilder builder = new ProcessBuilder(copy);
        builder.redirectInput(ProcessBuilder.Redirect.PIPE);
        builder.redirectOutput(ProcessBuilder.Redirect.PIPE);
        if (stderrMode == StderrMode.INHERIT) {
            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
        } else if (stderrMode == StderrMode.DRAIN) {
            builder.redirectError(ProcessBuilder.Redirect.PIPE);
        } else {
            throw new IllegalArgumentException("stderrMode");
        }
        Process started;
        try {
            started = builder.start();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        StreamSource childOut;
        StreamSink childIn;
        try {
            childOut = new StreamSource(format, encoding, started.getInputStream(), maxFrames);
            childIn = new StreamSink(format, encoding, started.getOutputStream(), maxFrames);
        } catch (RuntimeException ex) {
            started.destroyForcibly();
            throw ex;
        }
        Thread drain = null;
        if (stderrMode == StderrMode.DRAIN) {
            drain = drain(started.getErrorStream());
        }
        return new AudioProcess(started, childOut, childIn, drain);
    }

    /**
     * {@code shairport-sync -o stdout}. The bytes are raw PCM at the rate and format in Shairport's config.
     */
    public static List<String> shairportStdout() {
        return List.of("shairport-sync", "-o", "stdout");
    }

    /**
     * {@code pw-play --raw} reading PCM from stdin. The flags follow {@code format} and {@code encoding}.
     */
    public static List<String> pwPlay(AudioFormat format, PcmEncoding encoding) {
        return pwPlay(format, encoding, null);
    }

    /**
     * {@code pw-play --raw} with an optional {@code --target}.
     * A null target plays to the default sink. {@code --target} takes a node name or object serial.
     */
    public static List<String> pwPlay(AudioFormat format, PcmEncoding encoding, String target) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        if (target != null && target.isEmpty()) {
            throw new IllegalArgumentException("target");
        }
        String wire;
        if (encoding == PcmEncoding.S16LE) {
            wire = "s16";
        } else if (encoding == PcmEncoding.S24LE) {
            wire = "s24";
        } else if (encoding == PcmEncoding.S32LE) {
            wire = "s32";
        } else if (encoding == PcmEncoding.F32LE) {
            wire = "f32";
        } else {
            throw new IllegalArgumentException("encoding");
        }
        if (target == null) {
            return List.of(
                    "pw-play",
                    "--raw",
                    "--format", wire,
                    "--rate", Integer.toString(format.sampleRate()),
                    "--channels", Integer.toString(format.channels()),
                    "-");
        }
        return List.of(
                "pw-play",
                "--raw",
                "--format", wire,
                "--rate", Integer.toString(format.sampleRate()),
                "--channels", Integer.toString(format.channels()),
                "--target", target,
                "-");
    }

    public StreamSource source() {
        return source;
    }

    public StreamSink sink() {
        return sink;
    }

    public Process process() {
        return process;
    }

    /**
     * Exit code after {@link #close()}, or {@link Integer#MIN_VALUE} if it is still running.
     * {@code -1} means the process did not exit before it was destroyed.
     */
    public int exitCode() {
        return exitCode;
    }

    /**
     * Closes the child's stdin and stdout, waits, then destroys the process if it is still alive.
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        closeQuietly(sink);
        closeQuietly(source);
        try {
            exitCode = awaitExit();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            exitCode = -1;
        }
        if (stderrDrain != null) {
            try {
                stderrDrain.join(1_000L);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private int awaitExit() throws InterruptedException {
        if (!process.waitFor(2L, TimeUnit.SECONDS)) {
            process.destroy();
            if (!process.waitFor(1L, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (!process.waitFor(1L, TimeUnit.SECONDS)) {
                    return -1;
                }
            }
        }
        return process.exitValue();
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception ex) {
            // Shutdown still has to reap the process.
        }
    }

    private static Thread drain(InputStream stream) {
        Thread thread = new Thread(() -> {
            byte[] buffer = new byte[4096];
            try {
                while (true) {
                    int count = stream.read(buffer);
                    if (count < 0) {
                        break;
                    }
                }
            } catch (IOException ex) {
                // The pipe closes when the child exits or this process closes it.
            }
        }, "audio-lab-stderr");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    static boolean commandOnPath(String name) {
        String path = System.getenv("PATH");
        if (path == null || path.isEmpty() || name == null || name.isEmpty()) {
            return false;
        }
        String[] dirs = path.split(File.pathSeparator, -1);
        for (int i = 0; i < dirs.length; i++) {
            if (dirs[i].isEmpty()) {
                continue;
            }
            Path candidate = Path.of(dirs[i], name);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return true;
            }
        }
        return false;
    }
}
