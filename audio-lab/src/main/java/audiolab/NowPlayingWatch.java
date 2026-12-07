package audiolab;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Now playing, in this order: {@code media-control stream}, the Swift helper,
 * then {@code nowplaying-cli} polling.
 * {@code media-control test} must exit 0 before the stream is started.
 * If that source is missing or the pipe ends, the next one is used, and it stays there.
 * Event modes wait for a JSON line. Polling still returns immediately, and the
 * window sleeps, so the old cadence stays the same.
 * Play, pause, and seek stay on {@link #polling()}.
 */
public final class NowPlayingWatch implements AutoCloseable {
    public enum Mode {
        MEDIA_CONTROL,
        EVENTS,
        POLLING
    }

    private final NowPlayingCliControl polling;
    private final List<String> helperCommand;
    private final LongSupplier epochMillis;
    private final NanoClock clock;
    private volatile NowPlayingEventPump pump;
    private Process process;
    private volatile Mode mode;
    private long eventLatencyMillis = -1L;
    private PlaybackSnapshot last = PlaybackSnapshot.none();
    private long lastFreshNanos = -1L;
    private boolean closed;

    public static NowPlayingWatch open(NowPlayingCliControl polling) {
        if (polling == null) {
            throw new IllegalArgumentException("polling");
        }
        String dir = System.getProperty("user.dir");
        if (dir == null || dir.isBlank()) {
            dir = ".";
        }
        return open(
                polling,
                new ProcessCommandRunner(),
                System.getenv(),
                Path.of(dir),
                System::currentTimeMillis,
                new SystemNanoClock());
    }

    static NowPlayingWatch open(
            NowPlayingCliControl polling,
            CommandRunner commands,
            Map<String, String> env,
            Path userDir,
            LongSupplier epochMillis,
            NanoClock clock) {
        if (polling == null) {
            throw new IllegalArgumentException("polling");
        }
        if (commands == null) {
            throw new IllegalArgumentException("commands");
        }
        if (env == null) {
            throw new IllegalArgumentException("env");
        }
        List<String> helper = NowPlayingHelper.command(env, userDir);
        NowPlayingWatch watch = new NowPlayingWatch(
                polling,
                helper,
                null,
                null,
                epochMillis,
                clock,
                Mode.POLLING);
        if (MediaControlProbe.functional(commands, env)) {
            if (watch.start(MediaControlProbe.streamCommand(env), Mode.MEDIA_CONTROL, new MediaControlStream()::apply)) {
                return watch;
            }
        }
        if (watch.start(helper, Mode.EVENTS, NowPlayingEvent::parse)) {
            return watch;
        }
        return watch;
    }

    /**
     * An already-open pump, or null to poll. Tests use this with a canned reader.
     * The mode is events when a pump is supplied. There is no further helper to start.
     */
    NowPlayingWatch(NowPlayingCliControl polling, NowPlayingEventPump pump, LongSupplier epochMillis, NanoClock clock) {
        this(
                polling,
                List.of(),
                pump,
                null,
                epochMillis,
                clock,
                pump == null ? Mode.POLLING : Mode.EVENTS);
    }

    /**
     * A canned pump in an explicit mode. {@code helperCommand} is started if a
     * media-control pump ends and this list is not empty.
     */
    NowPlayingWatch(
            NowPlayingCliControl polling,
            NowPlayingEventPump pump,
            LongSupplier epochMillis,
            NanoClock clock,
            Mode mode,
            List<String> helperCommand) {
        this(polling, helperCommand, pump, null, epochMillis, clock, mode);
    }

    private NowPlayingWatch(
            NowPlayingCliControl polling,
            List<String> helperCommand,
            NowPlayingEventPump pump,
            Process process,
            LongSupplier epochMillis,
            NanoClock clock,
            Mode mode) {
        if (polling == null) {
            throw new IllegalArgumentException("polling");
        }
        if (epochMillis == null) {
            throw new IllegalArgumentException("epochMillis");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock");
        }
        if (mode == null) {
            throw new IllegalArgumentException("mode");
        }
        if (helperCommand == null) {
            throw new IllegalArgumentException("helper");
        }
        this.polling = polling;
        this.helperCommand = List.copyOf(helperCommand);
        this.pump = pump;
        this.process = process;
        this.epochMillis = epochMillis;
        this.clock = clock;
        this.mode = mode;
    }

    public NowPlayingCliControl polling() {
        return polling;
    }

    public Mode mode() {
        return mode;
    }

    /**
     * True while media-control or the Swift helper is the active source.
     */
    public boolean eventsActive() {
        return mode != Mode.POLLING;
    }

    /**
     * The label before the first reading, for example {@code media-control: —}.
     */
    public String sourceText() {
        return sourceText(mode, eventLatencyMillis, polling);
    }

    /**
     * Waits up to {@code timeoutNanos} for an event when a live source is active.
     * Polling ignores the timeout and reads {@code nowplaying-cli} at once.
     */
    public NowPlayingUpdate await(long timeoutNanos) throws InterruptedException {
        if (mode == Mode.POLLING || pump == null) {
            return pollCli();
        }
        long wait = timeoutNanos;
        if (wait < 0L) {
            wait = 0L;
        }
        NowPlayingEventPump current = pump;
        NowPlayingEvent event = current.poll(wait);
        if (event != null) {
            return accept(event);
        }
        if (current.ended()) {
            fallBack();
            if (mode == Mode.POLLING || pump == null) {
                return pollCli();
            }
            event = pump.poll(wait);
            if (event != null) {
                return accept(event);
            }
            if (pump.ended()) {
                fallBack();
                return pollCli();
            }
        }
        long since = gap(clock.nanoTime());
        return new NowPlayingUpdate(
                last,
                false,
                since,
                sourceText(mode, eventLatencyMillis, polling),
                schedulingNanos(),
                observationNanos());
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        stopChild();
        mode = Mode.POLLING;
    }

    private synchronized void fallBack() {
        Mode previous = mode;
        stopChild();
        if (closed) {
            mode = Mode.POLLING;
            return;
        }
        if (previous == Mode.MEDIA_CONTROL) {
            if (start(helperCommand, Mode.EVENTS, NowPlayingEvent::parse)) {
                return;
            }
        }
        mode = Mode.POLLING;
    }

    private boolean start(List<String> command, Mode next, Function<String, NowPlayingEvent> parser) {
        if (command == null || command.isEmpty()) {
            return false;
        }
        Process started = startProcess(command);
        if (started == null) {
            return false;
        }
        Reader stdout = new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8);
        process = started;
        pump = new NowPlayingEventPump(stdout, parser);
        mode = next;
        return true;
    }

    private static Process startProcess(List<String> command) {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectInput(ProcessBuilder.Redirect.PIPE);
        builder.redirectOutput(ProcessBuilder.Redirect.PIPE);
        builder.redirectError(ProcessBuilder.Redirect.INHERIT);
        try {
            return builder.start();
        } catch (IOException ex) {
            return null;
        }
    }

    private void stopChild() {
        Process child = process;
        process = null;
        if (child != null) {
            try {
                child.getOutputStream().close();
            } catch (IOException ex) {
                // The pipe is already closed.
            }
            child.destroy();
        }
        NowPlayingEventPump current = pump;
        pump = null;
        if (current != null) {
            current.close();
        }
    }

    private NowPlayingUpdate accept(NowPlayingEvent event) {
        PlaybackSnapshot snapshot = event.snapshot();
        Double stamp = event.timestampEpochSeconds();
        if (stamp != null) {
            eventLatencyMillis = NowPlayingEvent.latencyMillis(stamp.doubleValue(), epochMillis.getAsLong());
        }
        long now = clock.nanoTime();
        long since = gap(now);
        lastFreshNanos = now;
        last = snapshot;
        return new NowPlayingUpdate(
                snapshot,
                true,
                since,
                sourceText(mode, eventLatencyMillis, polling),
                schedulingNanos(),
                observationNanos());
    }

    private NowPlayingUpdate pollCli() {
        long started = clock.nanoTime();
        PlaybackSnapshot snapshot;
        boolean fresh;
        try {
            snapshot = polling.snapshot();
            fresh = true;
        } catch (RuntimeException ex) {
            snapshot = PlaybackSnapshot.none();
            fresh = false;
        }
        long finished = clock.nanoTime();
        long since = -1L;
        if (fresh) {
            since = gap(finished);
            lastFreshNanos = finished;
            last = snapshot;
        }
        return new NowPlayingUpdate(
                snapshot,
                fresh,
                since,
                sourceText(Mode.POLLING, eventLatencyMillis, polling),
                polling.lastRoundTripNanos(),
                polling.lastRoundTripNanos());
    }

    private long gap(long now) {
        if (lastFreshNanos < 0L || now < lastFreshNanos) {
            return -1L;
        }
        return now - lastFreshNanos;
    }

    private long observationNanos() {
        if (eventLatencyMillis < 0L) {
            return -1L;
        }
        return eventLatencyMillis * 1_000_000L;
    }

    private long schedulingNanos() {
        long nanos = observationNanos();
        if (nanos < SideProgram.FAST_POLL_NANOS) {
            return SideProgram.FAST_POLL_NANOS;
        }
        if (nanos > SideProgram.SLOW_POLL_NANOS) {
            return SideProgram.SLOW_POLL_NANOS;
        }
        return nanos;
    }

    private static String sourceText(Mode mode, long eventLatencyMillis, NowPlayingCliControl polling) {
        if (mode == Mode.POLLING) {
            long millis = polling.lastRoundTripMillis();
            if (millis < 0L) {
                return "polling: —";
            }
            return "polling: " + millis + " ms";
        }
        String name = "events";
        if (mode == Mode.MEDIA_CONTROL) {
            name = "media-control";
        }
        if (eventLatencyMillis < 0L) {
            return name + ": —";
        }
        return name + ": " + eventLatencyMillis + " ms";
    }
}
