package audiolab;

import java.io.PrintStream;

/**
 * Frames a capture line has handed to {@link AudioSource#read(float[])}.
 * That count is the input clock for drift measurement.
 * {@link #overflows()} counts spells where the line buffer was full, or the capture
 * position jumped past the frames already read.
 */
public interface CaptureClock {
    /**
     * Frames returned by reads since the line opened.
     */
    long framesRead();

    /** Overflow spells since the line opened. */
    long overflows();

    /**
     * Prints overflow lines stored since the last call.
     * The count stays. Called off the audio thread.
     */
    int drainOverflows(PrintStream out);
}
