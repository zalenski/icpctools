package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class TrackPredictionTest {
    @Test
    public void playingTrackMovesTowardItsEnd() {
        NowPlaying playing = new NowPlaying("Song", "Artist", "Album", 10.0, 12.0);
        Double remaining = TrackPrediction.remainingSeconds(playing, 1.0, 0L, 400_000_000L);
        assertEquals(1.6, remaining, 1e-9);
    }

    @Test
    public void pauseHoldsTheEndAndAMissingRateStillPlays() {
        NowPlaying playing = new NowPlaying("Song", "Artist", "Album", 10.0, 12.0);
        Double paused = TrackPrediction.remainingSeconds(playing, 0.0, 0L, 1_000_000_000L);
        assertEquals(2.0, paused, 0.0);
        Double assumed = TrackPrediction.remainingSeconds(playing, null, 5L, 1_000_000_005L);
        assertEquals(1.0, assumed, 1e-9);
    }

    @Test
    public void missingTimesCannotPredict() {
        NowPlaying playing = new NowPlaying("Song", "Artist", "Album", 10.0, null);
        assertNull(TrackPrediction.remainingSeconds(playing, 1.0, 0L, 0L));
        assertThrows(IllegalArgumentException.class, () -> {
            TrackPrediction.remainingSeconds(null, 1.0, 0L, 0L);
        });
    }
}
