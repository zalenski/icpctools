package audiolab;

/**
 * One channel of delay. The ring is allocated here.
 * {@link #push(float)} slews toward the target and does not allocate.
 * A delay of zero returns the sample just stored.
 * Fractional positions use {@link Hermite}, the same 4-point Catmull-Rom curve as {@link VinylWowFlutter}.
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
        // Ages 0 through maxDelay are the delay itself. Catmull-Rom also reads one
        // sample older than that interval, which is age maxDelay + 1 when the delay
        // is just under the maximum, and one sample newer. The newer tap is already
        // in the ring except below one sample, where it has not been written yet.
        // Two extra slots keep the older tap from wrapping onto the newest sample.
        this.line = new float[maxDelaySamples + 3];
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
        double t = readPos - floored;
        int i1 = (int) floored;
        if (t == 0.0) {
            return at(i1);
        }
        return Hermite.interpolate(at(i1 - 1), at(i1), at(i1 + 1), at(i1 + 2), t);
    }

    /**
     * Sample at an unwrapped index. A tap newer than the sample just stored, or older
     * than the ring, is silence, so the ends do not borrow audio from the other side.
     */
    private float at(int index) {
        int age = writePos - index;
        if (age < 0 || age >= line.length) {
            return 0f;
        }
        return line[wrap(index, line.length)];
    }

    private static int wrap(int index, int length) {
        int wrapped = index % length;
        if (wrapped < 0) {
            wrapped += length;
        }
        return wrapped;
    }
}
