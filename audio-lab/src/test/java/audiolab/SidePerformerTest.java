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
    public void changeAlbumTrimsThenWaitsAndLifts() throws InterruptedException {
        List<String> events = new ArrayList<>();
        long[] slept = new long[1];
        double[] sought = new double[1];
        sought[0] = -1.0;
        new SidePerformer().changeAlbum(media(events), nanos -> {
            events.add("sleep");
            slept[0] = nanos;
        }, 1.5, seconds -> {
            events.add("seek");
            sought[0] = seconds;
        }, () -> {
            events.add("boundary");
        }, () -> {
            events.add("lift");
        });
        assertEquals(List.of("boundary", "pause", "seek", "sleep", "lift"), events);
        assertEquals(1_500_000_000L, slept[0]);
        assertEquals(0.0, sought[0], 0.0);
    }

    @Test
    public void albumBoundaryAddsHalfTheRoundTripAndAMargin() {
        long trip = 100_000_000L;
        long since = 40_000_000L;
        double seconds = SidePerformer.albumSeconds(0.08, trip, since);
        assertEquals(0.08 + 0.05 + SidePerformer.ALBUM_MARGIN_SECONDS, seconds, 1.0e-12);
        AudioFormat format = new AudioFormat(48_000, 2);
        assertEquals(Math.round(48_000.0 * seconds), SidePerformer.albumFrames(format, 0.08, trip, since));
        assertEquals(SidePerformer.ALBUM_MARGIN_SECONDS, SidePerformer.albumSeconds(null, -1L, -1L), 1.0e-12);
        assertEquals(SidePerformer.ALBUM_MARGIN_SECONDS, SidePerformer.albumSeconds(-2.0, 0L, 0L), 1.0e-12);
        assertThrows(IllegalArgumentException.class, () -> {
            SidePerformer.albumFrames(null, 0.1, trip, since);
        });
    }

    @Test
    public void aZeroElapsedUsesTheGapSinceTheLastPoll() {
        long trip = 80_000_000L;
        long since = 100_000_000L;
        double expected = 0.10 + 0.08 + SidePerformer.ALBUM_MARGIN_SECONDS;
        assertEquals(expected, SidePerformer.albumSeconds(0.0, trip, since), 1.0e-12);
        assertEquals(expected, SidePerformer.albumSeconds(null, trip, since), 1.0e-12);
        assertEquals(expected, SidePerformer.albumSeconds(Double.NaN, trip, since), 1.0e-12);
        assertEquals(DelayLine.DEFAULT_SECONDS, SidePerformer.albumSeconds(null, 2_000_000_000L, 2_000_000_000L), 0.0);
        AudioFormat format = new AudioFormat(48_000, 2);
        assertEquals(
                Math.round(48_000.0 * expected),
                SidePerformer.albumFrames(format, 0.0, trip, since));
    }

    @Test
    public void eventDelayCapsTheUnknownEstimateAndTheRunOut() throws InterruptedException {
        assertEquals(
                DelayLine.EVENT_SECONDS,
                SidePerformer.albumSeconds(null, 2_000_000_000L, 2_000_000_000L, DelayLine.EVENT_SECONDS),
                0.0);
        assertEquals(DelayLine.EVENT_SECONDS, DelayLine.secondsFor(true), 0.0);
        assertEquals(DelayLine.DEFAULT_SECONDS, DelayLine.secondsFor(false), 0.0);
        long[] slept = new long[1];
        new SidePerformer().endSide(media(new ArrayList<>()), nanos -> {
            slept[0] = nanos;
        }, 0.0, () -> {
        }, DelayLine.EVENT_SECONDS);
        assertEquals(Math.round(DelayLine.EVENT_SECONDS * 1_000_000_000.0), slept[0]);
        assertThrows(IllegalArgumentException.class, () -> {
            SidePerformer.albumSeconds(null, 0L, 0L, 0.0);
        });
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
        new SidePerformer().changeAlbum(failing, nanos -> {
            events.add("sleep");
        }, 0.4, seconds -> {
            events.add("seek");
            throw new IllegalStateException("no seek");
        }, () -> {
            events.add("boundary");
        }, () -> {
            events.add("lift");
        });
        assertEquals(List.of("boundary", "pause", "seek", "sleep", "lift"), events);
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
            performer.changeAlbum(null, nanos -> {
            }, 1.0, seconds -> {
            }, () -> {
            }, () -> {
            });
        });
        assertThrows(IllegalArgumentException.class, () -> {
            performer.changeAlbum(media(new ArrayList<>()), nanos -> {
            }, 1.0, null, () -> {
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
