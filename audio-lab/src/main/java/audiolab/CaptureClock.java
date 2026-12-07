package audiolab;

/**
 * Frames a capture line has handed to {@link AudioSource#read(float[])}.
 * That count is the input clock for drift measurement.
 */
public interface CaptureClock {
    /**
     * Frames returned by reads since the line opened.
     */
    long framesRead();
}
