package audiolab;

/**
 * One channel of delay. The ring is allocated here.
 * {@link #push(float)} slews toward the target and does not allocate.
 * A delay of zero returns the sample just stored.
 */
final class SlewedDelay {
    private final float[] line;
    private final SmoothedParameter delay;
    private final int maxDelay;
    private final int sampleRate;
    private int writePos;

    SlewedDelay(int initialSamples, int maxDelaySamples, int sampleRate, double smoothingSeconds) {
        if (maxDelaySamples < 0) {
            throw new IllegalArgumentException("maxDelaySamples");
        }
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("sampleRate");
        }
        this.line = new float[maxDelaySamples + 1];
        this.delay = new SmoothedParameter(initialSamples, sampleRate, smoothingSeconds);
        this.maxDelay = maxDelaySamples;
        this.sampleRate = sampleRate;
    }

    void setTarget(double samples) {
        delay.setTarget(samples);
    }

    /**
     * {@code samples = millis * sampleRate / 1000}. An exact number of samples stays exact.
     */
    void setTargetMillis(double millis) {
        if (!Double.isFinite(millis) || millis < 0.0) {
            throw new IllegalArgumentException("millis must be >= 0");
        }
        double samples = millis * sampleRate / 1000.0;
        if (samples > maxDelay) {
            throw new IllegalArgumentException("delay is longer than the buffer");
        }
        delay.setTarget(samples);
    }

    float push(float sample) {
        line[writePos] = sample;
        double samples = delay.next();
        if (samples < 0.0) {
            samples = 0.0;
        }
        if (samples > maxDelay) {
            samples = maxDelay;
        }
        float delayed = read(samples);
        writePos++;
        if (writePos == line.length) {
            writePos = 0;
        }
        return delayed;
    }

    private float read(double delaySamples) {
        double readPos = writePos - delaySamples;
        double floored = Math.floor(readPos);
        double fraction = readPos - floored;
        int i0 = wrap((int) floored, line.length);
        if (fraction == 0.0) {
            return line[i0];
        }
        int i1 = i0 + 1;
        if (i1 == line.length) {
            i1 = 0;
        }
        return (float) (line[i0] * (1.0 - fraction) + line[i1] * fraction);
    }

    private static int wrap(int index, int length) {
        int wrapped = index % length;
        if (wrapped < 0) {
            wrapped += length;
        }
        return wrapped;
    }
}
