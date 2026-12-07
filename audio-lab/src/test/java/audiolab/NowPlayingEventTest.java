package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The Swift helper is not built here. These tests feed it canned JSON
 * and a process that exits immediately.
 */
@Timeout(5)
public class NowPlayingEventTest {
    private static final List<String> SNAPSHOT = List.of(
            "nowplaying-cli", "get", "title", "artist", "album",
            "elapsedTime", "duration", "playbackRate", "timestamp");

    @Test
    public void jsonLineBecomesASnapshot() {
        String line = "{"
                + "\"source\":\"Spotify\","
                + "\"state\":\"playing\","
                + "\"title\":\"A \\\"Quote\\\"\","
                + "\"artist\":\"Bj\\u00f6rk\","
                + "\"album\":null,"
                + "\"duration\":180,"
                + "\"elapsed\":1.5,"
                + "\"timestamp\":1700000000,"
                + "\"playbackRate\":1.25,"
                + "\"extra\":{\"nested\":true}"
                + "}";
        NowPlayingEvent event = NowPlayingEvent.parse(line);
        assertEquals("Spotify", event.source());
        assertEquals("playing", event.state());
        assertEquals(1_700_000_000.0, event.timestampEpochSeconds(), 0.0);
        PlaybackSnapshot snapshot = event.snapshot();
        assertEquals("A \"Quote\"", snapshot.playing().title());
        assertEquals("Björk", snapshot.playing().artist());
        assertNull(snapshot.playing().album());
        assertEquals(180.0, snapshot.playing().durationSeconds(), 0.0);
        assertEquals(1.5, snapshot.playing().positionSeconds(), 0.0);
        assertEquals(1.25, snapshot.playbackRate(), 0.0);
        assertEquals(40L, NowPlayingEvent.latencyMillis(1_700_000_000.0, 1_700_000_000_040L));
        assertEquals(0L, NowPlayingEvent.latencyMillis(1_700_000_000.5, 1_700_000_000_000L));
    }

    @Test
    public void missingRateFollowsTheStateAndABadLineIsRejected() {
        NowPlayingEvent paused = NowPlayingEvent.parse(
                "{\"source\":\"Music\",\"state\":\"Paused\",\"title\":\"Song\",\"playbackRate\":null}");
        assertEquals(0.0, paused.snapshot().playbackRate(), 0.0);
        assertEquals("Song", paused.snapshot().playing().title());
        NowPlayingEvent playing = NowPlayingEvent.parse("{\"state\":\"playing\",\"title\":\"Song\"}");
        assertEquals(1.0, playing.snapshot().playbackRate(), 0.0);
        assertNull(playing.snapshot().playing().positionSeconds());
        assertThrows(IllegalArgumentException.class, () -> {
            NowPlayingEvent.parse("");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            NowPlayingEvent.parse("{");
        });
        assertThrows(IllegalArgumentException.class, () -> {
            NowPlayingEvent.parse("[]");
        });
    }

    @Test
    public void helperPathAndMediaControlCommands() throws IOException {
        Path file = Files.createTempFile("nowplaying-events", ".bin");
        Path dir = Files.createTempDirectory("nowplaying-events");
        try {
            assertEquals(file, NowPlayingHelper.firstExisting(List.of(dir, Path.of("missing-binary"), file)));
            assertNull(NowPlayingHelper.firstExisting(List.of(dir, Path.of("missing-binary"))));
            Map<String, String> env = Map.of(NowPlayingHelper.ENV_PATH, file.toString());
            assertEquals(List.of(file.toString()), NowPlayingHelper.command(env, Path.of("/none")));
            assertNull(NowPlayingHelper.locate(Map.of(), Path.of("/none")));
            assertEquals(List.of("media-control", "test"), MediaControlProbe.testCommand(Map.of()));
            assertEquals(
                    List.of("/opt/media-control", "stream", "--no-artwork", "--micros"),
                    MediaControlProbe.streamCommand(Map.of(MediaControlProbe.ENV_PATH, "/opt/media-control")));
            ScriptedCommands broken = new ScriptedCommands();
            broken.respond(List.of("media-control", "test"), 1, "");
            assertFalse(MediaControlProbe.functional(broken, Map.of()));
            ScriptedCommands ready = new ScriptedCommands();
            ready.respond(List.of("media-control", "test"), 0, "");
            assertTrue(MediaControlProbe.functional(ready, Map.of()));
            ScriptedCommands missing = new ScriptedCommands();
            missing.missing("media-control");
            assertFalse(MediaControlProbe.functional(missing, Map.of()));
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
    }

    @Test
    public void mediaControlStreamMergesDiffs() {
        MediaControlStream stream = new MediaControlStream();
        assertNull(stream.apply("{\"type\":\"log\",\"payload\":{\"title\":\"Nope\"}}"));
        NowPlayingEvent full = stream.apply(
                "{\"type\":\"data\",\"diff\":false,\"payload\":{"
                        + "\"bundleIdentifier\":\"com.spotify.client\","
                        + "\"title\":\"Song\",\"artist\":\"Artist\",\"album\":\"Album\","
                        + "\"durationMicros\":20000000,\"elapsedTimeMicros\":1250000,"
                        + "\"timestampEpochMicros\":1700000000000000,"
                        + "\"playbackRate\":1,\"playing\":true,\"artworkData\":\"skip-me\"}}");
        assertEquals("com.spotify.client", full.source());
        assertEquals("Song", full.snapshot().playing().title());
        assertEquals("Album", full.snapshot().playing().album());
        assertEquals(20.0, full.snapshot().playing().durationSeconds(), 0.0);
        assertEquals(1.25, full.snapshot().playing().positionSeconds(), 0.0);
        assertEquals(1_700_000_000.0, full.timestampEpochSeconds(), 0.0);
        assertEquals(1.0, full.snapshot().playbackRate(), 0.0);
        NowPlayingEvent paused = stream.apply(
                "{\"type\":\"data\",\"diff\":true,\"payload\":{"
                        + "\"playing\":false,\"playbackRate\":0,\"album\":null,\"elapsedTimeMicros\":2000000}}");
        assertEquals("Song", paused.snapshot().playing().title());
        assertNull(paused.snapshot().playing().album());
        assertEquals(2.0, paused.snapshot().playing().positionSeconds(), 0.0);
        assertEquals(0.0, paused.snapshot().playbackRate(), 0.0);
        assertEquals(1_700_000_000.0, paused.timestampEpochSeconds(), 0.0);
        NowPlayingEvent seconds = new MediaControlStream().apply(
                "{\"type\":\"data\",\"diff\":false,\"payload\":{"
                        + "\"title\":\"Other\",\"duration\":18,\"elapsedTime\":1.5,\"playing\":true,"
                        + "\"timestamp\":123}}");
        assertEquals(18.0, seconds.snapshot().playing().durationSeconds(), 0.0);
        assertEquals(1.5, seconds.snapshot().playing().positionSeconds(), 0.0);
        assertEquals(1.0, seconds.snapshot().playbackRate(), 0.0);
        assertNull(seconds.timestampEpochSeconds());
        assertThrows(IllegalArgumentException.class, () -> {
            stream.apply("{");
        });
    }

    @Test
    public void eventLatencyAndADeadHelperFallsBackToPolling() throws InterruptedException {
        String line = "{\"source\":\"Spotify\",\"state\":\"playing\",\"title\":\"Song\","
                + "\"artist\":\"Artist\",\"album\":\"Album\",\"duration\":20,\"elapsed\":1.25,"
                + "\"timestamp\":1700000000,\"playbackRate\":1}";
        StringReader reader = new StringReader(line + "\nnot json\n");
        NowPlayingEventPump pump = new NowPlayingEventPump(reader);
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(SNAPSHOT, 0, "Polled\nArtist\nAlbum\n3\n20\n1\n1700000001\n");
        long[] ticks = new long[] {0L};
        NanoClock watchClock = () -> {
            long value = ticks[0];
            ticks[0] = ticks[0] + 5_000_000L;
            return value;
        };
        long[] cliTicks = new long[] {0L};
        NanoClock cliClock = () -> {
            long value = cliTicks[0];
            cliTicks[0] = cliTicks[0] + 73_000_000L;
            return value;
        };
        NowPlayingCliControl cli = new NowPlayingCliControl(commands, cliClock);
        NowPlayingWatch watch = new NowPlayingWatch(cli, pump, () -> 1_700_000_000_040L, watchClock);
        try {
            NowPlayingUpdate first = watch.await(1_000_000_000L);
            assertTrue(first.fresh());
            assertEquals("Song", first.snapshot().playing().title());
            assertEquals("Album", first.snapshot().playing().album());
            assertEquals(1.25, first.snapshot().playing().positionSeconds(), 0.0);
            assertEquals("events: 40 ms", first.sourceText());
            assertEquals(40_000_000L, first.observationNanos());
            assertEquals(SideProgram.FAST_POLL_NANOS, first.roundTripNanos());
            assertEquals(-1L, first.sincePreviousNanos());
            assertTrue(watch.eventsActive());

            assertTrue(pump.awaitEnded(1_000L));
            NowPlayingUpdate second = watch.await(0L);
            assertEquals(NowPlayingWatch.Mode.POLLING, watch.mode());
            assertEquals("Polled", second.snapshot().playing().title());
            assertEquals("polling: 73 ms", second.sourceText());
            assertFalse(watch.eventsActive());
        } finally {
            watch.close();
        }
    }

    @Test
    public void aStaleTimestampDoesNotStallTheNextWait() throws InterruptedException {
        String line = "{\"state\":\"playing\",\"title\":\"Song\",\"timestamp\":1}";
        NowPlayingEventPump pump = new NowPlayingEventPump(new StringReader(line + "\n"));
        NowPlayingCliControl cli = new NowPlayingCliControl(new ScriptedCommands(), () -> 0L);
        NowPlayingWatch watch = new NowPlayingWatch(cli, pump, () -> 1_700_000_000_000L, () -> 0L);
        try {
            NowPlayingUpdate update = watch.await(1_000_000_000L);
            assertEquals(SideProgram.SLOW_POLL_NANOS, update.roundTripNanos());
            assertTrue(update.sourceText().startsWith("events: "));
            assertTrue(update.observationNanos() > SideProgram.SLOW_POLL_NANOS);
        } finally {
            watch.close();
        }
    }

    @Test
    public void aMissingHelperPollsNowPlayingCli() throws InterruptedException, IOException {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(SNAPSHOT, 0, "Song\nArtist\nAlbum\n1\n2\n1\n1700000000\n");
        long[] ticks = new long[] {0L};
        NanoClock clock = () -> {
            long value = ticks[0];
            ticks[0] = ticks[0] + 73_000_000L;
            return value;
        };
        NowPlayingCliControl cli = new NowPlayingCliControl(commands, clock);
        ScriptedCommands probe = new ScriptedCommands();
        probe.respond(List.of("media-control", "test"), 1, "");
        NowPlayingWatch quiet = NowPlayingWatch.open(cli, probe, Map.of(), Path.of("/no/such"), () -> 0L, clock);
        assertFalse(quiet.eventsActive());
        assertEquals("polling: —", quiet.sourceText());
        NowPlayingUpdate update = quiet.await(0L);
        assertEquals("Song", update.snapshot().playing().title());
        assertEquals("polling: 73 ms", update.sourceText());
        assertEquals(73_000_000L, update.observationNanos());

        Path file = Files.createTempFile("nowplaying-events", ".bin");
        try {
            file.toFile().setExecutable(false);
            NowPlayingWatch blocked = NowPlayingWatch.open(
                    cli,
                    probe,
                    Map.of(NowPlayingHelper.ENV_PATH, file.toString()),
                    Path.of("/no/such"),
                    () -> 0L,
                    clock);
            assertFalse(blocked.eventsActive());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void aHelperThatExitsFallsBack() throws InterruptedException {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(SNAPSHOT, 0, "Polled\nA\nB\n1\n2\n0\n1700000000\n");
        NanoClock clock = () -> 0L;
        NowPlayingCliControl cli = new NowPlayingCliControl(commands, clock);
        ScriptedCommands probe = new ScriptedCommands();
        probe.respond(List.of("media-control", "test"), 1, "");
        NowPlayingWatch watch = NowPlayingWatch.open(
                cli,
                probe,
                Map.of(NowPlayingHelper.ENV_PATH, "/bin/true"),
                Path.of("/no/such"),
                () -> 0L,
                clock);
        try {
            if (watch.eventsActive()) {
                NowPlayingUpdate update = watch.await(2_000_000_000L);
                assertEquals(NowPlayingWatch.Mode.POLLING, watch.mode());
                assertEquals("Polled", update.snapshot().playing().title());
                assertEquals(0.0, update.snapshot().playbackRate(), 0.0);
                assertTrue(update.sourceText().startsWith("polling: "));
            } else {
                assertEquals("polling: —", watch.sourceText());
            }
        } finally {
            watch.close();
        }
    }

    @Test
    public void mediaControlIsPreferredAndADeadStreamFallsBack() throws InterruptedException {
        String full = "{\"type\":\"data\",\"diff\":false,\"payload\":{"
                + "\"title\":\"Song\",\"artist\":\"Artist\",\"album\":\"Album\","
                + "\"elapsedTimeMicros\":1250000,\"timestampEpochMicros\":1700000000000000,"
                + "\"playbackRate\":1,\"playing\":true}}";
        MediaControlStream stream = new MediaControlStream();
        NowPlayingEventPump pump = new NowPlayingEventPump(new StringReader(full + "\n"), stream::apply);
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(SNAPSHOT, 0, "Polled\nA\nB\n1\n2\n1\n1700000001\n");
        NowPlayingCliControl cli = new NowPlayingCliControl(commands, () -> 0L);
        NowPlayingWatch canned = new NowPlayingWatch(
                cli,
                pump,
                () -> 1_700_000_000_040L,
                () -> 0L,
                NowPlayingWatch.Mode.MEDIA_CONTROL,
                List.of());
        try {
            NowPlayingUpdate update = canned.await(1_000_000_000L);
            assertEquals("media-control: 40 ms", update.sourceText());
            assertEquals("Song", update.snapshot().playing().title());
            assertEquals(NowPlayingWatch.Mode.MEDIA_CONTROL, canned.mode());
            assertTrue(pump.awaitEnded(1_000L));
            NowPlayingUpdate polled = canned.await(0L);
            assertEquals(NowPlayingWatch.Mode.POLLING, canned.mode());
            assertEquals("Polled", polled.snapshot().playing().title());
            assertFalse(canned.eventsActive());
        } finally {
            canned.close();
        }

        ScriptedCommands probe = new ScriptedCommands();
        probe.respond(List.of("/bin/true", "test"), 0, "");
        NowPlayingWatch live = NowPlayingWatch.open(
                cli,
                probe,
                Map.of(MediaControlProbe.ENV_PATH, "/bin/true"),
                Path.of("/no/such"),
                () -> 0L,
                () -> 0L);
        try {
            if (live.mode() == NowPlayingWatch.Mode.MEDIA_CONTROL) {
                NowPlayingUpdate update = live.await(2_000_000_000L);
                assertEquals(NowPlayingWatch.Mode.POLLING, live.mode());
                assertEquals("Polled", update.snapshot().playing().title());
            } else {
                assertEquals(NowPlayingWatch.Mode.POLLING, live.mode());
            }
        } finally {
            live.close();
        }
    }
}
