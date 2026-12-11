package audiolab;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Copies blocks to an output stream without blocking the caller.
 * A full queue drops the new block, so a slow helper cannot stall the speakers.
 * The wire format is s16le. Byte buffers are allocated up front.
 * {@link #write} does not allocate. {@link #close} closes the stream, which is
 * how the helper learns that stdin has ended.
 */
public final class WebRtcTap implements AudioSink, AutoCloseable {
    /** About 40 ms at 256 frames and 48 kHz. Older audio is dropped rather than delayed. */
    static final int QUEUE_BLOCKS = 8;

    private final AudioFormat format;
    private final int maxFrames;
    private final int channels;
    private final int frameBytes;
    private final OutputStream output;
    private final byte[][] slots;
    private final int[] slotFrames;
    private final byte[] pending;
    private final Object lock = new Object();
    private final Thread writer;
    private int head;
    private int tail;
    private int count;
    private long dropped;
    private boolean dropNoted;
    private boolean closed;

    public WebRtcTap(AudioFormat format, int maxFrames, int queueBlocks, OutputStream output) {
        if (format == null || output == null) {
            throw new IllegalArgumentException("format and output are required");
        }
        if (maxFrames <= 0 || queueBlocks <= 0) {
            throw new IllegalArgumentException("block size");
        }
        this.format = format;
        this.maxFrames = maxFrames;
        this.channels = format.channels();
        this.frameBytes = channels * 2;
        long capacity = (long) maxFrames * (long) frameBytes;
        if (capacity > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("block is too large");
        }
        this.output = output;
        this.slots = new byte[queueBlocks][];
        this.slotFrames = new int[queueBlocks];
        for (int i = 0; i < queueBlocks; i++) {
            this.slots[i] = new byte[(int) capacity];
        }
        this.pending = new byte[(int) capacity];
        this.writer = new Thread(this::drain, "audio-lab-webrtc");
        this.writer.setDaemon(true);
        this.writer.start();
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    /** Blocks dropped because the queue was already full. */
    public long dropped() {
        synchronized (lock) {
            return dropped;
        }
    }

    @Override
    public void write(float[] buffer, int frames) {
        int channelsNow = format.channels();
        if (buffer == null || buffer.length == 0 || (buffer.length % channelsNow) != 0) {
            throw new IllegalArgumentException("buffer length must be a positive multiple of the channel count");
        }
        if (frames < 0 || frames > maxFrames || frames > (buffer.length / channelsNow)) {
            throw new IllegalArgumentException("frames");
        }
        if (frames == 0) {
            return;
        }
        boolean note = false;
        synchronized (lock) {
            if (closed) {
                return;
            }
            if (count == slots.length) {
                dropped++;
                if (!dropNoted) {
                    dropNoted = true;
                    note = true;
                }
            } else {
                Pcm.encode(PcmEncoding.S16LE, buffer, frames * channelsNow, slots[head]);
                slotFrames[head] = frames;
                head++;
                if (head == slots.length) {
                    head = 0;
                }
                count++;
                lock.notifyAll();
            }
        }
        if (note) {
            System.err.println("webrtc tap dropped a block; the helper is behind");
        }
    }

    private void drain() {
        try {
            while (true) {
                int bytes;
                synchronized (lock) {
                    while (count == 0 && !closed) {
                        lock.wait();
                    }
                    if (count == 0) {
                        return;
                    }
                    bytes = slotFrames[tail] * frameBytes;
                    System.arraycopy(slots[tail], 0, pending, 0, bytes);
                    tail++;
                    if (tail == slots.length) {
                        tail = 0;
                    }
                    count--;
                }
                output.write(pending, 0, bytes);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            synchronized (lock) {
                dropped += count;
                count = 0;
                closed = true;
                lock.notifyAll();
            }
        }
    }

    /**
     * Stops accepting blocks, lets the writer flush what is already queued, then closes the stream.
     * That close is the helper's stdin EOF. A second call does nothing.
     * If the writer is stuck on a full pipe, the join gives up and the close unblocks it.
     */
    @Override
    public void close() {
        synchronized (lock) {
            if (closed) {
                return;
            }
            closed = true;
            lock.notifyAll();
        }
        try {
            writer.join(1_000L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        try {
            output.close();
        } catch (IOException ex) {
            // The pipe may already be broken. The helper still sees EOF or a dead parent.
        }
    }
}
