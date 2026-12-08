package audiolab;

import java.io.PrintStream;

/**
 * Frames a capture line has handed to {@link AudioSource#read(float[])}.
 * That count is the input clock for drift measurement.
 * {@link #fullOverflows()} counts spells where the line buffer was full and the
 * capture position did not jump. {@link #gapOverflows()} counts spells where that
 * position jumped past the frames already read.
 */
public interface CaptureClock {
    /**
     * Frames returned by reads since the line opened.
     */
    long framesRead();

    /** Capture-full spells since the line opened. The position did not jump. */
    long fullOverflows();

    /** Capture-gap spells since the line opened. The position jumped. */
    long gapOverflows();

    /**
     * Prints capture-full and capture-gap lines stored since the last call.
     * The counts stay. Called off the audio thread.
     */
    int drainOverflows(PrintStream out);
}
