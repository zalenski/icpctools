package audiolab;

/**
 * Play, pause, and the current track. {@link #nowPlaying()} returns {@link NowPlaying#none()}
 * when the source has nothing loaded or cannot be read. Transport methods throw
 * {@link IllegalStateException} when the command fails.
 */
public interface MediaControl {
    void play();

    void pause();

    void toggle();

    NowPlaying nowPlaying();
}
