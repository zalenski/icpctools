package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class WebRtcTapTest {
    @Test
    public void writesS16leInOrder() {
        AudioFormat format = new AudioFormat(48_000, 2);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WebRtcTap tap = new WebRtcTap(format, 4, 4, out);
        tap.write(new float[] {1f, -1f, 0f, 0.5f}, 2);
        tap.write(new float[] {0f, 0f}, 0);
        tap.write(new float[] {-0.5f, 0.25f, 0f, 0f}, 1);
        tap.close();
        tap.close();
        float[] decoded = new float[6];
        Pcm.decode(PcmEncoding.S16LE, out.toByteArray(), decoded.length, decoded);
        assertEquals(1f, decoded[0], 0.0001f);
        assertEquals(-1f, decoded[1], 0.0001f);
        assertEquals(0f, decoded[2], 0.0001f);
        assertEquals(0.5f, decoded[3], 0.0001f);
        assertEquals(-0.5f, decoded[4], 0.0001f);
        assertEquals(0.25f, decoded[5], 0.0001f);
        assertEquals(0L, tap.dropped());
        tap.write(new float[] {1f, 1f}, 1);
        assertEquals(12, out.size());
    }

    @Test
    public void aFullQueueDropsAndDoesNotBlock() throws Exception {
        AudioFormat format = new AudioFormat(48_000, 1);
        Hold hold = new Hold();
        WebRtcTap tap = new WebRtcTap(format, 2, 2, hold);
        float[] block = new float[] {0.5f, -0.5f};
        tap.write(block, 2);
        assertTrue(hold.entered.await(1, TimeUnit.SECONDS));
        tap.write(block, 2);
        tap.write(block, 2);
        long start = System.nanoTime();
        tap.write(block, 2);
        long elapsed = System.nanoTime() - start;
        assertTrue(elapsed < 200_000_000L);
        assertEquals(1L, tap.dropped());
        hold.release();
        tap.close();
        assertEquals(12, hold.captured());
    }

    @Test
    public void badBlocksAreRejected() {
        AudioFormat format = new AudioFormat(48_000, 2);
        WebRtcTap tap = new WebRtcTap(format, 2, 2, new ByteArrayOutputStream());
        try {
            assertThrows(IllegalArgumentException.class, () -> {
                tap.write(null, 1);
            });
            assertThrows(IllegalArgumentException.class, () -> {
                tap.write(new float[] {1f}, 1);
            });
            assertThrows(IllegalArgumentException.class, () -> {
                tap.write(new float[] {1f, 1f, 1f, 1f}, 3);
            });
            assertThrows(IllegalArgumentException.class, () -> {
                new WebRtcTap(format, 0, 1, new ByteArrayOutputStream());
            });
        } finally {
            tap.close();
        }
    }

    @Test
    public void teeKeepsTheSpeakersWhenThePhoneFails() {
        AudioFormat format = new AudioFormat(48_000, 1);
        List<float[]> speakers = new ArrayList<>();
        int[] calls = new int[1];
        WebRtcTee tee = new WebRtcTee(new AudioSink() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public void write(float[] buffer, int frames) {
                float[] copy = new float[frames];
                System.arraycopy(buffer, 0, copy, 0, frames);
                speakers.add(copy);
            }
        }, new AudioSink() {
            @Override
            public AudioFormat format() {
                return format;
            }

            @Override
            public void write(float[] buffer, int frames) {
                calls[0]++;
                throw new IllegalStateException("down");
            }
        });
        tee.write(new float[] {0.5f}, 1);
        tee.write(new float[] {0.25f}, 1);
        assertEquals(2, speakers.size());
        assertEquals(0.5f, speakers.get(0)[0], 0f);
        assertEquals(0.25f, speakers.get(1)[0], 0f);
        assertEquals(1, calls[0]);
    }

    @Test
    public void catExitsWhenStdinCloses() {
        Assumptions.assumeTrue(AudioProcess.commandOnPath("cat"), "cat is not on PATH");
        AudioFormat format = AudioFormat.DEFAULT;
        WebRtcOutput output = WebRtcOutput.start(format, 4, List.of("cat"));
        output.write(new float[] {0.25f, -0.25f}, 1);
        output.close();
        output.close();
        assertEquals(0, output.exitCode());
    }

    /**
     * Blocks the first write until {@link #release}, and keeps what was written after that.
     */
    private static final class Hold extends OutputStream {
        private final CountDownLatch entered = new CountDownLatch(1);
        private final AtomicBoolean release = new AtomicBoolean();
        private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
        private boolean held;

        @Override
        public synchronized void write(int b) {
            throw new UnsupportedOperationException("array write");
        }

        @Override
        public synchronized void write(byte[] buffer, int off, int len) throws IOException {
            if (!held) {
                held = true;
                entered.countDown();
                while (!release.get()) {
                    try {
                        wait(50L);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted");
                    }
                }
            }
            captured.write(buffer, off, len);
        }

        private void release() {
            release.set(true);
            synchronized (this) {
                notifyAll();
            }
        }

        private int captured() {
            synchronized (this) {
                return captured.size();
            }
        }
    }
}
