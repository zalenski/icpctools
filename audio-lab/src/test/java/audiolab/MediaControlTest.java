package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class MediaControlTest {
    private static final List<String> GET = List.of(
            "nowplaying-cli", "get", "title", "artist", "album", "elapsedTime", "duration");

    @Test
    public void parseKeepsTitleArtistAlbumAndTimes() {
        NowPlaying playing = NowPlaying.parse("Let It Happen\nTame Impala\nCurrents\n12.5\n467.587\n");
        assertEquals("Let It Happen", playing.title());
        assertEquals("Tame Impala", playing.artist());
        assertEquals("Currents", playing.album());
        assertEquals(12.5, playing.positionSeconds(), 0.0);
        assertEquals(467.587, playing.durationSeconds(), 0.0);
        assertTrue(playing.hasTrack());
        assertEquals("Let It Happen - Tame Impala - Currents  0:12 / 7:47", playing.text());
    }

    @Test
    public void emptyAndNullFieldsAreAbsent() {
        NowPlaying empty = NowPlaying.parse("");
        assertFalse(empty.hasTrack());
        assertEquals("Nothing playing", empty.text());
        NowPlaying missing = NowPlaying.parse("null\nmissing value\n\nnull\nnope\n");
        assertNull(missing.title());
        assertNull(missing.artist());
        assertNull(missing.album());
        assertNull(missing.positionSeconds());
        assertNull(missing.durationSeconds());
        assertFalse(missing.hasTrack());
        NowPlaying comma = NowPlaying.parse("Song\nArtist\nAlbum\n3,25\n180\n");
        assertEquals(3.25, comma.positionSeconds(), 0.0);
        assertEquals(180.0, comma.durationSeconds(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> {
            NowPlaying.parse(null);
        });
    }

    @Test
    public void selectPrefersNowPlayingWhenItHasATrack() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(GET, 0, "Let It Happen\nTame Impala\nCurrents\n1\n200\n");
        MediaControl selected = MediaControls.select(commands);
        assertTrue(selected instanceof NowPlayingCliControl);
        assertEquals(List.of(GET), commands.calls());
        assertEquals("Let It Happen", selected.nowPlaying().title());
    }

    @Test
    public void selectUsesSpotifyWhenNowPlayingIsEmpty() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(GET, 0, "null\nnull\nnull\nnull\nnull\n");
        commands.respond(running("Spotify"), 0, "true\n");
        MediaControl selected = MediaControls.select(commands);
        assertTrue(selected instanceof SpotifyAppleScriptControl);
        assertEquals(List.of(GET, running("Spotify")), commands.calls());
    }

    @Test
    public void selectUsesMusicWhenSpotifyIsNotRunning() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(GET, 1, "", "restricted");
        commands.respond(running("Spotify"), 0, "false\n");
        commands.respond(running("Music"), 0, "true\n");
        MediaControl selected = MediaControls.select(commands);
        assertTrue(selected instanceof MusicAppleScriptControl);
    }

    @Test
    public void selectKeepsNowPlayingWhenNoAppIsRunning() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.missing("nowplaying-cli");
        commands.respond(running("Spotify"), 0, "false\n");
        commands.respond(running("Music"), 0, "false\n");
        MediaControl selected = MediaControls.select(commands);
        assertTrue(selected instanceof NowPlayingCliControl);
        assertEquals(List.of(GET, running("Spotify"), running("Music")), commands.calls());
        assertFalse(selected.nowPlaying().hasTrack());
    }

    @Test
    public void appleScriptCommandsAndSpotifyDuration() {
        assertTrue(AppleScriptControl.trackScript("Spotify", true).contains("(duration of current track) / 1000"));
        assertTrue(AppleScriptControl.trackScript("Spotify", true).contains("is not running"));
        String music = AppleScriptControl.trackScript("Music", false);
        assertTrue(music.contains("set trackDuration to duration of current track"));
        assertFalse(music.contains("/ 1000"));

        ScriptedCommands commands = new ScriptedCommands();
        String script = AppleScriptControl.trackScript("Spotify", true);
        commands.respond(List.of("osascript", "-e", script), 0, "Song\nArtist\nAlbum\n1.5\n200\n");
        commands.respond(List.of("osascript", "-e", "tell application \"Spotify\" to play"), 0, "");
        commands.respond(List.of("osascript", "-e", "tell application \"Spotify\" to pause"), 0, "");
        commands.respond(List.of("osascript", "-e", "tell application \"Spotify\" to playpause"), 0, "");
        SpotifyAppleScriptControl spotify = new SpotifyAppleScriptControl(commands);
        NowPlaying playing = spotify.nowPlaying();
        assertEquals("Song", playing.title());
        assertEquals(200.0, playing.durationSeconds(), 0.0);
        spotify.play();
        spotify.pause();
        spotify.toggle();
        assertEquals(4, commands.calls().size());
    }

    @Test
    public void snapshotReadsPlaybackRateAndSeekGoesToZero() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(
                List.of(
                        "nowplaying-cli", "get", "title", "artist", "album",
                        "elapsedTime", "duration", "playbackRate", "timestamp"),
                0,
                "Song\nArtist\nAlbum\n12.5\n20\n1\n1700000000\n");
        commands.respond(List.of("nowplaying-cli", "seek", "0"), 0, "");
        NowPlayingCliControl nowPlaying = new NowPlayingCliControl(commands);
        PlaybackSnapshot snapshot = nowPlaying.snapshot();
        assertEquals("Song", snapshot.playing().title());
        assertEquals("Album", snapshot.playing().album());
        assertEquals(12.5, snapshot.playing().positionSeconds(), 0.0);
        assertEquals(20.0, snapshot.playing().durationSeconds(), 0.0);
        assertEquals(1.0, snapshot.playbackRate(), 0.0);
        assertEquals(1_700_000_000.0, snapshot.timestampEpochSeconds(), 0.0);
        nowPlaying.seek(0.0);
        assertEquals(2, commands.calls().size());

        PlaybackSnapshot paused = PlaybackSnapshot.parse("Song\nArtist\nAlbum\n1\n2\n0\n");
        assertEquals(0.0, paused.playbackRate(), 0.0);
        assertNull(PlaybackSnapshot.parse("Song\nArtist\nAlbum\n1\n2\n").playbackRate());
        assertThrows(IllegalArgumentException.class, () -> {
            nowPlaying.seek(-1.0);
        });
    }

    @Test
    public void roundTripKeepsOnlyTheLatestCall() {
        long[] now = new long[] {0L};
        NanoClock clock = () -> {
            long value = now[0];
            now[0] = now[0] + 73_000_000L;
            return value;
        };
        ScriptedCommands commands = new ScriptedCommands();
        commands.respond(GET, 0, "Song\nArtist\nAlbum\n1\n2\n");
        commands.respond(
                List.of(
                        "nowplaying-cli", "get", "title", "artist", "album",
                        "elapsedTime", "duration", "playbackRate", "timestamp"),
                0,
                "Song\nArtist\nAlbum\n1\n2\n1\n");
        NowPlayingCliControl control = new NowPlayingCliControl(commands, clock);
        assertEquals(-1L, control.lastRoundTripMillis());
        assertEquals("nowplaying: —", control.roundTripText());
        control.nowPlaying();
        assertEquals(73L, control.lastRoundTripMillis());
        assertEquals("nowplaying: 73 ms", control.roundTripText());
        control.snapshot();
        assertEquals(73L, control.lastRoundTripMillis());
        assertEquals("nowplaying: 73 ms", control.roundTripText());
    }

    @Test
    public void transportFailureNamesTheTool() {
        ScriptedCommands commands = new ScriptedCommands();
        commands.missing("nowplaying-cli");
        NowPlayingCliControl nowPlaying = new NowPlayingCliControl(commands);
        IllegalStateException missing = assertThrows(IllegalStateException.class, () -> {
            nowPlaying.play();
        });
        assertTrue(missing.getMessage().contains("brew install nowplaying-cli"));

        ScriptedCommands music = new ScriptedCommands();
        music.respond(List.of("osascript", "-e", "tell application \"Music\" to pause"), 1, "", "Music got an error");
        IllegalStateException failed = assertThrows(IllegalStateException.class, () -> {
            new MusicAppleScriptControl(music).pause();
        });
        assertTrue(failed.getMessage().contains("Music pause failed"));
        assertTrue(failed.getMessage().contains("Music got an error"));
    }

    private static List<String> running(String application) {
        return List.of("osascript", "-e", AppleScriptControl.runningScript(application));
    }
}
