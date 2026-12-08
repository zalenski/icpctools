package audiolab;

/**
 * Positive milliseconds delay the left side. Negative delay the right side.
 * Zero delays neither. The same rule the L/R slider uses for two devices.
 */
final class SpeakerOffset {
    private SpeakerOffset() {
    }

    interface Sides {
        void setDelayMillis(SplitSpeakerSink.Side side, double millis);
    }

    static void assign(Sides sides, double millis) {
        if (millis > 0.0) {
            sides.setDelayMillis(SplitSpeakerSink.Side.LEFT, millis);
            sides.setDelayMillis(SplitSpeakerSink.Side.RIGHT, 0.0);
        } else {
            sides.setDelayMillis(SplitSpeakerSink.Side.LEFT, 0.0);
            sides.setDelayMillis(SplitSpeakerSink.Side.RIGHT, -millis);
        }
    }
}
