package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class PlaybackProgressTest {
    @Test
    public void elapsedAdvancesFromTheTimestampAtThePlaybackRate() {
        Double position = PlaybackProgress.advance(0.0, 1_000.0, 1.0, 1_030.0);
        assertEquals(30.0, position, 0.0);
        assertEquals(12.5 + 20.0, PlaybackProgress.advance(12.5, 1_000.0, 2.0, 1_010.0), 0.0);
        assertEquals(4.0, PlaybackProgress.advance(4.0, 1_000.0, 0.0, 1_050.0), 0.0);
        assertEquals(4.0, PlaybackProgress.advance(4.0, 1_000.0, -1.0, 1_050.0), 0.0);
        assertEquals(4.0, PlaybackProgress.advance(4.0, 1_080.0, 1.0, 1_050.0), 0.0);
    }

    @Test
    public void aMissingTimestampUsesTheClockSinceTheTrackChange() {
        assertNull(PlaybackProgress.advance(0.0, null, 1.0, 1_000.0));
        assertNull(PlaybackProgress.advance(0.0, 1_000.0, null, 1_000.0));
        assertNull(PlaybackProgress.advance(null, 1_000.0, 1.0, 1_000.0));
        assertEquals(7.5, PlaybackProgress.position(0.0, null, 1.0, 1_000.0, 7.5), 0.0);
        assertEquals(30.0, PlaybackProgress.position(0.0, 1_000.0, 1.0, 1_030.0, 1.0), 0.0);
        assertNull(PlaybackProgress.position(0.0, null, null, 1_000.0, null));
        assertEquals(0.0, PlaybackProgress.position(0.0, null, null, 1_000.0, -2.0), 0.0);
    }

    @Test
    public void theWindowClockStartsOverWhenTheTrackChanges() {
        TrackClock clock = new TrackClock();
        NowPlaying first = new NowPlaying("One", "Artist", "Album", 0.0, 180.0);
        assertEquals(0.0, clock.seconds(first, 1_000_000_000L), 0.0);
        assertEquals(2.5, clock.seconds(first, 3_500_000_000L), 0.0);
        NowPlaying second = new NowPlaying("Two", "Artist", "Album", 0.0, 180.0);
        assertEquals(0.0, clock.seconds(second, 4_000_000_000L), 0.0);
        assertEquals(1.0, clock.seconds(second, 5_000_000_000L), 0.0);
        assertNull(clock.seconds(NowPlaying.none(), 6_000_000_000L));
        assertThrows(IllegalArgumentException.class, () -> {
            clock.seconds(null, 0L);
        });
    }

    @Test
    public void aTimestampIsAnNsDateOrUnixTime() {
        PlaybackSnapshot dated = PlaybackSnapshot.parse(
                "Song\nArtist\nAlbum\n0\n180\n1\n2026-12-07 04:00:00 +0000\n");
        double epoch = OffsetDateTime.parse("2026-12-07T04:00:00Z").toEpochSecond();
        assertEquals(epoch, dated.timestampEpochSeconds(), 0.0);
        assertEquals(1.0, dated.playbackRate(), 0.0);
        assertEquals(0.0, dated.playing().positionSeconds(), 0.0);
        PlaybackSnapshot millis = PlaybackSnapshot.parse(
                "Song\nArtist\nAlbum\n0\n180\n1\n1700000000123\n");
        assertEquals(1_700_000_000.123, millis.timestampEpochSeconds(), 1.0e-9);
        assertNull(PlaybackSnapshot.parse("Song\nArtist\nAlbum\n0\n180\n1\nnull\n").timestampEpochSeconds());
        assertNull(PlaybackSnapshot.parse("Song\nArtist\nAlbum\n0\n180\n1\nnot-a-date\n").timestampEpochSeconds());
        assertNull(PlaybackSnapshot.epochSeconds("12.5"));
    }

    @Test
    public void theLabelShowsTheComputedProgress() {
        NowPlaying raw = NowPlaying.parse("Song\nArtist\nAlbum\n0\n180\n");
        NowPlaying shown = raw.withPosition(75.2);
        assertEquals("Song - Artist - Album  1:15 / 3:00", shown.text());
        NowPlaying open = new NowPlaying("Song", "Artist", "Album", 75.0, null);
        assertEquals("Song - Artist - Album  1:15", open.text());
    }
}
