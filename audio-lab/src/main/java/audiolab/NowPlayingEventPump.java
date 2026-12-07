package audiolab;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.function.Function;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reads event stdout on a daemon thread and queues parsed events.
 * A null parse or a malformed line is skipped. End of stream, or a closed reader, ends the pump.
 */
final class NowPlayingEventPump {
    private static final Object END = new Object();

    private final BlockingQueue<Object> queue = new LinkedBlockingQueue<>();
    private final AtomicBoolean ended = new AtomicBoolean();
    private final BufferedReader reader;
    private final Function<String, NowPlayingEvent> parser;
    private final Thread thread;

    NowPlayingEventPump(Reader reader) {
        this(reader, NowPlayingEvent::parse);
    }

    NowPlayingEventPump(Reader reader, Function<String, NowPlayingEvent> parser) {
        if (reader == null) {
            throw new IllegalArgumentException("reader");
        }
        if (parser == null) {
            throw new IllegalArgumentException("parser");
        }
        this.reader = new BufferedReader(reader);
        this.parser = parser;
        thread = new Thread(this::readLoop, "audio-lab-now-playing-events");
        thread.setDaemon(true);
        thread.start();
    }

    NowPlayingEvent poll(long timeoutNanos) throws InterruptedException {
        Object item;
        if (timeoutNanos <= 0L) {
            item = queue.poll();
        } else {
            item = queue.poll(timeoutNanos, TimeUnit.NANOSECONDS);
        }
        if (item == null) {
            return null;
        }
        if (item == END) {
            queue.offer(END);
            return null;
        }
        return (NowPlayingEvent) item;
    }

    boolean ended() {
        return ended.get();
    }

    void close() {
        thread.interrupt();
        try {
            reader.close();
        } catch (IOException ex) {
            // The pipe is already closed.
        }
    }

    boolean awaitEnded(long millis) throws InterruptedException {
        thread.join(millis);
        return !thread.isAlive();
    }

    private void readLoop() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                String line;
                try {
                    line = reader.readLine();
                } catch (IOException ex) {
                    break;
                }
                if (line == null) {
                    break;
                }
                if (line.isBlank()) {
                    continue;
                }
                try {
                    NowPlayingEvent event = parser.apply(line);
                    if (event != null) {
                        queue.put(event);
                    }
                } catch (IllegalArgumentException ex) {
                    // One bad line does not stop the stream.
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            ended.set(true);
            queue.offer(END);
        }
    }
}
