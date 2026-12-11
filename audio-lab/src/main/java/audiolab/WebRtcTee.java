package audiolab;

/**
 * Writes each block to the speakers, then to the phone.
 * The phone is the non-blocking WebRTC tap. If that write fails, later blocks
 * go only to the speakers.
 */
final class WebRtcTee implements AudioSink {
    private final AudioSink speakers;
    private final AudioSink phone;
    private boolean phoneStopped;

    WebRtcTee(AudioSink speakers, AudioSink phone) {
        if (speakers == null || phone == null) {
            throw new IllegalArgumentException("sinks");
        }
        this.speakers = speakers;
        this.phone = phone;
    }

    @Override
    public AudioFormat format() {
        return speakers.format();
    }

    @Override
    public void write(float[] buffer, int frames) {
        speakers.write(buffer, frames);
        if (phoneStopped) {
            return;
        }
        try {
            phone.write(buffer, frames);
        } catch (RuntimeException ex) {
            phoneStopped = true;
            System.err.println("webrtc tap stopped: " + ex.getMessage());
        }
    }
}
