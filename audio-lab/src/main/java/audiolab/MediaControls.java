package audiolab;

/**
 * Picks a {@link MediaControl}. {@code nowplaying-cli} wins when it returns a track.
 * Otherwise the running AppleScript app is used, Spotify before Music.
 * When neither app is running, the Now Playing control is returned even if it is empty.
 */
public final class MediaControls {
    private MediaControls() {
    }

    public static MediaControl select(CommandRunner runner) {
        if (runner == null) {
            throw new IllegalArgumentException("runner");
        }
        NowPlayingCliControl nowPlaying = new NowPlayingCliControl(runner);
        if (nowPlaying.nowPlaying().hasTrack()) {
            return nowPlaying;
        }
        SpotifyAppleScriptControl spotify = new SpotifyAppleScriptControl(runner);
        if (spotify.isRunning()) {
            return spotify;
        }
        MusicAppleScriptControl music = new MusicAppleScriptControl(runner);
        if (music.isRunning()) {
            return music;
        }
        return nowPlaying;
    }
}
