package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class SidePerformerTest {
    @Test
    public void endSidePausesWaitsThenLifts() throws InterruptedException {
        List<String> events = new ArrayList<>();
        long[] slept = new long[1];
        new SidePerformer().endSide(media(events), nanos -> {
            events.add("sleep");
            slept[0] = nanos;
        }, 1.5, () -> {
            events.add("lift");
        });
        assertEquals(List.of("pause", "sleep", "lift"), events);
        assertEquals(1_500_000_000L, slept[0]);
    }

    @Test
    public void shortWaitStillLetsTheDelayLineEmpty() throws InterruptedException {
        List<String> events = new ArrayList<>();
        long[] slept = new long[1];
        new SidePerformer().endSide(media(events), nanos -> {
            slept[0] = nanos;
        }, 0.0, () -> {
            events.add("lift");
        });
        assertEquals(Math.round(DelayLine.DEFAULT_SECONDS * 1_000_000_000.0), slept[0]);
        assertEquals(List.of("pause", "lift"), events);
    }

    @Test
    public void cutSilencesBeforeThePauseAndSeeksToZero() {
        List<String> events = new ArrayList<>();
        double[] sought = new double[1];
        sought[0] = -1.0;
        new SidePerformer().cut(media(events), seconds -> {
            events.add("seek");
            sought[0] = seconds;
        }, () -> {
            events.add("silence");
        }, () -> {
            events.add("lift");
        });
        assertEquals(List.of("silence", "pause", "seek", "lift"), events);
        assertEquals(0.0, sought[0], 0.0);
    }

    @Test
    public void pauseAndSeekFailuresStillLift() throws InterruptedException {
        List<String> events = new ArrayList<>();
        MediaControl failing = new MediaControl() {
            @Override
            public void play() {
            }

            @Override
            public void pause() {
                events.add("pause");
                throw new IllegalStateException("paused already");
            }

            @Override
            public void toggle() {
            }

            @Override
            public NowPlaying nowPlaying() {
                return NowPlaying.none();
            }
        };
        new SidePerformer().cut(failing, seconds -> {
            events.add("seek");
            throw new IllegalStateException("no seek");
        }, () -> {
            events.add("silence");
        }, () -> {
            events.add("lift");
        });
        assertEquals(List.of("silence", "pause", "seek", "lift"), events);
        events.clear();
        new SidePerformer().endSide(failing, nanos -> {
            events.add("sleep");
        }, 0.3, () -> {
            events.add("lift");
        });
        assertEquals(List.of("pause", "sleep", "lift"), events);
    }

    @Test
    public void rejectsBadArguments() {
        SidePerformer performer = new SidePerformer();
        assertThrows(IllegalArgumentException.class, () -> {
            performer.endSide(null, nanos -> {
            }, 1.0, () -> {
            });
        });
        assertThrows(IllegalArgumentException.class, () -> {
            performer.cut(null, seconds -> {
            }, () -> {
            }, () -> {
            });
        });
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
