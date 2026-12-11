package audiolab;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Starts the WebRTC helper and feeds it s16le on stdin.
 * {@link #write} does not block on the helper. {@link #close} closes stdin so the helper exits.
 * Stderr is inherited, which is where the helper prints the page address.
 */
public final class WebRtcOutput implements AudioSink, AutoCloseable {
    private final WebRtcTap tap;
    private final Process process;
    private final Thread stdoutDrain;
    private final AtomicBoolean closed = new AtomicBoolean();
    private int exitCode = Integer.MIN_VALUE;

    private WebRtcOutput(WebRtcTap tap, Process process, Thread stdoutDrain) {
        this.tap = tap;
        this.process = process;
        this.stdoutDrain = stdoutDrain;
    }

    /**
     * Locates the helper and starts it. Throws if the binary is missing, before any audio device is opened.
     */
    public static WebRtcOutput open(AudioFormat format, int maxFrames, String addr) {
        List<String> command = WebRtcHelper.command(
                System.getenv(),
                Path.of(System.getProperty("user.dir")),
                format,
                addr);
        if (command.isEmpty()) {
            throw new IllegalStateException(
                    "webrtc helper was not found. From audio-lab: cd helpers/webrtc && go build -tags nolibopusfile -o audiolab-webrtc .");
        }
        return start(format, maxFrames, command);
    }

    /**
     * Starts {@code command} with piped stdin. Tests pass {@code cat}; the player passes the helper.
     */
    public static WebRtcOutput start(AudioFormat format, int maxFrames, List<String> command) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command");
        }
        List<String> copy = List.copyOf(command);
        for (int i = 0; i < copy.size(); i++) {
            if (copy.get(i).isEmpty()) {
                throw new IllegalArgumentException("command");
            }
        }
        WebRtcHelper.checkFormat(format);
        ProcessBuilder builder = new ProcessBuilder(copy);
        builder.redirectInput(ProcessBuilder.Redirect.PIPE);
        builder.redirectOutput(ProcessBuilder.Redirect.PIPE);
        builder.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process started;
        try {
            started = builder.start();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        Thread drain = drain(started.getInputStream());
        WebRtcTap tap;
        try {
            tap = new WebRtcTap(format, maxFrames, WebRtcTap.QUEUE_BLOCKS, started.getOutputStream());
        } catch (RuntimeException ex) {
            started.destroyForcibly();
            throw ex;
        }
        return new WebRtcOutput(tap, started, drain);
    }

    /** A tap that writes to {@code output} with no child process. Tests use this. */
    static WebRtcOutput toStream(AudioFormat format, int maxFrames, int queueBlocks, OutputStream output) {
        return new WebRtcOutput(new WebRtcTap(format, maxFrames, queueBlocks, output), null, null);
    }

    @Override
    public AudioFormat format() {
        return tap.format();
    }

    public long dropped() {
        return tap.dropped();
    }

    /**
     * Exit code after {@link #close()}, or {@link Integer#MIN_VALUE} if it is still running.
     * {@code -1} means the process did not exit before it was destroyed.
     * A stream-backed output stays at {@link Integer#MIN_VALUE}.
     */
    public int exitCode() {
        return exitCode;
    }

    @Override
    public void write(float[] buffer, int frames) {
        tap.write(buffer, frames);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        tap.close();
        if (process == null) {
            return;
        }
        try {
            exitCode = awaitExit();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            exitCode = -1;
        }
        if (stdoutDrain != null) {
            try {
                stdoutDrain.join(1_000L);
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
                // The pipe closes when the child exits.
            }
        }, "audio-lab-webrtc-stdout");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
}
