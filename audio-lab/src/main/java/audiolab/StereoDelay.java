package audiolab;

/**
 * Delays one channel of a stereo block, the way {@link SplitSpeakerSink} delays one device.
 * The rings are allocated in the constructor. {@link #apply} does not allocate.
 * At 0 ms each channel returns the sample just stored.
 */
final class StereoDelay implements SpeakerOffset.Sides {
    private final SlewedDelay left;
    private final SlewedDelay right;

    StereoDelay(int sampleRate, int maxDelaySamples, double smoothingSeconds) {
        this.left = new SlewedDelay(0, maxDelaySamples, sampleRate, smoothingSeconds);
        this.right = new SlewedDelay(0, maxDelaySamples, sampleRate, smoothingSeconds);
    }

    @Override
    public void setDelayMillis(SplitSpeakerSink.Side side, double millis) {
        if (side == null) {
            throw new IllegalArgumentException("side");
        }
        if (side == SplitSpeakerSink.Side.LEFT) {
            left.setTargetMillis(millis);
        } else {
            right.setTargetMillis(millis);
        }
    }

    /**
     * Rewrites {@code interleaved} in place.
     * Positive {@code millis} delays the left channel. Negative delays the right.
     */
    void apply(float[] interleaved, int frames, double millis) {
        if (interleaved == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0 || interleaved.length < frames * 2) {
            throw new IllegalArgumentException("frames");
        }
        if (frames == 0) {
            return;
        }
        SpeakerOffset.assign(this, millis);
        for (int frame = 0; frame < frames; frame++) {
            int at = frame * 2;
            interleaved[at] = left.push(interleaved[at]);
            interleaved[at + 1] = right.push(interleaved[at + 1]);
        }
    }
}
