package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class NeedleDropSequenceTest {
    @Test
    public void dropPausesArmsWaitsThenPlays() throws InterruptedException {
        List<String> events = new ArrayList<>();
        long[] slept = new long[1];
        NeedleDropSequence sequence = new NeedleDropSequence(
                media(events),
                () -> {
                    events.add("arm");
                },
                nanos -> {
                    events.add("sleep");
                    slept[0] = nanos;
                },
                1.5);
        sequence.run();
        assertEquals(List.of("pause", "arm", "sleep", "play"), events);
        assertEquals(1_500_000_000L, slept[0]);
        assertEquals(1_500_000_000L, sequence.waitNanos());
    }

    @Test
    public void interruptedWaitDoesNotPlay() {
        List<String> events = new ArrayList<>();
        NeedleDropSequence sequence = new NeedleDropSequence(
                media(events),
                () -> {
                    events.add("arm");
                },
                nanos -> {
                    events.add("sleep");
                    throw new InterruptedException("stop");
                },
                0.4);
        assertThrows(InterruptedException.class, () -> {
            sequence.run();
        });
        assertEquals(List.of("pause", "arm", "sleep"), events);
        assertFalse(events.contains("play"));
    }

    @Test
    public void liftedNeedleDoesNotStartPlayback() {
        List<String> events = new ArrayList<>();
        NeedleDropSequence sequence = new NeedleDropSequence(
                media(events),
                () -> {
                    events.add("arm");
                },
                nanos -> {
                    events.add("sleep");
                    Thread.currentThread().interrupt();
                },
                1.5);
        assertThrows(InterruptedException.class, () -> {
            sequence.run();
        });
        assertEquals(List.of("pause", "arm", "sleep"), events);
        assertTrue(Thread.currentThread().isInterrupted());
        Thread.interrupted();
    }

    @Test
    public void waitIsConfigurableAndBounded() {
        assertThrows(IllegalArgumentException.class, () -> {
            new NeedleDropSequence(media(new ArrayList<>()), () -> {
            }, nanos -> {
            }, -0.1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new NeedleDropSequence(media(new ArrayList<>()), () -> {
            }, nanos -> {
            }, 30.1);
        });
        NeedleDropSequence zero = new NeedleDropSequence(media(new ArrayList<>()), () -> {
        }, nanos -> {
        }, 0.0);
        assertEquals(0L, zero.waitNanos());
    }

    private static MediaControl media(List<String> events) {
        return new MediaControl() {
            @Override
            public void play() {
                events.add("play");
            }

            @Override
            public void pause() {
                events.add("pause");
            }

            @Override
            public void toggle() {
                events.add("toggle");
            }

            @Override
            public NowPlaying nowPlaying() {
                return NowPlaying.none();
            }
        };
    }
}
